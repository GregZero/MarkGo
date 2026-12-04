package com.gregzero.markgo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.MarkGoFolder
import com.gregzero.markgo.core.PhotoSlot
import com.gregzero.markgo.core.Product
import com.gregzero.markgo.core.Snapshot

/*
 * Parcourir le catalogue par rayon (0.5.3), dans l'onglet Articles et depuis une liste. Même règle que la page web :
 * rayon null = tous, "" = sans rayon ; rayons dans l'ordre alphabétique, « Sans rayon » à la fin.
 */

/** Articles qui correspondent au texte [query] (cherché dans [text]) et au rayon [category]. */
internal fun filterProducts(all: List<Product>, query: String, category: String?, text: (Product) -> String): List<Product> {
    val q = query.trim().lowercase()
    return all.filter { p ->
        (category == null || (p.category ?: "") == category) && (q.isEmpty() || text(p).lowercase().contains(q))
    }
}

/** Articles groupés par rayon. */
internal fun groupByCategory(products: List<Product>): List<Pair<String, List<Product>>> =
    products.groupBy { it.category ?: "" }.toList()
        .sortedWith(compareBy<Pair<String, List<Product>>> { it.first.isEmpty() }.thenBy { it.first.lowercase() })

/** Puces des rayons : « Tous », chaque rayon avec son nombre d'articles, « Sans rayon ». */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CategoryChips(all: List<Product>, selected: String?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
    val counts = all.groupingBy { it.category ?: "" }.eachCount()
    val options = buildList<Pair<String?, String>> {
        add(null to stringResource(R.string.category_all, all.size))
        counts.keys.filter { it.isNotEmpty() }.sortedBy { it.lowercase() }.forEach { add(it to "$it (${counts[it]})") }
        counts[""]?.let { add("" to stringResource(R.string.category_none_count, it)) }
    }
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(label) })
        }
    }
}

/** Parcourir le catalogue et ajouter des articles à une liste ; reste ouvert pour en ajouter plusieurs. */
@Composable
internal fun BrowseDialog(
    snapshot: Snapshot,
    /** Articles déjà dans la liste, pas encore cochés. */
    inList: Set<String>,
    loadPhoto: PhotoLoader,
    onAdd: (Product) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    val all = snapshot.activeProducts().sortedBy { it.name.lowercase() }
    if (category != null && all.none { (it.category ?: "") == category }) category = null
    val products = filterProducts(all, query, category) { "${it.name} ${it.brand.orEmpty()} ${it.notes.orEmpty()}" }
    val groups = if (category == null) groupByCategory(products) else listOf(category!! to products)
    val noCategory = stringResource(R.string.category_none)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.browse_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.browse_filter)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                CategoryChips(all, category, { category = it }, Modifier.padding(vertical = 8.dp))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    if (products.isEmpty()) {
                        item { Text(stringResource(if (all.isEmpty()) R.string.products_empty else R.string.products_no_match)) }
                    }
                    groups.forEach { (c, group) ->
                        if (category == null) {
                            item(key = "h:$c") { GroupHeader(c.ifEmpty { noCategory }) }
                        }
                        items(group, key = { it.id }) { p ->
                            val added = p.id in inList
                            ListItem(
                                modifier = Modifier.alpha(if (added) 0.6f else 1f).clickable(enabled = !added) { onAdd(p) },
                                leadingContent = {
                                    EntityIcon(
                                        IconShape.Product, p.name, null, null, null,
                                        snapshot.photo(MarkGoFolder.PRODUCTS, p.id, PhotoSlot.PHOTO), loadPhoto, height = 32.dp,
                                    )
                                },
                                headlineContent = { Text(p.name) },
                                supportingContent = listOfNotNull(p.brand, p.defaultUnit).joinToString(" · ").takeIf { it.isNotEmpty() }?.let { { Text(it) } },
                                trailingContent = {
                                    Text(
                                        stringResource(if (added) R.string.browse_in_list else R.string.browse_add),
                                        color = if (added) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.browse_done)) } },
    )
}

@Composable
internal fun GroupHeader(text: String) {
    Text(
        text.uppercase(java.util.Locale.FRANCE),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}
