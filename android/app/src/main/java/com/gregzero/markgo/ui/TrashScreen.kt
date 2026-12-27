package com.gregzero.markgo.ui

import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Card
import com.gregzero.markgo.core.MarkGoFolder
import com.gregzero.markgo.core.PhotoSlot
import com.gregzero.markgo.core.Snapshot
import com.gregzero.markgo.core.Store
import com.gregzero.markgo.core.Stored
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.time.Instant

private val DAY = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.FRANCE)

private fun day(instant: Instant?): String =
    instant?.let { DAY.format(it.atZone(ZoneId.systemDefault())) } ?: ""

/** Corbeille (DATA_FORMAT.md § 5.1) : cartes et magasins supprimés, à restaurer, ou à effacer pour de bon. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    snapshot: Snapshot,
    loadPhoto: PhotoLoader,
    onBack: () -> Unit,
    onRestoreCard: (Stored<Card>) -> Unit,
    onRestoreStore: (Stored<Store>) -> Unit,
    onRestoreProduct: (Stored<com.gregzero.markgo.core.Product>) -> Unit,
    onRestoreList: (Stored<com.gregzero.markgo.core.ShoppingList>) -> Unit,
    onEmpty: () -> Unit,
) {
    val cards = snapshot.cards.values.filter { it.value.isDeleted }.sortedByDescending { it.value.deletedAt }
    val stores = snapshot.stores.values.filter { it.value.isDeleted }.sortedByDescending { it.value.deletedAt }
    val products = snapshot.products.values.filter { it.value.isDeleted }.sortedByDescending { it.value.deletedAt }
    val lists = snapshot.lists.values.map { it.list }.filter { it.value.isDeleted }.sortedByDescending { it.value.deletedAt }
    val isEmpty = cards.isEmpty() && stores.isEmpty() && products.isEmpty() && lists.isEmpty()
    var confirm by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.trash_title)) },
                navigationIcon = {
                    BackButton(onBack)
                },
                actions = {
                    if (!isEmpty) {
                        TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.trash_empty)) }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text(
                    stringResource(R.string.trash_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            if (isEmpty) {
                item {
                    Text(
                        stringResource(R.string.trash_is_empty),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                    )
                }
            }
            if (cards.isNotEmpty()) {
                item { Section(stringResource(R.string.trash_cards, cards.size)) }
                itemsIndexed(cards, key = { _, it -> "c" + it.value.id }) { i, stored ->
                    val c = stored.value
                    TrashRow(
                        i, cards.size,
                        icon = { EntityIcon(IconShape.Card, c.name, c.color, c.textColor, c.iconText, snapshot.photo(MarkGoFolder.CARDS, c.id, PhotoSlot.ICON), loadPhoto, height = 32.dp, bgColor = c.bgColor) },
                        name = c.name,
                        date = day(c.deletedAt),
                        onRestore = { onRestoreCard(stored) },
                    )
                }
            }
            if (stores.isNotEmpty()) {
                item { Section(stringResource(R.string.trash_stores, stores.size)) }
                itemsIndexed(stores, key = { _, it -> "s" + it.value.id }) { i, stored ->
                    val s = stored.value
                    TrashRow(
                        i, stores.size,
                        icon = { EntityIcon(IconShape.Store, s.name, s.color, s.textColor, s.iconText, snapshot.photo(MarkGoFolder.STORES, s.id, PhotoSlot.ICON), loadPhoto, height = 32.dp, bgColor = s.bgColor) },
                        name = s.name,
                        date = day(s.deletedAt),
                        onRestore = { onRestoreStore(stored) },
                    )
                }
            }
            if (products.isNotEmpty()) {
                item { Section(stringResource(R.string.trash_products, products.size)) }
                itemsIndexed(products, key = { _, it -> "p" + it.value.id }) { i, stored ->
                    val p = stored.value
                    TrashRow(
                        i, products.size,
                        icon = { EntityIcon(IconShape.Product, p.name, p.color, p.textColor, null, snapshot.photo(MarkGoFolder.PRODUCTS, p.id, PhotoSlot.PHOTO), loadPhoto, height = 32.dp, bgColor = p.bgColor) },
                        name = p.name,
                        date = day(p.deletedAt),
                        onRestore = { onRestoreProduct(stored) },
                    )
                }
            }
            if (lists.isNotEmpty()) {
                item { Section(stringResource(R.string.trash_lists, lists.size)) }
                itemsIndexed(lists, key = { _, it -> "l" + it.value.id }) { i, stored ->
                    val l = stored.value
                    TrashRow(
                        i, lists.size,
                        icon = { OutlineIcon(IconShape.List, l.name, null, height = 32.dp) },
                        name = l.name,
                        date = day(l.deletedAt),
                        onRestore = { onRestoreList(stored) },
                    )
                }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.trash_empty_title)) },
            text = { Text(stringResource(R.string.trash_empty_text)) },
            confirmButton = { TextButton(onClick = { confirm = false; onEmpty() }) { Text(stringResource(R.string.trash_empty)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Section(text: String) {
    GroupHeader(text)
}

@Composable
private fun TrashRow(index: Int, count: Int, icon: @Composable () -> Unit, name: String, date: String, onRestore: () -> Unit) {
    val row = @Composable {
        ListItem(
            leadingContent = icon,
            supportingContent = { Text(stringResource(R.string.trash_deleted_on, date)) },
            trailingContent = { TextButton(onClick = onRestore) { Text(stringResource(R.string.trash_restore)) } },
        ) { Text(name, maxLines = 1) }
    }
    if (wallet) PanelRow(index, count, 68.dp, content = row) else row()
}
