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

    /** Dossier d'un partage (§ 13.2) : il s'ouvre dans l'écran Partages, pas comme dossier personnel. */
    data class Share(val name: String) : FolderStatus

    /** Dossier MarkGo. [readOnly] si le schéma est plus récent que [SCHEMA_VERSION]. */
    data class Ready(val schemaVersion: Int, val readOnly: Boolean) : FolderStatus {
        /** Schéma plus ancien : appeler [MarkGoFolder.migrate] avant de lire (DATA_FORMAT.md § 11). */
        val needsMigration: Boolean get() = schemaVersion < SCHEMA_VERSION
    }
}

enum class ConflictNewest { ORIGINAL, COPY, UNKNOWN }

/** Fichier `*.sync-conflict-*` créé par Syncthing à côté de [originalPath] (DATA_FORMAT.md § 6.3). */
/** [share] : clé du partage où se trouve la copie (§ 13), nulle dans le dossier personnel. */
data class SyncConflict(val originalPath: String, val copyPath: String, val newest: ConflictNewest, val share: String? = null) {
    /** Appareil Syncthing (7 premiers caractères de son identifiant) qui a produit la copie, d'après son nom. */
    val device: String? get() = CONFLICT_NAME_RE.find(copyPath)?.groupValues?.get(3)

    /** Date de la copie d'après son nom (heure locale de l'appareil qui l'a créée), par exemple `2026-12-01 09:15`. */
    val date: String?
        get() = CONFLICT_NAME_RE.find(copyPath)?.groupValues?.let { (_, d, t) ->
            "${d.substring(0, 4)}-${d.substring(4, 6)}-${d.substring(6, 8)} ${t.substring(0, 2)}:${t.substring(2, 4)}"
        }
}

/**
 * Fichier ignoré ou illisible, à signaler sans bloquer la lecture (§ 6.4).
 * [message] est destiné à l'utilisateur, [detail] est le message technique d'origine.
 */
data class Problem(val path: String, val message: String, val detail: String? = null)

/** Une différence entre deux versions d'un objet en conflit : valeurs lisibles, null si le champ est absent. */
data class FieldDiff(val field: String, val original: String?, val copy: String?)

/** Les deux versions d'un fichier en conflit, null si illisible, et leurs différences (hors horodatages). */
data class ConflictDetail(
    val conflict: SyncConflict,
    val original: JsonObject?,
    val copy: JsonObject?,
    val differences: List<FieldDiff>,
)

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
    /** Types de magasin et rayons (`categories/`, depuis 0.6.11). */
    val categories: Map<String, Stored<Category>> = emptyMap(),
    /** Passages en caisse (`checkouts/`, depuis 0.6.15). */
    val checkouts: Map<String, Stored<Checkout>> = emptyMap(),
    /** Ordre d'affichage des catégories choisi sur l'appareil (0.7.3), posé par [Categories.ordered] ; manuel sinon. */
    val categoryOrder: CategoryOrder = CategoryOrder(),
    /** Partages ouverts et personnes (§ 13, 0.8.0) ; vide sans partage. */
    val sharing: Sharing = Sharing(),
) {
    /** Personne d'après les membres des partages ; « ? » si elle est inconnue. */
    fun person(id: String): Person = sharing.people[id] ?: Person(id, "?")

    /** Personnes avec qui je partage une fiche : les autres membres de ses partages, sans doublon, par nom. */
    fun sharedWith(shares: List<ShareRight>?): List<Person> = sharing.shares
        .filter { s -> shares.orEmpty().any { it.id == s.id } }
        .flatMap { it.members }.distinct().filter { it != sharing.me?.id }.map(::person).sortedWith(FrenchOrder.by { it.name })

    fun activeCards(): List<Card> = cards.values.active()
    fun activeStores(): List<Store> = stores.values.active()
    fun activeProducts(): List<Product> = products.values.active()
    fun activeLists(): List<ShoppingList> = lists.values.map { it.list }.active().filter { !it.archived }
    fun archivedLists(): List<ShoppingList> = lists.values.map { it.list }.active().filter { it.archived }
    fun store(id: String?): Store? = id?.let { stores[it]?.value?.takeUnless(Entity::isDeleted) }
    fun product(id: String?): Product? = id?.let { products[it]?.value?.takeUnless(Entity::isDeleted) }
    fun category(id: String?): Category? = id?.let { categories[it]?.value?.takeUnless(Entity::isDeleted) }
    fun list(id: String?): ShoppingList? = id?.let { lists[it]?.list?.value?.takeUnless(Entity::isDeleted) }
    fun checkout(id: String?): Checkout? = id?.let { checkouts[it]?.value?.takeUnless(Entity::isDeleted) }

    /** Passages en caisse actifs, du plus récent au plus ancien (§ 4.7). */
    fun activeCheckouts(): List<Checkout> = checkouts.values.active().sortedByDescending { it.at }

    /** Quantité d'un article du catalogue dans une liste : somme de ses lignes actives, cochées ou non, 0 si absent. */
    fun quantityInList(listId: String, productId: String): Double =
        listItems(listId).filter { it.productId == productId && !isPaid(it) }.sumOf { it.quantity ?: 1.0 }

    /**
     * Article déjà payé (§ 4.5, 0.6.16) : coché et passé en caisse (`checkoutId`). Si le passage en caisse a été
     * supprimé (ou pas encore synchronisé), l'article revient dans le panier. Acheté par quelqu'un d'autre (`boughtBy`,
     * § 13.6) : payé aussi, son passage en caisse restant dans son dossier.
     */
    fun isPaid(item: ListItem): Boolean = item.checked && item.checkoutId != null &&
        ((item.boughtBy != null && item.boughtBy != sharing.me?.id) || checkout(item.checkoutId) != null)

    /** Articles actifs d'une liste : à acheter, puis dans le panier, puis déjà payés ; par ordre de création (§ 4.5). */
    fun listItems(listId: String): List<ListItem> =
        lists[listId]?.items?.values?.active().orEmpty()
            .sortedWith(compareBy<ListItem> { it.checked }.thenBy { isPaid(it) }.thenBy { it.createdAt })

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
    /** Photo du ticket d'un passage en caisse (§ 4.7), en niveaux de gris, très légère. */
    const val TICKET = "ticket"
}

/** `<dir>/<id>.<slot>.jpg` */
fun photoPath(dir: String, id: String, slot: String) = "$dir/$id.$slot.jpg"

/** Objets non supprimés, sans les articles et enseignes qui n'existent que dans un partage (§ 13.4). */
fun <T : Entity> Collection<Stored<T>>.active(): List<T> = map { it.value }.filter { !it.isDeleted && !it.foreign }

private val UUID_RE = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
private val CONFLICT_RE = Regex("""\.sync-conflict-\d{8}-\d{6}-[A-Za-z0-9]+""")
private val CONFLICT_NAME_RE = Regex("""\.sync-conflict-(\d{8})-(\d{6})-([A-Za-z0-9]+)""")
private val JSON_PATH_RE = Regex("""^(cards|stores|products|categories|checkouts|lists/[0-9a-f-]{36})/[^/]+\.json$""")
private val PHOTO_RE = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.[a-z]+\\.jpg$")
private val HASH_RE = Regex("^[0-9a-f]{64}$")

/**
 * Lecture et écriture d'un dossier MarkGo selon docs/DATA_FORMAT.md.
 * Ne garde aucun état : chaque [load] relit le dossier, qui reste la source de vérité.
 */
class MarkGoFolder(private val store: FolderStore) {

    var readOnly: Boolean = false
        private set

    /** Dossier personnel seul, sans ce qui vient des partages (§ 13) : export et import. */
    private val personalStore: FolderStore = (store as? SharedFolderStore)?.personal ?: store

    /**
     * Objets déjà décodés, par chemin, avec les octets lus. Quand le [FolderStore] rend exactement le même tableau
     * (fichier inchangé, gardé en mémoire par le stockage Android), l'objet n'est pas redécodé (0.6.2).
     */
    private val decoded = java.util.concurrent.ConcurrentHashMap<String, Pair<ByteArray, Stored<*>>>()

    fun status(): FolderStatus {
        val text = store.readText(MARKGO_JSON)
        if (text == null) {
            val visible = store.list("").filter { !it.name.startsWith(".") }
            return if (visible.isEmpty()) FolderStatus.Empty else FolderStatus.NotMarkGo
        }
        val meta = runCatching { Codec.parseObject(text) }.getOrNull()
        if (meta?.text("kind") == "share") return FolderStatus.Share(meta.text("name") ?: "Partage")
        val version = runCatching {
            meta?.get("schemaVersion")?.jsonPrimitive?.intOrNull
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
        val categories = loadDir(CATEGORIES, Category.serializer(), conflicts, problems)
        val checkouts = loadDir(CHECKOUTS, Checkout.serializer(), conflicts, problems, photos = photos)

        val lists = LinkedHashMap<String, ListFolder>()
        val ignored = mutableListOf<String>()
        for (entry in store.list(LISTS)) {
            if (!entry.isDirectory || !UUID_RE.matches(entry.name)) continue
            val dir = "$LISTS/${entry.name}"
            var meta = readObject("$dir/$LIST_META", ShoppingList.serializer(), problems)
            // Conflit sur `_list.json` lui-même : même règle que pour les autres objets (§ 6.3).
            for (copyName in store.list(dir).map { it.name }.filter { CONFLICT_RE.containsMatchIn(it) && it.replace(CONFLICT_RE, "") == LIST_META }) {
                val copy = readObject("$dir/$copyName", ShoppingList.serializer(), problems)
                val newest = newest(meta, copy)
                if (newest == ConflictNewest.COPY && copy!!.value.id == entry.name) meta = copy.copy(path = "$dir/$LIST_META")
                conflicts += SyncConflict("$dir/$LIST_META", "$dir/$copyName", newest)
            }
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

        if (store is SharedFolderStore) conflicts += store.conflicts()
        val sharing = (store as? SharedFolderStore)?.sharing() ?: Sharing()
        return Snapshot(cards, stores, products, lists, ignored, photos, conflicts, problems, categories, checkouts, sharing = sharing)
    }

    fun saveCard(card: Card, raw: JsonObject? = null) =
        save("$CARDS/${card.id}.json", Card.serializer(), card, raw)

    fun saveStore(value: Store, raw: JsonObject? = null) =
        save("$STORES/${value.id}.json", Store.serializer(), value, raw)

    fun saveProduct(value: Product, raw: JsonObject? = null) =
        save("$PRODUCTS/${value.id}.json", Product.serializer(), value, raw)

    fun saveCategory(value: Category, raw: JsonObject? = null) =
        save("$CATEGORIES/${value.id}.json", Category.serializer(), value, raw)

    /** Marque un ticket soldé, ou le rouvre (§ 13.8) ; réservé à la personne qui a payé. */
    fun settle(stored: Stored<Checkout>, on: Boolean, now: Instant = Timestamps.now()) =
        saveCheckout(stored.value.copy(settledAt = now.takeIf { on }, updatedAt = now), stored.raw)

    fun saveCheckout(value: Checkout, raw: JsonObject? = null) =
        save("$CHECKOUTS/${value.id}.json", Checkout.serializer(), value, raw)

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
        val from = source.list.value
        val list = ShoppingList(
            id = newId(), name = name, color = from.color, textColor = from.textColor, bgColor = from.bgColor, iconText = from.iconText,
            createdAt = now, updatedAt = now,
        )
        saveList(list)
        snapshot.listItems(listId).forEachIndexed { i, item ->
            // Horodatages décalés d'une milliseconde pour garder l'ordre d'origine.
            val t = now.plusMillis(i.toLong())
            val copy = item.copy(id = newId(), checked = false, checkedAt = null, checkoutId = null, demo = false, addedBy = null, checkedBy = null, boughtBy = null, boughtAt = null, createdAt = t, updatedAt = t)
            saveItem(list.id, copy, source.items[item.id]?.raw?.let { JsonObject(it - setOf("updatedBy", "publishedAt")) })
        }
        return list
    }

    /**
     * « Garder une copie chez moi » (§ 13.7) : carte ou liste reçue recopiée dans mon dossier sous un nouvel id, avec ses
     * photos, son enseigne et ses articles. Renvoie l'id de la copie.
     */
    fun keepCopy(snapshot: Snapshot, dir: String, id: String, now: Instant = Timestamps.now()): String {
        if (dir == LISTS) {
            snapshot.listItems(id).mapNotNull { it.productId }.distinct().forEach { p ->
                snapshot.products[p]?.takeIf { it.value.foreign }?.let { saveProduct(it.value.copy(foreign = false), it.raw) }
            }
            return copyList(snapshot, id, snapshot.lists.getValue(id).list.value.name, now).id
        }
        fun raw(raw: JsonObject?) = raw?.let { JsonObject(it - setOf("sharedBy", "right", "publishedAt", "updatedBy")) }
        val newId = newId()
        if (dir == STORES) {
            val store = snapshot.stores.getValue(id)
            saveStore(store.value.copy(id = newId, from = null, createdAt = now, updatedAt = now), raw(store.raw))
            snapshot.photo(STORES, id, PhotoSlot.ICON)?.let(::readPhoto)?.let { savePhoto(photoPath(STORES, newId, PhotoSlot.ICON), it) }
            return newId
        }
        val card = snapshot.cards.getValue(id)
        snapshot.stores[card.value.storeId]?.takeIf { it.value.foreign }?.let { saveStore(it.value.copy(foreign = false), it.raw) }
        val copy = card.value.copy(id = newId, from = null, favorite = false, createdAt = now, updatedAt = now)
        saveCard(copy, raw(card.raw))
        for (slot in listOf(PhotoSlot.FRONT, PhotoSlot.BACK, PhotoSlot.ICON)) {
            snapshot.photo(CARDS, id, slot)?.let(::readPhoto)?.let { savePhoto(photoPath(CARDS, copy.id, slot), it) }
        }
        return copy.id
    }

    /**
     * Passer en caisse (§ 4.7) : enregistre les articles du panier (cochés, pas encore payés) dans un nouveau passage
     * en caisse, puis les note payés (`checkoutId`) ; ils restent cochés dans la liste (0.6.16, demande de Greg). Les
     * articles non cochés restent à acheter : on peut repasser en caisse.
     */
    fun checkout(
        snapshot: Snapshot,
        listId: String,
        storeId: String?,
        total: Double?,
        otherItems: Boolean,
        now: Instant = Timestamps.now(),
    ): Checkout {
        check(!readOnly) { READ_ONLY }
        val folder = snapshot.lists.getValue(listId)
        val taken = snapshot.listItems(listId).filter { it.checked && !snapshot.isPaid(it) }
        val checkout = Checkout(
            id = newId(), at = now, storeId = storeId, listId = listId, listName = folder.list.value.name,
            total = total, otherItems = otherItems,
            items = taken.map { CheckoutItem(it.productId, it.name ?: snapshot.itemName(it), it.quantity, it.unit, it.notes) },
            createdAt = now, updatedAt = now,
        )
        saveCheckout(checkout)
        for (item in taken) {
            val stored = folder.items.getValue(item.id)
            saveItem(listId, item.copy(checkoutId = checkout.id, updatedAt = now), stored.raw)
        }
        return checkout
    }

    // --- Historique (§ 8) ---

    fun loadHistory(): History {
        val texts = store.list(HISTORY)
            // Les copies de conflit d'un journal sont lues aussi ; les événements sont réunis sans doublon (§ 6.3).
            .filter { !it.isDirectory && it.name.endsWith(".jsonl") && !it.name.startsWith(".") }
            .mapNotNull { store.readText("$HISTORY/${it.name}") }
        return Histories.parse(texts)
    }

    /** Ajoute un événement au journal de cet appareil, en ajout seul (§ 8). */
    fun appendHistory(deviceId: String, fields: Map<String, Any?>, now: Instant = Timestamps.now()): String {
        check(!readOnly) { READ_ONLY }
        require(UUID_RE.matches(deviceId)) { "identifiant d'appareil invalide" }
        val id = newId()
        val obj = buildJsonObject {
            put("id", JsonPrimitive(id))
            put("at", JsonPrimitive(Timestamps.format(now)))
            for ((k, v) in fields) when (v) {
                null -> {}
                is String -> if (v.isNotEmpty()) put(k, JsonPrimitive(v))
                is Number -> put(k, JsonPrimitive(v))
                is Boolean -> if (v) put(k, JsonPrimitive(true))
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
     * Coche ou décoche un article (§ 4.5). Depuis 0.6.15, cocher met seulement l'article « dans le panier » : l'achat
     * est noté au passage en caisse (§ 4.7). Décocher annule encore un achat écrit par une version précédente.
     */
    fun setChecked(deviceId: String, history: History, listId: String, stored: Stored<ListItem>, checked: Boolean, now: Instant = Timestamps.now()) {
        val item = stored.value
        if (item.checked == checked) return
        if (checked) {
            saveItem(listId, item.copy(checked = true, checkedAt = now, updatedAt = now), stored.raw)
        } else {
            // Décocher un article payé le remet à acheter : le lien vers le passage en caisse est retiré.
            saveItem(listId, item.copy(checked = false, checkedAt = null, checkoutId = null, updatedAt = now), stored.raw)
            history.purchases.lastOrNull { it.itemId == item.id }?.let {
                appendHistory(deviceId, mapOf("type" to "cancel", "ref" to it.id), now)
            }
        }
    }

    /** Enregistre une photo déjà préparée (JPEG réduit, sans EXIF, § 7) sous [path] (voir [photoPath]). */
    fun savePhoto(path: String, jpeg: ByteArray) {
        check(!readOnly) { READ_ONLY }
        require(PHOTO_RE.matches(path.substringAfterLast('/'))) { "nom de photo invalide : $path" }
        store.writeBytesAtomic(path, jpeg)
    }

    /** Retire une photo (efface son fichier). */
    fun deletePhoto(path: String) {
        check(!readOnly) { READ_ONLY }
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
        check(!readOnly) { READ_ONLY }
        val gone = snapshot.cards.values.filter { it.value.isDeleted }.map { CARDS to it.value.id } +
            snapshot.stores.values.filter { it.value.isDeleted }.map { STORES to it.value.id } +
            snapshot.products.values.filter { it.value.isDeleted }.map { PRODUCTS to it.value.id } +
            snapshot.categories.values.filter { it.value.isDeleted }.map { CATEGORIES to it.value.id } +
            snapshot.checkouts.values.filter { it.value.isDeleted }.map { CHECKOUTS to it.value.id }
        for ((dir, id) in gone) {
            store.delete("$dir/$id.json")
            snapshot.photos.filter { it.startsWith("$dir/$id.") }.forEach { store.delete(it) }
            snapshot.conflicts.filter { it.originalPath == "$dir/$id.json" }.forEach { store.delete(it.copyPath) }
        }
        // Les catégories et passages en caisse supprimés sont effacés aussi, sans compter : ils n'apparaissent pas dans la corbeille.
        var count = gone.count { it.first != CATEGORIES && it.first != CHECKOUTS }
        for ((listId, folder) in snapshot.lists) {
            val dir = "$LISTS/$listId"
            if (folder.list.value.isDeleted) {
                store.list(dir).filter { !it.isDirectory }.forEach { store.delete("$dir/${it.name}") }
                store.delete(dir)
                count++
            } else {
                folder.items.values.filter { it.value.isDeleted }.forEach { store.delete("$dir/${it.value.id}.json") }
                val gonePaths = folder.items.values.filter { it.value.isDeleted }.map { "$dir/${it.value.id}.json" }.toSet()
                snapshot.conflicts.filter { it.originalPath in gonePaths }.forEach { store.delete(it.copyPath) }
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
        check(!readOnly) { READ_ONLY }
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
                // Les conflits sur une photo sont ignorés (§ 7) ; ceux de `_list.json` sont lus par [load].
                val originalName = name.replace(CONFLICT_RE, "")
                if (name.endsWith(".json") && originalName !in skip) conflictCopies += originalName to name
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
            val newest = newest(original, copy)
            // Affichage : la version la plus récente, copie de conflit comprise (§ 6.3).
            if (newest == ConflictNewest.COPY && copy != null && copy.value.id == id) {
                result[id] = copy.copy(path = "$dir/$originalName")
            }
            conflicts += SyncConflict("$dir/$originalName", "$dir/$copyName", newest)
        }
        return result
    }

    private fun <T : Entity> newest(original: Stored<T>?, copy: Stored<T>?) = when {
        original == null && copy != null -> ConflictNewest.COPY
        original == null || copy == null -> ConflictNewest.UNKNOWN
        copy.value.updatedAt.isAfter(original.value.updatedAt) -> ConflictNewest.COPY
        else -> ConflictNewest.ORIGINAL
    }

    /** Lit un objet ; un fichier abîmé est noté dans [problems] avec un message clair (§ 6.4), sans bloquer la lecture. */
    private fun <T : Entity> readObject(path: String, serializer: KSerializer<T>, problems: MutableList<Problem>): Stored<T>? {
        val bytes = try {
            store.readBytes(path) ?: return null.also { decoded.remove(path) }
        } catch (e: java.io.IOException) {
            problems += Problem(path, "Fichier impossible à lire (accès refusé ou fichier en cours d'écriture).", e.message)
            return null
        }
        decoded[path]?.let { (seen, stored) ->
            @Suppress("UNCHECKED_CAST")
            if (seen === bytes) return stored as Stored<T>
        }
        return decodeObject(path, bytes.toString(Charsets.UTF_8), serializer, problems)
            ?.also { decoded[path] = bytes to it }
            ?: null.also { decoded.remove(path) }
    }

    private fun <T : Entity> decodeObject(path: String, text: String, serializer: KSerializer<T>, problems: MutableList<Problem>): Stored<T>? {
        if (text.isBlank()) {
            problems += Problem(path, "Fichier vide : la synchronisation est peut-être incomplète.")
            return null
        }
        val obj = try {
            Codec.parseObject(text)
        } catch (e: Exception) {
            problems += Problem(path, "Contenu abîmé ou incomplet : ce n'est pas un objet JSON valide.", e.message)
            return null
        }
        return try {
            Stored(Codec.decode(serializer, obj), obj, path)
        } catch (e: Exception) {
            problems += Problem(path, "Champ obligatoire manquant ou invalide (id, name, createdAt, updatedAt…).", e.message)
            null
        }
    }

    private fun readRaw(path: String): JsonObject? =
        runCatching { store.readText(path)?.takeIf { it.isNotBlank() }?.let(Codec::parseObject) }.getOrNull()

    /** Exporte tout le dossier en zip dans [out] (§ 12) ; renvoie le nombre de fichiers. */
    fun exportZip(out: java.io.OutputStream): Int = FolderExport.write(personalStore, out)

    /** Importe un zip MarkGo (§ 12.1, 0.6.12) : fusionner ou remplacer. */
    fun importZip(input: java.io.InputStream, mode: FolderImport.Mode, now: Instant = Timestamps.now()): FolderImport.Result =
        FolderImport.import(if (store is SharedFolderStore) MarkGoFolder(personalStore) else this, personalStore, FolderImport.read(input), mode, now)

    // --- Conflits et fichiers abîmés (§ 6.3, § 6.4) ---

    /** Les deux versions d'un conflit et leurs différences, pour laisser l'utilisateur choisir. */
    fun conflictDetail(conflict: SyncConflict): ConflictDetail {
        if (conflict.share != null) return MarkGoFolder(shareStore(conflict)).conflictDetail(conflict.copy(share = null)).copy(conflict = conflict)
        val original = readRaw(conflict.originalPath)
        val copy = readRaw(conflict.copyPath)
        val ignored = setOf("createdAt", "updatedAt")
        val keys = (original?.keys.orEmpty() + copy?.keys.orEmpty()).filter { it !in ignored }.distinct()
        val diffs = keys.mapNotNull { k ->
            val a = original?.get(k)
            val b = copy?.get(k)
            if (a == b) null else FieldDiff(k, a?.let(::display), b?.let(::display))
        }
        return ConflictDetail(conflict, original, copy, diffs)
    }

    /**
     * Résout un conflit (§ 6.3) : la version choisie ([keepCopy] ou l'originale) est réécrite sous le nom d'origine
     * avec un nouveau `updatedAt`, pour l'emporter sur les autres appareils, puis la copie de conflit est effacée.
     * Action de l'utilisateur uniquement.
     */
    fun resolveConflict(conflict: SyncConflict, keepCopy: Boolean, now: Instant = Timestamps.now()) {
        check(!readOnly) { READ_ONLY }
        if (conflict.share != null) return MarkGoFolder(shareStore(conflict)).resolveConflict(conflict.copy(share = null), keepCopy, now)
        require(CONFLICT_RE.containsMatchIn(conflict.copyPath) && JSON_PATH_RE.matches(conflict.originalPath)) { "conflit invalide" }
        val chosen = readRaw(if (keepCopy) conflict.copyPath else conflict.originalPath)
            ?: error("La version choisie est illisible : gardez l'autre.")
        val updated = JsonObject(chosen + ("updatedAt" to JsonPrimitive(Timestamps.format(now))))
        store.writeTextAtomic(conflict.originalPath, Codec.json.encodeToString(JsonObject.serializer(), updated) + "\n")
        store.delete(conflict.copyPath)
    }

    private fun shareStore(conflict: SyncConflict): FolderStore =
        (store as SharedFolderStore).shareStore(conflict.share!!) ?: error("Ce partage n'est plus ouvert.")

    /** Écrit une copie de conflit fictive de [card] (données de démo seulement), datée de [at]. */
    fun saveDemoConflictCopy(card: Card, at: Instant) {
        check(!readOnly) { READ_ONLY }
        val stamp = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(java.time.ZoneOffset.UTC).format(at)
        store.writeTextAtomic("$CARDS/${card.id}.sync-conflict-$stamp-${DemoData.DEMO_DEVICE}.json", Codec.encode(Card.serializer(), card, null))
    }

    /** Efface une copie de conflit sans toucher à l'original (données de démo, corbeille). */
    fun deleteConflictCopy(conflict: SyncConflict) {
        check(!readOnly) { READ_ONLY }
        require(CONFLICT_RE.containsMatchIn(conflict.copyPath)) { "pas une copie de conflit" }
        (if (conflict.share != null) shareStore(conflict) else store).delete(conflict.copyPath)
    }

    /** Efface un fichier illisible signalé dans [Snapshot.problems], sur demande de l'utilisateur. */
    fun deleteProblemFile(problem: Problem) {
        check(!readOnly) { READ_ONLY }
        require(JSON_PATH_RE.matches(problem.path)) { "fichier inattendu : ${problem.path}" }
        store.delete(problem.path)
    }

    companion object {
        const val MARKGO_JSON = "markgo.json"
        const val CARDS = "cards"
        const val STORES = "stores"
        const val PRODUCTS = "products"
        const val CATEGORIES = "categories"
        const val CHECKOUTS = "checkouts"
        const val LISTS = "lists"
        const val LIST_META = "_list.json"
        const val HISTORY = "history"
        private val LINE_JSON = kotlinx.serialization.json.Json { explicitNulls = false }
        private const val READ_ONLY = "Dossier en lecture seule : il a été créé par une version plus récente de MarkGo."
        /** Dossier des photos du schéma 1, lu seulement par la migration. */
        const val PHOTOS = "photos"
    }
}

/** Valeur JSON lisible : texte brut pour une chaîne ou un nombre, JSON compact pour un objet. */
private fun display(e: kotlinx.serialization.json.JsonElement): String =
    if (e is JsonPrimitive) e.content else e.toString()
