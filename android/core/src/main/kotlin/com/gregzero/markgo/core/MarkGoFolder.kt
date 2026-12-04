package com.gregzero.markgo.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant

/** Version du schéma gérée par cette version de l'application. */
const val SCHEMA_VERSION = 2

/** État du dossier choisi, avant lecture (DATA_FORMAT.md § 2.2). */
sealed interface FolderStatus {
    /** Dossier vide : on peut l'initialiser sans demander. */
    data object Empty : FolderStatus

    /** Dossier non vide sans `markgo.json` : demander confirmation avant d'initialiser. */
    data object NotMarkGo : FolderStatus

    /** `markgo.json` illisible. */
    data class Invalid(val message: String) : FolderStatus

    /** Dossier MarkGo. [readOnly] si le schéma est plus récent que [SCHEMA_VERSION]. */
    data class Ready(val schemaVersion: Int, val readOnly: Boolean) : FolderStatus {
        /** Schéma plus ancien : appeler [MarkGoFolder.migrate] avant de lire (DATA_FORMAT.md § 11). */
        val needsMigration: Boolean get() = schemaVersion < SCHEMA_VERSION
    }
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
    /** Chemins des photos présentes, par exemple `cards/<id>.front.jpg` (DATA_FORMAT.md § 7). */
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
    fun product(id: String?): Product? = id?.let { products[it]?.value?.takeUnless(Entity::isDeleted) }
    fun list(id: String?): ShoppingList? = id?.let { lists[it]?.list?.value?.takeUnless(Entity::isDeleted) }

    /** Articles actifs d'une liste : non cochés d'abord, puis par ordre de création (§ 4.5). */
    fun listItems(listId: String): List<ListItem> =
        lists[listId]?.items?.values?.active().orEmpty().sortedWith(compareBy<ListItem> { it.checked }.thenBy { it.createdAt })

    /** Nom affiché d'un article : son nom libre, sinon celui du produit (§ 4.5). */
    fun itemName(item: ListItem): String = item.name ?: product(item.productId)?.name ?: "?"

    /** Premier article du catalogue actif portant ce code-barres. */
    fun productByBarcode(value: String): Product? =
        value.trim().takeIf { it.isNotEmpty() }?.let { v -> activeProducts().firstOrNull { it.barcode?.value == v } }

    /** Chemin de la photo [slot] de l'objet [id] de [dir], ou null si elle n'existe pas. */
    fun photo(dir: String, id: String, slot: String): String? = photoPath(dir, id, slot).takeIf { it in photos }
}

/** Noms des photos d'un objet (DATA_FORMAT.md § 7). */
object PhotoSlot {
    const val FRONT = "front"
    const val BACK = "back"
    const val ICON = "icon"
    const val PHOTO = "photo"
}

/** `<dir>/<id>.<slot>.jpg`, ou `.png` pour la photo d'icône (DATA_FORMAT.md § 7). */
fun photoPath(dir: String, id: String, slot: String) = "$dir/$id.$slot.${if (slot == PhotoSlot.ICON) "png" else "jpg"}"

fun <T : Entity> Collection<Stored<T>>.active(): List<T> = map { it.value }.filter { !it.isDeleted }

private val UUID_RE = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
private val CONFLICT_RE = Regex("""\.sync-conflict-\d{8}-\d{6}-[A-Za-z0-9]+""")
private val PHOTO_RE = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.[a-z]+\\.(jpg|png)$")
private val HASH_RE = Regex("^[0-9a-f]{64}$")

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
        val photos = mutableSetOf<String>()
        val cards = loadDir(CARDS, Card.serializer(), conflicts, problems, photos = photos)
        val stores = loadDir(STORES, Store.serializer(), conflicts, problems, photos = photos)
        val products = loadDir(PRODUCTS, Product.serializer(), conflicts, problems, photos = photos)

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

        return Snapshot(cards, stores, products, lists, ignored, photos, conflicts, problems)
    }

    fun saveCard(card: Card, raw: JsonObject? = null) =
        save("$CARDS/${card.id}.json", Card.serializer(), card, raw)

    fun saveStore(value: Store, raw: JsonObject? = null) =
        save("$STORES/${value.id}.json", Store.serializer(), value, raw)

    fun saveProduct(value: Product, raw: JsonObject? = null) =
        save("$PRODUCTS/${value.id}.json", Product.serializer(), value, raw)

    fun saveList(value: ShoppingList, raw: JsonObject? = null) =
        save("$LISTS/${value.id}/$LIST_META", ShoppingList.serializer(), value, raw)

    fun saveItem(listId: String, value: ListItem, raw: JsonObject? = null) =
        save("$LISTS/$listId/${value.id}.json", ListItem.serializer(), value, raw)

    fun deleteProduct(stored: Stored<Product>, now: Instant = Timestamps.now()) =
        saveProduct(stored.value.copy(deletedAt = now, updatedAt = now), stored.raw)

    fun restoreProduct(stored: Stored<Product>, now: Instant = Timestamps.now()) =
        saveProduct(stored.value.copy(deletedAt = null, updatedAt = now), stored.raw)

    fun deleteList(stored: Stored<ShoppingList>, now: Instant = Timestamps.now()) =
        saveList(stored.value.copy(deletedAt = now, updatedAt = now), stored.raw)

    fun restoreList(stored: Stored<ShoppingList>, now: Instant = Timestamps.now()) =
        saveList(stored.value.copy(deletedAt = null, updatedAt = now), stored.raw)

    fun deleteItem(listId: String, stored: Stored<ListItem>, now: Instant = Timestamps.now()) =
        saveItem(listId, stored.value.copy(deletedAt = now, updatedAt = now), stored.raw)

    /** Nouvelle liste reprenant les articles d'une autre, décochés (« refaire la liste »). */
    fun copyList(snapshot: Snapshot, listId: String, name: String, now: Instant = Timestamps.now()): ShoppingList {
        val source = snapshot.lists.getValue(listId)
        val list = ShoppingList(id = newId(), name = name, storeId = source.list.value.storeId, createdAt = now, updatedAt = now)
        saveList(list)
        snapshot.listItems(listId).forEachIndexed { i, item ->
            // Horodatages décalés d'une milliseconde pour garder l'ordre d'origine.
            val t = now.plusMillis(i.toLong())
            val copy = item.copy(id = newId(), checked = false, checkedAt = null, demo = false, createdAt = t, updatedAt = t)
            saveItem(list.id, copy, source.items[item.id]?.raw?.let { JsonObject(it - setOf("checked", "checkedAt", "demo")) })
        }
        return list
    }

    // --- Historique (§ 8) ---

    fun loadHistory(): History {
        val texts = store.list(HISTORY)
            .filter { !it.isDirectory && it.name.endsWith(".jsonl") && !it.name.startsWith(".") && !CONFLICT_RE.containsMatchIn(it.name) }
            .mapNotNull { store.readText("$HISTORY/${it.name}") }
        return Histories.parse(texts)
    }

    /** Ajoute un événement au journal de cet appareil, en ajout seul (§ 8). */
    fun appendHistory(deviceId: String, fields: Map<String, Any?>, now: Instant = Timestamps.now()): String {
        check(!readOnly) { "Dossier en lecture seule : schéma plus récent que $SCHEMA_VERSION" }
        require(UUID_RE.matches(deviceId)) { "identifiant d'appareil invalide" }
        val id = newId()
        val obj = buildJsonObject {
            put("id", JsonPrimitive(id))
            put("at", JsonPrimitive(Timestamps.format(now)))
            for ((k, v) in fields) when (v) {
                null -> {}
                is String -> if (v.isNotEmpty()) put(k, JsonPrimitive(v))
                is Number -> put(k, JsonPrimitive(v))
                else -> put(k, JsonPrimitive(v.toString()))
            }
        }
        val path = "$HISTORY/$deviceId.jsonl"
        var text = store.readText(path).orEmpty()
        if (text.isNotEmpty() && !text.endsWith("\n")) text += "\n"
        store.writeTextAtomic(path, text + LINE_JSON.encodeToString(JsonObject.serializer(), obj) + "\n")
        return id
    }

    /**
     * Coche ou décoche un article (§ 4.5, § 8). Cocher écrit un achat ; décocher annule le dernier achat
     * non annulé de cet article, quel que soit l'appareil qui l'a écrit.
     */
    fun setChecked(deviceId: String, snapshot: Snapshot, history: History, listId: String, stored: Stored<ListItem>, checked: Boolean, now: Instant = Timestamps.now()) {
        val item = stored.value
        if (item.checked == checked) return
        if (checked) {
            saveItem(listId, item.copy(checked = true, checkedAt = now, updatedAt = now), stored.raw)
            val product = snapshot.product(item.productId)
            appendHistory(deviceId, mapOf(
                "type" to "purchase",
                "productId" to item.productId,
                "name" to snapshot.itemName(item),
                "quantity" to item.quantity,
                "storeId" to (snapshot.list(listId)?.storeId ?: product?.storeId),
                "listId" to listId,
                "itemId" to item.id,
            ), now)
        } else {
            saveItem(listId, item.copy(checked = false, checkedAt = null, updatedAt = now), stored.raw)
            history.purchases.lastOrNull { it.itemId == item.id }?.let {
                appendHistory(deviceId, mapOf("type" to "cancel", "ref" to it.id), now)
            }
        }
    }

    /** Enregistre une photo déjà préparée (JPEG réduit, sans EXIF, § 7) sous [path] (voir [photoPath]). */
    fun savePhoto(path: String, jpeg: ByteArray) {
        check(!readOnly) { "Dossier en lecture seule : schéma plus récent que $SCHEMA_VERSION" }
        require(PHOTO_RE.matches(path.substringAfterLast('/'))) { "nom de photo invalide : $path" }
        store.writeBytesAtomic(path, jpeg)
    }

    /** Retire une photo (efface son fichier). */
    fun deletePhoto(path: String) {
        check(!readOnly) { "Dossier en lecture seule : schéma plus récent que $SCHEMA_VERSION" }
        if (PHOTO_RE.matches(path.substringAfterLast('/'))) store.delete(path)
    }

    fun readPhoto(path: String): ByteArray? =
        if (PHOTO_RE.matches(path.substringAfterLast('/'))) store.readBytes(path) else null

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
     * Vide la corbeille (§ 5.1) : efface cartes, magasins, articles et listes supprimés, avec leurs photos,
     * ainsi que les articles retirés des listes. Renvoie le nombre d'objets effacés (hors articles de liste).
     */
    fun emptyTrash(snapshot: Snapshot): Int {
        check(!readOnly) { "Dossier en lecture seule : schéma plus récent que $SCHEMA_VERSION" }
        val gone = snapshot.cards.values.filter { it.value.isDeleted }.map { CARDS to it.value.id } +
            snapshot.stores.values.filter { it.value.isDeleted }.map { STORES to it.value.id } +
            snapshot.products.values.filter { it.value.isDeleted }.map { PRODUCTS to it.value.id }
        for ((dir, id) in gone) {
            store.delete("$dir/$id.json")
            snapshot.photos.filter { it.startsWith("$dir/$id.") }.forEach { store.delete(it) }
        }
        var count = gone.size
        for ((listId, folder) in snapshot.lists) {
            val dir = "$LISTS/$listId"
            if (folder.list.value.isDeleted) {
                store.list(dir).filter { !it.isDirectory }.forEach { store.delete("$dir/${it.name}") }
                store.delete(dir)
                count++
            } else {
                folder.items.values.filter { it.value.isDeleted }.forEach { store.delete("$dir/${it.value.id}.json") }
            }
        }
        return count
    }

    /**
     * Migre un dossier d'un schéma plus ancien vers [SCHEMA_VERSION] (DATA_FORMAT.md § 11).
     * Renvoie le nombre de photos déplacées. Sans effet si le dossier est déjà à jour.
     */
    fun migrate(): Int {
        val status = status()
        if (status !is FolderStatus.Ready || !status.needsMigration) return 0
        var moved = 0
        if (status.schemaVersion < 2) moved += migrateV1PhotoFields()
        store.writeTextAtomic(MARKGO_JSON, Codec.json.encodeToString(JsonObject.serializer(), buildJsonObject {
            put("schemaVersion", JsonPrimitive(SCHEMA_VERSION))
        }) + "\n")
        return moved
    }

    /** Schéma 1 vers 2 : photos `photos/<sha256>.jpg` référencées dans le JSON, rangées à côté de leur objet. */
    private fun migrateV1PhotoFields(): Int {
        val snapshot = load()
        val copied = mutableSetOf<String>()
        fun <T : Entity> move(dir: String, items: Collection<String>, serializer: KSerializer<T>, fields: Map<String, String>) {
            for (id in items) {
                // Relit le fichier d'origine (et non une copie de conflit plus récente affichée à sa place).
                val path = "$dir/$id.json"
                val raw = runCatching { store.readText(path)?.let(Codec::parseObject) }.getOrNull() ?: continue
                if (fields.keys.none { it in raw }) continue
                val value = runCatching { Codec.decode(serializer, raw) }.getOrNull() ?: continue
                for ((field, slot) in fields) {
                    val hash = (raw[field] as? JsonPrimitive)?.content ?: continue
                    if (!HASH_RE.matches(hash)) continue
                    val bytes = store.readBytes("$PHOTOS/$hash.jpg") ?: continue
                    store.writeBytesAtomic(photoPath(dir, id, slot), bytes)
                    copied += hash
                }
                // Réécrit le JSON sans toucher à updatedAt : la migration ne change pas l'objet.
                store.writeTextAtomic(path, Codec.encode(serializer, value, JsonObject(raw.filterKeys { it !in fields })))
            }
        }
        move(CARDS, snapshot.cards.keys, Card.serializer(), mapOf("photoFront" to PhotoSlot.FRONT, "photoBack" to PhotoSlot.BACK, "iconPhoto" to PhotoSlot.ICON))
        move(STORES, snapshot.stores.keys, Store.serializer(), mapOf("iconPhoto" to PhotoSlot.ICON))
        move(PRODUCTS, snapshot.products.keys, Product.serializer(), mapOf("photo" to PhotoSlot.PHOTO))
        copied.forEach { store.delete("$PHOTOS/$it.jpg") }
        return copied.size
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
        photos: MutableSet<String>? = null,
    ): Map<String, Stored<T>> {
        val result = LinkedHashMap<String, Stored<T>>()
        val conflictCopies = mutableListOf<Pair<String, String>>() // nom d'origine, nom de la copie
        for (entry in store.list(dir)) {
            val name = entry.name
            if (entry.isDirectory || name.startsWith(".") || name.endsWith(".tmp") || name in skip) continue
            if (CONFLICT_RE.containsMatchIn(name)) {
                // Les conflits sur une photo sont ignorés (§ 7).
                if (name.endsWith(".json")) conflictCopies += name.replace(CONFLICT_RE, "") to name
                continue
            }
            if (photos != null && PHOTO_RE.matches(name)) {
                photos += "$dir/$name"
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
        const val MARKGO_JSON = "markgo.json"
        const val CARDS = "cards"
        const val STORES = "stores"
        const val PRODUCTS = "products"
        const val LISTS = "lists"
        const val LIST_META = "_list.json"
        const val HISTORY = "history"
        private val LINE_JSON = kotlinx.serialization.json.Json { explicitNulls = false }
        /** Dossier des photos du schéma 1, lu seulement par la migration. */
        const val PHOTOS = "photos"
    }
}
