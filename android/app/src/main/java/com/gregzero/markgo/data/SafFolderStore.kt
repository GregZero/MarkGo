package com.gregzero.markgo.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.gregzero.markgo.core.FolderEntry
import com.gregzero.markgo.core.FolderStore
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Accès au dossier MarkGo par le Storage Access Framework.
 *
 * Utilise directement les requêtes [DocumentsContract] (bien plus rapides que DocumentFile).
 * Les identifiants de documents sont mis en cache par chemin ; appeler [invalidate] avant chaque relecture.
 *
 * Le contenu des petits fichiers (JSON, journaux) est gardé en mémoire avec la date de modification et la taille
 * données par la liste du dossier : une relecture ne rouvre que les fichiers qui ont changé (0.6.2). Chaque relecture
 * repart quand même de la liste réelle du dossier, qui reste la source de vérité.
 */
class SafFolderStore(
    private val resolver: ContentResolver,
    private val treeUri: Uri,
) : FolderStore {

    private val rootId: String = DocumentsContract.getTreeDocumentId(treeUri)
    private val ids = ConcurrentHashMap<String, String>()

    /** Date de modification et taille vues dans la dernière liste du dossier parent ; null si inconnues. */
    private data class Signature(val id: String, val modified: Long, val size: Long)

    private val signatures = ConcurrentHashMap<String, Signature>()
    private val contents = ConcurrentHashMap<String, Pair<Signature, ByteArray>>()

    private data class Child(val id: String, val name: String, val mime: String, val modified: Long?, val size: Long?)

    /** Oublie les identifiants et signatures ; le contenu mémorisé n'est réutilisé que si la signature relue est identique. */
    fun invalidate() {
        ids.clear()
        signatures.clear()
    }

    /** Listes des dossiers gardées le temps d'une relecture (0.8.0) : le rapprochement des partages puis le chargement lisent les mêmes. */
    @Volatile private var listings: ConcurrentHashMap<String, List<Child>>? = null

    fun startReload() {
        invalidate()
        listings = ConcurrentHashMap()
    }

    fun endReload() {
        listings = null
    }

    /** Date de modification et taille d'un fichier, d'après la dernière liste de son dossier ; null si inconnues. */
    fun signature(path: String): Pair<Long, Long>? = signatures[path]?.let { it.modified to it.size }

    private fun remember(path: String, child: Child) {
        ids[path] = child.id
        if (child.modified != null && child.modified > 0 && child.size != null) {
            signatures[path] = Signature(child.id, child.modified, child.size)
        } else {
            signatures.remove(path)
        }
    }

    private fun forget(path: String) {
        ids.remove(path)
        signatures.remove(path)
        contents.remove(path)
    }

    override fun list(dir: String): List<FolderEntry> {
        val id = findId(dir) ?: return emptyList()
        return children(id).map { child ->
            remember(join(dir, child.name), child)
            FolderEntry(child.name, child.mime == Document.MIME_TYPE_DIR)
        }
    }

    override fun readBytes(path: String): ByteArray? {
        val id = findId(path) ?: return null
        val signature = signatures[path]?.takeIf { it.id == id }
        if (signature != null) contents[path]?.let { (sig, bytes) -> if (sig == signature) return bytes.also { Perf.count(READ_CACHED) } }
        return try {
            Perf.time(if (path.endsWith(".jpg")) READ_PHOTO else READ) { resolver.openInputStream(docUri(id))?.use { it.readBytes() } }?.also { bytes ->
                // Les photos ne sont pas gardées ici : elles ont leur propre cache, déjà décodé.
                if (signature != null && signature.size == bytes.size.toLong() && bytes.size <= MAX_CACHED && !path.endsWith(".jpg")) {
                    contents[path] = signature to bytes
                } else {
                    contents.remove(path)
                }
            }
        } catch (_: FileNotFoundException) {
            forget(path)
            null
        }
    }

    /** Effacement définitif (vidage de la corbeille seulement, DATA_FORMAT.md § 5.1). */
    override fun delete(path: String) {
        val id = findId(path) ?: return
        listings?.clear()
        try {
            DocumentsContract.deleteDocument(resolver, docUri(id))
        } catch (_: FileNotFoundException) {
            // Déjà effacé, par exemple par Syncthing.
        }
        forget(path)
        listings?.clear()
    }

    /**
     * Écriture d'un fichier (DATA_FORMAT.md § 6.1).
     * - Nouveau fichier : écrit dans `.nom.xxxx.tmp`, puis renommé ; le fichier n'apparaît que complet.
     * - Fichier existant : le SAF ne sait pas renommer par-dessus un fichier existant. On réécrit le
     *   fichier en mode troncature, en une seule écriture. On ne supprime jamais puis recrée :
     *   Syncthing verrait une suppression et la propagerait.
     */
    override fun writeBytesAtomic(path: String, bytes: ByteArray) = Perf.time(WRITE) { write(path, bytes) }

    private fun write(path: String, bytes: ByteArray) {
        listings?.clear()
        try {
            writeFile(path, bytes)
        } finally {
            listings?.clear()
        }
    }

    private fun writeFile(path: String, bytes: ByteArray) {
        val parentPath = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        val parentId = ensureDir(parentPath)
        // La date de modification change avec l'écriture : la prochaine liste du dossier donnera la nouvelle.
        forget(path)

        // Relecture fraîche du dossier parent : le fichier a pu être créé par Syncthing entre-temps.
        val existing = children(parentId).firstOrNull { it.name == name }
        if (existing != null) {
            ids[path] = existing.id
            resolver.openOutputStream(docUri(existing.id), "wt")?.use { it.write(bytes) }
                ?: throw IOException("ouverture impossible : $path")
            return
        }

        val tmpName = ".$name.${UUID.randomUUID().toString().take(8)}.tmp"
        val tmpUri = DocumentsContract.createDocument(resolver, docUri(parentId), "application/octet-stream", tmpName)
            ?: throw IOException("création impossible : $parentPath/$tmpName")
        try {
            resolver.openOutputStream(tmpUri, "w")?.use { it.write(bytes) }
                ?: throw IOException("écriture impossible : $tmpName")
            val renamed = DocumentsContract.renameDocument(resolver, tmpUri, name)
                ?: throw IOException("renommage impossible : $tmpName")
            val finalName = displayName(renamed)
            if (finalName != name) {
                // Le fournisseur a choisi un autre nom (fichier apparu entre-temps) : ne rien laisser traîner.
                DocumentsContract.deleteDocument(resolver, renamed)
                throw IOException("le fichier $path est apparu pendant l'écriture, réessayez")
            }
            ids[path] = DocumentsContract.getDocumentId(renamed)
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, tmpUri) }
            throw e
        }
    }

    private fun ensureDir(path: String): String {
        if (path.isEmpty()) return rootId
        findId(path)?.let { return it }
        val parentPath = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        val parentId = ensureDir(parentPath)
        val created = DocumentsContract.createDocument(resolver, docUri(parentId), Document.MIME_TYPE_DIR, name)
            ?: throw IOException("création du dossier impossible : $path")
        return DocumentsContract.getDocumentId(created).also { ids[path] = it }
    }

    private fun findId(path: String): String? {
        if (path.isEmpty()) return rootId
        ids[path]?.let { return it }
        val parentId = findId(path.substringBeforeLast('/', "")) ?: return null
        val name = path.substringAfterLast('/')
        return children(parentId).firstOrNull { it.name == name }?.also { remember(path, it) }?.id
    }

    private fun children(parentId: String): List<Child> {
        val kept = listings
        kept?.get(parentId)?.let { return it }
        return Perf.time(LIST) { query(parentId) }.also { kept?.put(parentId, it) }
    }

    private fun query(parentId: String): List<Child> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val projection = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE,
        )
        val result = mutableListOf<Child>()
        resolver.query(uri, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1)
                if (name != null) {
                    val modified = if (c.isNull(3)) null else c.getLong(3)
                    val size = if (c.isNull(4)) null else c.getLong(4)
                    result += Child(c.getString(0), name, c.getString(2) ?: "", modified, size)
                }
            }
        }
        return result
    }

    val key: String get() = treeUri.toString()

    /** Nom du dossier choisi, à montrer à l'utilisateur : son chemin s'il est sur le téléphone, sinon celui que donne le fournisseur. */
    val folderName: String? by lazy {
        rootId.substringAfter(':', "").ifEmpty { null } ?: runCatching { displayName(docUri(rootId)) }.getOrNull()
    }

    private fun displayName(uri: Uri): String? =
        resolver.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun docUri(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)

    private fun join(dir: String, name: String) = if (dir.isEmpty()) name else "$dir/$name"

    private companion object {
        /** Taille maximale d'un fichier gardé en mémoire (les journaux d'achats restent bien en dessous). */
        const val MAX_CACHED = 2 * 1024 * 1024
        const val LIST = "Dossier : lister"
        const val READ = "Fichier : lire"
        const val READ_CACHED = "Fichier : repris de la mémoire"
        const val READ_PHOTO = "Photo : lire le fichier"
        const val WRITE = "Fichier : écrire"
    }
}
