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
 */
class SafFolderStore(
    private val resolver: ContentResolver,
    private val treeUri: Uri,
) : FolderStore {

    private val rootId: String = DocumentsContract.getTreeDocumentId(treeUri)
    private val ids = ConcurrentHashMap<String, String>()

    private data class Child(val id: String, val name: String, val mime: String)

    fun invalidate() = ids.clear()

    override fun list(dir: String): List<FolderEntry> {
        val id = findId(dir) ?: return emptyList()
        return children(id).map { child ->
            ids[join(dir, child.name)] = child.id
            FolderEntry(child.name, child.mime == Document.MIME_TYPE_DIR)
        }
    }

    override fun readBytes(path: String): ByteArray? {
        val id = findId(path) ?: return null
        return try {
            resolver.openInputStream(docUri(id))?.use { it.readBytes() }
        } catch (_: FileNotFoundException) {
            ids.remove(path)
            null
        }
    }

    /** Effacement définitif (vidage de la corbeille seulement, DATA_FORMAT.md § 5.1). */
    override fun delete(path: String) {
        val id = findId(path) ?: return
        try {
            DocumentsContract.deleteDocument(resolver, docUri(id))
        } catch (_: FileNotFoundException) {
            // Déjà effacé, par exemple par Syncthing.
        }
        ids.remove(path)
    }

    /**
     * Écriture d'un fichier (DATA_FORMAT.md § 6.1).
     * - Nouveau fichier : écrit dans `.nom.xxxx.tmp`, puis renommé ; le fichier n'apparaît que complet.
     * - Fichier existant : le SAF ne sait pas renommer par-dessus un fichier existant. On réécrit le
     *   fichier en mode troncature, en une seule écriture. On ne supprime jamais puis recrée :
     *   Syncthing verrait une suppression et la propagerait.
     */
    override fun writeBytesAtomic(path: String, bytes: ByteArray) {
        val parentPath = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        val parentId = ensureDir(parentPath)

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
        return children(parentId).firstOrNull { it.name == name }?.id?.also { ids[path] = it }
    }

    private fun children(parentId: String): List<Child> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val projection = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        val result = mutableListOf<Child>()
        resolver.query(uri, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1)
                if (name != null) result += Child(c.getString(0), name, c.getString(2) ?: "")
            }
        }
        return result
    }

    private fun displayName(uri: Uri): String? =
        resolver.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun docUri(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)

    private fun join(dir: String, name: String) = if (dir.isEmpty()) name else "$dir/$name"
}
