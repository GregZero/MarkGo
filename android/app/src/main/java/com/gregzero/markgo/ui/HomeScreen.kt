package com.gregzero.markgo.ui

import androidx.compose.foundation.clickable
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
import com.gregzero.markgo.core.ListItem as MarkGoItem
import com.gregzero.markgo.core.ShoppingList
import com.gregzero.markgo.core.MarkGoFolder
import com.gregzero.markgo.core.PhotoSlot
import com.gregzero.markgo.core.Snapshot

/** Onglets de l'écran principal, dans l'ordre de la barre du bas. */
enum class Tab(val label: Int, val icon: Int) {
    Cards(R.string.tab_cards, R.drawable.ic_card),
    Stores(R.string.tab_stores, R.drawable.ic_store),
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
) {
    var menu by remember { mutableStateOf(false) }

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
                                    snapshot.stores.values.count { it.value.isDeleted }
                                DropdownMenuItem(
                                    text = {
                                        Text(if (trash > 0) stringResource(R.string.trash_menu_count, trash) else stringResource(R.string.trash_title))
                                    },
                                    onClick = { menu = false; actions.onOpenTrash() },
                                )
                            }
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
                    Tab.Lists -> Unit // Création des listes en 0.5.0.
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
                Tab.Lists -> lists(snapshot)
            }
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

/** Listes de courses, en lecture seule jusqu'à la 0.5.0 (même affichage que le web). */
private fun LazyListScope.lists(snapshot: Snapshot) {
    val active = snapshot.activeLists().sortedBy { it.name.lowercase() }
    val archived = snapshot.archivedLists().sortedBy { it.name.lowercase() }
    item {
        Text(
            stringResource(R.string.lists_read_only),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }
    if (active.isEmpty()) empty(R.string.lists_empty)
    items(active, key = { it.id }) { ListBlock(snapshot, it) }
    if (archived.isNotEmpty()) {
        item(key = "archived") {
            var open by rememberSaveable { mutableStateOf(false) }
            TextButton(onClick = { open = !open }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text((if (open) "▾ " else "▸ ") + stringResource(R.string.lists_archived, archived.size))
            }
            if (open) Column { archived.forEach { ListBlock(snapshot, it) } }
        }
    }
}

@Composable
private fun ListBlock(snapshot: Snapshot, list: ShoppingList) {
    val items = snapshot.lists[list.id]?.items?.values?.map { it.value }
        ?.filter { !it.isDeleted }?.sortedBy { it.createdAt }.orEmpty()
    val store = snapshot.store(list.storeId)?.name
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlineIcon(IconShape.List, list.name, null, height = 32.dp)
                Text(list.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 12.dp))
            }
            val progress = stringResource(R.string.list_progress, items.count { it.checked }, items.size)
            Text(
                listOfNotNull(store, progress).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (items.isEmpty()) Text(stringResource(R.string.list_empty), modifier = Modifier.padding(top = 8.dp))
            items.forEach { item ->
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Row {
                    Box(Modifier.padding(end = 10.dp)) {
                        if (item.checked) IconRes(R.drawable.ic_check, null, MaterialTheme.colorScheme.primary)
                        else Text("○", style = MaterialTheme.typography.titleMedium)
                    }
                    Column {
                        Text(
                            itemName(snapshot, item),
                            textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                            color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        )
                        listOfNotNull(quantity(item), item.notes).joinToString(" · ").takeIf { it.isNotEmpty() }?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/** Nom libre de l'article, sinon celui du produit (DATA_FORMAT.md § 4.5). */
private fun itemName(snapshot: Snapshot, item: MarkGoItem): String =
    item.name ?: item.productId?.let { snapshot.products[it]?.value?.takeUnless { p -> p.isDeleted }?.name } ?: "?"

private fun quantity(item: MarkGoItem): String? {
    if (item.quantity == null && item.unit == null) return null
    val q = item.quantity ?: 1.0
    val number = if (q % 1.0 == 0.0) q.toLong().toString() else q.toString().replace('.', ',')
    return listOfNotNull(number, item.unit).joinToString(" ")
}
