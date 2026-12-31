package com.gregzero.markgo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Card as MarkGoCard
import com.gregzero.markgo.core.DemoData
import com.gregzero.markgo.core.Product
import com.gregzero.markgo.core.aisle
import com.gregzero.markgo.core.ShoppingList
import com.gregzero.markgo.core.MarkGoFolder
import com.gregzero.markgo.core.PhotoSlot
import com.gregzero.markgo.core.Snapshot
import com.gregzero.markgo.core.Categories
import com.gregzero.markgo.core.CategoryKind
import com.gregzero.markgo.core.Display
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.FilterChip
import androidx.compose.ui.focus.focusRequester

/** Onglets de l'écran principal, dans l'ordre de la barre du bas. */
enum class Tab(val label: Int, val icon: Int) {
    Cards(R.string.tab_cards, R.drawable.ic_card),
    Stores(R.string.tab_stores, R.drawable.ic_store),
    Products(R.string.tab_products, R.drawable.ic_product),
    Lists(R.string.tab_lists, R.drawable.ic_list),
    /** Historique des passages en caisse, avant dans l'onglet Listes (0.6.24, demande de Greg). */
    Purchases(R.string.tab_purchases, R.drawable.ic_purchases);

    val layoutScreen: LayoutScreen
        get() = when (this) {
            Cards -> LayoutScreen.CARDS
            Stores -> LayoutScreen.STORES
            Products -> LayoutScreen.PRODUCTS
            Lists -> LayoutScreen.LISTS
            Purchases -> LayoutScreen.PURCHASES
        }
}

/** Actions de l'écran principal. */
data class HomeActions(
    val onSelectTab: (Tab) -> Unit,
    val onOpenCard: (String) -> Unit,
    val onAddCard: () -> Unit,
    val onOpenStore: (String) -> Unit,
    val onAddStore: () -> Unit,
    val onRefresh: () -> Unit,
    val onChangeFolder: () -> Unit,
    val onAddDemo: () -> Unit,
    val onRemoveDemo: () -> Unit,
    val onImportLoyalty: () -> Unit,
    val onOpenTrash: () -> Unit,
    val onOpenShares: () -> Unit = {},
    val onOpenProduct: (String) -> Unit,
    val onAddProduct: () -> Unit,
    val onOpenList: (String) -> Unit,
    val onCreateList: (ListEdit) -> Unit,
    val onOpenCheckout: (String) -> Unit = {},
    /** Appui long dans un onglet (0.6.23) : ouvre directement la modification. */
    val onEditCard: (String) -> Unit = {},
    val onEditStore: (String) -> Unit = {},
    val onEditProduct: (String) -> Unit = {},
    val onSaveList: (com.gregzero.markgo.core.Stored<ShoppingList>, ListEdit) -> Unit = { _, _ -> },
    /** Glisser un article vers la droite (0.6.23) : ajout à la liste choisie (ou à créer), message et annulation. */
    val lastListId: String? = null,
    val onSwipe: (String, Product) -> Unit = { _, _ -> },
    val swipeNotice: SwipeNotice? = null,
    val onSwipeNoticeShown: (SwipeNotice) -> Unit = {},
    val onUndoSwipe: (SwipeNotice) -> Unit = {},
    val onOpenProblems: () -> Unit,
    val onExport: () -> Unit,
    val onOpenPerformance: () -> Unit,
    val photoSize: com.gregzero.markgo.media.PhotoSize,
    val onSetPhotoSize: (com.gregzero.markgo.media.PhotoSize) -> Unit,
    val onShrinkPhotos: () -> Unit,
    val uiScale: UiScale,
    val onSetUiScale: (UiScale) -> Unit,
    val tabNames: Boolean,
    val onSetTabNames: (Boolean) -> Unit,
    val bigTabIcons: Boolean,
    val onSetBigTabIcons: (Boolean) -> Unit,
    val theme: com.gregzero.markgo.ui.theme.ThemeSettings,
    val onSetTheme: (com.gregzero.markgo.ui.theme.ThemeSettings) -> Unit,
    /** Couleurs et affichages gardés par un style (0.7.2), pour son aperçu dans les Réglages. */
    val styleSettings: (com.gregzero.markgo.ui.theme.Style) -> Pair<com.gregzero.markgo.ui.theme.ThemeSettings, Map<LayoutScreen, BrowseLayout>>,
    /** Affichage des listes (0.6.7), même réglage que « Parcourir ». */
    val layouts: Map<LayoutScreen, BrowseLayout>,
    val onSetLayout: (LayoutScreen, BrowseLayout) -> Unit,
    /** Cartes : infos sous le nom, compact, tri (0.6.11). */
    val cardDisplay: CardDisplay = CardDisplay(),
    val onSetCardDisplay: (CardDisplay) -> Unit = {},
    val onOpenCategories: () -> Unit = {},
    /** Magasins, articles, listes : infos sous le nom, compact (0.6.19). */
    val tabDisplays: Map<LayoutScreen, TabDisplay> = emptyMap(),
    val onSetTabDisplay: (LayoutScreen, TabDisplay) -> Unit = { _, _ -> },
    /** Importer un zip MarkGo (0.6.12). */
    val onImportZip: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    tab: Tab,
    snapshot: Snapshot,
    readOnly: Boolean,
    banners: @Composable () -> Unit,
    actions: HomeActions,
    loadPhoto: PhotoLoader,
    /** Listes en cours, la dernière utilisée en premier. */
    lists: List<ShoppingList> = emptyList(),
    /** Historique, pour les ouvertures des cartes (0.6.11). */
    history: com.gregzero.markgo.core.History = com.gregzero.markgo.core.History.EMPTY,
) {
    // Article glissé vers la droite, en attente du choix de la liste (demandé à chaque fois depuis 0.6.24, demande de Greg).
    var swiped by remember { mutableStateOf<Product?>(null) }
    var editList by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    actions.swipeNotice?.let { notice ->
        val message = if (notice.quantity == null) stringResource(R.string.added_to_list, notice.product.name, notice.listName)
        else stringResource(R.string.swipe_quantity, notice.product.name, notice.quantity, notice.listName)
        val undo = stringResource(R.string.cancel)
        androidx.compose.runtime.LaunchedEffect(notice) {
            try {
                if (snackbar.showSnackbar(message, undo, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) actions.onUndoSwipe(notice)
            } finally {
                actions.onSwipeNoticeShown(notice)
            }
        }
    }
    var menu by remember { mutableStateOf(false) }
    var submenu by remember { mutableStateOf<String?>(null) }
    var newList by rememberSaveable { mutableStateOf(false) }
    var settingsDialog by rememberSaveable { mutableStateOf(false) }
    var tabSettings by rememberSaveable { mutableStateOf(false) }
    var shrinkConfirm by remember { mutableStateOf(false) }
    // Recherche (0.6.11) : une loupe dans la barre du haut ouvre le champ et le filtre, dans chaque onglet.
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(tab) { searching = false; query = ""; filter = null }

    // Portefeuille (0.7.0) : le nom de l'onglet en grand, avec ses boutons (catégories, affichage), sous la barre du haut.
    val titled = wallet
    val lined = precision
    Scaffold(
        topBar = {
          // Barre du haut légèrement grisée, comme la barre d'onglets du bas (0.6.20, demande de Greg).
          Column(Modifier.background(MaterialTheme.colorScheme.surfaceContainer)) {
            BandTopBar(
                title = {
                    // Logo (0.6.11) à la place du titre, sans agrandir la barre ; version en petit à droite.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MarkGoLogo(48.dp)
                        Text(
                            appVersion(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                },
                actions = {
                    // Catégories (rayons, types de magasin) : étiquette à gauche de la loupe dans l'onglet Articles,
                    // plus dans le menu ⋮ (0.6.16, demande de Greg).
                    if (tab == Tab.Products && !titled) {
                        IconButton(onClick = actions.onOpenCategories) { IconRes(R.drawable.ic_tag, stringResource(R.string.categories_menu)) }
                    }
                    BarIconButton(onClick = { searching = !searching; if (!searching) { query = ""; filter = null } }) {
                        ToggleIcon(searching, R.drawable.ic_search, stringResource(R.string.search_open))
                    }
                    // Affichage de l'onglet : chaque appui passe au suivant (0.6.9, demande de Greg).
                    if (!titled) TabLayoutToggle(tab, actions)
                    Box {
                        IconButton(onClick = { menu = true }) { IconRes(R.drawable.ic_more, stringResource(R.string.action_more)) }
                        // Menu ⋮ réorganisé (0.6.12, demande de Greg) : l'usage courant en haut, puis deux sous-menus.
                        val close = { menu = false; submenu = null }
                        FramedMenu(expanded = menu, onDismiss = close) {
                            when (submenu) {
                                null -> {
                                    // Réglages de l'onglet ouvert, puis réglages généraux (0.6.19, demande de Greg).
                                    DropdownMenuItem(text = { Text(stringResource(R.string.tab_settings_menu)) }, onClick = { close(); tabSettings = true })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.settings_menu)) }, onClick = { close(); settingsDialog = true })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.shares_menu)) }, onClick = { close(); actions.onOpenShares() })
                                    if (!readOnly) {
                                        val trash = snapshot.cards.values.count { it.value.isDeleted } +
                                            snapshot.stores.values.count { it.value.isDeleted } +
                                            snapshot.products.values.count { it.value.isDeleted } +
                                            snapshot.lists.values.count { it.list.value.isDeleted }
                                        DropdownMenuItem(
                                            text = { Text(if (trash > 0) stringResource(R.string.trash_menu_count, trash) else stringResource(R.string.trash_title)) },
                                            onClick = { close(); actions.onOpenTrash() },
                                        )
                                    }
                                    HorizontalDivider()
                                    DropdownMenuItem(text = { Text(stringResource(R.string.menu_data)) }, trailingIcon = { Text("›") }, onClick = { submenu = "data" })
                                    val issues = snapshot.conflicts.size + snapshot.problems.size + snapshot.ignoredListFolders.size
                                    DropdownMenuItem(
                                        text = { Text(if (issues > 0) stringResource(R.string.menu_tools_count, issues) else stringResource(R.string.menu_tools)) },
                                        trailingIcon = { Text("›") },
                                        onClick = { submenu = "tools" },
                                    )
                                    DropdownMenuItem(text = { Text(stringResource(R.string.about_version, appVersion())) }, onClick = close, enabled = false)
                                }
                                "data" -> {
                                    DropdownMenuItem(text = { Text("‹ " + stringResource(R.string.menu_data), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }, onClick = { submenu = null })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.export_zip)) }, onClick = { close(); actions.onExport() })
                                    if (!readOnly) {
                                        DropdownMenuItem(text = { Text(stringResource(R.string.import_zip)) }, onClick = { close(); actions.onImportZip() })
                                        DropdownMenuItem(text = { Text(stringResource(R.string.import_loyalty)) }, onClick = { close(); actions.onImportLoyalty() })
                                    }
                                    // Changer de dossier : ici plutôt que dans Outils et Réglages (0.6.19, demande de Greg).
                                    DropdownMenuItem(text = { Text(stringResource(R.string.folder_change)) }, onClick = { close(); actions.onChangeFolder() })
                                }
                                else -> {
                                    DropdownMenuItem(text = { Text("‹ " + stringResource(R.string.menu_tools), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }, onClick = { submenu = null })
                                    val issues = snapshot.conflicts.size + snapshot.problems.size + snapshot.ignoredListFolders.size
                                    DropdownMenuItem(
                                        text = { Text(if (issues > 0) stringResource(R.string.problems_menu_count, issues) else stringResource(R.string.problems_menu)) },
                                        onClick = { close(); actions.onOpenProblems() },
                                    )
                                    // Actualiser (0.6.13) : plus dans la barre du haut, ici.
                                    DropdownMenuItem(text = { Text(stringResource(R.string.action_refresh)) }, onClick = { close(); actions.onRefresh() })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.perf_menu)) }, onClick = { close(); actions.onOpenPerformance() })
                                    if (!readOnly) {
                                        DropdownMenuItem(text = { Text(stringResource(R.string.demo_add)) }, onClick = { close(); actions.onAddDemo() })
                                        if (DemoData.hasActive(snapshot)) {
                                            DropdownMenuItem(text = { Text(stringResource(R.string.demo_remove)) }, onClick = { close(); actions.onRemoveDemo() })
                                        }
                                        // Action sur le dossier, sortie des Réglages (0.6.19).
                                        DropdownMenuItem(text = { Text(stringResource(R.string.photo_shrink)) }, onClick = { close(); shrinkConfirm = true })
                                    }
                                }
                            }
                        }
                    }
                },
            )
            if (searching) SearchPanel(tab, snapshot, query, { query = it }, filter, { filter = it })
          }
        },
        bottomBar = {
            if (titled) {
                WalletTabBar(tab, actions.tabNames, actions.bigTabIcons, actions.onSelectTab)
                return@Scaffold
            }
            // Icônes seules par défaut (0.6.24, demande de Greg) : barre moins haute, nom gardé pour les lecteurs d'écran.
            val insets = androidx.compose.material3.NavigationBarDefaults.windowInsets
            val bottom = with(androidx.compose.ui.platform.LocalDensity.current) { insets.getBottom(this).toDp() }
            NavigationBar(if (actions.tabNames || actions.bigTabIcons) Modifier else Modifier.height(60.dp + bottom), windowInsets = insets) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = t == tab,
                        onClick = { actions.onSelectTab(t) },
                        icon = {
                            // Grandes icônes (option) : la hauteur de l'icône et du nom réunis.
                            androidx.compose.material3.Icon(
                                androidx.compose.ui.res.painterResource(t.icon),
                                if (actions.tabNames) null else stringResource(t.label),
                                Modifier.size(if (actions.bigTabIcons && !actions.tabNames) 36.dp else 24.dp),
                            )
                        },
                        label = if (actions.tabNames) ({ Text(stringResource(t.label)) }) else null,
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (!readOnly) {
                when (tab) {
                    Tab.Cards -> FloatingActionButton(onClick = actions.onAddCard) {
                        IconRes(R.drawable.ic_card_add, stringResource(R.string.action_add_card))
                    }
                    Tab.Stores -> FloatingActionButton(onClick = actions.onAddStore) {
                        IconRes(R.drawable.ic_store_add, stringResource(R.string.action_add_store))
                    }
                    Tab.Products -> FloatingActionButton(onClick = actions.onAddProduct) {
                        IconRes(R.drawable.ic_product_add, stringResource(R.string.action_add_product))
                    }
                    Tab.Purchases -> {}
                    Tab.Lists -> FloatingActionButton(onClick = { newList = true }) {
                        IconRes(R.drawable.ic_list_add, stringResource(R.string.list_new_title))
                    }
                }
            }
        },
    ) { padding ->
        val resources = LocalContext.current.resources
        val checkoutLabel: (Int) -> String = { resources.getQuantityString(R.plurals.checkout_items, it, it) }
        val ticketShort = stringResource(R.string.checkout_ticket_short)
        val labels = HomeLabels(
            demo = stringResource(R.string.demo_label),
            favorites = stringResource(R.string.group_favorites),
            noStore = stringResource(R.string.group_no_store),
            cards = { resources.getQuantityString(R.plurals.store_cards, it, it) },
            opened = { resources.getQuantityString(R.plurals.opened_times, it, it) },
            neverOpened = stringResource(R.string.never_opened),
            noType = stringResource(R.string.type_none),
            progress = { done, total -> resources.getString(R.string.list_progress, done, total) },
            cardFavorites = stringResource(R.string.cards_favorites),
            cardOthers = stringResource(R.string.cards_others),
            sharedFrom = { resources.getString(R.string.share_from, it) },
        )
        // Groupes ouverts par onglet (affichage Groupes).
        var open by remember { mutableStateOf(mapOf<String, Set<String>>()) }
        fun display(scope: String) = actions.tabDisplays[LayoutScreen.valueOf(scope.uppercase())] ?: TabDisplay()
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            fun style(scope: String) = EntriesStyle(
                layout = actions.layouts[LayoutScreen.valueOf(scope.uppercase())] ?: BrowseLayout.ROWS,
                columns = (maxWidth / 120.dp).toInt().coerceAtLeast(2),
                loadPhoto = loadPhoto,
                open = open[scope].orEmpty(),
                onToggle = { g -> val cur = open[scope].orEmpty(); open = open + (scope to (if (g in cur) cur - g else cur + g)) },
                // Réglé pour chaque onglet (0.6.19, demande de Greg).
                compact = if (scope == "cards") actions.cardDisplay.compact else display(scope).compact,
                wallet = titled,
                precision = lined,
                stack = maxWidth < 600.dp,
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 88.dp),
            ) {
                item {
                    // Sans avertissement, pas de vide au-dessus de la rangée d'outils de Précision.
                    val gap = if (precision) 0.dp else 8.dp
                    Box(Modifier.padding(horizontal = edge, vertical = gap)) { banners() }
                }
                if (titled) item(key = "title") {
                    PageTitle(stringResource(tab.label), tabCount(tab, snapshot)) {
                        if (tab == Tab.Products) {
                            TitleButton { IconButton(onClick = actions.onOpenCategories) { IconRes(R.drawable.ic_tag, stringResource(R.string.categories_menu)) } }
                        }
                        TitleButton { TabLayoutToggle(tab, actions) }
                    }
                }
                when (tab) {
                    Tab.Cards -> cards(snapshot, history, query, filter, actions.cardDisplay, actions.onSetCardDisplay, style("cards"), labels, actions.onOpenCard, actions.onEditCard.takeUnless { readOnly })
                    Tab.Stores -> stores(snapshot, query, filter, style("stores"), display("stores").info, labels, actions.onOpenStore, actions.onEditStore.takeUnless { readOnly })
                    Tab.Products -> products(snapshot, query, filter, style("products"), display("products").info, labels, actions.onOpenProduct, actions.onEditProduct.takeUnless { readOnly },
                        onSwipe = if (readOnly) null else { p -> swiped = p },
                    )
                    Tab.Lists -> lists(snapshot, query, style("lists"), display("lists").info, labels, actions.onOpenList, { id: String -> editList = id }.takeUnless { readOnly })
                    Tab.Purchases -> checkoutHistory(snapshot, query, style("purchases"), checkoutLabel, ticketShort, labels.noStore, actions.onOpenCheckout)
                }
            }
        }
    }

    swiped?.let { product ->
        AddToListDialog(product, lists, actions.lastListId, onDismiss = { swiped = null }) { choice ->
            swiped = null
            actions.onSwipe(choice, product)
        }
    }
    editList?.let { id ->
        val stored = snapshot.lists[id]?.list?.takeUnless { it.value.isDeleted }
        if (stored == null) editList = null
        else ListEditDialog(stored.value, onDismiss = { editList = null }) {
            editList = null
            actions.onSaveList(stored, it)
        }
    }
    if (settingsDialog) {
        SettingsDialog(
            theme = actions.theme,
            onSetTheme = actions.onSetTheme,
            uiScale = actions.uiScale,
            onSetUiScale = actions.onSetUiScale,
            tabNames = actions.tabNames,
            onSetTabNames = actions.onSetTabNames,
            bigTabIcons = actions.bigTabIcons,
            onSetBigTabIcons = actions.onSetBigTabIcons,
            photoSize = actions.photoSize,
            onSetPhotoSize = actions.onSetPhotoSize,
            onDismiss = { settingsDialog = false },
            // Aperçu (0.7.2, demande de Greg) : ce même écran, onglet Cartes, avec les réglages montrés ; rien n'y agit.
            preview = { shown ->
                val (theme, layouts) = if (shown.theme.style == actions.theme.style) shown.theme to actions.layouts else actions.styleSettings(shown.theme.style)
                com.gregzero.markgo.ui.theme.MarkGoTheme(theme) {
                    ScaledUi(shown.uiScale, androidx.compose.ui.unit.Density(LocalContext.current)) {
                        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            HomeScreen(
                                Tab.Cards, snapshot, readOnly, banners = {},
                                actions = actions.copy(
                                    theme = theme, layouts = layouts, uiScale = shown.uiScale, tabNames = shown.tabNames, bigTabIcons = shown.bigTabIcons, swipeNotice = null,
                                ),
                                loadPhoto = loadPhoto, lists = lists, history = history,
                            )
                        }
                    }
                }
            },
        )
    }
    if (tabSettings) {
        val screen = tab.layoutScreen
        TabSettingsDialog(
            tab = tab,
            cardDisplay = actions.cardDisplay,
            onSetCardDisplay = actions.onSetCardDisplay,
            display = actions.tabDisplays[screen] ?: TabDisplay(),
            onSetDisplay = { actions.onSetTabDisplay(screen, it) },
            onDismiss = { tabSettings = false },
        )
    }
    if (shrinkConfirm) {
        AlertDialog(
            onDismissRequest = { shrinkConfirm = false },
            title = { Text(stringResource(R.string.photo_shrink)) },
            text = { Text(stringResource(R.string.photo_shrink_confirm)) },
            confirmButton = { TextButton(onClick = { shrinkConfirm = false; actions.onShrinkPhotos() }) { Text(stringResource(R.string.photo_shrink_go)) } },
            dismissButton = { TextButton(onClick = { shrinkConfirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (newList) {
        ListEditDialog(null, onDismiss = { newList = false }) {
            newList = false
            actions.onCreateList(it)
        }
    }
}

/** « 8 cartes » : tout ce que contient l'onglet, sans la recherche ni les listes archivées. */
@Composable
private fun tabCount(tab: Tab, snapshot: Snapshot): String {
    val (label, n) = when (tab) {
        Tab.Cards -> R.plurals.count_cards to snapshot.activeCards().size
        Tab.Stores -> R.plurals.count_stores to snapshot.activeStores().size
        Tab.Products -> R.plurals.browse_count to snapshot.activeProducts().size
        Tab.Lists -> R.plurals.count_lists to snapshot.activeLists().size
        Tab.Purchases -> R.plurals.count_purchases to snapshot.activeCheckouts().size
    }
    return pluralStringResource(label, n, n)
}

/** Affichage de l'onglet : chaque appui passe au suivant (0.6.9, demande de Greg). */
@Composable
private fun TabLayoutToggle(tab: Tab, actions: HomeActions) {
    val screen = tab.layoutScreen
    LayoutToggle(
        actions.layouts[screen] ?: BrowseLayout.ROWS,
        if (tab == Tab.Cards) R.string.layout_sorted else R.string.layout_sections,
        // Listes : plus de groupes par enseigne (0.7.3), une liste n'en a plus.
        options = if (tab == Tab.Lists) LIST_LAYOUTS else BrowseLayout.entries,
    ) {
        actions.onSetLayout(screen, it)
    }
}

private fun LazyListScope.empty(text: Int) = item {
    Text(
        stringResource(text),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.fillMaxWidth().padding(32.dp),
    )
}

@Composable
private fun cardsCount(n: Int) = pluralStringResource(R.plurals.count_cards, n, n)

/** Texte cherché : contenu dans l'un des [texts], sans tenir compte de la casse. */
private fun matches(query: String, vararg texts: String?): Boolean {
    val q = query.trim().lowercase()
    return q.isEmpty() || texts.any { it != null && it.lowercase().contains(q) }
}

private fun LazyListScope.cards(
    snapshot: Snapshot,
    history: com.gregzero.markgo.core.History,
    query: String,
    /** Type de magasin choisi dans la recherche : null = tous, "" = sans type. */
    type: String?,
    display: CardDisplay,
    onDisplay: (CardDisplay) -> Unit,
    style: EntriesStyle,
    labels: HomeLabels,
    onOpen: (String) -> Unit,
    /** Appui long : modifier (0.6.23) ; nul en lecture seule. */
    onEdit: ((String) -> Unit)?,
) {
    val all = snapshot.activeCards()
    // Favorites d'abord, puis par nom.
    val cards = all.filter { c ->
        matches(query, c.name, snapshot.store(c.storeId)?.name, c.cardNumber, c.barcode?.value, c.notes) &&
            (type == null || (Categories.cardType(snapshot, c) ?: "") == type)
    }.sortedWith(compareBy<com.gregzero.markgo.core.Card> { !it.favorite }.thenBy(com.gregzero.markgo.core.FrenchOrder) { it.name })
    if (all.isEmpty()) empty(R.string.cards_empty) else if (cards.isEmpty()) empty(R.string.products_no_match)
    val sorting = style.layout == BrowseLayout.SECTIONS
    val now = java.time.Instant.now()
    fun entry(card: MarkGoCard): Entry {
        val use = history.opens[card.id]
        // Par défaut, seul le nom (0.6.11) ; en tri, l'usage en petit.
        val info = when {
            sorting && display.sort == CardSort.USED -> use?.let { labels.opened(it.count) } ?: labels.neverOpened
            sorting && display.sort == CardSort.RECENT -> use?.let { Display.ago(it.last, now) } ?: labels.neverOpened
            else -> {
                val store = snapshot.store(card.storeId)?.name.takeIf { display.info == CardInfo.STORE || display.info == CardInfo.BOTH }
                val number = Display.shortNumber(card.cardNumber ?: card.barcode?.value).takeIf { display.info == CardInfo.NUMBER || display.info == CardInfo.BOTH }
                listOfNotNull(store, number).joinToString(" · ")
            }
        }
        return Entry(
            key = card.id,
            title = card.name,
            subtitle = listOfNotNull(labels.demo.takeIf { card.demo }, info.ifEmpty { null }).joinToString(" · "),
            icon = { h ->
                EntityIcon(IconShape.Card, card.name, card.color, card.textColor, card.iconText, snapshot.photo(MarkGoFolder.CARDS, card.id, PhotoSlot.ICON), style.loadPhoto, height = h, bgColor = card.bgColor)
            },
            photo = snapshot.photo(MarkGoFolder.CARDS, card.id, PhotoSlot.FRONT) ?: snapshot.photo(MarkGoFolder.CARDS, card.id, PhotoSlot.ICON),
            wide = true,
            plastic = if (style.wallet && !style.precision) card.plastic(snapshot) else null,
            star = card.favorite,
            badge = snapshot.badge(card.shares, card.from),
            onClick = { onOpen(card.id) },
            onLongClick = onEdit?.takeIf { card.canEdit }?.let { { it(card.id) } },
        )
    }
    if (sorting) {
        // Tris au choix (0.6.11, à la place des groupes par magasin) : plus utilisées, récentes, par type de magasin.
        item(key = "cards:sort") {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = edge, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CardSort.entries.forEach { s ->
                    FilterChip(selected = display.sort == s, onClick = { onDisplay(display.copy(sort = s)) }, label = { Text(stringResource(s.label)) })
                }
            }
        }
        val rows = EntriesStyle(BrowseLayout.ROWS, style.columns, style.loadPhoto, style.open, style.onToggle, style.compact, style.wallet, precision = style.precision)
        val groups = when (display.sort) {
            CardSort.USED -> listOf("" to cards.sortedWith(compareByDescending<MarkGoCard> { history.opens[it.id]?.count ?: 0 }.thenBy(com.gregzero.markgo.core.FrenchOrder) { it.name }))
            CardSort.RECENT -> listOf("" to cards.sortedWith(compareByDescending<MarkGoCard> { history.opens[it.id]?.last ?: java.time.Instant.EPOCH }.thenBy(com.gregzero.markgo.core.FrenchOrder) { it.name }))
            // Seuls les types qui ont des cartes, dans l'ordre des catégories ; « Sans type » à la fin.
            CardSort.TYPE -> {
                val byType = cards.groupBy { Categories.cardType(snapshot, it) ?: "" }
                val order = Categories.names(snapshot, CategoryKind.STORE_TYPE)
                (order.filter { it in byType } + listOfNotNull("".takeIf { it in byType })).map { t -> t.ifEmpty { labels.noType } to byType.getValue(t) }
            }
        }
        entries("cards", groups.map { (t, g) -> t to g.map(::entry) }, rows, { cardsCount(it) }, headers = true)
        return
    }
    if (style.wallet) {
        // Portefeuille : « Favoris » et « Autres » en titres, dès qu'il y a des favorites.
        val (stars, rest) = cards.partition { it.favorite }
        entries("cards", listOf(labels.cardFavorites to stars.map(::entry), (if (stars.isEmpty()) "" else labels.cardOthers) to rest.map(::entry)).filter { it.second.isNotEmpty() }, style, { cardsCount(it) }, headers = true)
        return
    }
    // Favorites puis les autres, avec une légère séparation entre les deux (0.6.10, demande de Greg).
    val (favorites, others) = cards.partition { it.favorite }
    val groups = listOfNotNull(
        ("" to favorites.map(::entry)).takeIf { favorites.isNotEmpty() },
        (SEPARATOR to others.map(::entry)).takeIf { others.isNotEmpty() && favorites.isNotEmpty() },
        ("" to others.map(::entry)).takeIf { others.isNotEmpty() && favorites.isEmpty() },
    )
    entries("cards", groups, style, { cardsCount(it) })
}

/** Apparence d'une carte pleine (style Portefeuille). */
internal fun MarkGoCard.plastic(snapshot: Snapshot) = Plastic(color, textColor, bgColor, name, iconText, snapshot.photo(MarkGoFolder.CARDS, id, PhotoSlot.ICON), snapshot.badge(shares, from))

/**
 * Recherche d'un onglet (0.6.11) : texte, et filtre par type de magasin (cartes, magasins) ou par rayon (articles).
 */
@Composable
private fun SearchPanel(tab: Tab, snapshot: Snapshot, query: String, onQuery: (String) -> Unit, filter: String?, onFilter: (String?) -> Unit) {
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    // Portefeuille : sur le fond de l'écran, sinon les champs blancs se perdent dans la barre blanche.
    val back = if (wallet) Modifier.background(MaterialTheme.colorScheme.background).padding(top = 8.dp) else Modifier
    Column(back.fillMaxWidth().padding(horizontal = edge, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val hint = when (tab) {
            Tab.Cards -> R.string.search_cards
            Tab.Stores -> R.string.search_stores
            Tab.Products -> R.string.products_search
            Tab.Lists -> R.string.search_lists
            Tab.Purchases -> R.string.search_purchases
        }
        SearchField(query, onQuery, stringResource(hint), Modifier.fillMaxWidth().focusRequester(focus))
        when (tab) {
            Tab.Cards -> TypeFilter(snapshot.activeCards().map { Categories.cardType(snapshot, it) }, Categories.names(snapshot, CategoryKind.STORE_TYPE), filter, onFilter)
            Tab.Stores -> TypeFilter(snapshot.activeStores().map { it.type }, Categories.names(snapshot, CategoryKind.STORE_TYPE), filter, onFilter)
            Tab.Products -> if (snapshot.activeProducts().isNotEmpty()) {
                CategoryFilter(snapshot.activeProducts(), filter, onFilter, Modifier.fillMaxWidth(), Categories.names(snapshot, CategoryKind.AISLE))
            }
            Tab.Lists, Tab.Purchases -> {}
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/** Filtre par type de magasin : « Tous les types », chaque type utilisé avec son nombre, « Sans type ». */
@Composable
private fun TypeFilter(types: List<String?>, order: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    val counts = types.groupingBy { it?.takeIf { t -> t.isNotBlank() } ?: "" }.eachCount()
    if (counts.keys.all { it.isEmpty() }) return
    val options = buildList<Pair<String?, String>> {
        add(null to stringResource(R.string.type_all, types.size))
        order.filter { it in counts }.forEach { add(it to "$it (${counts[it]})") }
        counts[""]?.let { add("" to stringResource(R.string.type_none_count, it)) }
    }
    Dropdown(null, selected, options, onSelect, Modifier.fillMaxWidth(), compact = true)
}

/** Textes utilisés hors composition par les onglets. */
private class HomeLabels(
    val demo: String,
    val favorites: String,
    val noStore: String,
    val cards: (Int) -> String,
    val progress: (Int, Int) -> String,
    val opened: (Int) -> String,
    val neverOpened: String,
    val noType: String,
    val cardFavorites: String,
    val cardOthers: String,
    val sharedFrom: (String) -> String,
)

private fun LazyListScope.stores(snapshot: Snapshot, query: String, type: String?, style: EntriesStyle, info: Boolean, labels: HomeLabels, onOpen: (String) -> Unit, onEdit: ((String) -> Unit)?) {
    val all = snapshot.activeStores()
    val stores = all.filter { matches(query, it.name, it.address, it.notes, it.type) && (type == null || (it.type ?: "") == type) }
        .sortedWith(com.gregzero.markgo.core.FrenchOrder.by { it.name })
    val cardsByStore = snapshot.activeCards().groupingBy { it.storeId }.eachCount()
    if (all.isEmpty()) empty(R.string.stores_empty) else if (stores.isEmpty()) empty(R.string.products_no_match)
    fun entry(store: com.gregzero.markgo.core.Store): Entry {
        val count = cardsByStore[store.id] ?: 0
        return Entry(
            key = store.id,
            title = store.name,
            // Nom seul possible (0.6.19) : la mention Démo reste.
            subtitle = (listOfNotNull(labels.demo.takeIf { store.demo }) + if (info) listOfNotNull(store.type, store.address, count.takeIf { it > 0 }?.let(labels.cards)) else emptyList())
                .joinToString(" · "),
            icon = { h ->
                EntityIcon(IconShape.Store, store.name, store.color, store.textColor, store.iconText, snapshot.photo(MarkGoFolder.STORES, store.id, PhotoSlot.ICON), style.loadPhoto, height = h, bgColor = store.bgColor)
            },
            photo = snapshot.photo(MarkGoFolder.STORES, store.id, PhotoSlot.ICON),
            // Un appui ouvre la fiche du magasin (0.6.11), même en lecture seule.
            onClick = { onOpen(store.id) },
            onLongClick = onEdit?.let { { it(store.id) } },
        )
    }
    val groups = if (style.layout == BrowseLayout.SECTIONS) {
        // Par type de magasin, dans l'ordre des catégories, « Sans type » à la fin (0.6.16, demande de Greg).
        val order = com.gregzero.markgo.core.Categories.names(snapshot, com.gregzero.markgo.core.CategoryKind.STORE_TYPE)
        stores.groupBy { it.type.orEmpty() }.toList()
            .sortedWith(compareBy<Pair<String, List<com.gregzero.markgo.core.Store>>> { it.first.isEmpty() }.thenBy { order.indexOf(it.first).let { i -> if (i < 0) Int.MAX_VALUE else i } }.thenBy(com.gregzero.markgo.core.FrenchOrder) { it.first })
            .map { (t, g) -> t.ifEmpty { labels.noType } to g.map(::entry) }
    } else {
        listOf("" to stores.map(::entry))
    }
    entries("stores", groups, style, { pluralStringResource(R.plurals.count_stores, it, it) })
}

private fun LazyListScope.products(
    snapshot: Snapshot,
    query: String,
    /** Rayon choisi (0.5.3) : null = tous. */
    category: String?,
    style: EntriesStyle,
    info: Boolean,
    labels: HomeLabels,
    onOpen: (String) -> Unit,
    onEdit: ((String) -> Unit)?,
    onSwipe: ((Product) -> Unit)?,
) {
    val all = snapshot.activeProducts().sortedWith(com.gregzero.markgo.core.FrenchOrder.by { it.name })
    val selected = category?.takeIf { c -> all.any { it.aisle == c } }
    fun subtitle(p: Product) = listOfNotNull(p.aisle, snapshot.store(p.storeId)?.name, p.barcode?.value).joinToString(" · ")
    val products = filterProducts(all, query, selected) { "${it.name} ${it.brand.orEmpty()} ${subtitle(it)} ${it.notes.orEmpty()}" }
    if (products.isEmpty()) empty(if (all.isEmpty()) R.string.products_empty else R.string.products_no_match)
    val chosen = selected
    val groups = if (chosen == null) groupByCategory(products, Categories.aisleRank(snapshot, null)) else listOf(chosen to products)
    fun entry(p: Product) = Entry(
        key = p.id,
        title = p.name,
        subtitle = (listOfNotNull(labels.demo.takeIf { p.demo }) + if (info) listOfNotNull(p.brand, subtitle(p).ifEmpty { null }) else emptyList()).joinToString(" · "),
        icon = { h -> EntityIcon(IconShape.Product, p.name, p.color, p.textColor, null, snapshot.photo(MarkGoFolder.PRODUCTS, p.id, PhotoSlot.PHOTO), style.loadPhoto, height = h, bgColor = p.bgColor) },
        photo = snapshot.photo(MarkGoFolder.PRODUCTS, p.id, PhotoSlot.PHOTO),
        // Un appui ouvre la fiche de l'article (0.6.11), un appui long la modifie, un glissement l'ajoute à une liste (0.6.23).
        onClick = { onOpen(p.id) },
        onLongClick = onEdit?.let { { it(p.id) } },
        onSwipe = onSwipe?.let { { it(p) } },
    )
    entries(
        "products",
        groups.map { (c, g) -> c to g.map(::entry) },
        style,
        { pluralStringResource(R.plurals.browse_count, it, it) },
        headers = chosen == null,
        expandAll = query.isNotBlank() || chosen != null,
    )
}

/** Listes de courses en cours, puis les listes archivées (repliées). */
private fun LazyListScope.lists(snapshot: Snapshot, query: String, style: EntriesStyle, info: Boolean, labels: HomeLabels, onOpen: (String) -> Unit, onEdit: ((String) -> Unit)?) {
    val active = snapshot.activeLists().filter { matches(query, it.name) }.sortedWith(com.gregzero.markgo.core.FrenchOrder.by { it.name })
    val archived = snapshot.archivedLists().sortedByDescending { it.updatedAt }
    if (active.isEmpty()) empty(R.string.lists_empty)
    fun entry(list: ShoppingList): Entry {
        val items = snapshot.listItems(list.id)
        return Entry(
            key = list.id,
            title = list.name,
            subtitle = (listOfNotNull(labels.demo.takeIf { list.demo }) + if (info) listOfNotNull(labels.progress(items.count { it.checked }, items.size), snapshot.shareLabel(list, labels.sharedFrom)) else emptyList())
                .joinToString(" · "),
            icon = { h -> ListIcon(list, h) },
            badge = snapshot.badge(list.shares, list.from),
            progress = if (style.wallet && info) items.count { it.checked }.toFloat() / items.size.coerceAtLeast(1) else null,
            onClick = { onOpen(list.id) },
            onLongClick = onEdit?.takeIf { list.canEdit }?.let { { it(list.id) } },
        )
    }
    entries("lists", listOf("" to active.map(::entry)), style, { pluralStringResource(R.plurals.count_lists, it, it) })
    if (archived.isNotEmpty()) {
        item(key = "archived") {
            var open by rememberSaveable { mutableStateOf(false) }
            TextButton(onClick = { open = !open }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text((if (open) "▾ " else "▸ ") + stringResource(R.string.lists_archived, archived.size))
            }
            if (open && style.wallet) Column { archived.forEachIndexed { i, l -> PanelRow(i, archived.size, 78.dp, headed = false) { EntryRow(entry(l), 40.dp, divider = false) } } }
            else if (open) Column { archived.forEach { EntryRow(entry(it), 40.dp) } }
        }
    }
}

