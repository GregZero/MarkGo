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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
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
    Lists(R.string.tab_lists, R.drawable.ic_list),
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
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 88.dp),
        ) {
            item { Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { banners() } }
            when (tab) {
                Tab.Cards -> cards(snapshot, loadPhoto, actions.onOpenCard)
                Tab.Stores -> stores(snapshot, readOnly, loadPhoto, actions.onOpenStore)
                Tab.Products -> {
                    item {
                        OutlinedTextField(
                            value = productQuery,
                            onValueChange = { productQuery = it },
                            placeholder = { Text(stringResource(R.string.products_search)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    products(snapshot, productQuery, productCategory, { productCategory = it }, readOnly, loadPhoto, actions.onOpenProduct) { addToList = it }
                }
                Tab.Lists -> lists(snapshot, loadPhoto, actions.onOpenList)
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

private fun LazyListScope.cards(snapshot: Snapshot, loadPhoto: PhotoLoader, onOpen: (String) -> Unit) {
    // Favorites d'abord, puis par nom.
    val cards = snapshot.activeCards().sortedWith(compareBy<MarkGoCard>({ !it.favorite }, { it.name.lowercase() }))
    if (cards.isEmpty()) empty(R.string.cards_empty)
    items(cards, key = { it.id }) { card ->
        ListItem(
            modifier = Modifier.clickable { onOpen(card.id) },
            leadingContent = { EntityIcon(IconShape.Card, card.name, card.color, card.textColor, card.iconText, snapshot.photo(MarkGoFolder.CARDS, card.id, PhotoSlot.ICON), loadPhoto, bgColor = card.bgColor) },
            supportingContent = {
                val store = snapshot.store(card.storeId)?.name
                val code = card.cardNumber ?: card.barcode?.value
                val demo = if (card.demo) stringResource(R.string.demo_label) else null
                listOfNotNull(demo, store, code).joinToString(" · ").takeIf { it.isNotEmpty() }?.let { Text(it, maxLines = 1) }
            },
            trailingContent = if (card.favorite) {
                { IconRes(R.drawable.ic_star, null, MaterialTheme.colorScheme.primary) }
            } else null,
        ) {
            Text(card.name)
        }
        HorizontalDivider(modifier = Modifier.padding(start = 80.dp))
    }
}

private fun LazyListScope.stores(snapshot: Snapshot, readOnly: Boolean, loadPhoto: PhotoLoader, onOpen: (String) -> Unit) {
    val stores = snapshot.activeStores().sortedBy { it.name.lowercase() }
    val cardsByStore = snapshot.activeCards().groupingBy { it.storeId }.eachCount()
    if (stores.isEmpty()) empty(R.string.stores_empty)
    items(stores, key = { it.id }) { store ->
        val count = cardsByStore[store.id] ?: 0
        ListItem(
            modifier = if (readOnly) Modifier else Modifier.clickable { onOpen(store.id) },
            leadingContent = { EntityIcon(IconShape.Store, store.name, store.color, store.textColor, store.iconText, snapshot.photo(MarkGoFolder.STORES, store.id, PhotoSlot.ICON), loadPhoto, bgColor = store.bgColor) },
            supportingContent = {
                val demo = if (store.demo) stringResource(R.string.demo_label) else null
                val cards = if (count > 0) pluralStringResource(R.plurals.store_cards, count, count) else null
                Column {
                    listOfNotNull(demo, store.address, cards).joinToString(" · ").takeIf { it.isNotEmpty() }?.let { Text(it, maxLines = 2) }
                    store.notes?.let { Text(it, maxLines = 2) }
                }
            },
        ) {
            Text(store.name)
        }
        HorizontalDivider(modifier = Modifier.padding(start = 80.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.products(
    snapshot: Snapshot,
    query: String,
    /** Rayon choisi (0.5.3) : null = tous, "" = sans rayon. */
    category: String?,
    onCategory: (String?) -> Unit,
    readOnly: Boolean,
    loadPhoto: PhotoLoader,
    onOpen: (String) -> Unit,
    onLongPress: (Product) -> Unit,
) {
    val all = snapshot.activeProducts().sortedBy { it.name.lowercase() }
    val selected = category?.takeIf { c -> all.any { (it.category ?: "") == c } }
    fun subtitle(p: Product) = listOfNotNull(p.category, snapshot.store(p.storeId)?.name, p.barcode?.value).joinToString(" · ")
    val products = filterProducts(all, query, selected) { "${it.name} ${it.brand.orEmpty()} ${subtitle(it)} ${it.notes.orEmpty()}" }
    if (all.isNotEmpty()) {
        item(key = "categories") {
            CategoryChips(all, selected, onCategory, Modifier.padding(horizontal = 16.dp))
        }
    }
    if (products.isEmpty()) empty(if (all.isEmpty()) R.string.products_empty else R.string.products_no_match)
    val groups = if (selected == null) groupByCategory(products) else listOf(selected to products)
    groups.forEach { (c, group) ->
        if (selected == null) item(key = "h:$c") { GroupHeader(c.ifEmpty { stringResource(R.string.category_none) }) }
        productItems(snapshot, group, readOnly, loadPhoto, onOpen, onLongPress, ::subtitle)
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.productItems(
    snapshot: Snapshot,
    products: List<Product>,
    readOnly: Boolean,
    loadPhoto: PhotoLoader,
    onOpen: (String) -> Unit,
    onLongPress: (Product) -> Unit,
    subtitle: (Product) -> String,
) {
    items(products, key = { it.id }) { p ->
        ListItem(
            // Appui long : ajouter à une liste (0.5.1).
            modifier = if (readOnly) Modifier else Modifier.combinedClickable(onClick = { onOpen(p.id) }, onLongClick = { onLongPress(p) }),
            leadingContent = { EntityIcon(IconShape.Product, p.name, null, null, null, snapshot.photo(MarkGoFolder.PRODUCTS, p.id, PhotoSlot.PHOTO), loadPhoto) },
            supportingContent = {
                val demo = if (p.demo) stringResource(R.string.demo_label) else null
                Column {
                    p.brand?.let { Text(it, maxLines = 1) }
                    listOfNotNull(demo, subtitle(p).ifEmpty { null }).joinToString(" · ").takeIf { it.isNotEmpty() }?.let { Text(it, maxLines = 1) }
                }
            },
        ) {
            Text(p.name)
        }
        HorizontalDivider(modifier = Modifier.padding(start = 80.dp))
    }
}

/** Listes de courses en cours, puis les listes archivées (repliées). */
private fun LazyListScope.lists(snapshot: Snapshot, loadPhoto: PhotoLoader, onOpen: (String) -> Unit) {
    val active = snapshot.activeLists().sortedBy { it.name.lowercase() }
    val archived = snapshot.archivedLists().sortedByDescending { it.updatedAt }
    if (active.isEmpty()) empty(R.string.lists_empty)
    items(active, key = { it.id }) { ListRow(snapshot, it, onOpen) }
    if (archived.isNotEmpty()) {
        item(key = "archived") {
            var open by rememberSaveable { mutableStateOf(false) }
            TextButton(onClick = { open = !open }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text((if (open) "▾ " else "▸ ") + stringResource(R.string.lists_archived, archived.size))
            }
            if (open) Column { archived.forEach { ListRow(snapshot, it, onOpen) } }
        }
    }
}

@Composable
private fun ListRow(snapshot: Snapshot, list: ShoppingList, onOpen: (String) -> Unit) {
    val items = snapshot.listItems(list.id)
    val store = snapshot.store(list.storeId)?.name
    val demo = if (list.demo) stringResource(R.string.demo_label) else null
    val progress = stringResource(R.string.list_progress, items.count { it.checked }, items.size)
    ListItem(
        modifier = Modifier.clickable { onOpen(list.id) },
        leadingContent = { OutlineIcon(IconShape.List, list.name, null) },
        supportingContent = { Text(listOfNotNull(demo, store, progress).joinToString(" · "), maxLines = 1) },
    ) {
        Text(list.name)
    }
    HorizontalDivider(modifier = Modifier.padding(start = 80.dp))
}
