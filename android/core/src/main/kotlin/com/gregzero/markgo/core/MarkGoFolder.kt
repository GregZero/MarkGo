package com.gregzero.markgo.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant

/** Version du schéma gérée par cette version de l'application. */
const val SCHEMA_VERSION = 1

/** État du dossier choisi, avant lecture (DATA_FORMAT.md § 2.2). */
sealed interface FolderStatus {
    /** Dossier vide : on peut l'initialiser sans demander. */
    data object Empty : FolderStatus

    /** Dossier non vide sans `markgo.json` : demander confirmation avant d'initialiser. */
    data object NotMarkGo : FolderStatus

    /** `markgo.json` illisible. */
    data class Invalid(val message: String) : FolderStatus

    /** Dossier MarkGo. [readOnly] si le schéma est plus récent que [SCHEMA_VERSION]. */
    data class Ready(val schemaVersion: Int, val readOnly: Boolean) : FolderStatus
}

enum class ConflictNewest { ORIGINAL, COPY, UNKNOWN }

/** Fichier `*.sync-conflict-*` créé par Syncthing à côté de [originalPath] (DATA_FORMAT.md § 6.3). */
data class SyncConflict(val originalPath: String, val copyPath: String, val newest: ConflictNewest)

/** Fichier ignoré ou illisible, à signaler sans bloquer la lecture. */
data class Problem(val path: String, val message: String)

data class ListFolder(
    val list: Stored<ShoppingList>,
    val items: Map<String, Stored<ListItem>>,
)

/** Contenu du dossier lu en mémoire. Les objets supprimés sont inclus ; filtrer avec [active]. */
data class Snapshot(
    val cards: Map<String, Stored<Card>>,
    val stores: Map<String, Stored<Store>>,
    val products: Map<String, Stored<Product>>,
    val lists: Map<String, ListFolder>,
    /** Dossiers de liste sans `_list.json` (synchronisation partielle). */
    val ignoredListFolders: List<String>,
    /** Empreintes des photos présentes dans `photos/`. */
    val photos: Set<String>,
    val conflicts: List<SyncConflict>,
    val problems: List<Problem>,
) {
    fun activeCards(): List<Card> = cards.values.active()
    fun activeStores(): List<Store> = stores.values.active()
    fun activeProducts(): List<Product> = products.values.active()
    fun activeLists(): List<ShoppingList> = lists.values.map { it.list }.active().filter { !it.archived }
    fun archivedLists(): List<ShoppingList> = lists.values.map { it.list }.active().filter { it.archived }
    fun store(id: String?): Store? = id?.let { stores[it]?.value?.takeUnless(Entity::isDeleted) }
}

fun <T : Entity> Collection<Stored<T>>.active(): List<T> = map { it.value }.filter { !it.isDeleted }

private val UUID_RE = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
private val CONFLICT_RE = Regex("""\.sync-conflict-\d{8}-\d{6}-[A-Za-z0-9]+""")
private val PHOTO_RE = Regex("^([0-9a-f]{64})\\.jpg$")

/**
 * Lecture et écriture d'un dossier MarkGo selon docs/DATA_FORMAT.md.
 * Ne garde aucun état : chaque [load] relit le dossier, qui reste la source de vérité.
 */
class MarkGoFolder(private val store: FolderStore) {

    var readOnly: Boolean = false
        private set

    fun status(): FolderStatus {
        val text = store.readText(MARKGO_JSON)
        if (text == null) {
            val visible = store.list("").filter { !it.name.startsWith(".") }
            return if (visible.isEmpty()) FolderStatus.Empty else FolderStatus.NotMarkGo
        }
        val version = runCatching {
            Codec.parseObject(text)["schemaVersion"]?.jsonPrimitive?.intOrNull
        }.getOrNull() ?: return FolderStatus.Invalid("markgo.json ne contient pas de schemaVersion valide")
        readOnly = version > SCHEMA_VERSION
        return FolderStatus.Ready(version, readOnly)
    }

    /** Crée `markgo.json`. À n'appeler que sur un dossier [FolderStatus.Empty] ou après confirmation. */
    fun initialize() {
        val obj = buildJsonObject { put("schemaVersion", JsonPrimitive(SCHEMA_VERSION)) }
        store.writeTextAtomic(MARKGO_JSON, Codec.json.encodeToString(JsonObject.serializer(), obj) + "\n")
        readOnly = false
    }

    fun load(): Snapshot {
        val conflicts = mutableListOf<SyncConflict>()
        val problems = mutableListOf<Problem>()
        val cards = loadDir(CARDS, Card.serializer(), conflicts, problems)
        val stores = loadDir(STORES, Store.serializer(), conflicts, problems)
        val products = loadDir(PRODUCTS, Product.serializer(), conflicts, problems)

        val lists = LinkedHashMap<String, ListFolder>()
        val ignored = mutableListOf<String>()
        for (entry in store.list(LISTS)) {
            if (!entry.isDirectory || !UUID_RE.matches(entry.name)) continue
            val dir = "$LISTS/${entry.name}"
            val meta = readObject("$dir/$LIST_META", ShoppingList.serializer(), problems)
            if (meta == null) {
                ignored += entry.name
                continue
            }
            if (meta.value.id != entry.name) {
                problems += Problem(meta.path!!, "l'id ne correspond pas au nom du dossier")
                continue
            }
            val items = loadDir(dir, ListItem.serializer(), conflicts, problems, skip = setOf(LIST_META))
            lists[entry.name] = ListFolder(meta, items)
        }

        val photos = store.list(PHOTOS).mapNotNull { PHOTO_RE.find(it.name)?.groupValues?.get(1) }.toSet()
        return Snapshot(cards, stores, products, lists, ignored, photos, conflicts, problems)
    }

    fun saveCard(card: Card, raw: JsonObject? = null) =
        save("$CARDS/${card.id}.json", Card.serializer(), card, raw)

    fun saveStore(value: Store, raw: JsonObject? = null) =
        save("$STORES/${value.id}.json", Store.serializer(), value, raw)

    /**
     * Enregistre une photo déjà préparée (JPEG réduit, sans EXIF, § 7) sous `photos/<sha256>.jpg`.
     * Renvoie l'empreinte à mettre dans la carte. Une photo identique n'est écrite qu'une fois.
     */
    fun savePhoto(jpeg: ByteArray): String {
        check(!readOnly) { "Dossier en lecture seule : schéma plus récent que $SCHEMA_VERSION" }
        val hash = sha256(jpeg)
        val path = "$PHOTOS/$hash.jpg"
        if (store.readBytes(path) == null) store.writeBytesAtomic(path, jpeg)
        return hash
    }

    fun readPhoto(hash: String): ByteArray? =
        if (PHOTO_RE.matches("$hash.jpg")) store.readBytes("$PHOTOS/$hash.jpg") else null

    /** Suppression logique (DATA_FORMAT.md § 5). */
    fun deleteCard(stored: Stored<Card>, now: Instant = Timestamps.now()) =
        saveCard(stored.value.copy(deletedAt = now, updatedAt = now), stored.raw)

    /** Suppression logique d'un magasin ; les cartes qui le citent l'affichent comme absent (§ 5). */
    fun deleteStore(stored: Stored<Store>, now: Instant = Timestamps.now()) =
        saveStore(stored.value.copy(deletedAt = now, updatedAt = now), stored.raw)

    fun restoreCard(stored: Stored<Card>, now: Instant = Timestamps.now()) =
        saveCard(stored.value.copy(deletedAt = null, updatedAt = now), stored.raw)

    fun restoreStore(stored: Stored<Store>, now: Instant = Timestamps.now()) =
        saveStore(stored.value.copy(deletedAt = null, updatedAt = now), stored.raw)

    /**
     * Vide la corbeille (§ 5.1) : efface les fichiers des cartes et magasins supprimés, puis les photos
     * qu'eux seuls utilisaient. Renvoie le nombre d'objets effacés.
     */
    fun emptyTrash(snapshot: Snapshot): Int {
        check(!readOnly) { "Dossier en lecture seule : schéma plus récent que $SCHEMA_VERSION" }
        val cards = snapshot.cards.values.map { it.value }.filter { it.isDeleted }
        val stores = snapshot.stores.values.map { it.value }.filter { it.isDeleted }
        val keptCards = snapshot.cards.values.map { it.value }.filterNot { it.isDeleted }
        val keptStores = snapshot.stores.values.map { it.value }.filterNot { it.isDeleted }
        val kept = buildSet {
            keptCards.forEach { addAll(listOfNotNull(it.photoFront, it.photoBack, it.iconPhoto)) }
            keptStores.forEach { addAll(listOfNotNull(it.iconPhoto)) }
            snapshot.products.values.forEach { addAll(listOfNotNull(it.value.photo)) }
        }
        val orphans = (cards.flatMap { listOfNotNull(it.photoFront, it.photoBack, it.iconPhoto) } +
            stores.mapNotNull { it.iconPhoto }).toSet() - kept
        cards.forEach { store.delete("$CARDS/${it.id}.json") }
        stores.forEach { store.delete("$STORES/${it.id}.json") }
        orphans.filter { PHOTO_RE.matches("$it.jpg") }.forEach { store.delete("$PHOTOS/$it.jpg") }
        return cards.size + stores.size
    }

    private fun <T> save(path: String, serializer: KSerializer<T>, value: T, raw: JsonObject?) {
        check(!readOnly) { "Dossier en lecture seule : schéma plus récent que $SCHEMA_VERSION" }
        store.writeTextAtomic(path, Codec.encode(serializer, value, raw))
    }

    private fun <T : Entity> loadDir(
        dir: String,
        serializer: KSerializer<T>,
        conflicts: MutableList<SyncConflict>,
        problems: MutableList<Problem>,
        skip: Set<String> = emptySet(),
    ): Map<String, Stored<T>> {
        val result = LinkedHashMap<String, Stored<T>>()
        val conflictCopies = mutableListOf<Pair<String, String>>() // nom d'origine, nom de la copie
        for (entry in store.list(dir)) {
            val name = entry.name
            if (entry.isDirectory || name.startsWith(".") || name.endsWith(".tmp") || name in skip) continue
            if (CONFLICT_RE.containsMatchIn(name)) {
                conflictCopies += name.replace(CONFLICT_RE, "") to name
                continue
            }
            if (!name.endsWith(".json")) continue
            val id = name.removeSuffix(".json")
            if (!UUID_RE.matches(id)) continue
            val stored = readObject("$dir/$name", serializer, problems) ?: continue
            if (stored.value.id != id) {
                problems += Problem("$dir/$name", "l'id ne correspond pas au nom du fichier")
                continue
            }
            result[id] = stored
        }
        for ((originalName, copyName) in conflictCopies) {
            val id = originalName.removeSuffix(".json")
            val original = result[id]
            val copy = readObject("$dir/$copyName", serializer, problems)
            val newest = when {
                original == null && copy != null -> ConflictNewest.COPY
                original == null || copy == null -> ConflictNewest.UNKNOWN
                copy.value.updatedAt.isAfter(original.value.updatedAt) -> ConflictNewest.COPY
                else -> ConflictNewest.ORIGINAL
            }
            // Affichage : la version la plus récente, copie de conflit comprise (§ 6.3).
            if (newest == ConflictNewest.COPY && copy != null && copy.value.id == id) {
                result[id] = copy.copy(path = "$dir/$originalName")
            }
            conflicts += SyncConflict("$dir/$originalName", "$dir/$copyName", newest)
        }
        return result
    }

    private fun <T : Entity> readObject(path: String, serializer: KSerializer<T>, problems: MutableList<Problem>): Stored<T>? {
        val text = store.readText(path) ?: return null
        return try {
            val obj = Codec.parseObject(text)
            Stored(Codec.decode(serializer, obj), obj, path)
        } catch (e: Exception) {
            problems += Problem(path, e.message ?: e.toString())
            null
        }
    }

    companion object {
        fun sha256(bytes: ByteArray): String =
            java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        const val MARKGO_JSON = "markgo.json"
        const val CARDS = "cards"
        const val STORES = "stores"
        const val PRODUCTS = "products"
        const val LISTS = "lists"
        const val LIST_META = "_list.json"
        const val PHOTOS = "photos"
    }
}
