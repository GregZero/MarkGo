package com.gregzero.markgo.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.InputStream
import java.time.Instant
import java.util.zip.ZipInputStream

/**
 * Import d'un zip MarkGo (DATA_FORMAT.md § 12.1, depuis 0.6.12), l'inverse de [FolderExport]. Mêmes règles que
 * `importZip` de la page web (web/js/core.js).
 */
object FolderImport {
    enum class Mode { MERGE, REPLACE }

    data class Result(val written: Int, val deleted: Int)

    class ImportException(message: String) : Exception(message)

    private val conflictRe = Regex("""\.sync-conflict-\d{8}-\d{6}-[A-Za-z0-9]+""")
    private val jsonPathRe = Regex("""^(cards|stores|products|categories|checkouts|lists/[0-9a-f-]{36})/[^/]+\.json$""")
    private val historyRe = Regex("""^history/[^/]+\.jsonl$""")

    /** Lit toutes les entrées du zip : chemin → octets. */
    fun read(input: InputStream): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) out[entry.name] = zip.readBytes()
            }
        }
        if (out.isEmpty()) throw ImportException("Ce fichier n'est pas un zip lisible.")
        return out
    }

    private fun updatedAt(obj: JsonObject?): Instant? =
        (obj?.get("updatedAt") as? JsonPrimitive)?.contentOrNull?.let { runCatching { Timestamps.parse(it) }.getOrNull() }

    private fun parse(bytes: ByteArray?): JsonObject? =
        bytes?.let { runCatching { Codec.parseObject(it.toString(Charsets.UTF_8)) }.getOrNull() }

    private fun eventId(line: String): String? =
        runCatching { (Codec.parseObject(line)["id"] as? JsonPrimitive)?.contentOrNull }.getOrNull()

    /**
     * Fusionner : ajoute ce qui manque ; une fiche présente des deux côtés garde la version au `updatedAt` le plus
     * récent ; une photo suit sa fiche. Remplacer : chaque fiche du zip remplace celle du dossier avec un `updatedAt`
     * neuf, et les fiches du dossier absentes du zip passent à la corbeille. Dans les deux cas l'historique est réuni
     * par `id` d'événement, `markgo.json` du dossier est gardé, les `*.tmp` et copies de conflit sont ignorés.
     */
    fun import(folder: MarkGoFolder, store: FolderStore, files: Map<String, ByteArray>, mode: Mode, now: Instant = Timestamps.now()): Result {
        val marker = files.keys.filter { it == "markgo.json" || it.endsWith("/markgo.json") }.minByOrNull { it.length }
            ?: throw ImportException("Ce zip n'est pas un export MarkGo (markgo.json absent).")
        val prefix = marker.removeSuffix("markgo.json")
        val version = parse(files[marker])?.get("schemaVersion")?.jsonPrimitive?.intOrNull
            ?: throw ImportException("markgo.json du zip illisible.")
        if (version > SCHEMA_VERSION) {
            throw ImportException("Ce zip vient d'une version plus récente de MarkGo : mettez l'application à jour avant de l'importer.")
        }
        val inZip = HashSet<String>()
        val taken = HashSet<String>()
        val photos = ArrayList<Pair<String, ByteArray>>()
        var written = 0
        for ((name, bytes) in files) {
            if (!name.startsWith(prefix)) continue
            val rel = name.removePrefix(prefix)
            if (rel.isEmpty() || rel == "markgo.json" || rel.endsWith(".tmp") || conflictRe.containsMatchIn(rel) ||
                rel.split('/').any { it == ".." || it.isEmpty() }
            ) continue
            when {
                jsonPathRe.matches(rel) -> {
                    val obj = parse(bytes) ?: continue
                    inZip += rel
                    val local = parse(store.readBytes(rel))
                    if (mode == Mode.REPLACE) {
                        val replaced = JsonObject(obj + ("updatedAt" to JsonPrimitive(Timestamps.format(now))))
                        store.writeTextAtomic(rel, Codec.json.encodeToString(JsonElement.serializer(), replaced) + "\n")
                    } else {
                        val zipTime = updatedAt(obj)
                        val localTime = updatedAt(local)
                        if (local != null && (zipTime == null || (localTime != null && !zipTime.isAfter(localTime)))) continue
                        store.writeBytesAtomic(rel, bytes)
                    }
                    taken += rel.removeSuffix(".json")
                    written++
                }
                historyRe.matches(rel) -> {
                    val local = store.readText(rel).orEmpty()
                    val ids = local.lineSequence().filter { it.isNotBlank() }.mapNotNull(::eventId).toHashSet()
                    val added = bytes.toString(Charsets.UTF_8).lineSequence()
                        .filter { it.isNotBlank() }
                        .filter { line -> eventId(line)?.let { it !in ids } == true }
                        .toList()
                    if (added.isNotEmpty()) {
                        val base = if (local.isNotEmpty() && !local.endsWith("\n")) local + "\n" else local
                        store.writeTextAtomic(rel, base + added.joinToString("\n") + "\n")
                        written++
                    }
                }
                rel.endsWith(".jpg") -> photos += rel to bytes
                store.readBytes(rel) == null -> {
                    store.writeBytesAtomic(rel, bytes)
                    written++
                }
            }
        }
        // Photos : <dossier>/<id>.<emplacement>.jpg suit la fiche <dossier>/<id>.json.
        for ((rel, bytes) in photos) {
            val slash = rel.lastIndexOf('/')
            val owner = rel.substring(0, slash + 1) + rel.substring(slash + 1).substringBefore('.')
            if (owner in taken || store.readBytes(rel) == null) {
                store.writeBytesAtomic(rel, bytes)
                written++
            }
        }
        var deleted = 0
        if (mode == Mode.REPLACE) {
            val snapshot = folder.load()
            fun absent(path: String) = path !in inZip
            snapshot.cards.values.filter { !it.value.isDeleted && absent("${MarkGoFolder.CARDS}/${it.value.id}.json") }
                .forEach { folder.deleteCard(it, now); deleted++ }
            snapshot.stores.values.filter { !it.value.isDeleted && absent("${MarkGoFolder.STORES}/${it.value.id}.json") }
                .forEach { folder.deleteStore(it, now); deleted++ }
            snapshot.products.values.filter { !it.value.isDeleted && absent("${MarkGoFolder.PRODUCTS}/${it.value.id}.json") }
                .forEach { folder.deleteProduct(it, now); deleted++ }
            snapshot.categories.values.filter { !it.value.isDeleted && absent("${MarkGoFolder.CATEGORIES}/${it.value.id}.json") }
                .forEach { folder.saveCategory(it.value.copy(deletedAt = now, updatedAt = now), it.raw); deleted++ }
            snapshot.checkouts.values.filter { !it.value.isDeleted && absent("${MarkGoFolder.CHECKOUTS}/${it.value.id}.json") }
                .forEach { folder.saveCheckout(it.value.copy(deletedAt = now, updatedAt = now), it.raw); deleted++ }
            for ((listId, entry) in snapshot.lists) {
                if (!entry.list.value.isDeleted && absent("${MarkGoFolder.LISTS}/$listId/_list.json")) {
                    folder.deleteList(entry.list, now)
                    deleted++
                }
                entry.items.values.filter { !it.value.isDeleted && absent("${MarkGoFolder.LISTS}/$listId/${it.value.id}.json") }
                    .forEach { folder.deleteItem(listId, it, now); deleted++ }
            }
        }
        return Result(written, deleted)
    }
}
