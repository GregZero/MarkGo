package com.gregzero.markgo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Categories
import com.gregzero.markgo.core.CategoryEntry
import com.gregzero.markgo.core.CategoryKind
import com.gregzero.markgo.core.CategoryOrder
import com.gregzero.markgo.core.CategorySort
import com.gregzero.markgo.core.Display
import com.gregzero.markgo.core.MarkGoFolder
import com.gregzero.markgo.core.Snapshot

/** Actions sur les catégories : chacune reçoit le dossier et les données relues au moment d'écrire. */
typealias CategoryEdit = ((MarkGoFolder, Snapshot) -> Unit) -> Unit

/** Ce que l'utilisateur est en train de faire sur une catégorie. */
private sealed interface CategoryDialog {
    data class Add(val kind: String) : CategoryDialog
    data class Rename(val entry: CategoryEntry) : CategoryDialog
    data class Merge(val entry: CategoryEntry) : CategoryDialog
    data class Links(val entry: CategoryEntry) : CategoryDialog
    data class Delete(val entry: CategoryEntry) : CategoryDialog
}

/**
 * Réglages › Catégories (0.6.11) : types de magasin et rayons ; renommer, fusionner, réordonner, supprimer, et pour un
 * rayon, les types de magasin où on le trouve.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(snapshot: Snapshot, readOnly: Boolean, onBack: () -> Unit, onSort: (String, CategorySort) -> Unit = { _, _ -> }, onEdit: CategoryEdit) {
    var dialog by remember { mutableStateOf<CategoryDialog?>(null) }
    val types = Categories.list(snapshot, CategoryKind.STORE_TYPE)
    val aisles = Categories.list(snapshot, CategoryKind.AISLE)
    val typeUses = Categories.used(snapshot, CategoryKind.STORE_TYPE)
    val aisleUses = Categories.used(snapshot, CategoryKind.AISLE)
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.categories_title)) }, navigationIcon = { BackButton(onBack) })
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Text(
                    stringResource(R.string.categories_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = edge, vertical = 8.dp),
                )
            }
            section(R.string.categories_store_types, types, typeUses, snapshot.categoryOrder, readOnly, onSort, onEdit) { dialog = it }
            section(R.string.categories_aisles, aisles, aisleUses, snapshot.categoryOrder, readOnly, onSort, onEdit) { dialog = it }
        }
    }

    when (val d = dialog) {
        null -> {}
        is CategoryDialog.Add -> NameDialog(stringResource(if (d.kind == CategoryKind.AISLE) R.string.category_new_title else R.string.type_new_title), "", { dialog = null }) { name ->
            dialog = null
            onEdit { f, s -> Categories.create(f, s, d.kind, name) }
        }
        is CategoryDialog.Rename -> NameDialog(stringResource(R.string.category_rename), d.entry.name, { dialog = null }) { name ->
            dialog = null
            onEdit { f, s -> Categories.rename(f, s, d.entry.kind, d.entry.name, name) }
        }
        is CategoryDialog.Merge -> {
            val others = (if (d.entry.kind == CategoryKind.AISLE) aisles else types).filter { it.name != d.entry.name }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(stringResource(R.string.category_merge_title, d.entry.name)) },
                text = {
                    Column {
                        Text(stringResource(R.string.category_merge_hint, d.entry.name), style = MaterialTheme.typography.bodySmall)
                        others.forEach { o ->
                            Text(
                                o.name,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    dialog = null
                                    onEdit { f, s -> Categories.merge(f, s, d.entry.kind, d.entry.name, o.name) }
                                }.padding(vertical = 12.dp),
                            )
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        is CategoryDialog.Links -> {
            var chosen by remember(d) { mutableStateOf(d.entry.storeTypes.toSet()) }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(stringResource(R.string.category_links_title, d.entry.name)) },
                text = {
                    Column {
                        if (types.isEmpty()) Text(stringResource(R.string.categories_empty))
                        types.forEach { t ->
                            Row(
                                Modifier.fillMaxWidth().clickable { chosen = if (t.name in chosen) chosen - t.name else chosen + t.name },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = t.name in chosen, onCheckedChange = { chosen = if (it) chosen + t.name else chosen - t.name })
                                Text(t.name)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        dialog = null
                        val ordered = types.map { it.name }.filter { it in chosen }
                        onEdit { f, s -> Categories.setStoreTypes(f, s, d.entry.name, ordered) }
                    }) { IconRes(R.drawable.ic_save, stringResource(R.string.save)) }
                },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        is CategoryDialog.Delete -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.category_delete_title, d.entry.name)) },
            text = { Text(
                    if (d.entry.kind == CategoryKind.AISLE) stringResource(R.string.category_delete_aisle, com.gregzero.markgo.core.AISLE_TO_COMPLETE) else stringResource(R.string.category_delete_text),
                ) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    onEdit { f, s -> Categories.delete(f, s, d.entry.kind, d.entry.name) }
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun LazyListScope.section(
    title: Int,
    entries: List<CategoryEntry>,
    uses: Map<String, Int>,
    order: CategoryOrder,
    readOnly: Boolean,
    onSort: (String, CategorySort) -> Unit,
    onEdit: CategoryEdit,
    onDialog: (CategoryDialog) -> Unit,
) {
    val kind = if (title == R.string.categories_aisles) CategoryKind.AISLE else CategoryKind.STORE_TYPE
    val sort = order.sort(kind)
    // Ordre au choix (0.7.3, demande de Greg) ; les flèches n'ont de sens que dans l'ordre manuel, qui est gardé.
    val sortable = entries.size > 1
    item(key = "h:$kind") { GroupHeader(stringResource(title), attached = !sortable) }
    if (sortable) item(key = "s:$kind") {
        // Liste de choix plutôt que des boutons (0.7.4, demande de Greg).
        Row(
            Modifier.fillMaxWidth().padding(start = edge, end = edge, top = 4.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.category_sort_by), style = MaterialTheme.typography.bodyMedium)
            Dropdown(null, sort, CategorySort.entries.map { it to stringResource(it.label) }, { onSort(kind, it) }, Modifier.weight(1f), compact = true)
        }
    }
    if (entries.isEmpty()) item(key = "e:$kind") {
        Text(stringResource(R.string.categories_empty), modifier = Modifier.padding(horizontal = edge, vertical = 8.dp))
    }
    itemsIndexed(entries, key = { _, e -> "$kind:${e.name}" }) { i, e ->
        var menu by remember { mutableStateOf(false) }
        CategoryPanelRow(i, entries.size, headed = !sortable) {
        Row(Modifier.fillMaxWidth().padding(start = edge, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(e.name, style = MaterialTheme.typography.bodyLarge)
                val n = uses[e.name] ?: 0
                val detail = listOfNotNull(
                    pluralStringResource(R.plurals.count_uses, n, n),
                    (order.purchases[kind].orEmpty()[e.name] ?: 0).takeIf { sort == CategorySort.USED }?.let { pluralStringResource(R.plurals.count_purchases, it, it) },
                    e.stored?.value?.updatedAt?.takeIf { sort == CategorySort.MODIFIED }?.let { Display.ago(it) },
                    e.storeTypes.joinToString(", ").takeIf { kind == CategoryKind.AISLE && it.isNotEmpty() },
                ).joinToString(" · ")
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!readOnly && sort == CategorySort.MANUAL) {
                IconButton(onClick = { onEdit { f, s -> Categories.move(f, s, kind, e.name, -1) } }, enabled = i > 0) {
                    Text("▲", color = if (i > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant)
                }
                IconButton(onClick = { onEdit { f, s -> Categories.move(f, s, kind, e.name, 1) } }, enabled = i < entries.size - 1) {
                    Text("▼", color = if (i < entries.size - 1) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant)
                }
            }
            if (!readOnly) {
                Box {
                    IconButton(onClick = { menu = true }) { IconRes(R.drawable.ic_more, stringResource(R.string.action_more)) }
                    FramedMenu(expanded = menu, onDismiss = { menu = false }) {
                        // Rayon « À compléter » protégé (0.6.17, demande de Greg) : ni renommé, ni fusionné, ni supprimé.
                        val locked = kind == CategoryKind.AISLE && e.name == com.gregzero.markgo.core.AISLE_TO_COMPLETE
                        if (!locked) DropdownMenuItem(text = { Text(stringResource(R.string.category_rename)) }, onClick = { menu = false; onDialog(CategoryDialog.Rename(e)) })
                        if (entries.size > 1 && !locked) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.category_merge)) }, onClick = { menu = false; onDialog(CategoryDialog.Merge(e)) })
                        }
                        if (kind == CategoryKind.AISLE) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.category_links)) }, onClick = { menu = false; onDialog(CategoryDialog.Links(e)) })
                        }
                        if (!locked) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                                onClick = { menu = false; onDialog(CategoryDialog.Delete(e)) },
                            )
                        }
                    }
                }
            }
        }
        if (!wallet) HorizontalDivider(Modifier.padding(start = 16.dp))
        }
    }
    if (!readOnly) item(key = "a:$kind") {
        TextButton(onClick = { onDialog(CategoryDialog.Add(kind)) }, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(stringResource(R.string.category_add))
        }
    }
}

private val CategorySort.label: Int
    get() = when (this) {
        CategorySort.MANUAL -> R.string.category_sort_manual
        CategorySort.NAME -> R.string.category_sort_name
        CategorySort.MODIFIED -> R.string.category_sort_modified
        CategorySort.USED -> R.string.category_sort_used
    }

/** Ligne d'une catégorie, dans un pavé en Portefeuille. */
@Composable
private fun CategoryPanelRow(index: Int, count: Int, headed: Boolean, content: @Composable () -> Unit) {
    if (wallet) PanelRow(index, count, 16.dp, headed = headed, content = content) else Column { content() }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        },
        confirmButton = { TextButton(onClick = { onOk(name.trim()) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
