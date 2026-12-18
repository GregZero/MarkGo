package com.gregzero.markgo.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import com.gregzero.markgo.core.ShoppingList
import com.gregzero.markgo.core.MarkGoFolder
import com.gregzero.markgo.core.PhotoSlot
import com.gregzero.markgo.core.Snapshot

/** Onglets de l'écran principal, dans l'ordre de la barre du bas. */
enum class Tab(val label: Int, val icon: Int) {
    Cards(R.string.tab_cards, R.drawable.ic_card),
    Stores(R.string.tab_stores, R.drawable.ic_store),
    Products(R.string.tab_products, R.drawable.ic_product),
    Lists(R.string.tab_lists, R.drawable.ic_list);

    val layoutScreen: LayoutScreen
        get() = when (this) {
            Cards -> LayoutScreen.CARDS
            Stores -> LayoutScreen.STORES
            Products -> LayoutScreen.PRODUCTS
            Lists -> LayoutScreen.LISTS
        }
}

/** Actions de l'écran principal. */
class HomeActions(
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
    val onOpenProduct: (String) -> Unit,
    val onAddProduct: () -> Unit,
    val onOpenList: (String) -> Unit,
    val onCreateList: (String, String?) -> Unit,
    val onOpenHistory: () -> Unit,
    val onAddToList: (String, Product) -> Unit,
    val onOpenProblems: () -> Unit,
    val onExport: () -> Unit,
    val onOpenPerformance: () -> Unit,
    val photoSize: com.gregzero.markgo.media.PhotoSize,
    val onSetPhotoSize: (com.gregzero.markgo.media.PhotoSize) -> Unit,
    val onShrinkPhotos: () -> Unit,
    val uiScale: UiScale,
    val onSetUiScale: (UiScale) -> Unit,
    val theme: com.gregzero.markgo.ui.theme.ThemeSettings,
    val onSetTheme: (com.gregzero.markgo.ui.theme.ThemeSettings) -> Unit,
    /** Affichage des listes (0.6.7), même réglage que « Parcourir ». */
    val layouts: Map<LayoutScreen, BrowseLayout>,
    val onSetLayout: (LayoutScreen, BrowseLayout) -> Unit,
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
    lastListId: String? = null,
) {
    var addToList by remember { mutableStateOf<Product?>(null) }
    var menu by remember { mutableStateOf(false) }
    var newList by rememberSaveable { mutableStateOf(false) }
    var settingsDialog by rememberSaveable { mutableStateOf(false) }
    var productQuery by rememberSaveable { mutableStateOf("") }
    var productCategory by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    // Affichage de l'onglet : chaque appui passe au suivant (0.6.9, demande de Greg).
                    val screen = tab.layoutScreen
                    LayoutToggle(actions.layouts[screen] ?: BrowseLayout.ROWS) { actions.onSetLayout(screen, it) }
                    IconButton(onClick = actions.onRefresh) { IconRes(R.drawable.ic_refresh, stringResource(R.string.action_refresh)) }
                    Box {
                        IconButton(onClick = { menu = true }) { IconRes(R.drawable.ic_more, stringResource(R.string.action_more)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (!readOnly) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.import_loyalty)) },
                                    onClick = { menu = false; actions.onImportLoyalty() },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.demo_add)) },
                                    onClick = { menu = false; actions.onAddDemo() },
                                )
                                if (DemoData.hasActive(snapshot)) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.demo_remove)) },
                                        onClick = { menu = false; actions.onRemoveDemo() },
                                    )
                                }
                            }
                            if (!readOnly) {
                                val trash = snapshot.cards.values.count { it.value.isDeleted } +
                                    snapshot.stores.values.count { it.value.isDeleted } +
                                    snapshot.products.values.count { it.value.isDeleted } +
                                    snapshot.lists.values.count { it.list.value.isDeleted }
                                DropdownMenuItem(
                                    text = {
                                        Text(if (trash > 0) stringResource(R.string.trash_menu_count, trash) else stringResource(R.string.trash_title))
                                    },
                                    onClick = { menu = false; actions.onOpenTrash() },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.history_title)) },
                                onClick = { menu = false; actions.onOpenHistory() },
                            )
                            val issues = snapshot.conflicts.size + snapshot.problems.size + snapshot.ignoredListFolders.size
                            DropdownMenuItem(
                                text = { Text(if (issues > 0) stringResource(R.string.problems_menu_count, issues) else stringResource(R.string.problems_menu)) },
                                onClick = { menu = false; actions.onOpenProblems() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.settings_menu)) },
                                onClick = { menu = false; settingsDialog = true },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.perf_menu)) },
                                onClick = { menu = false; actions.onOpenPerformance() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.export_zip)) },
                                onClick = { menu = false; actions.onExport() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.folder_change)) },
                                onClick = { menu = false; actions.onChangeFolder() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.about_version, appVersion())) },
                                onClick = { menu = false },
                                enabled = false,
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = t == tab,
                        onClick = { actions.onSelectTab(t) },
                        icon = { IconRes(t.icon, null) },
                        label = { Text(stringResource(t.label)) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (!readOnly) {
                when (tab) {
                    Tab.Cards -> FloatingActionButton(onClick = actions.onAddCard) {
                        IconRes(R.drawable.ic_add, stringResource(R.string.action_add_card))
                    }
                    Tab.Stores -> FloatingActionButton(onClick = actions.onAddStore) {
                        IconRes(R.drawable.ic_add, stringResource(R.string.action_add_store))
                    }
                    Tab.Products -> FloatingActionButton(onClick = actions.onAddProduct) {
                        IconRes(R.drawable.ic_add, stringResource(R.string.action_add_product))
                    }
                    Tab.Lists -> FloatingActionButton(onClick = { newList = true }) {
                        IconRes(R.drawable.ic_add, stringResource(R.string.list_new_title))
                    }
                }
            }
        },
    ) { padding ->
        val resources = LocalContext.current.resources
        val labels = HomeLabels(
            demo = stringResource(R.string.demo_label),
            favorites = stringResource(R.string.group_favorites),
            noStore = stringResource(R.string.group_no_store),
            noCategory = stringResource(R.string.category_none),
            cards = { resources.getQuantityString(R.plurals.store_cards, it, it) },
            progress = { done, total -> resources.getString(R.string.list_progress, done, total) },
        )
        // Groupes ouverts par onglet (affichage Groupes).
        var open by remember { mutableStateOf(mapOf<String, Set<String>>()) }
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            fun style(scope: String) = EntriesStyle(
                layout = actions.layouts[LayoutScreen.valueOf(scope.uppercase())] ?: BrowseLayout.ROWS,
                columns = (maxWidth / 120.dp).toInt().coerceAtLeast(2),
                loadPhoto = loadPhoto,
                open = open[scope].orEmpty(),
                onToggle = { g -> val cur = open[scope].orEmpty(); open = open + (scope to (if (g in cur) cur - g else cur + g)) },
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 88.dp),
            ) {
                item { Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { banners() } }
                when (tab) {
                    Tab.Cards -> cards(snapshot, style("cards"), labels, actions.onOpenCard)
                    Tab.Stores -> stores(snapshot, readOnly, style("stores"), labels, actions.onOpenStore)
                    Tab.Products -> {
                        item {
                            SearchField(
                                productQuery,
                                { productQuery = it },
                                stringResource(R.string.products_search),
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                        products(snapshot, productQuery, productCategory, { productCategory = it }, readOnly, style("products"), labels, actions.onOpenProduct) {
                            addToList = it
                        }
                    }
                    Tab.Lists -> lists(snapshot, style("lists"), labels, actions.onOpenList)
                }
            }
        }
    }

    addToList?.let { product ->
        AddToListDialog(product, lists, lastListId, onDismiss = { addToList = null }) { listId ->
            addToList = null
            actions.onAddToList(listId, product)
        }
    }
    if (settingsDialog) {
        SettingsDialog(
            theme = actions.theme,
            onSetTheme = actions.onSetTheme,
            uiScale = actions.uiScale,
            onSetUiScale = actions.onSetUiScale,
            photoSize = actions.photoSize,
            readOnly = readOnly,
            onSetPhotoSize = actions.onSetPhotoSize,
            onShrink = actions.onShrinkPhotos,
            onDismiss = { settingsDialog = false },
        )
    }
    if (newList) {
        ListEditDialog(null, snapshot.activeStores().sortedBy { it.name.lowercase() }, onDismiss = { newList = false }) { name, storeId ->
            newList = false
            actions.onCreateList(name, storeId)
        }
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

private fun LazyListScope.cards(snapshot: Snapshot, style: EntriesStyle, labels: HomeLabels, onOpen: (String) -> Unit) {
    // Favorites d'abord, puis par nom.
    val cards = snapshot.activeCards().sortedWith(compareBy<MarkGoCard>({ !it.favorite }, { it.name.lowercase() }))
    if (cards.isEmpty()) empty(R.string.cards_empty)
    fun entry(card: MarkGoCard) = Entry(
        key = card.id,
        title = card.name,
        subtitle = listOfNotNull(
            labels.demo.takeIf { card.demo },
            snapshot.store(card.storeId)?.name,
            card.cardNumber ?: card.barcode?.value,
        ).joinToString(" · "),
        icon = { h ->
            EntityIcon(IconShape.Card, card.name, card.color, card.textColor, card.iconText, snapshot.photo(MarkGoFolder.CARDS, card.id, PhotoSlot.ICON), style.loadPhoto, height = h, bgColor = card.bgColor)
        },
        photo = snapshot.photo(MarkGoFolder.CARDS, card.id, PhotoSlot.FRONT) ?: snapshot.photo(MarkGoFolder.CARDS, card.id, PhotoSlot.ICON),
        wide = true,
        star = card.favorite,
        onClick = { onOpen(card.id) },
    )
    val groups = if (style.layout == BrowseLayout.SECTIONS) {
        // Favorites, puis par magasin, « Sans magasin » à la fin.
        val favorites = cards.filter { it.favorite }
        val byStore = cards.filter { !it.favorite }.groupBy { snapshot.store(it.storeId)?.name.orEmpty() }.toList()
            .sortedWith(compareBy<Pair<String, List<MarkGoCard>>> { it.first.isEmpty() }.thenBy { it.first.lowercase() })
        buildList {
            if (favorites.isNotEmpty()) add(labels.favorites to favorites)
            byStore.forEach { (store, group) -> add(store.ifEmpty { labels.noStore } to group) }
        }.map { (t, g) -> t to g.map(::entry) }
    } else {
        // Favorites puis les autres, avec une légère séparation entre les deux (0.6.10, demande de Greg).
        val (favorites, others) = cards.partition { it.favorite }
        listOfNotNull(
            ("" to favorites.map(::entry)).takeIf { favorites.isNotEmpty() },
            (SEPARATOR to others.map(::entry)).takeIf { others.isNotEmpty() && favorites.isNotEmpty() },
            ("" to others.map(::entry)).takeIf { others.isNotEmpty() && favorites.isEmpty() },
        )
    }
    entries("cards", groups, style, { cardsCount(it) })
}

/** Textes utilisés hors composition par les onglets. */
private class HomeLabels(
    val demo: String,
    val favorites: String,
    val noStore: String,
    val noCategory: String,
    val cards: (Int) -> String,
    val progress: (Int, Int) -> String,
)

private fun LazyListScope.stores(snapshot: Snapshot, readOnly: Boolean, style: EntriesStyle, labels: HomeLabels, onOpen: (String) -> Unit) {
    val stores = snapshot.activeStores().sortedBy { it.name.lowercase() }
    val cardsByStore = snapshot.activeCards().groupingBy { it.storeId }.eachCount()
    if (stores.isEmpty()) empty(R.string.stores_empty)
    fun entry(store: com.gregzero.markgo.core.Store): Entry {
        val count = cardsByStore[store.id] ?: 0
        return Entry(
            key = store.id,
            title = store.name,
            subtitle = listOfNotNull(labels.demo.takeIf { store.demo }, store.address, count.takeIf { it > 0 }?.let(labels.cards), store.notes)
                .joinToString(" · "),
            icon = { h ->
                EntityIcon(IconShape.Store, store.name, store.color, store.textColor, store.iconText, snapshot.photo(MarkGoFolder.STORES, store.id, PhotoSlot.ICON), style.loadPhoto, height = h, bgColor = store.bgColor)
            },
            photo = snapshot.photo(MarkGoFolder.STORES, store.id, PhotoSlot.ICON),
            onClick = if (readOnly) null else { { onOpen(store.id) } },
        )
    }
    val groups = if (style.layout == BrowseLayout.SECTIONS) {
        stores.groupBy { initialOf(it.name) }.toList().sortedBy { if (it.first == "#") "~" else it.first }.map { (t, g) -> t to g.map(::entry) }
    } else {
        listOf("" to stores.map(::entry))
    }
    entries("stores", groups, style, { pluralStringResource(R.plurals.count_stores, it, it) })
}

private fun LazyListScope.products(
    snapshot: Snapshot,
    query: String,
    /** Rayon choisi (0.5.3) : null = tous, "" = sans rayon. */
    category: String?,
    onCategory: (String?) -> Unit,
    readOnly: Boolean,
    style: EntriesStyle,
    labels: HomeLabels,
    onOpen: (String) -> Unit,
    onLongPress: (Product) -> Unit,
) {
    val all = snapshot.activeProducts().sortedBy { it.name.lowercase() }
    val selected = category?.takeIf { c -> all.any { (it.category ?: "") == c } }
    fun subtitle(p: Product) = listOfNotNull(p.category, snapshot.store(p.storeId)?.name, p.barcode?.value).joinToString(" · ")
    val products = filterProducts(all, query, selected) { "${it.name} ${it.brand.orEmpty()} ${subtitle(it)} ${it.notes.orEmpty()}" }
    if (all.isNotEmpty() && style.layout != BrowseLayout.SECTIONS) {
        item(key = "categories") {
            CategoryFilter(all, selected, onCategory, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
        }
    }
    if (products.isEmpty()) empty(if (all.isEmpty()) R.string.products_empty else R.string.products_no_match)
    val chosen = if (style.layout == BrowseLayout.SECTIONS) null else selected
    val groups = if (chosen == null) groupByCategory(products) else listOf(chosen to products)
    fun entry(p: Product) = Entry(
        key = p.id,
        title = p.name,
        subtitle = listOfNotNull(labels.demo.takeIf { p.demo }, p.brand, subtitle(p).ifEmpty { null }).joinToString(" · "),
        icon = { h -> EntityIcon(IconShape.Product, p.name, null, null, null, snapshot.photo(MarkGoFolder.PRODUCTS, p.id, PhotoSlot.PHOTO), style.loadPhoto, height = h) },
        photo = snapshot.photo(MarkGoFolder.PRODUCTS, p.id, PhotoSlot.PHOTO),
        onClick = if (readOnly) null else { { onOpen(p.id) } },
        // Appui long : ajouter à une liste (0.5.1).
        onLongClick = if (readOnly) null else { { onLongPress(p) } },
    )
    entries(
        "products",
        groups.map { (c, g) -> c.ifEmpty { labels.noCategory } to g.map(::entry) },
        style,
        { pluralStringResource(R.plurals.browse_count, it, it) },
        headers = chosen == null,
        expandAll = query.isNotBlank(),
    )
}

/** Listes de courses en cours, puis les listes archivées (repliées). */
private fun LazyListScope.lists(snapshot: Snapshot, style: EntriesStyle, labels: HomeLabels, onOpen: (String) -> Unit) {
    val active = snapshot.activeLists().sortedBy { it.name.lowercase() }
    val archived = snapshot.archivedLists().sortedByDescending { it.updatedAt }
    if (active.isEmpty()) empty(R.string.lists_empty)
    fun entry(list: ShoppingList): Entry {
        val items = snapshot.listItems(list.id)
        return Entry(
            key = list.id,
            title = list.name,
            subtitle = listOfNotNull(labels.demo.takeIf { list.demo }, snapshot.store(list.storeId)?.name, labels.progress(items.count { it.checked }, items.size))
                .joinToString(" · "),
            icon = { h -> OutlineIcon(IconShape.List, list.name, null, height = h) },
            onClick = { onOpen(list.id) },
        )
    }
    val groups = if (style.layout == BrowseLayout.SECTIONS) {
        // Par magasin, « Sans magasin » à la fin.
        active.groupBy { snapshot.store(it.storeId)?.name.orEmpty() }.toList()
            .sortedWith(compareBy<Pair<String, List<ShoppingList>>> { it.first.isEmpty() }.thenBy { it.first.lowercase() })
            .map { (t, g) -> t.ifEmpty { labels.noStore } to g.map(::entry) }
    } else {
        listOf("" to active.map(::entry))
    }
    entries("lists", groups, style, { pluralStringResource(R.plurals.count_lists, it, it) })
    if (archived.isNotEmpty()) {
        item(key = "archived") {
            var open by rememberSaveable { mutableStateOf(false) }
            TextButton(onClick = { open = !open }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text((if (open) "▾ " else "▸ ") + stringResource(R.string.lists_archived, archived.size))
            }
            if (open) Column { archived.forEach { EntryRow(entry(it), 40.dp) } }
        }
    }
}

