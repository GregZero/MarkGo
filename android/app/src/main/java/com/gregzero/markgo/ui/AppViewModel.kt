package com.gregzero.markgo.ui

import com.gregzero.markgo.ui.theme.Accent
import com.gregzero.markgo.ui.theme.Style
import com.gregzero.markgo.ui.theme.ThemeMode
import com.gregzero.markgo.ui.theme.ThemeSettings
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gregzero.markgo.core.Card
import com.gregzero.markgo.core.Categories
import com.gregzero.markgo.core.CategoryKind
import com.gregzero.markgo.core.CategorySort
import com.gregzero.markgo.core.Checkout
import com.gregzero.markgo.core.PhotoSlot
import com.gregzero.markgo.core.DemoData
import com.gregzero.markgo.core.LoyaltyCardImport
import com.gregzero.markgo.R
import com.gregzero.markgo.media.PhotoProcessor
import com.gregzero.markgo.media.PhotoSize
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.IOException
import com.gregzero.markgo.core.Store
import com.gregzero.markgo.core.Barcode
import com.gregzero.markgo.core.History
import com.gregzero.markgo.core.ListItem
import com.gregzero.markgo.core.AISLE_TO_COMPLETE
import com.gregzero.markgo.core.Product
import com.gregzero.markgo.core.ShoppingList
import com.gregzero.markgo.core.newId
import com.gregzero.markgo.core.OffProduct
import com.gregzero.markgo.core.OpenFoodFacts
import android.widget.Toast
import com.gregzero.markgo.core.ConflictDetail
import com.gregzero.markgo.core.FolderStatus
import com.gregzero.markgo.core.Problem
import com.gregzero.markgo.core.SyncConflict
import com.gregzero.markgo.core.MarkGoFolder
import com.gregzero.markgo.core.LocalFolderStore
import com.gregzero.markgo.core.ShareReadOnlyException
import com.gregzero.markgo.core.ShareStatus
import com.gregzero.markgo.core.SharedFolderStore
import com.gregzero.markgo.core.Snapshot
import com.gregzero.markgo.core.Stored
import com.gregzero.markgo.core.Timestamps
import com.gregzero.markgo.core.photoPath
import com.gregzero.markgo.data.Perf
import com.gregzero.markgo.data.SafFolderStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Écran affiché. La navigation tient en un état simple, sans bibliothèque. */
sealed interface Screen {
    /** Écran principal, sur l'onglet [tab]. */
    data class Home(val tab: Tab = Tab.Cards) : Screen
    data class CardDetail(val id: String) : Screen
    /** [id] nul : nouvelle carte. */
    /** [direct] : ouvert par un appui long dans l'onglet, où l'on revient ensuite sans passer par la fiche (0.6.23). */
    data class CardEdit(val id: String?, val direct: Boolean = false) : Screen
    /** [id] nul : nouveau magasin. */
    data class StoreEdit(val id: String?, val direct: Boolean = false) : Screen
    /** Fiche d'un magasin, avant modification (0.6.11). */
    data class StoreDetail(val id: String) : Screen
    /** Fiche d'un article (0.6.11) ; [listId] : ouverte depuis cette liste, où revenir. */
    data class ProductDetail(val id: String, val listId: String? = null) : Screen
    /** Réglages › Catégories : types de magasin et rayons (0.6.11). */
    /** Catégories ; [from] : écran où revient la flèche retour (onglet Articles depuis 0.6.16). */
    data class Categories(val from: Screen = Cards) : Screen
    data object Trash : Screen
    /** Mon pseudo et mes partages (0.8.0). */
    data object Shares : Screen
    /**
     * Article du catalogue ; [id] nul : nouvel article, prérempli avec [barcode]. Après création, ajouté à la liste
     * [addToList], coché si [check] (scan en magasin).
     */
    /** [name], [category] : préremplis depuis l'ajout rapide d'une liste (« Fiche complète », 0.6.20). */
    data class ProductEdit(
        val id: String?,
        val barcode: Barcode? = null,
        val addToList: String? = null,
        val check: Boolean = false,
        val name: String? = null,
        val category: String? = null,
        val direct: Boolean = false,
        /** Photo déjà prise dans l'ajout rapide (clé provisoire, 0.6.24). */
        val photo: String? = null,
    ) : Screen
    data class ListView(val id: String) : Screen
    /** Passage en caisse de l'historique, à consulter ou modifier (0.6.15). */
    /** Passage en caisse ; [listId] : ouvert depuis cette liste (lien « Payé »), où revient la flèche retour. */
    data class Checkout(val id: String, val listId: String? = null) : Screen
    /** Conflits Syncthing, fichiers illisibles et listes incomplètes (0.6.0). */
    data object Problems : Screen
    /** Temps mesurés dans l'appli (0.6.3). */
    data object Performance : Screen

    companion object {
        val Cards = Home(Tab.Cards)
    }
}

/**
 * Article glissé vers la liste [listId] (0.6.23) : de quoi afficher le message et annuler. [before] : sa ligne avant le
 * geste, nulle s'il n'y était pas ; [quantity] : sa quantité après, s'il y était déjà.
 */
class SwipeNotice(val listId: String, val listName: String, val product: Product, val before: ListItem?, val quantity: String?)

sealed interface FolderState {
    data object None : FolderState
    data object PermissionLost : FolderState
    data object Loading : FolderState
    data object NeedsConfirmation : FolderState
    data class Invalid(val message: String) : FolderState
    /** Dossier d'un partage choisi comme dossier personnel (0.8.0). */
    data class IsShare(val name: String) : FolderState
    data class Ready(val snapshot: Snapshot, val readOnly: Boolean, val history: History = History.EMPTY) : FolderState
}

/** Dossier vide choisi pour un partage, à confirmer ; [target] : partage dont on change le dossier (0.8.1). */
data class EmptyShare(val uri: Uri, val name: String, val target: String?)

data class UiState(
    val folder: FolderState = FolderState.Loading,
    val screen: Screen = Screen.Cards,
    /** Message d'erreur ponctuel, affiché dans une boîte de dialogue. */
    val error: String? = null,
    /** Message d'information ponctuel (titre, texte). */
    val info: Pair<String, String>? = null,
    /** Photo en attente de recadrage. */
    val crop: CropRequest? = null,
    /** Dernière liste ouverte ou utilisée, proposée en premier. */
    val lastListId: String? = null,
    /** Dernier article glissé, le temps du message « Ajouté… Annuler ». */
    /** Dossiers ouverts, à montrer dans « Partage et dossiers » : adresse (« » pour le personnel) → nom (0.8.1). */
    val folderNames: Map<String, String> = emptyMap(),
    val emptyShare: EmptyShare? = null,
    val swipeNotice: SwipeNotice? = null,
    /** Taille des photos enregistrées sur cet appareil (0.6.5). */
    val photoSize: PhotoSize = PhotoSize.NORMAL,
    /** Taille de l'interface sur cet appareil (0.7.0). */
    val uiScale: UiScale = UiScale.NORMAL,
    /** Noms sous les icônes de la barre d'onglets : masqués par défaut (0.6.24, demande de Greg). */
    val tabNames: Boolean = false,
    /** Sans les noms, icônes d'onglet agrandies sur la hauteur de la barre avec noms (0.6.24, demande de Greg). */
    val bigTabIcons: Boolean = false,
    /** Affichage des listes sur cet appareil (0.6.7), aussi dans « Parcourir ». */
    val layouts: Map<LayoutScreen, BrowseLayout> = emptyMap(),
    /** Thème de cet appareil (0.6.10). */
    val theme: com.gregzero.markgo.ui.theme.ThemeSettings = com.gregzero.markgo.ui.theme.ThemeSettings(),
    /** Affichage des cartes sur cet appareil (0.6.11) : infos sous le nom, compact, tri. */
    val cardDisplay: CardDisplay = CardDisplay(),
    /** Affichage des autres onglets (0.6.19) : infos sous le nom, compact, par onglet. */
    val tabDisplays: Map<LayoutScreen, TabDisplay> = emptyMap(),
    /** Listes en mode « En course » sur cet appareil (0.6.20) ; les autres sont en « Préparation ». */
    val shoppingLists: Set<String> = emptySet(),
)

/**
 * Recadrage demandé : [aspect] largeur / hauteur (null : libre), puis réduction à [maxSide]. [whole] : le cadre part
 * de toute l'image (retouche d'une photo déjà recadrée).
 */
class CropRequest(
    val bitmap: android.graphics.Bitmap,
    val aspect: Float?,
    val maxSide: Int,
    val onDone: (String) -> Unit,
    val whole: Boolean = false,
    val quality: Int = 80,
    /** Ticket de caisse : niveaux de gris, très léger (0.6.15). */
    val ticket: Boolean = false,
    /** Résolutions proposées au recadrage (côté long en pixels, 0.6.16, demande de Greg) ; vide : pas de choix. */
    val sides: List<Int> = emptyList(),
)

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("markgo", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var store: SafFolderStore? = null
    /** Dossier personnel et partages ouverts, réunis (0.8.0). */
    private var shared: SharedFolderStore? = null
    private var shareStores: List<SafFolderStore> = emptyList()
    private var folder: MarkGoFolder? = null
    private val ioLock = Mutex()

    init {
        _state.update {
            it.copy(
                lastListId = prefs.getString(KEY_LAST_LIST, null),
                photoSize = runCatching { PhotoSize.valueOf(prefs.getString(KEY_PHOTO_SIZE, null)!!) }.getOrDefault(PhotoSize.NORMAL),
                tabNames = prefs.getBoolean(KEY_TAB_NAMES, false),
                bigTabIcons = prefs.getBoolean(KEY_BIG_TAB_ICONS, false),
                uiScale = runCatching { UiScale.valueOf(prefs.getString(KEY_UI_SCALE, null)!!) }.getOrDefault(UiScale.NORMAL),
                theme = readTheme(savedStyle()),
                cardDisplay = CardDisplay(
                    info = runCatching { CardInfo.valueOf(prefs.getString(KEY_CARD_INFO, null)!!) }.getOrDefault(CardInfo.NONE),
                    compact = prefs.getBoolean(KEY_CARD_COMPACT, false),
                    sort = runCatching { CardSort.valueOf(prefs.getString(KEY_CARD_SORT, null)!!) }.getOrDefault(CardSort.USED),
                ),
                shoppingLists = prefs.getStringSet(KEY_SHOPPING_LISTS, null)?.toSet().orEmpty(),
                // Avant 0.6.19, « compact » était un réglage commun à tous les onglets : il sert de valeur par défaut.
                tabDisplays = TAB_DISPLAY_SCREENS.associateWith { screen ->
                    TabDisplay(
                        info = prefs.getBoolean("info_${screen.key}", true),
                        compact = prefs.getBoolean("compact_${screen.key}", prefs.getBoolean(KEY_CARD_COMPACT, false)),
                    )
                },
                layouts = readLayouts(savedStyle()),
            )
        }
        val saved = prefs.getString(KEY_TREE, null)?.toUri()
        when {
            saved == null -> _state.update { it.copy(folder = FolderState.None) }
            !hasPermission(saved) -> _state.update { it.copy(folder = FolderState.PermissionLost) }
            else -> open(saved)
        }
    }

    /** Dossier choisi par ACTION_OPEN_DOCUMENT_TREE. */
    fun onFolderPicked(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { resolver.takePersistableUriPermission(uri, flags) }
            .onFailure { e -> return showError(e) }
        // Libérer l'ancien dossier pour ne pas accumuler de permissions.
        prefs.getString(KEY_TREE, null)?.toUri()?.takeIf { it != uri && it.toString() !in savedShares() }?.let { old ->
            runCatching { resolver.releasePersistableUriPermission(old, flags) }
        }
        prefs.edit { putString(KEY_TREE, uri.toString()) }
        _state.update { it.copy(screen = Screen.Cards) }
        open(uri)
    }

    fun confirmInitialize() = io {
        folder!!.initialize()
        loadNow()
    }

    fun reload() {
        if (folder != null) io { loadNow() }
    }

    fun navigate(screen: Screen) {
        if (screen is Screen.ListView) rememberList(screen.id)
        _state.update { it.copy(screen = screen) }
    }

    private fun rememberList(id: String) {
        prefs.edit { putString(KEY_LAST_LIST, id) }
        _state.update { it.copy(lastListId = id) }
    }

    fun back(): Boolean {
        val target = when (val s = _state.value.screen) {
            Screen.Cards -> return false
            is Screen.Home -> Screen.Cards
            is Screen.CardDetail -> Screen.Cards
            is Screen.StoreEdit -> s.id?.takeUnless { s.direct }?.let { Screen.StoreDetail(it) } ?: Screen.Home(Tab.Stores)
            is Screen.StoreDetail -> Screen.Home(Tab.Stores)
            is Screen.ProductDetail -> s.listId?.let { Screen.ListView(it) } ?: Screen.Home(Tab.Products)
            is Screen.Categories -> s.from
            Screen.Trash, Screen.Shares, Screen.Problems, Screen.Performance -> Screen.Cards
            is Screen.Checkout -> checkoutExit(s)
            is Screen.ProductEdit -> when {
                s.id != null && !s.direct -> Screen.ProductDetail(s.id, s.addToList)
                s.addToList != null -> Screen.ListView(s.addToList)
                else -> Screen.Home(Tab.Products)
            }
            is Screen.ListView -> Screen.Home(Tab.Lists)
            is Screen.CardEdit -> s.id?.takeUnless { s.direct }?.let { Screen.CardDetail(it) } ?: Screen.Cards
        }
        navigate(target)
        return true
    }

    fun saveCard(card: Card, original: Stored<Card>?, photos: Map<String, String?>) {
        val saved = card.copy(updatedAt = Timestamps.now())
        val ops = photoOps(MarkGoFolder.CARDS, card.id, photos)
        val direct = (_state.value.screen as? Screen.CardEdit)?.direct == true
        optimistic(if (direct) Screen.Cards else Screen.CardDetail(card.id), { s ->
            s.copy(cards = s.cards + (card.id to stored(saved, original, "${MarkGoFolder.CARDS}/${card.id}.json")), photos = ops.applyTo(s.photos))
        }) {
            folder!!.saveCard(saved, original?.raw)
            ops.write()
        }
    }

    fun toggleFavorite(stored: Stored<Card>) {
        val card = stored.value.let { it.copy(favorite = !it.favorite, updatedAt = Timestamps.now()) }
        optimistic(null, { s -> s.copy(cards = s.cards + (card.id to stored.copy(value = card))) }) {
            folder!!.saveCard(card, stored.raw)
        }
    }

    /** Ouvre une carte et compte l'ouverture (tris « Plus utilisées » et « Récentes », 0.6.11). */
    fun openCard(id: String) {
        navigate(Screen.CardDetail(id))
        recordOpen(id)
    }

    /** Écrit une ouverture de carte dans le journal de cet appareil (DATA_FORMAT.md § 8.3), sans relire le dossier. */
    fun recordOpen(cardId: String) {
        val ready = _state.value.folder as? FolderState.Ready ?: return
        if (ready.readOnly) return
        val now = Timestamps.now()
        _state.update { s -> (s.folder as? FolderState.Ready)?.let { s.copy(folder = it.copy(history = it.history.withOpen(cardId, now))) } ?: s }
        io { folder!!.appendHistory(deviceId, mapOf("type" to "open", "cardId" to cardId), now) }
    }

    fun setCardDisplay(display: CardDisplay) {
        prefs.edit {
            putString(KEY_CARD_INFO, display.info.name)
            putBoolean(KEY_CARD_COMPACT, display.compact)
            putString(KEY_CARD_SORT, display.sort.name)
        }
        _state.update { it.copy(cardDisplay = display) }
    }

    /** Mode d'une liste sur cet appareil (0.6.20, demande de Greg) : En course ou Préparation. */
    fun setShopping(listId: String, on: Boolean) {
        val lists = _state.value.shoppingLists.let { if (on) it + listId else it - listId }
        prefs.edit { putStringSet(KEY_SHOPPING_LISTS, lists) }
        _state.update { it.copy(shoppingLists = lists) }
    }

    fun setTabDisplay(screen: LayoutScreen, display: TabDisplay) {
        prefs.edit {
            putBoolean("info_${screen.key}", display.info)
            putBoolean("compact_${screen.key}", display.compact)
        }
        _state.update { it.copy(tabDisplays = it.tabDisplays + (screen to display)) }
    }

    // --- Catégories (0.6.11) ---

    /** Ordre d'affichage d'une famille de catégories sur cet appareil (0.7.3, demande de Greg). */
    fun setCategorySort(kind: String, sort: CategorySort) {
        prefs.edit { putString(KEY_CATEGORY_SORT + kind, sort.name) }
        _state.update { s -> (s.folder as? FolderState.Ready)?.let { s.copy(folder = it.copy(snapshot = ordered(it.snapshot, it.history))) } ?: s }
    }

    /** [snapshot] avec les catégories dans l'ordre choisi sur cet appareil. */
    private fun ordered(snapshot: Snapshot, history: History): Snapshot = Categories.ordered(
        snapshot, history,
        listOf(CategoryKind.STORE_TYPE, CategoryKind.AISLE).associateWith { kind ->
            runCatching { CategorySort.valueOf(prefs.getString(KEY_CATEGORY_SORT + kind, null)!!) }.getOrDefault(CategorySort.MANUAL)
        },
    )

    /** Modifie les catégories (renommer, fusionner, ordonner…) avec les données relues, puis relit le dossier. */
    fun editCategories(change: (MarkGoFolder, Snapshot) -> Unit) = io {
        val f = folder!!
        change(f, f.load())
        loadNow()
    }

    /** Couleurs d'icône tirées d'une photo (0.6.11) : rapprochées de la palette, renvoyées sur le fil principal. */
    fun extractColors(source: PhotoSource, onResult: (com.gregzero.markgo.core.PhotoColors.Result?) -> Unit) = io {
        val bitmap = when (source) {
            is PhotoSource.Picked -> PhotoProcessor.load(getApplication<Application>().contentResolver, source.uri)
            is PhotoSource.Existing -> PhotoProcessor.load(photoBytes(source.key) ?: throw IOException("photo introuvable"))
        }
        val small = android.graphics.Bitmap.createScaledBitmap(bitmap, 48, (48f * bitmap.height / bitmap.width).toInt().coerceAtLeast(1), true)
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        val result = com.gregzero.markgo.core.PhotoColors.extract(pixels, CARD_COLORS)
        withContext(Dispatchers.Main) { onResult(result) }
    }

    fun deleteCard(stored: Stored<Card>) = io {
        folder!!.deleteCard(stored)
        loadNow(Screen.Cards)
    }

    fun addDemoData() = io {
        // Un partage fictif gardé dans l'appli, avec deux personnes (0.8.0).
        demoShareDir.deleteRecursively()
        val share = LocalFolderStore(demoShareDir.toPath())
        val id = SharedFolderStore.createShare(share, DemoData.SHARE_NAME)
        if (ready().snapshot.sharing.me == null) shared!!.saveProfile("Moi", "#1976D2", demo = true)
        val weekly = DemoData.add(folder!!, deviceId, shareId = id)
        DemoData.fillShare(share, weekly)
        shared!!.join(id, DemoData.SHARE_NAME, demo = true)
        saveShares(savedShares() + (DEMO_SHARE to (id to DemoData.SHARE_NAME)))
        loadNow()
    }

    fun removeDemoData() = io {
        val demo = ready().snapshot.sharing.shares.firstOrNull { it.key == DEMO_SHARE }
        if (demo != null) {
            demo.id?.let { shared!!.leave(it) }
            saveShares(savedShares() - DEMO_SHARE)
        }
        demoShareDir.deleteRecursively()
        val f = folder!!
        DemoData.remove(f, f.load(), deviceId)
        shared!!.deleteDemoProfile()
        loadNow()
    }

    fun saveStore(store: Store, original: Stored<Store>?, photos: Map<String, String?>) {
        val saved = store.copy(updatedAt = Timestamps.now())
        val ops = photoOps(MarkGoFolder.STORES, store.id, photos)
        val direct = (_state.value.screen as? Screen.StoreEdit)?.direct == true
        optimistic(if (direct) Screen.Home(Tab.Stores) else Screen.StoreDetail(store.id), { s ->
            s.copy(stores = s.stores + (store.id to stored(saved, original, "${MarkGoFolder.STORES}/${store.id}.json")), photos = ops.applyTo(s.photos))
        }) {
            folder!!.saveStore(saved, original?.raw)
            ops.write()
        }
    }

    fun deleteStore(stored: Stored<Store>) = io {
        folder!!.deleteStore(stored)
        loadNow(Screen.Home(Tab.Stores))
    }

    /** Crée un magasin et renvoie son id tout de suite, pour l'associer à la carte en cours d'édition. */
    fun createStore(name: String): String {
        val now = Timestamps.now()
        val store = Store(id = com.gregzero.markgo.core.newId(), name = name.trim(), createdAt = now, updatedAt = now)
        io {
            folder!!.saveStore(store)
            loadNow()
        }
        return store.id
    }

    /** Import d'un export CSV de Loyalty Card Keychain (docs/IMPORT.md). */
    fun importLoyaltyCard(uri: Uri) = io {
        val app = getApplication<Application>()
        val text = app.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: throw IOException(app.getString(R.string.import_not_loyalty))
        if (!LoyaltyCardImport.accepts(text)) throw IOException(app.getString(R.string.import_not_loyalty))
        val result = LoyaltyCardImport.import(folder!!, text)
        loadNow()
        val res = app.resources
        val message = buildList {
            add(res.getQuantityString(R.plurals.import_result_imported, result.imported, result.imported))
            if (result.duplicates > 0) add(res.getQuantityString(R.plurals.import_result_duplicates, result.duplicates, result.duplicates))
            if (result.invalid > 0) add(res.getQuantityString(R.plurals.import_result_invalid, result.invalid, result.invalid))
        }.joinToString("\n")
        _state.update { it.copy(info = app.getString(R.string.import_title) to message) }
    }

    // --- Articles et listes (0.5.0) ---

    /** Identifiant de cet appareil, pour son journal d'achats (DATA_FORMAT.md § 2.3). */
    private val deviceId: String by lazy {
        prefs.getString(KEY_DEVICE, null) ?: newId().also { id -> prefs.edit { putString(KEY_DEVICE, id) } }
    }

    private fun ready(): FolderState.Ready = _state.value.folder as FolderState.Ready

    fun saveProduct(product: Product, original: Stored<Product>?, photos: Map<String, String?>, addToList: String?, check: Boolean) {
        val now = Timestamps.now()
        val saved = product.copy(updatedAt = now)
        val ops = photoOps(MarkGoFolder.PRODUCTS, product.id, photos)
        // Article créé depuis une liste : ajouté, et coché s'il vient d'un scan en magasin.
        val item = if (original == null && addToList != null) {
            ListItem(id = newId(), productId = product.id, unit = product.defaultUnit, createdAt = now, updatedAt = now)
        } else null
        val direct = (_state.value.screen as? Screen.ProductEdit)?.direct == true
        val screen = when {
            original != null && !direct -> Screen.ProductDetail(product.id, addToList)
            addToList != null -> Screen.ListView(addToList)
            else -> Screen.Home(Tab.Products)
        }
        optimistic(screen, { s ->
            val withProduct = s.copy(
                products = s.products + (product.id to stored(saved, original, "${MarkGoFolder.PRODUCTS}/${product.id}.json")),
                photos = ops.applyTo(s.photos),
            )
            if (item == null) withProduct else withProduct.withItem(addToList!!, Stored(if (check) item.copy(checked = true, checkedAt = now) else item))
        }) {
            val f = folder!!
            f.saveProduct(saved, original?.raw)
            ops.write()
            if (item != null) {
                f.saveItem(addToList!!, item)
                if (check) {
                    val snapshot = f.load()
                    f.setChecked(deviceId, f.loadHistory(), addToList, snapshot.lists[addToList]!!.items[item.id]!!, true)
                }
            }
        }
    }

    fun deleteProduct(stored: Stored<Product>) = io {
        folder!!.deleteProduct(stored)
        loadNow(Screen.Home(Tab.Products))
    }

    fun restoreProduct(stored: Stored<Product>) = io {
        folder!!.restoreProduct(stored)
        loadNow()
    }

    /** Crée ([original] nul) ou modifie une liste, puis l'affiche. */
    /** [open] : afficher la liste ensuite ; non après un appui long dans l'onglet Listes, où l'on reste (0.6.23). */
    fun saveList(edit: ListEdit, original: Stored<ShoppingList>?, open: Boolean = true) = io {
        val now = Timestamps.now()
        val list = edit.applyTo(original?.value?.copy(updatedAt = now) ?: ShoppingList(id = newId(), name = edit.name, createdAt = now, updatedAt = now))
        folder!!.saveList(list, original?.raw)
        loadNow(if (open) Screen.ListView(list.id) else null)
    }

    fun setArchived(stored: Stored<ShoppingList>, archived: Boolean) = io {
        folder!!.saveList(stored.value.copy(archived = archived, updatedAt = Timestamps.now()), stored.raw)
        loadNow()
    }

    fun deleteList(stored: Stored<ShoppingList>) = io {
        folder!!.deleteList(stored)
        loadNow(Screen.Home(Tab.Lists))
    }

    fun restoreList(stored: Stored<ShoppingList>) = io {
        folder!!.restoreList(stored)
        loadNow()
    }

    /** « Refaire cette liste » : nouvelle liste, mêmes articles décochés. */
    fun copyList(listId: String, name: String) = io {
        val f = folder!!
        val list = f.copyList(f.load(), listId, name)
        loadNow(Screen.ListView(list.id))
    }

    /** Ajoute un article du catalogue ([product]) ou un texte libre ([name]). Un produit déjà présent non coché n'est pas doublé. */
    fun addItem(listId: String, product: Product?, name: String?, quantity: Double?) {
        val snapshot = (_state.value.folder as? FolderState.Ready)?.snapshot ?: return
        if (product != null && snapshot.listItems(listId).any { !it.checked && it.productId == product.id }) {
            Toast.makeText(getApplication(), getApplication<Application>().getString(R.string.list_already, product.name), Toast.LENGTH_SHORT).show()
            return
        }
        val now = Timestamps.now()
        val item = ListItem(
            id = newId(), productId = product?.id, name = if (product == null) name?.trim() else null,
            quantity = quantity, unit = product?.defaultUnit, createdAt = now, updatedAt = now,
        )
        optimistic(null, { it.withItem(listId, Stored(item)) }) { folder!!.saveItem(listId, item) }
    }

    /** Article créé depuis une liste (fiche courte), puis ajouté à cette liste. */
    fun createProductAndAdd(listId: String, name: String, brand: String?, category: String?, quantity: Double?) {
        val now = Timestamps.now()
        val product = Product(id = newId(), name = name.trim(), brand = brand, category = category, createdAt = now, updatedAt = now)
        val item = ListItem(id = newId(), productId = product.id, quantity = quantity, createdAt = now, updatedAt = now)
        optimistic(null, { s -> s.copy(products = s.products + (product.id to Stored(product))).withItem(listId, Stored(item)) }) {
            folder!!.saveProduct(product)
            folder!!.saveItem(listId, item)
        }
    }

    /**
     * Ajout rapide d'une liste : crée l'article [name] avec sa [photo] (clé provisoire, 0.6.24) et l'ajoute à la liste. Déjà au
     * catalogue sous ce nom : on ajoute celui-là plutôt que d'en créer un double ; la photo ne remplace pas la sienne.
     */
    fun quickAdd(listId: String, name: String, category: String?, photo: String?) {
        val snapshot = (_state.value.folder as? FolderState.Ready)?.snapshot ?: return
        val known = snapshot.activeProducts().firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
        val now = Timestamps.now()
        val product = known ?: Product(id = newId(), name = name.trim(), category = category, createdAt = now, updatedAt = now)
        val keep = photo != null && snapshot.photo(MarkGoFolder.PRODUCTS, product.id, PhotoSlot.PHOTO) == null
        val ops = photoOps(MarkGoFolder.PRODUCTS, product.id, if (keep) mapOf(PhotoSlot.PHOTO to photo) else emptyMap())
        if (known == null || keep) {
            optimistic(null, { s ->
                s.copy(products = if (known == null) s.products + (product.id to Stored(product)) else s.products, photos = ops.applyTo(s.photos))
            }) {
                if (known == null) folder!!.saveProduct(product)
                ops.write()
            }
        }
        addItem(listId, product, null, null)
    }

    /** « Ajouter à une liste » depuis l'onglet Articles ou la fiche d'un article. */
    fun addToList(listId: String, product: Product) {
        // Nouvelle liste créée depuis « Ajouter à une liste » (0.6.13) : nom seulement, puis l'article y est ajouté.
        if (listId.startsWith(NEW_LIST_PREFIX)) {
            val name = listId.removePrefix(NEW_LIST_PREFIX).trim()
            if (name.isEmpty()) return
            io {
                val now = Timestamps.now()
                val list = ShoppingList(id = newId(), name = name, createdAt = now, updatedAt = now)
                folder!!.saveList(list)
                val item = ListItem(id = newId(), productId = product.id, unit = product.defaultUnit, createdAt = now, updatedAt = now)
                folder!!.saveItem(list.id, item)
                rememberList(list.id)
                loadNow()
                toast(getApplication<Application>().getString(R.string.added_to_list, product.name, name))
            }
            return
        }
        rememberList(listId)
        addItem(listId, product, null, null)
        val list = (state.value.folder as? FolderState.Ready)?.snapshot?.list(listId)?.name ?: return
        viewModelScope.launch { toast(getApplication<Application>().getString(R.string.added_to_list, product.name, list)) }
    }

    // --- Article glissé vers la droite (0.6.23, demande de Greg) ---

    /**
     * Ajoute [product] à la liste [choice] (à créer si NEW_LIST_PREFIX + nom), ou une unité de plus s'il y est déjà ; le
     * message permet d'annuler.
     */
    fun swipeToList(choice: String, product: Product) {
        val listId = if (choice.startsWith(NEW_LIST_PREFIX)) {
            val name = choice.removePrefix(NEW_LIST_PREFIX).trim()
            if (name.isEmpty()) return
            val now = Timestamps.now()
            val list = ShoppingList(id = newId(), name = name, createdAt = now, updatedAt = now)
            optimistic(null, { s -> s.copy(lists = s.lists + (list.id to com.gregzero.markgo.core.ListFolder(Stored(list), emptyMap()))) }) {
                folder!!.saveList(list)
            }
            list.id
        } else choice
        rememberList(listId)
        val before = lineToBuy(listId, product)
        stepInList(listId, product, 1.0)
        val name = (_state.value.folder as? FolderState.Ready)?.snapshot?.list(listId)?.name ?: return
        val quantity = before?.let { lineToBuy(listId, product) }?.let { quantityText(it.quantity ?: 1.0, it.unit) }
        _state.update { it.copy(swipeNotice = SwipeNotice(listId, name, product, before, quantity)) }
    }

    fun clearSwipeNotice(notice: SwipeNotice) = _state.update { if (it.swipeNotice === notice) it.copy(swipeNotice = null) else it }

    /** Annule le glissement : la ligne ajoutée sort de la liste, ou retrouve sa quantité. */
    fun undoSwipe(notice: SwipeNotice) {
        val items = (_state.value.folder as? FolderState.Ready)?.snapshot?.lists?.get(notice.listId)?.items ?: return
        val stored = (notice.before ?: lineToBuy(notice.listId, notice.product))?.let { items[it.id] } ?: return
        if (stored.value.isDeleted) return
        if (notice.before == null) deleteItem(notice.listId, stored)
        else saveItem(notice.listId, stored.value.copy(quantity = notice.before.quantity), stored)
    }

    /** Ligne de [product] pas encore payée dans la liste, celle à prendre d'abord : la même que change « − quantité + ». */
    private fun lineToBuy(listId: String, product: Product): ListItem? {
        val snapshot = (_state.value.folder as? FolderState.Ready)?.snapshot ?: return null
        val lines = snapshot.listItems(listId).filter { it.productId == product.id && !snapshot.isPaid(it) }
        return lines.firstOrNull { !it.checked } ?: lines.firstOrNull()
    }

    fun saveItem(listId: String, item: ListItem, original: Stored<ListItem>) {
        val saved = item.copy(updatedAt = Timestamps.now())
        optimistic(null, { it.withItem(listId, original.copy(value = saved)) }) { folder!!.saveItem(listId, saved, original.raw) }
    }

    /** Article en texte libre : crée l'article du catalogue de même nom et l'y relie. */
    fun addToCatalogue(listId: String, stored: Stored<ListItem>) = io {
        val f = folder!!
        val item = stored.value
        val name = item.name?.trim().orEmpty().ifEmpty { return@io }
        val now = Timestamps.now()
        val product = Product(id = newId(), name = name, category = AISLE_TO_COMPLETE, createdAt = now, updatedAt = now)
        f.saveProduct(product)
        f.saveItem(listId, item.copy(productId = product.id, name = null, updatedAt = now), stored.raw)
        loadNow()
        toast(getApplication<Application>().getString(R.string.list_added_to_catalogue, name))
    }

    fun deleteItem(listId: String, stored: Stored<ListItem>) {
        val now = Timestamps.now()
        optimistic(null, { it.withItem(listId, stored.copy(value = stored.value.copy(deletedAt = now, updatedAt = now))) }) {
            folder!!.deleteItem(listId, stored, now)
        }
    }

    /**
     * « − quantité + » de Parcourir (0.6.15) : change de [delta] la quantité de [product] dans la liste. Un article absent
     * est ajouté ; à zéro ou moins, ses lignes sortent de la liste.
     */
    /**
     * Pastille « 2 kg ▾ » de Parcourir (0.6.22) : la quantité totale à acheter de [product] devient [quantity], avec
     * [unit] (null = pièces). Les lignes en double sont fondues dans la première.
     */
    fun setInList(listId: String, product: Product, quantity: Double, unit: String?) {
        val snapshot = (_state.value.folder as? FolderState.Ready)?.snapshot ?: return
        val folderItems = snapshot.lists[listId]?.items ?: return
        val lines = snapshot.listItems(listId).filter { it.productId == product.id && !snapshot.isPaid(it) }
        val now = Timestamps.now()
        if (lines.isEmpty()) {
            val item = ListItem(id = newId(), productId = product.id, quantity = quantity.takeIf { it != 1.0 }, unit = unit, createdAt = now, updatedAt = now)
            optimistic(null, { it.withItem(listId, Stored(item)) }) { folder!!.saveItem(listId, item) }
            return
        }
        val target = lines.firstOrNull { !it.checked } ?: lines.first()
        lines.filter { it.id != target.id }.mapNotNull { folderItems[it.id] }.forEach { deleteItem(listId, it) }
        val stored = folderItems[target.id] ?: return
        saveItem(listId, target.copy(quantity = quantity.takeIf { it != 1.0 || unit != null }, unit = unit), stored)
    }

    fun stepInList(listId: String, product: Product, delta: Double) {
        val snapshot = (_state.value.folder as? FolderState.Ready)?.snapshot ?: return
        val folderItems = snapshot.lists[listId]?.items ?: return
        // Les lignes déjà payées (0.6.16) ne comptent pas : « + » ajoute une nouvelle ligne à acheter.
        val lines = snapshot.listItems(listId).filter { it.productId == product.id && !snapshot.isPaid(it) }
        val now = Timestamps.now()
        val total = lines.sumOf { it.quantity ?: 1.0 } + delta
        when {
            lines.isEmpty() -> {
                if (total <= 0.0) return
                val item = ListItem(
                    id = newId(), productId = product.id, quantity = total.takeIf { it != 1.0 }, unit = product.defaultUnit,
                    createdAt = now, updatedAt = now,
                )
                optimistic(null, { it.withItem(listId, Stored(item)) }) { folder!!.saveItem(listId, item) }
            }
            total <= 0.0 -> {
                val gone = lines.mapNotNull { folderItems[it.id] }
                optimistic(null, { s -> gone.fold(s) { acc, st -> acc.withItem(listId, st.copy(value = st.value.copy(deletedAt = now, updatedAt = now))) } }) {
                    gone.forEach { folder!!.deleteItem(listId, it, now) }
                }
            }
            else -> {
                // La ligne à prendre d'abord, sinon la première ; si elle tombe à zéro, elle sort.
                val target = lines.firstOrNull { !it.checked } ?: lines.first()
                val stored = folderItems[target.id] ?: return
                val q = (target.quantity ?: 1.0) + delta
                if (q <= 0.0) deleteItem(listId, stored) else saveItem(listId, target.copy(quantity = q.takeIf { it != 1.0 || target.quantity != null }), stored)
            }
        }
    }

    /**
     * Passer en caisse (0.6.15, DATA_FORMAT.md § 4.7) : les articles cochés partent dans un passage en caisse (historique
     * des courses), avec le magasin, le total saisi et la photo du ticket ; les autres restent dans la liste.
     */
    fun checkout(listId: String, storeId: String?, total: Double?, otherItems: Boolean, ticket: String?) = io {
        val f = folder!!
        val snapshot = f.load()
        val c = f.checkout(snapshot, listId, storeId, total, otherItems)
        ticket?.let { key -> pendingPhotos.remove(key)?.let { f.savePhoto(photoPath(MarkGoFolder.CHECKOUTS, c.id, PhotoSlot.TICKET), it) } }
        loadNow()
        toast(getApplication<Application>().resources.getQuantityString(R.plurals.checkout_done, c.items.size, c.items.size))
    }

    /** Modification d'un passage en caisse, depuis l'historique ; [ticket] : chemin actuel, clé provisoire ou null. */
    /** [settle] : comptes réglés, le ticket est verrouillé une fois enregistré (0.8.1). */
    fun saveCheckout(checkout: Checkout, original: Stored<Checkout>, ticket: String?, settle: Boolean = false) {
        val now = Timestamps.now()
        val snapshot = (_state.value.folder as? FolderState.Ready)?.snapshot ?: return
        // « Autre article » tapé à la main : relié au catalogue, créé au besoin dans le rayon « À compléter » (0.6.16).
        // Pas pour un ticket reçu : ce n'est pas mon achat.
        val (items, created) = if (checkout.from != null) checkout.items to emptyList() else com.gregzero.markgo.core.linkFreeItems(snapshot, checkout.items, now)
        val saved = checkout.copy(items = items, updatedAt = now, settledAt = if (settle) now else checkout.settledAt)
        val ops = photoOps(MarkGoFolder.CHECKOUTS, checkout.id, mapOf(PhotoSlot.TICKET to ticket))
        optimistic(checkoutExit(), { s ->
            s.copy(
                checkouts = s.checkouts + (checkout.id to original.copy(value = saved)),
                products = s.products + created.associate { it.id to Stored(it) },
                photos = ops.applyTo(s.photos),
            )
        }) {
            created.forEach { folder!!.saveProduct(it) }
            folder!!.saveCheckout(saved, original.raw)
            ops.write()
            if (settle) toast(getApplication<Application>().getString(R.string.checkout_settled_done))
        }
    }

    /** Rouvre un ticket soldé : il redevient modifiable. */
    fun reopenCheckout(stored: Stored<Checkout>) = io {
        folder!!.settle(stored, on = false)
        loadNow()
    }

    /** Supprime un passage en caisse (`deletedAt`) : ses achats ne comptent plus. */
    fun deleteCheckout(original: Stored<Checkout>) {
        val now = Timestamps.now()
        val deleted = original.value.copy(deletedAt = now, updatedAt = now)
        optimistic(checkoutExit(), { s -> s.copy(checkouts = s.checkouts + (deleted.id to original.copy(value = deleted))) }) {
            folder!!.saveCheckout(deleted, original.raw)
        }
    }

    /** Écran où l'on revient en quittant un passage en caisse : la liste d'où il a été ouvert, sinon l'onglet Achats. */
    private fun checkoutExit(s: Screen = _state.value.screen): Screen =
        (s as? Screen.Checkout)?.listId?.let { Screen.ListView(it) } ?: Screen.Home(Tab.Purchases)

    /** Photo du ticket : recadrage libre, puis niveaux de gris, 800 px, ~30 Ko. */
    fun addTicketPhoto(source: PhotoSource, onSaved: (String) -> Unit) = io {
        val bitmap = when (source) {
            is PhotoSource.Picked -> PhotoProcessor.load(getApplication<Application>().contentResolver, source.uri)
            is PhotoSource.Existing -> PhotoProcessor.load(photoBytes(source.key) ?: throw IOException("photo introuvable"))
        }
        _state.update { it.copy(crop = CropRequest(bitmap, null, PhotoProcessor.TICKET_SIDE, onSaved, whole = true, ticket = true, sides = PhotoProcessor.TICKET_SIDES)) }
    }

    /** Coche ou décoche, en écrivant l'achat ou son annulation dans l'historique (DATA_FORMAT.md § 8). */
    fun setChecked(listId: String, itemId: String, checked: Boolean) {
        val ready = _state.value.folder as? FolderState.Ready ?: return
        val snapshot = ready.snapshot
        val stored = snapshot.lists[listId]?.items?.get(itemId) ?: return
        if (stored.value.checked == checked) return
        val now = Timestamps.now()
        val item = stored.value.copy(checked = checked, checkedAt = if (checked) now else null, updatedAt = now)
        optimistic(null, { it.withItem(listId, stored.copy(value = item)) }) {
            val f = folder!!
            // Décocher annule le dernier achat : l'historique est relu, un achat écrit à l'instant peut y manquer encore.
            f.setChecked(deviceId, if (checked) ready.history else f.loadHistory(), listId, stored, checked, now)
        }
    }

    /**
     * Scan en magasin : coche l'article de la liste qui porte ce code-barres. Un article du catalogue absent de la
     * liste y est ajouté coché ; un code inconnu ouvre la création d'un article.
     */
    fun scanInList(listId: String, code: Barcode) = io {
        val f = folder!!
        val app = getApplication<Application>()
        val snapshot = f.load()
        val product = snapshot.productByBarcode(code.value)
        if (product == null) {
            _state.update { it.copy(screen = Screen.ProductEdit(null, code, listId, check = true)) }
            return@io
        }
        var item = snapshot.listItems(listId).firstOrNull { !it.checked && it.productId == product.id }
        var current = snapshot
        if (item == null) {
            val now = Timestamps.now()
            item = ListItem(id = newId(), productId = product.id, unit = product.defaultUnit, createdAt = now, updatedAt = now)
            f.saveItem(listId, item)
            current = f.load()
        }
        f.setChecked(deviceId, f.loadHistory(), listId, current.lists[listId]!!.items[item.id]!!, true)
        loadNow()
        toast(app.getString(R.string.scan_checked, product.name))
    }

    private suspend fun toast(text: String) = withContext(Dispatchers.Main) {
        Toast.makeText(getApplication(), text, Toast.LENGTH_SHORT).show()
    }

    fun restoreCard(stored: Stored<Card>) = io {
        folder!!.restoreCard(stored)
        loadNow()
    }

    fun restoreStore(stored: Stored<Store>) = io {
        folder!!.restoreStore(stored)
        loadNow()
    }

    /** Vide la corbeille (DATA_FORMAT.md § 5.1). */
    fun emptyTrash() = io {
        val f = folder!!
        val n = f.emptyTrash(f.load())
        loadNow()
        val app = getApplication<Application>()
        _state.update {
            it.copy(info = app.getString(R.string.trash_title) to app.resources.getQuantityString(R.plurals.trash_emptied, n, n))
        }
    }

    /**
     * Photos choisies pendant une modification, gardées en mémoire jusqu'à l'enregistrement de la fiche
     * (clé `pending:<uuid>`), pour ne rien écrire si l'on annule.
     */
    private val pendingPhotos = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    /** Petite photo d'icône : recadrage carré, côté réduit à 256 px (DATA_FORMAT.md § 7). */
    fun addIconPhoto(source: PhotoSource, onSaved: (String) -> Unit) = stagePhoto(source, 1f, PhotoProcessor.ICON_SIDE, onSaved)

    fun setTabNames(shown: Boolean) {
        prefs.edit { putBoolean(KEY_TAB_NAMES, shown) }
        _state.update { it.copy(tabNames = shown) }
    }

    fun setBigTabIcons(big: Boolean) {
        prefs.edit { putBoolean(KEY_BIG_TAB_ICONS, big) }
        _state.update { it.copy(bigTabIcons = big) }
    }

    fun setUiScale(scale: UiScale) {
        prefs.edit { putString(KEY_UI_SCALE, scale.name) }
        _state.update { it.copy(uiScale = scale) }
    }

    /**
     * Réglages du thème. Chaque style (0.7.0) garde sa propre couleur de boutons et son choix « Couleurs du fond d'écran » :
     * Classique ceux d'avant, Portefeuille noir par défaut, Précision bleu.
     */
    private fun readTheme(style: Style) = ThemeSettings(
        mode = runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME_MODE, null)!!) }.getOrDefault(ThemeMode.AUTO),
        black = prefs.getBoolean(KEY_THEME_BLACK, false),
        dynamic = prefs.getBoolean(styleKey(KEY_THEME_DYNAMIC, style), style == Style.CLASSIC),
        accent = runCatching { Accent.valueOf(prefs.getString(styleKey(KEY_THEME_ACCENT, style), null)!!) }
            .getOrDefault(Accent.default(style)),
        style = style,
    )

    /** Réglages gardés par [style] (0.7.2), pour le montrer en aperçu sans le choisir. */
    fun styleSettings(style: Style) = readTheme(style) to readLayouts(style)

    private fun savedStyle() = runCatching { Style.valueOf(prefs.getString(KEY_STYLE, null)!!) }.getOrDefault(Style.WALLET)

    private fun styleKey(key: String, style: Style) = if (style == Style.CLASSIC) key else "${key}_${style.name.lowercase()}"

    fun setTheme(theme: ThemeSettings) {
        if (theme.style != _state.value.theme.style) {
            prefs.edit { putString(KEY_STYLE, theme.style.name) }
            _state.update { it.copy(theme = readTheme(theme.style), layouts = readLayouts(theme.style)) }
            return
        }
        prefs.edit {
            putString(KEY_THEME_MODE, theme.mode.name)
            putBoolean(KEY_THEME_BLACK, theme.black)
            putBoolean(styleKey(KEY_THEME_DYNAMIC, theme.style), theme.dynamic)
            putString(styleKey(KEY_THEME_ACCENT, theme.style), theme.accent.name)
        }
        _state.update { it.copy(theme = theme) }
    }

    /** L'onglet Cartes a son propre affichage dans chaque style : cartes pleines par défaut en Portefeuille, lignes en Précision. */
    private fun layoutKey(screen: LayoutScreen, style: Style) = if (screen == LayoutScreen.CARDS) styleKey(screen.key, style) else screen.key

    private fun readLayouts(style: Style) = LayoutScreen.entries.associateWith { screen ->
        val ownCards = screen == LayoutScreen.CARDS && style != Style.CLASSIC
        val saved = prefs.getString(layoutKey(screen, style), null) ?: if (ownCards) null else prefs.getString(LayoutScreen.BROWSE.key, null)
        val layout = runCatching { BrowseLayout.valueOf(saved!!) }.getOrDefault(if (ownCards && style == Style.WALLET) BrowseLayout.GRID else BrowseLayout.ROWS)
        if (screen == LayoutScreen.LISTS && layout !in LIST_LAYOUTS) BrowseLayout.ROWS else layout
    }

    fun setLayout(screen: LayoutScreen, layout: BrowseLayout) {
        prefs.edit { putString(layoutKey(screen, _state.value.theme.style), layout.name) }
        _state.update { it.copy(layouts = it.layouts + (screen to layout)) }
    }

    fun setPhotoSize(size: PhotoSize) {
        prefs.edit { putString(KEY_PHOTO_SIZE, size.name) }
        _state.update { it.copy(photoSize = size) }
    }

    /** Réduit les photos déjà enregistrées à la taille choisie (0.6.5) ; seules celles qui y gagnent sont réécrites. */
    fun shrinkPhotos() = io {
        val f = folder!!
        val size = _state.value.photoSize
        val app = getApplication<Application>()
        toast(app.getString(R.string.photo_shrink_running))
        var count = 0
        var gained = 0L
        // Les tickets de caisse sont déjà au plus léger (niveaux de gris, ~30 Ko).
        val snapshot = ready().snapshot
        // Photo d'une fiche reçue (0.8.0) : à celui qui la partage de la réduire.
        fun received(path: String): Boolean {
            val id = path.substringAfter('/').take(36)
            return snapshot.cards[id]?.value?.from != null || snapshot.stores[id]?.value?.let { it.foreign || it.from != null } == true || snapshot.products[id]?.value?.foreign == true
        }
        for (path in snapshot.photos.filter { !it.endsWith(".${PhotoSlot.TICKET}.jpg") && !received(it) }.sorted()) {
            val bytes = f.readPhoto(path) ?: continue
            val smaller = runCatching { PhotoProcessor.shrink(bytes, size.sideFor(path), size.quality) }.getOrNull() ?: continue
            f.savePhoto(path, smaller)
            count++
            gained += bytes.size - smaller.size
        }
        loadNow()
        val mb = if (gained >= 1_048_576) String.format(java.util.Locale.FRANCE, "%.1f Mo", gained / 1_048_576.0) else "${gained / 1024} Ko"
        _state.update {
            it.copy(info = app.getString(R.string.photo_size_title) to app.resources.getQuantityString(R.plurals.photo_shrink_done, count, count, mb))
        }
    }

    /** Recto ou verso d'une carte : recadrage au format carte bancaire. */
    fun addPhoto(source: PhotoSource, onSaved: (String) -> Unit) = stagePhoto(source, CARD_RATIO, _state.value.photoSize.cardSide, onSaved, PhotoSize.entries.map { it.cardSide })

    /** Photo d'article : recadrage libre, côté long 800 px. */
    fun addProductPhoto(source: PhotoSource, onSaved: (String) -> Unit) = stagePhoto(source, null, _state.value.photoSize.productSide, onSaved, PhotoSize.entries.map { it.productSide })

    /** Photo simple de l'ajout rapide (0.6.24, demande de Greg) : entière, à la taille des photos d'article, sans recadrage. */
    fun addQuickPhoto(source: PhotoSource, onSaved: (String) -> Unit) = io {
        val uri = (source as? PhotoSource.Picked)?.uri ?: return@io
        val size = _state.value.photoSize
        val key = stage(PhotoProcessor.encode(PhotoProcessor.load(getApplication<Application>().contentResolver, uri), null, size.productSide, size.quality))
        withContext(Dispatchers.Main) { onSaved(key) }
    }

    /**
     * Charge l'image (prise, choisie, ou photo actuelle à retoucher) puis ouvre le recadrage ; la photo préparée
     * (sans EXIF, réduite à [maxSide]) reçoit une clé provisoire.
     */
    private fun stagePhoto(source: PhotoSource, aspect: Float?, maxSide: Int, onSaved: (String) -> Unit, sides: List<Int> = emptyList()) = io {
        val bitmap = when (source) {
            is PhotoSource.Picked -> PhotoProcessor.load(getApplication<Application>().contentResolver, source.uri)
            is PhotoSource.Existing -> PhotoProcessor.load(photoBytes(source.key) ?: throw IOException("photo introuvable"))
        }
        _state.update {
            it.copy(crop = CropRequest(bitmap, aspect, maxSide, onSaved, whole = source is PhotoSource.Existing, quality = it.photoSize.quality, sides = sides))
        }
    }

    /** Fin du recadrage : [bitmap] éventuellement tourné, [rect] en pixels de cette image ; null pour annuler. */
    /** [side] : résolution choisie au recadrage (côté long en pixels). */
    fun finishCrop(bitmap: android.graphics.Bitmap, rect: android.graphics.Rect?, side: Int) {
        val request = _state.value.crop ?: return
        _state.update { it.copy(crop = null) }
        if (rect == null) return
        io {
            val key = stage(if (request.ticket) PhotoProcessor.encodeTicket(bitmap, rect, side) else PhotoProcessor.encode(bitmap, rect, side, request.quality))
            withContext(Dispatchers.Main) { request.onDone(key) }
        }
    }

    private fun stage(jpeg: ByteArray): String {
        val key = "$PENDING${java.util.UUID.randomUUID()}"
        pendingPhotos[key] = jpeg
        return key
    }

    /** Octets d'une photo (enregistrée ou provisoire), pour la partager (Google Lens). */
    suspend fun photoBytes(key: String): ByteArray? = withContext(Dispatchers.IO) {
        pendingPhotos[key] ?: folder?.readPhoto(key)
    }

    /**
     * Cherche [code] dans Open Food Facts puis ses bases sœurs (0.5.3). Renvoie le produit trouvé et la clé provisoire de sa photo
     * (null si absente), ou null. Une erreur réseau est signalée comme un produit inconnu, avec son message.
     */
    fun lookupOpenFoodFacts(code: String, onResult: (OffProduct?, String?, String?) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    // L'API répond 404 quand le code est inconnu : produit non trouvé, pas une erreur.
                    val product = OpenFoodFacts.lookup(code) { url -> httpGet(url, notFoundIsNull = true)?.toString(Charsets.UTF_8) }
                    val photo = product?.imageUrl?.let { img ->
                        runCatching { val size = _state.value.photoSize
                        stage(PhotoProcessor.encode(PhotoProcessor.load(httpGet(img)!!), null, size.productSide, size.quality)) }.getOrNull()
                    }
                    Triple(product, photo, null)
                }.getOrElse { Triple(null, null, it.message ?: it.toString()) }
            }
            onResult(result.first, result.second, result.third)
        }
    }

    /** Nutri-Score, NOVA et additifs déjà lus par code-barres, pour cette session (0.6.21) ; rien n'est enregistré. */
    private val facts = java.util.concurrent.ConcurrentHashMap<String, OffProduct>()

    /** Infos Open Food Facts d'un article pour sa fiche (0.6.21) ; null si inconnu ou hors ligne. */
    fun lookupFacts(code: String, onResult: (OffProduct?) -> Unit) {
        facts[code]?.let { return onResult(it) }
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                runCatching {
                    OpenFoodFacts.url(code)?.let { url -> httpGet(url, notFoundIsNull = true)?.toString(Charsets.UTF_8)?.let(OpenFoodFacts::parse) }
                }.getOrNull()
            }
            if (found != null) facts[code] = found
            onResult(found)
        }
    }

    private val versionName: String by lazy {
        val app = getApplication<Application>()
        runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull() ?: "?"
    }

    /** Télécharge [url] ; avec [notFoundIsNull], un 404 donne null au lieu d'une erreur. */
    private fun httpGet(url: String, notFoundIsNull: Boolean = false): ByteArray? {
        val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        try {
            conn.connectTimeout = 8000
            conn.readTimeout = 10000
            // Open Food Facts demande un User-Agent qui nomme l'application.
            conn.setRequestProperty("User-Agent", "MarkGo/$versionName (https://github.com/GregZero/MarkGo)")
            if (notFoundIsNull && conn.responseCode == 404) return null
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    /** Photos d'une fiche à écrire ou effacer, préparées au moment d'« Enregistrer ». */
    private inner class PhotoOps(val saves: Map<String, ByteArray>, val deletes: Set<String>) {
        fun applyTo(photos: Set<String>): Set<String> = photos + saves.keys - deletes

        /** À appeler dans [io]. */
        fun write() {
            val f = folder!!
            for ((target, bytes) in saves) {
                f.savePhoto(target, bytes)
                inflightPhotos.remove(target)
            }
            deletes.forEach { f.deletePhoto(it) }
        }
    }

    /** Photos enregistrées mais pas encore écrites dans le dossier, affichées en attendant. */
    private val inflightPhotos = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    /**
     * Prépare les photos d'une fiche ([photos] : nom → chemin actuel, clé provisoire ou null). Les nouvelles photos
     * sont visibles tout de suite, avant même d'être écrites.
     */
    private fun photoOps(dir: String, id: String, photos: Map<String, String?>): PhotoOps {
        val existing = (_state.value.folder as? FolderState.Ready)?.snapshot?.photos.orEmpty()
        val saves = LinkedHashMap<String, ByteArray>()
        val deletes = mutableSetOf<String>()
        for ((slot, value) in photos) {
            val target = photoPath(dir, id, slot)
            if (value == target) continue
            val bytes = value?.let { pendingPhotos.remove(it) }
            when {
                bytes != null -> {
                    saves[target] = bytes
                    inflightPhotos[target] = bytes
                    // Retouche : l'ancienne image du même nom ne doit plus s'afficher.
                    photoCache.snapshot().keys.filter { it.startsWith("$target@") }.forEach { photoCache.remove(it) }
                }
                value == null && target in existing -> deletes += target
            }
        }
        return PhotoOps(saves, deletes)
    }

    private fun <T : com.gregzero.markgo.core.Entity> stored(value: T, original: Stored<T>?, path: String) =
        Stored(value, original?.raw, original?.path ?: path)

    private fun Snapshot.withItem(listId: String, item: Stored<ListItem>): Snapshot {
        val list = lists[listId] ?: return this
        return copy(lists = lists + (listId to list.copy(items = list.items + (item.value.id to item))))
    }

    /** Écritures en attente : le dossier n'est relu qu'après la dernière, pour ne pas faire clignoter l'écran. */
    private val pendingWrites = java.util.concurrent.atomic.AtomicInteger()

    /**
     * Enregistrement sans attente (0.6.3) : l'écran montre tout de suite le résultat ([change] appliqué aux données
     * en mémoire) et [screen], puis [write] écrit dans le dossier en arrière-plan, qui est ensuite relu. En cas
     * d'erreur, l'erreur s'affiche et la relecture montre ce qui a vraiment été écrit.
     */
    private fun optimistic(screen: Screen?, change: (Snapshot) -> Snapshot, write: suspend () -> Unit) {
        _state.update { s ->
            val ready = s.folder as? FolderState.Ready
            val next = if (ready != null && !ready.readOnly) ready.copy(snapshot = change(ready.snapshot)) else s.folder
            s.copy(folder = next, screen = screen ?: s.screen)
        }
        pendingWrites.incrementAndGet()
        io {
            try {
                Perf.time(PERF_SAVE) { write() }
            } catch (e: Exception) {
                pendingWrites.decrementAndGet()
                throw e
            }
            if (pendingWrites.decrementAndGet() == 0) loadNow()
        }
    }

    /** Photo décodée, avec la signature (date, taille) de son fichier au moment de la lecture. */
    private class CachedPhoto(val image: ImageBitmap, val bytes: Int, val signature: Pair<Long, Long>?)

    /** Photos décodées, limitées en mémoire (un huitième du tas) plutôt qu'en nombre. */
    private val photoCache = object : android.util.LruCache<String, CachedPhoto>(
        (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
    ) {
        override fun sizeOf(key: String, value: CachedPhoto) = value.bytes
    }

    /** Date et taille d'un fichier, dans mon dossier ou dans le partage où il se trouve. */
    private fun signature(path: String): Pair<Long, Long>? = (shared?.storeOf(path) as? SafFolderStore)?.signature(path)

    /** Photo du dossier (chemin) ou photo choisie pas encore enregistrée (clé provisoire), réduite à [maxSide]. */
    suspend fun loadPhoto(key: String, maxSide: Int): ImageBitmap? {
        val cacheKey = "$key@$maxSide"
        photoCache.get(cacheKey)?.let { return it.image }
        val f = folder ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val signature = signature(key)
                val bytes = pendingPhotos[key] ?: inflightPhotos[key] ?: f.readPhoto(key)
                bytes?.let { Perf.time(PERF_DECODE) { PhotoProcessor.decode(it, maxSide) } }?.let { bitmap ->
                    photoCache.put(cacheKey, CachedPhoto(bitmap.asImageBitmap(), bitmap.allocationByteCount, signature))
                    photoCache.get(cacheKey)?.image ?: bitmap.asImageBitmap()
                }
            }.getOrNull()
        }
    }

    /**
     * Après une relecture : retire du cache les photos disparues ou modifiées (autre appareil, Syncthing, retouche),
     * et garde les autres, pour ne pas tout redécoder à chaque enregistrement.
     */
    private fun prunePhotoCache(photos: Set<String>) {
        for ((cacheKey, cached) in photoCache.snapshot()) {
            val key = cacheKey.substringBeforeLast('@')
            if (key.startsWith(PENDING) || inflightPhotos.containsKey(key)) continue
            val current = signature(key)
            if (key !in photos || current == null || current != cached.signature) photoCache.remove(cacheKey)
        }
    }

    // --- Problèmes du dossier et export (0.6.0) ---

    /** Les deux versions d'un conflit, lues à la demande ; null si le dossier n'est plus accessible. */
    suspend fun conflictDetail(conflict: SyncConflict): ConflictDetail? {
        val f = folder ?: return null
        return withContext(Dispatchers.IO) { runCatching { f.conflictDetail(conflict) }.getOrNull() }
    }

    fun resolveConflict(conflict: SyncConflict, keepCopy: Boolean) = io {
        folder!!.resolveConflict(conflict, keepCopy)
        loadNow()
    }

    fun deleteProblemFile(problem: Problem) = io {
        folder!!.deleteProblemFile(problem)
        loadNow()
    }

    /** Écrit tout le dossier en zip dans le fichier choisi par ACTION_CREATE_DOCUMENT. */
    fun exportZip(uri: Uri) = io {
        val app = getApplication<Application>()
        val n = app.contentResolver.openOutputStream(uri)?.use { folder!!.exportZip(it) }
            ?: throw IOException("création du fichier zip impossible")
        _state.update { it.copy(info = app.getString(R.string.export_title) to app.resources.getQuantityString(R.plurals.export_done, n, n)) }
    }

    /** Importe un zip MarkGo choisi par ACTION_OPEN_DOCUMENT (0.6.12) : fusionner ou remplacer. */
    fun importZip(uri: Uri, mode: com.gregzero.markgo.core.FolderImport.Mode) = io {
        val app = getApplication<Application>()
        val result = app.contentResolver.openInputStream(uri)?.use { folder!!.importZip(it, mode) }
            ?: throw IOException(app.getString(R.string.import_zip_unreadable))
        loadNow()
        val res = app.resources
        val message = if (mode == com.gregzero.markgo.core.FolderImport.Mode.REPLACE) {
            res.getQuantityString(R.plurals.import_zip_written, result.written, result.written) + "\n" +
                res.getQuantityString(R.plurals.import_zip_deleted, result.deleted, result.deleted)
        } else {
            res.getQuantityString(R.plurals.import_zip_written, result.written, result.written)
        }
        _state.update { it.copy(info = app.getString(R.string.import_zip_title) to message) }
    }

    fun clearInfo() = _state.update { it.copy(info = null) }

    fun clearError() = _state.update { it.copy(error = null) }

    private fun open(uri: Uri) {
        val s = SafFolderStore(getApplication<Application>().contentResolver, uri)
        store = s
        mount()
        _state.update { it.copy(folder = FolderState.Loading) }
        io { loadNow() }
    }

    // --- Partages (0.8.0, DATA_FORMAT.md § 13) ---

    // Calculé à la demande : le dossier est rouvert dès init, avant les propriétés déclarées ici.
    private val demoShareDir get() = java.io.File(getApplication<Application>().filesDir, "demo-share")

    /** Partages ouverts sur cet appareil : adresse du dossier → id et nom vus la dernière fois. */
    private fun savedShares(): Map<String, Pair<String?, String>> = prefs.getString(KEY_SHARES, null)?.lines().orEmpty().map { it.split('\t') }
        // Avant 0.8.1 : adresse et nom seulement.
        .mapNotNull { if (it.size < 2) null else it[0] to (it.getOrNull(2)?.ifEmpty { null } to it[1]) }.toMap()

    private fun saveShares(saved: Map<String, Pair<String?, String>>, mount: Boolean = true) {
        prefs.edit { putString(KEY_SHARES, saved.entries.joinToString("\n") { (key, s) -> "$key\t${s.second.replace(Regex("\\s+"), " ")}\t${s.first.orEmpty()}" }) }
        if (mount) mount()
    }

    /** Garde l'id et le nom de chaque partage lu : ils servent encore si son dossier devient illisible. */
    private fun rememberShares() {
        val seen = shared!!.sharing().shares.filter { it.error == null }.associate { it.key to (it.id to it.name) }
        val saved = savedShares()
        val next = saved.mapValues { (key, s) -> seen[key] ?: s }
        if (next != saved) saveShares(next, mount = false)
    }

    private fun shareStore(key: String): com.gregzero.markgo.core.FolderStore =
        if (key == DEMO_SHARE) LocalFolderStore(demoShareDir.toPath()) else SafFolderStore(getApplication<Application>().contentResolver, key.toUri())

    /** Réunit le dossier personnel et les partages ; sans eux si le dossier personnel est en lecture seule. */
    private fun mount(withShares: Boolean = true) {
        val personal = store ?: return
        val keys = if (withShares) savedShares() else emptyMap()
        val stores = keys.keys.associateWith(::shareStore)
        shareStores = stores.values.filterIsInstance<SafFolderStore>()
        shared = SharedFolderStore(personal, stores, keys)
        folder = MarkGoFolder(shared!!)
    }

    fun saveProfile(name: String, color: String?) = io {
        shared!!.saveProfile(name.trim(), color)
        loadNow()
    }

    /**
     * Dossier choisi pour un partage (0.8.1, § 13.2) : vide, il est préparé une fois confirmé ([prepare]) ; déjà préparé, il est
     * rejoint. Avec [target] (id d'un partage rejoint), change le dossier de ce partage : ce que j'y partage suit dans le nouveau.
     */
    fun openShare(uri: Uri, target: String? = null, prepare: Boolean = false) {
        val app = getApplication<Application>()
        val resolver = app.contentResolver
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        _state.update { it.copy(emptyShare = null) }
        runCatching { resolver.takePersistableUriPermission(uri, flags) }.onFailure { e -> return showError(e) }
        io {
            val key = uri.toString()
            fun refuse(text: Int, vararg args: Any): Nothing {
                releaseFolder(key)
                throw IllegalStateException(app.getString(text, *args))
            }
            val folder = SafFolderStore(resolver, uri)
            val sharing = shared!!.sharing()
            val before = sharing.shares.firstOrNull { it.id == target && target != null }
            val folderName = folder.folderName?.substringAfterLast('/')?.ifEmpty { null } ?: "Partage"
            val (id, name) = when (val status = SharedFolderStore.shareStatus(folder)) {
                ShareStatus.Personal -> refuse(R.string.share_error_personal)
                ShareStatus.Other -> refuse(R.string.share_error_other)
                is ShareStatus.Ready -> {
                    if (sharing.shares.any { it.id == status.id && it.error == null && it.key != before?.key }) refuse(R.string.share_error_open, status.name)
                    status.id to status.name
                }
                ShareStatus.Empty -> {
                    if (!prepare) return@io _state.update { it.copy(emptyShare = EmptyShare(uri, folderName, target)) }
                    val name = before?.name ?: sharing.joined.firstOrNull { it.first == target }?.second ?: folderName
                    // Partage pas encore ouvert sur cet appareil : même identifiant que sur mes autres appareils, même si leurs fichiers ne sont pas encore arrivés.
                    val known = target?.takeIf { before == null }
                    SharedFolderStore.createShare(folder, name, id = known ?: com.gregzero.markgo.core.newId()) to name
                }
            }
            if (target != null && target != id) shared!!.leave(target, id to name)
            shared!!.join(id, name)
            val replaced = sharing.shares.filter { it.id == id }.map { it.key } + listOfNotNull(before?.key) - key
            saveShares(savedShares().filterKeys { it !in replaced } + (key to (id to name)))
            replaced.forEach(::releaseFolder)
            loadNow()
            toast(if (target != null) app.getString(R.string.share_changed) else app.getString(if (prepare) R.string.share_ready else R.string.share_added, name))
        }
    }

    /** « Préparer ce dossier ? » refusé. */
    fun cancelShare() {
        _state.value.emptyShare?.let { releaseFolder(it.uri.toString()) }
        _state.update { it.copy(emptyShare = null) }
    }

    /** Rend l'accès à un dossier que l'appli n'utilise plus. */
    private fun releaseFolder(key: String) {
        if (key in savedShares() || key == prefs.getString(KEY_TREE, null)) return
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { getApplication<Application>().contentResolver.releasePersistableUriPermission(key.toUri(), flags) }
    }

    /** Oublie le dossier d'un partage sur cet appareil. */
    fun forgetShare(key: String) = io {
        dropShare(key)
        loadNow()
    }

    private fun dropShare(key: String) {
        saveShares(savedShares() - key)
        releaseFolder(key)
    }

    /** Quitte un partage, ouvert ici ([key]) ou non. */
    fun leaveShare(id: String?, key: String?) = io {
        id?.let { shared!!.leave(it) }
        key?.let(::dropShare)
        loadNow()
    }

    fun renameShare(share: com.gregzero.markgo.core.ShareInfo, name: String) = io {
        SharedFolderStore.renameShare(shared!!.shareStore(share.key)!!, name.trim())
        loadNow()
    }

    /** Masque ou réaffiche une fiche reçue, pour moi seul. */
    fun setHidden(id: String, hidden: Boolean, screen: Screen? = null) = io {
        shared!!.saveReceived(id, "hidden", hidden)
        loadNow(screen)
        if (hidden) toast(getApplication<Application>().getString(if (screen == Screen.Home(Tab.Purchases)) R.string.share_hidden_ticket else R.string.share_hidden_done))
    }

    /** « Garder une copie chez moi » : carte, enseigne ou liste reçue ([dir]) copiée dans mon dossier, puis affichée. */
    fun keepCopy(dir: String, id: String) = io {
        val f = folder!!
        val copy = f.keepCopy(f.load(), dir, id)
        loadNow(
            when (dir) {
                MarkGoFolder.LISTS -> Screen.ListView(copy)
                MarkGoFolder.STORES -> Screen.StoreDetail(copy)
                else -> Screen.CardDetail(copy)
            },
        )
        toast(getApplication<Application>().getString(R.string.share_kept))
    }

    /** Article venu d'un partage : l'ajoute à mon catalogue, avec sa photo. */
    fun adoptProduct(stored: Stored<Product>) = io {
        folder!!.saveProduct(stored.value.copy(foreign = false), stored.raw)
        loadNow()
        toast(getApplication<Application>().getString(R.string.share_product_added, stored.value.name))
    }

    /**
     * Relit le dossier, puis affiche [screen] s'il est donné, en une seule mise à jour de l'écran. Seuls les fichiers
     * modifiés depuis la dernière lecture sont rouverts (voir [SafFolderStore]). À appeler dans [io].
     */
    private fun loadNow(screen: Screen? = null) = Perf.time(PERF_RELOAD) { reloadFolder(screen) }

    private fun reloadFolder(screen: Screen?) {
        if (folder == null) return
        val opened = listOfNotNull(store) + shareStores
        opened.forEach { it.startReload() }
        try {
            readFolder(screen)
        } finally {
            opened.forEach { it.endReload() }
        }
    }

    private fun readFolder(screen: Screen?) {
        var f = folder ?: return
        var status = f.status()
        if (status is FolderStatus.Ready && status.needsMigration && !status.readOnly) {
            val moved = f.migrate()
            status = f.status()
            if (moved > 0) {
                val app = getApplication<Application>()
                _state.update { it.copy(info = app.getString(R.string.migration_title) to app.resources.getQuantityString(R.plurals.migration_photos, moved, moved)) }
            }
        }
        if (status is FolderStatus.Ready) {
            if (status.readOnly) {
                mount(withShares = false)
                f = folder!!
                f.status()
            } else {
                // Partages (0.8.0) : copies et changements des autres, avant la lecture.
                shared!!.sync()
                rememberShares()
            }
        }
        val next = when (status) {
            FolderStatus.Empty -> {
                f.initialize()
                FolderState.Ready(f.load(), readOnly = false)
            }
            FolderStatus.NotMarkGo -> FolderState.NeedsConfirmation
            is FolderStatus.Invalid -> FolderState.Invalid(status.message)
            is FolderStatus.Share -> FolderState.IsShare(status.name)
            is FolderStatus.Ready -> f.loadHistory().let { FolderState.Ready(ordered(f.load(), it), status.readOnly, it) }
        }
        // Une photo peut avoir changé sous le même nom (autre appareil, Syncthing).
        prunePhotoCache((next as? FolderState.Ready)?.snapshot?.photos.orEmpty())
        val names = (listOfNotNull(store) + shareStores).mapNotNull { s -> s.folderName?.let { (if (s === store) "" else s.key) to it } }.toMap()
        _state.update { it.copy(folder = next, screen = screen ?: it.screen, folderNames = names) }
    }

    private fun io(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { ioLock.withLock { block() } }
            } catch (e: SecurityException) {
                _state.update { it.copy(folder = FolderState.PermissionLost) }
            } catch (e: Exception) {
                showError(e)
                // Relit le dossier pour que l'écran montre ce qui a vraiment été écrit.
                withContext(Dispatchers.IO) { ioLock.withLock { runCatching { loadNow() } } }
            }
        }
    }

    private fun showError(e: Throwable) = _state.update { it.copy(error = friendlyError(e)) }

    /** Message clair en français pour une erreur de lecture ou d'écriture. */
    private fun friendlyError(e: Throwable): String {
        val app = getApplication<Application>()
        val msg = e.message.orEmpty()
        return when {
            // Messages de MarkGoFolder, déjà rédigés pour l'utilisateur (lecture seule, version illisible…).
            (e is IllegalStateException || e is ShareReadOnlyException) && msg.isNotEmpty() -> msg
            e is java.io.FileNotFoundException -> app.getString(R.string.error_not_found)
            e is IOException && ("ENOSPC" in msg || "No space" in msg) -> app.getString(R.string.error_no_space)
            e is IOException -> app.getString(R.string.error_io, msg.ifEmpty { e.javaClass.simpleName })
            else -> app.getString(R.string.error_unexpected, msg.ifEmpty { e.javaClass.simpleName })
        }
    }

    private fun hasPermission(uri: Uri): Boolean =
        getApplication<Application>().contentResolver.persistedUriPermissions
            .any { it.uri == uri && it.isReadPermission && it.isWritePermission }

    private companion object {
        const val KEY_TREE = "treeUri"
        const val KEY_SHARES = "shares"
        /** Partage de démonstration, dans les fichiers de l'appli. */
        const val DEMO_SHARE = SharedFolderStore.DEMO_KEY
        const val KEY_DEVICE = "deviceId"
        const val KEY_LAST_LIST = "lastListId"
        const val KEY_PHOTO_SIZE = "photoSize"
        const val KEY_UI_SCALE = "uiScale"
        const val KEY_TAB_NAMES = "tabNames"
        const val KEY_BIG_TAB_ICONS = "bigTabIcons"
        const val KEY_STYLE = "style"
        const val KEY_THEME_MODE = "themeMode"
        const val KEY_THEME_BLACK = "themeBlack"
        const val KEY_THEME_DYNAMIC = "themeDynamic"
        const val KEY_THEME_ACCENT = "themeAccent"
        const val KEY_CARD_INFO = "cardInfo"
        const val KEY_CARD_COMPACT = "cardCompact"
        const val KEY_CARD_SORT = "cardSort"
        const val KEY_CATEGORY_SORT = "categorySort."
        const val KEY_SHOPPING_LISTS = "shoppingLists"
        /** Onglets réglés par TabDisplay (les cartes ont CardDisplay). */
        val TAB_DISPLAY_SCREENS = listOf(LayoutScreen.STORES, LayoutScreen.PRODUCTS, LayoutScreen.LISTS, LayoutScreen.PURCHASES)
        const val CARD_RATIO = 1.586f
        const val PENDING = "pending:"
        const val PERF_SAVE = "Enregistrement (arrière-plan)"
        const val PERF_RELOAD = "Dossier : relecture complète"
        const val PERF_DECODE = "Photo : décoder"
    }
}
