package com.gregzero.markgo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Barcode
import com.gregzero.markgo.core.History
import com.gregzero.markgo.core.Histories
import com.gregzero.markgo.core.ListItem as MarkGoItem
import com.gregzero.markgo.core.MarkGoFolder
import com.gregzero.markgo.core.PhotoSlot
import com.gregzero.markgo.core.Product
import com.gregzero.markgo.core.ShoppingList
import com.gregzero.markgo.core.Snapshot
import com.gregzero.markgo.core.Store
import com.gregzero.markgo.core.Stored
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Actions de l'écran d'une liste. */
class ListActions(
    val onBack: () -> Unit,
    val onAdd: (Product?, String?, Double?) -> Unit,
    /** Code-barres saisi à la main, inconnu du catalogue : créer l'article. */
    val onUnknownBarcode: (Barcode) -> Unit,
    val onCheck: (String, Boolean) -> Unit,
    val onSaveItem: (MarkGoItem, Stored<MarkGoItem>) -> Unit,
    val onDeleteItem: (Stored<MarkGoItem>) -> Unit,
    val onOpenProduct: (String) -> Unit,
    val onAddToCatalogue: (Stored<MarkGoItem>) -> Unit,
    /** Fiche courte d'un nouvel article : nom, marque, rayon, quantité ; ajouté à la liste. */
    val onCreateProduct: (String, String?, String?, Double?) -> Unit,
    val onScanned: (Barcode) -> Unit,
    val onSaveList: (String, String?) -> Unit,
    val onArchive: (Boolean) -> Unit,
    val onCopy: (String) -> Unit,
    val onDelete: () -> Unit,
    /** Mise en page de « Parcourir », réglage commun (0.6.7). */
    val layout: BrowseLayout = BrowseLayout.ROWS,
    val onSetLayout: (BrowseLayout) -> Unit = {},
)

/** Quantité affichée : « 2 », « 1,5 kg ». */
fun quantityText(quantity: Double?, unit: String?): String? {
    if (quantity == null && unit == null) return null
    val q = quantity ?: 1.0
    val number = if (q % 1.0 == 0.0) q.toLong().toString() else q.toString().replace('.', ',')
    return listOfNotNull(number, unit).joinToString(" ")
}

fun parseQuantity(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }

private val BARCODE_RE = Regex("^\\d{8,14}$")

/**
 * Une liste de courses (DATA_FORMAT.md § 4.4, § 4.5) : articles à prendre groupés par rayon, puis le panier.
 * Ajout depuis le catalogue ou en texte libre, suggestions « À racheter », scan en magasin pour cocher.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(
    folder: com.gregzero.markgo.core.ListFolder,
    snapshot: Snapshot,
    history: History,
    readOnly: Boolean,
    stores: List<Store>,
    loadPhoto: PhotoLoader,
    actions: ListActions,
) {
    val list = folder.list.value
    val editable = !readOnly && !list.archived
    val items = snapshot.listItems(list.id)
    val todo = items.filter { !it.checked }
    val done = items.filter { it.checked }
    var menu by remember { mutableStateOf(false) }
    var scanning by rememberSaveable { mutableStateOf(false) }
    var editList by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    // Photo d'article affichée en grand : (chemin, nom de l'article).
    var viewing by remember { mutableStateOf<Pair<String, String>?>(null) }

    if (scanning) {
        ScanScreen(onResult = { scanning = false; actions.onScanned(it) }, onCancel = { scanning = false })
        return
    }

    fun category(item: MarkGoItem) = snapshot.product(item.productId)?.category.orEmpty()
    val groups = todo.sortedWith(compareBy<MarkGoItem> { category(it).isEmpty() }.thenBy { category(it).lowercase() })
        .groupBy { category(it) }
    // Calculées une fois par relecture du dossier, pas à chaque recomposition (saisie, menus…).
    val suggestions = remember(snapshot, history, list.id, editable) {
        if (editable) Histories.suggestions(snapshot, history, Instant.now(), list.id).take(8) else emptyList()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(list.name, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) { IconRes(R.drawable.ic_back, stringResource(R.string.action_back)) }
                },
                actions = {
                    if (editable) {
                        IconButton(onClick = { scanning = true }) { IconRes(R.drawable.ic_scan, stringResource(R.string.list_scan)) }
                    }
                    if (!readOnly) {
                        Box {
                            IconButton(onClick = { menu = true }) { IconRes(R.drawable.ic_more, stringResource(R.string.action_more)) }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.list_edit)) }, onClick = { menu = false; editList = true })
                                DropdownMenuItem(text = { Text(stringResource(R.string.list_copy)) }, onClick = {
                                    menu = false
                                    val base = list.name.replace(Regex(" \\(\\d+ \\S+\\)$"), "")
                                    val day = DateTimeFormatter.ofPattern("d MMMM", Locale.FRANCE).format(java.time.LocalDate.now())
                                    actions.onCopy("$base ($day)")
                                })
                                DropdownMenuItem(
                                    text = { Text(stringResource(if (list.archived) R.string.list_unarchive else R.string.list_archive)) },
                                    onClick = { menu = false; actions.onArchive(!list.archived) },
                                )
                                DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = { menu = false; confirmDelete = true })
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding(),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            item {
                val store = snapshot.store(list.storeId)?.name
                val archived = if (list.archived) stringResource(R.string.list_archived_label) else null
                Text(
                    listOfNotNull(store, archived, stringResource(R.string.list_progress, done.size, items.size)).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (editable) {
                item {
                    val inList = todo.mapNotNull { i -> i.productId?.let { pid -> folder.items[i.id]?.let { pid to it } } }.toMap()
                    AddItemRow(snapshot, list.name, actions, inList, loadPhoto)
                }
            }
            if (suggestions.isNotEmpty()) {
                item {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.list_suggestions), style = MaterialTheme.typography.labelLarge)
                        suggestions.forEach { s ->
                            AssistChip(onClick = { actions.onAdd(s.product, null, null) }, label = { Text("+ " + s.product.name) })
                        }
                    }
                }
            }
            if (items.isEmpty()) {
                item {
                    Text(stringResource(R.string.list_empty_add), modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            groups.forEach { (category, group) ->
                item(key = "g:$category") { GroupHeader(category.ifEmpty { stringResource(R.string.list_other) }) }
                items(group, key = { it.id }) { item ->
                    ItemRow(snapshot, item, !readOnly, loadPhoto, onCheck = { actions.onCheck(item.id, it) }, onClick = { if (!readOnly) editing = item.id }, onPhoto = { viewing = it })
                }
            }
            if (done.isNotEmpty()) {
                item(key = "done") { GroupHeader(stringResource(R.string.list_basket, done.size)) }
                items(done, key = { it.id }) { item ->
                    ItemRow(snapshot, item, !readOnly, loadPhoto, onCheck = { actions.onCheck(item.id, it) }, onClick = { if (!readOnly) editing = item.id }, onPhoto = { viewing = it })
                }
            }
        }
    }

    viewing?.let { (photo, name) -> PhotoViewer(photo, loadPhoto, name, onDismiss = { viewing = null }) }
    editing?.let { id ->
        val stored = folder.items[id]
        if (stored == null) editing = null else ItemDialog(snapshot, stored, actions, onDismiss = { editing = null })
    }
    if (editList) {
        ListEditDialog(folder.list.value, stores, onDismiss = { editList = false }) { name, storeId ->
            editList = false
            actions.onSaveList(name, storeId)
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.list_delete_title)) },
            text = { Text(stringResource(R.string.list_delete_text, list.name)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; actions.onDelete() }) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}


@Composable
private fun ItemRow(
    snapshot: Snapshot,
    item: MarkGoItem,
    enabled: Boolean,
    loadPhoto: PhotoLoader,
    onCheck: (Boolean) -> Unit,
    onClick: () -> Unit,
    onPhoto: (Pair<String, String>) -> Unit,
) {
    val product = snapshot.product(item.productId)
    val photo = product?.let { snapshot.photo(MarkGoFolder.PRODUCTS, it.id, PhotoSlot.PHOTO) }
    val detail = listOfNotNull(product?.brand, quantityText(item.quantity, item.unit), item.notes).joinToString(" · ")
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Checkbox(checked = item.checked, onCheckedChange = onCheck, enabled = enabled) },
        trailingContent = if (photo != null && product != null) {
            {
                Box(Modifier.clickable { onPhoto(photo to product.name) }.padding(4.dp)) {
                    EntityIcon(IconShape.Product, product.name, null, null, null, photo, loadPhoto, height = 40.dp)
                }
            }
        } else null,
        supportingContent = if (detail.isNotEmpty()) {
            { Text(detail) }
        } else null,
    ) {
        Text(
            snapshot.itemName(item),
            textDecoration = if (item.checked) TextDecoration.LineThrough else null,
            color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
    HorizontalDivider(Modifier.padding(start = 72.dp))
}

/** Saisie d'un article : nom (catalogue proposé pendant la frappe), code-barres ou texte libre, et quantité. */
@Composable
private fun AddItemRow(snapshot: Snapshot, listName: String, actions: ListActions, inList: Map<String, Stored<MarkGoItem>>, loadPhoto: PhotoLoader) {
    var text by rememberSaveable { mutableStateOf("") }
    var browsing by rememberSaveable { mutableStateOf(false) }
    var qty by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf<String?>(null) }
    val products = snapshot.activeProducts().sortedBy { it.name.lowercase() }
    val query = text.trim().lowercase()
    val matches = if (query.isEmpty()) emptyList() else products.filter { query in it.name.lowercase() }.take(5)

    fun submit() {
        val value = text.trim()
        if (value.isEmpty()) return
        val product = snapshot.productByBarcode(value) ?: products.firstOrNull { it.name.equals(value, ignoreCase = true) }
        if (product == null && BARCODE_RE.matches(value)) {
            actions.onUnknownBarcode(Barcode(value, if (value.length == 8) "EAN_8" else "EAN_13"))
        } else {
            actions.onAdd(product, value, parseQuantity(qty))
        }
        text = ""
        qty = ""
    }

    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.list_add_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = qty,
                onValueChange = { qty = it },
                label = { Text(stringResource(R.string.list_qty)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.width(72.dp),
            )
        }
        Row(Modifier.align(Alignment.End).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Parcourir le catalogue par rayon (0.5.3).
            OutlinedButton(onClick = { browsing = true }) { Text(stringResource(R.string.browse_action)) }
            FilledTonalButton(onClick = ::submit, enabled = text.isNotBlank()) {
                Text(stringResource(R.string.list_add))
            }
        }
        if (browsing) {
            BrowseDialog(
                snapshot, listName, inList, loadPhoto,
                onAdd = { actions.onAdd(it, null, null) },
                onSaveItem = actions.onSaveItem,
                onRemoveItem = actions.onDeleteItem,
                layout = actions.layout,
                onLayout = actions.onSetLayout,
                onDismiss = { browsing = false },
            )
        }
        val typed = text.trim()
        // Aucun article ne porte ce nom : on propose de le créer (0.5.1).
        if (typed.isNotEmpty() && !BARCODE_RE.matches(typed) && products.none { it.name.equals(typed, ignoreCase = true) }) {
            ListItem(
                modifier = Modifier.clickable { creating = typed },
                headlineContent = { Text(stringResource(R.string.list_create_product, typed), color = MaterialTheme.colorScheme.primary) },
            )
        }
        matches.filter { !it.name.equals(text.trim(), ignoreCase = true) }.forEach { p ->
            val category = p.category
            ListItem(
                modifier = Modifier.clickable {
                    actions.onAdd(p, null, parseQuantity(qty))
                    text = ""
                    qty = ""
                },
                headlineContent = { Text(p.name) },
                supportingContent = if (category != null) {
                    { Text(category) }
                } else null,
            )
        }
    }
    creating?.let { name ->
        val categories = products.mapNotNull { it.category }.distinct().sortedBy { it.lowercase() }
        QuickProductDialog(name, categories, onDismiss = { creating = null }) { n, brand, category ->
            creating = null
            actions.onCreateProduct(n, brand, category, parseQuantity(qty))
            text = ""
            qty = ""
        }
    }
}

/** Fiche courte d'un nouvel article, créé depuis une liste. */
@Composable
private fun QuickProductDialog(initial: String, categories: List<String>, onDismiss: () -> Unit, onCreate: (String, String?, String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    var brand by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.product_new_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.product_name)) }, singleLine = true)
                OutlinedTextField(value = brand, onValueChange = { brand = it }, label = { Text(stringResource(R.string.product_brand)) }, singleLine = true)
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text(stringResource(R.string.product_category)) }, singleLine = true)
                val others = categories.filter { it != category.trim() }
                if (others.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        others.forEach { c -> AssistChip(onClick = { category = c }, label = { Text(c) }) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name.trim(), brand.clean(), category.clean()) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.list_create_and_add))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** « Ajouter à une liste » : [lists] déjà triées, la dernière utilisée en premier. */
@Composable
fun AddToListDialog(product: Product, lists: List<ShoppingList>, lastListId: String?, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_to_list_title, product.name)) },
        text = {
            Column {
                if (lists.isEmpty()) Text(stringResource(R.string.add_to_list_none))
                lists.forEach { l ->
                    ListItem(
                        modifier = Modifier.clickable { onPick(l.id) },
                        leadingContent = { OutlineIcon(IconShape.List, l.name, null, height = 28.dp) },
                        supportingContent = if (l.id == lastListId) {
                            { Text(stringResource(R.string.add_to_list_last)) }
                        } else null,
                        headlineContent = { Text(l.name) },
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Modification d'un article de la liste : quantité, unité, précision ; retrait. */
@Composable
private fun ItemDialog(snapshot: Snapshot, stored: Stored<MarkGoItem>, actions: ListActions, onDismiss: () -> Unit) {
    val item = stored.value
    val product = snapshot.product(item.productId)
    var name by rememberSaveable(item.id) { mutableStateOf(item.name ?: "") }
    var qty by rememberSaveable(item.id) { mutableStateOf(item.quantity?.let { quantityText(it, null) } ?: "") }
    var unit by rememberSaveable(item.id) { mutableStateOf(item.unit ?: "") }
    var notes by rememberSaveable(item.id) { mutableStateOf(item.notes ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(snapshot.itemName(item)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (product == null) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.product_name)) }, singleLine = true)
                    TextButton(onClick = { onDismiss(); actions.onAddToCatalogue(stored) }) { Text(stringResource(R.string.list_add_to_catalogue)) }
                } else {
                    TextButton(onClick = { onDismiss(); actions.onOpenProduct(product.id) }) { Text(stringResource(R.string.list_open_product)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qty, onValueChange = { qty = it }, label = { Text(stringResource(R.string.list_qty)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text(stringResource(R.string.list_unit)) }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text(stringResource(R.string.list_item_notes)) }, singleLine = true)
                TextButton(onClick = { onDismiss(); actions.onDeleteItem(stored) }) {
                    Text(stringResource(R.string.list_remove_item), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                actions.onSaveItem(
                    item.copy(
                        name = if (product == null) name.clean() ?: item.name else item.name,
                        quantity = parseQuantity(qty),
                        unit = unit.clean(),
                        notes = notes.clean(),
                    ),
                    stored,
                )
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Création ([list] nulle) ou modification du nom et du magasin d'une liste. */
@Composable
fun ListEditDialog(list: ShoppingList?, stores: List<Store>, onDismiss: () -> Unit, onSave: (String, String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf(list?.name ?: "") }
    var storeId by rememberSaveable { mutableStateOf(list?.storeId) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (list == null) R.string.list_new_title else R.string.list_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.list_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                Picker(
                    label = stringResource(R.string.card_store),
                    selected = stores.firstOrNull { it.id == storeId }?.name ?: stringResource(R.string.edit_no_store),
                    options = listOf<Pair<String?, String>>(null to stringResource(R.string.edit_no_store)) + stores.map { it.id to it.name },
                    onSelect = { storeId = it },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, storeId) }, enabled = name.isNotBlank()) {
                Text(stringResource(if (list == null) R.string.create else R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Historique des achats (DATA_FORMAT.md § 8), du plus récent au plus ancien, par jour. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(snapshot: Snapshot, history: History, onBack: () -> Unit) {
    val format = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRANCE)
    val byDay = history.purchases.asReversed().take(200).groupBy { format.format(it.at.atZone(ZoneId.systemDefault())) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.history_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { IconRes(R.drawable.ic_back, stringResource(R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text(
                    stringResource(R.string.history_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            if (byDay.isEmpty()) {
                item { Text(stringResource(R.string.history_empty), modifier = Modifier.fillMaxWidth().padding(32.dp)) }
            }
            byDay.forEach { (day, purchases) ->
                item(key = "d:$day") { GroupHeader(day) }
                items(purchases, key = { it.id }) { p ->
                    val name = snapshot.product(p.productId)?.name ?: p.name ?: "?"
                    val detail = listOfNotNull(quantityText(p.quantity, null), snapshot.store(p.storeId)?.name).joinToString(" · ")
                    ListItem(
                        headlineContent = { Text(name) },
                        supportingContent = if (detail.isNotEmpty()) {
                            { Text(detail) }
                        } else null,
                    )
                }
            }
        }
    }
}
