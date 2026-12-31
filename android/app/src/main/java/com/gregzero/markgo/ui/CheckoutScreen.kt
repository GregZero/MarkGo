package com.gregzero.markgo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Checkout
import com.gregzero.markgo.core.CheckoutItem
import com.gregzero.markgo.core.MarkGoFolder
import com.gregzero.markgo.core.PhotoSlot as Slot
import com.gregzero.markgo.core.Snapshot
import com.gregzero.markgo.core.Store
import com.gregzero.markgo.core.Stored
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Passage en caisse et historique des courses (0.6.15, DATA_FORMAT.md § 4.7). Les listes sont indépendantes des
 * magasins : le magasin est demandé en caisse. Seuls les articles cochés partent dans l'historique ; les autres restent.
 */

// Date et heure du passage (heure ajoutée en 0.6.17, demande de Greg).
private val DAY_FORMAT = DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH'h'mm", Locale.FRANCE)
private val SETTLED_FORMAT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.FRANCE)
private val MONTH_FORMAT = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRANCE)

/** Montant en euros : « 34,75 € ». */
fun euros(value: Double): String = String.format(Locale.FRANCE, "%.2f €", value)

/** Montant saisi (« 34,75 », « 34.75 € »), null si vide ou invalide. */
fun parseEuros(text: String): Double? = text.replace("€", "").replace(" ", "").replace(',', '.').trim().toDoubleOrNull()?.takeIf { it >= 0 }

internal fun ticketDay(at: Instant) = day(at)

private fun day(at: Instant) = DAY_FORMAT.format(at.atZone(ZoneId.systemDefault())).replaceFirstChar { it.uppercase() }

/** Magasin proposé en caisse : celui du dernier passage pour cette liste. */
fun proposedStore(snapshot: Snapshot, listId: String): String? =
    snapshot.activeCheckouts().firstOrNull { it.listId == listId && snapshot.store(it.storeId) != null }?.storeId

/** Fenêtre « Passer en caisse » : magasin, total, articles hors liste, photo du ticket. */
@Composable
fun CheckoutDialog(
    snapshot: Snapshot,
    listId: String,
    /** Articles cochés, qui partiront dans l'historique. */
    taken: List<String>,
    stores: List<Store>,
    loadPhoto: PhotoLoader,
    onAddTicket: PhotoInput,
    onDismiss: () -> Unit,
    onCreateStore: ((String) -> String)? = null,
    /** Saisie en cours, gardée par l'écran de la liste pendant que la carte de fidélité est affichée (0.6.21). */
    draft: CheckoutDraft = remember { CheckoutDraft(proposedStore(snapshot, listId)) },
    /** Afficher la carte de fidélité du magasin choisi ; on revient ensuite à cette fenêtre (0.6.21, demande de Greg). */
    onShowCard: ((com.gregzero.markgo.core.Card) -> Unit)? = null,
    onConfirm: (storeId: String?, total: Double?, otherItems: Boolean, ticket: String?) -> Unit,
) {
    var storeId by draft::storeId
    var total by draft::total
    var otherItems by draft::otherItems
    var ticket by draft::ticket
    val card = storeId?.let { s -> snapshot.activeCards().filter { it.storeId == s }.sortedBy { !it.favorite }.firstOrNull() }
    AlertDialog(
        onDismissRequest = onDismiss,
        // Ne se ferme plus en touchant à côté (0.6.21, demande de Greg) : seulement par la croix.
        properties = androidx.compose.ui.window.DialogProperties(dismissOnClickOutside = false),
        // Titre centré, puis seulement le nombre d'articles (0.6.22, demande de Greg).
        title = { Text(stringResource(R.string.checkout_title), textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (taken.isEmpty()) stringResource(R.string.checkout_nothing_checked)
                    else pluralStringResource(R.plurals.checkout_items, taken.size, taken.size),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { StorePicker(stores, storeId, null, { storeId = it }, onCreateStore) }
                    // Carte de fidélité du magasin choisi, pour la présenter en caisse.
                    if (card != null && onShowCard != null) {
                        IconButton(onClick = { onShowCard(card) }) {
                            EntityIcon(
                                IconShape.Card, card.name, card.color, card.textColor, card.iconText,
                                snapshot.photo(MarkGoFolder.CARDS, card.id, Slot.ICON), loadPhoto, height = 28.dp, bgColor = card.bgColor,
                            )
                        }
                    } else if (storeId == null) {
                        // Pas encore d'enseigne : une carte grisée avec « ? » (0.7.3, demande de Greg).
                        val hint = stringResource(R.string.checkout_card_unknown)
                        IconButton(onClick = {}, enabled = false, modifier = Modifier.semantics { contentDescription = hint }) {
                            Box(Modifier.alpha(0.5f)) { OutlineIcon(IconShape.Card, "?", null, height = 28.dp) }
                        }
                    }
                }
                OutlinedTextField(
                    value = total,
                    onValueChange = { total = it },
                    label = { Text(stringResource(R.string.checkout_total)) },
                    suffix = { Text("€") },
                    singleLine = true,
                    textStyle = androidx.compose.material3.LocalTextStyle.current.numbers(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth().clickable { otherItems = !otherItems }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = otherItems, onCheckedChange = { otherItems = it })
                    Text(stringResource(R.string.checkout_other_items), style = MaterialTheme.typography.bodyMedium)
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    // En caisse, on est pressé et le ticket est sous les yeux : directement l'appareil photo (0.6.22).
                    PhotoSlot(stringResource(R.string.checkout_ticket), ticket, loadPhoto, onAddTicket, Modifier.width(120.dp), aspect = 0.6f, whole = true, cameraOnly = true) { ticket = it }
                }
            }
        },
        // Boutons ronds (0.6.21, demande de Greg) : croix rouge à gauche pour annuler, coche couleur d'accent à droite
        // pour valider (0.6.22).
        confirmButton = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                androidx.compose.material3.OutlinedIconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(if (wallet) 54.dp else 48.dp),
                    shape = dotShape,
                    border = androidx.compose.foundation.BorderStroke(2.dp, alertColor()),
                ) { IconRes(R.drawable.ic_close, stringResource(R.string.cancel), alertColor()) }
                androidx.compose.material3.FilledIconButton(onClick = { onConfirm(storeId, parseEuros(total), otherItems, ticket) }, modifier = Modifier.size(if (wallet) 54.dp else 48.dp), shape = dotShape) {
                    IconRes(R.drawable.ic_check, stringResource(R.string.checkout_confirm))
                }
            }
        },
    )
}

/** Saisie de « Passer en caisse » (magasin, total, articles hors liste, ticket), gardée hors de la fenêtre (0.6.21). */
class CheckoutDraft(storeId: String?) {
    var storeId by mutableStateOf(storeId)
    var total by mutableStateOf("")
    var otherItems by mutableStateOf(false)
    var ticket by mutableStateOf<String?>(null)
}

/**
 * Onglet Achats (0.6.24, avant sous-onglet Historique de l'onglet Listes), selon l'affichage choisi (0.6.16, l'icône ne faisait rien) : Lignes et
 * Grille par mois avec le total du mois, Groupes par magasin (« Sans magasin » à la fin), avec le total de chacun.
 */
internal fun LazyListScope.checkoutHistory(
    snapshot: Snapshot,
    query: String,
    style: EntriesStyle,
    itemsLabel: (Int) -> String,
    ticketLabel: String,
    settledLabel: String,
    noStore: String,
    onOpen: (String) -> Unit,
) {
    val q = query.trim().lowercase()
    val all = snapshot.activeCheckouts().filter { c ->
        q.isEmpty() || listOfNotNull(snapshot.store(c.storeId)?.name, c.listName, c.notes).any { it.lowercase().contains(q) } ||
            c.items.any { (snapshot.product(it.productId)?.name ?: it.name).orEmpty().lowercase().contains(q) }
    }
    if (all.isEmpty()) {
        item {
            Text(
                stringResource(if (q.isEmpty()) R.string.checkout_history_empty else R.string.products_no_match),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(32.dp),
            )
        }
        return
    }
    val byStore = style.layout == BrowseLayout.SECTIONS
    fun entry(c: Checkout): Entry {
        val store = snapshot.store(c.storeId)
        val ticket = snapshot.photo(MarkGoFolder.CHECKOUTS, c.id, Slot.TICKET)
        return Entry(
            key = c.id,
            // Portefeuille (0.7.0) : l'enseigne d'abord, la date dessous, le montant à droite.
            title = if (byStore) day(c.at) else if (style.wallet) store?.name ?: c.listName ?: noStore else listOfNotNull(day(c.at), store?.name).joinToString(" · "),
            subtitle = listOfNotNull(
                settledLabel.takeIf { c.isSettled },
                itemsLabel(c.items.size) + if (c.otherItems) " +" else "",
                c.total?.let(::euros).takeUnless { style.wallet },
                ticketLabel.takeIf { ticket != null },
                c.listName,
            ).joinToString(" · ").let { if (style.wallet && !byStore) day(c.at) + "\n" + it else it },
            aside = if (style.wallet) c.total?.let(::euros) else null,
            icon = { h ->
                if (store != null) {
                    EntityIcon(
                        IconShape.Store, store.name, store.color, store.textColor, store.iconText,
                        snapshot.photo(MarkGoFolder.STORES, store.id, Slot.ICON), style.loadPhoto, height = h, bgColor = store.bgColor,
                    )
                } else {
                    CheckoutListIcon(snapshot, c, h)
                }
            },
            // En grille, la photo du ticket s'il y en a une.
            photo = ticket ?: store?.let { snapshot.photo(MarkGoFolder.STORES, it.id, Slot.ICON) },
            badge = snapshot.badge(c.shares, c.from),
            onClick = { onOpen(c.id) },
        )
    }
    val totals = mutableMapOf<String, String>()
    fun title(name: String, group: List<Checkout>): String {
        // Seulement ce que j'ai payé, pas les tickets reçus (0.8.1).
        val sum = group.filter { it.from == null }.mapNotNull { it.total }.sum()
        if (sum > 0) totals[name] = euros(sum)
        return name
    }
    val groups = if (byStore) {
        all.groupBy { snapshot.store(it.storeId)?.name.orEmpty() }.toList()
            .sortedWith(compareBy<Pair<String, List<Checkout>>> { it.first.isEmpty() }.thenBy(com.gregzero.markgo.core.FrenchOrder) { it.first })
            .map { (name, g) -> title(name.ifEmpty { noStore }, g) to g.map(::entry) }
    } else {
        all.groupBy { MONTH_FORMAT.format(it.at.atZone(ZoneId.systemDefault())).replaceFirstChar { c -> c.uppercase() } }.toList()
            .map { (month, g) -> title(month, g) to g.map(::entry) }
    }
    entries("checkouts", groups, style, { pluralStringResource(R.plurals.count_checkouts, it, it) }, headers = true, expandAll = q.isNotEmpty(), asides = totals)
}

/** Icône de la liste d'un passage sans enseigne ; sans ses couleurs si elle n'est plus dans le dossier. */
@Composable
private fun CheckoutListIcon(snapshot: Snapshot, c: Checkout, height: androidx.compose.ui.unit.Dp) {
    val list = snapshot.lists[c.listId]?.list?.value
    if (list != null) ListIcon(list, height) else OutlineIcon(IconShape.List, c.listName ?: "?", null, height = height)
}

/** Une ligne d'historique : date, magasin ; articles, total, ticket. */
@Composable
internal fun CheckoutRow(snapshot: Snapshot, c: Checkout, loadPhoto: PhotoLoader, onClick: () -> Unit) {
    val store = snapshot.store(c.storeId)
    val badge = badge(c.shares, c.from)
    val hasTicket = snapshot.photo(MarkGoFolder.CHECKOUTS, c.id, Slot.TICKET) != null
    val detail = listOfNotNull(
        stringResource(R.string.checkout_settled_short).takeIf { c.isSettled },
        pluralStringResource(R.plurals.checkout_items, c.items.size, c.items.size) + if (c.otherItems) " +" else "",
        c.total?.let(::euros).takeUnless { wallet },
        stringResource(R.string.checkout_ticket_short).takeIf { hasTicket },
        c.listName,
    ).joinToString(" · ")
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            if (store != null) {
                EntityIcon(
                    IconShape.Store, store.name, store.color, store.textColor, store.iconText,
                    snapshot.photo(MarkGoFolder.STORES, store.id, Slot.ICON), loadPhoto, height = 36.dp, bgColor = store.bgColor,
                )
            } else {
                CheckoutListIcon(snapshot, c, 36.dp)
            }
        },
        headlineContent = { Text(listOfNotNull(day(c.at), store?.name.takeUnless { wallet }).joinToString(" · ")) },
        supportingContent = { Text(detail) },
        trailingContent = if (badge != null || (wallet && c.total != null)) ({
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                badge?.let { Avatars(it, ring = MaterialTheme.colorScheme.surface) }
                if (wallet) c.total?.let { Aside(euros(it)) }
            }
        }) else null,
    )
    if (!wallet) HorizontalDivider(Modifier.padding(start = 72.dp))
}

/**
 * Un passage en caisse, modifiable ensuite (demande de Greg) : magasin, total, articles hors liste, notes, photo du
 * ticket, et les articles achetés (quantités, retrait, ajout depuis le catalogue ou en texte libre).
 */
@Composable
fun CheckoutScreen(
    original: Stored<Checkout>,
    snapshot: Snapshot,
    stores: List<Store>,
    loadPhoto: PhotoLoader,
    onAddTicket: PhotoInput,
    browseLayout: BrowseLayout,
    onBrowseLayout: (BrowseLayout) -> Unit,
    onBack: () -> Unit,
    onSave: (Checkout, String?) -> Unit,
    onDelete: () -> Unit,
    onCreateStore: ((String) -> String)? = null,
    onSettle: (Checkout, String?) -> Unit = { _, _ -> },
    onHide: () -> Unit = {},
) {
    val c = original.value
    var storeId by rememberSaveable { mutableStateOf(c.storeId) }
    var total by rememberSaveable { mutableStateOf(c.total?.let { String.format(Locale.FRANCE, "%.2f", it) } ?: "") }
    var otherItems by rememberSaveable { mutableStateOf(c.otherItems) }
    var notes by rememberSaveable { mutableStateOf(c.notes ?: "") }
    var ticket by rememberSaveable { mutableStateOf(snapshot.photo(MarkGoFolder.CHECKOUTS, c.id, Slot.TICKET)) }
    var items by remember { mutableStateOf(c.items) }
    var shares by rememberSaveable(stateSaver = SharesSaver) { mutableStateOf(c.shares.orEmpty()) }
    var browsing by rememberSaveable { mutableStateOf(false) }
    var newItem by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    fun setQuantity(index: Int, q: Double) {
        items = if (q <= 0.0) items.filterIndexed { i, _ -> i != index }
        else items.mapIndexed { i, it -> if (i == index) it.copy(quantity = q.takeIf { v -> v != 1.0 || it.quantity != null }) else it }
    }
    fun name(item: CheckoutItem) = snapshot.product(item.productId)?.name ?: item.name ?: "?"
    fun edited() = c.copy(storeId = storeId, total = parseEuros(total), otherItems = otherItems, notes = notes.clean(), items = items, shares = shares.ifEmpty { null })
    fun save() = onSave(edited(), ticket)

    // Valeurs à l'ouverture, pour avertir en quittant sans enregistrer (0.6.16).
    val initialFields = remember { listOf<Any?>(storeId, total, otherItems, notes, ticket, items, shares) }
    val dirty = listOf<Any?>(storeId, total, otherItems, notes, ticket, items, shares) != initialFields
    val back = leaveGuard(dirty, { save() }, onBack)

    Scaffold(
        topBar = {
            DetailTopBar(
                day(c.at),
                icon = {
                    val shop = snapshot.store(storeId)
                    EntityIcon(
                        IconShape.Store, shop?.name ?: "?", shop?.color, shop?.textColor, shop?.iconText,
                        shop?.let { snapshot.photo(MarkGoFolder.STORES, it.id, Slot.ICON) }, loadPhoto, height = 40.dp, bgColor = shop?.bgColor,
                    )
                },
                actions = {
                    if (c.from == null) {
                        Box {
                            IconButton(onClick = { menu = true }) { IconRes(R.drawable.ic_more, stringResource(R.string.list_options)) }
                            FramedMenu(expanded = menu, onDismiss = { menu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = { menu = false; confirmDelete = true })
                            }
                        }
                    }
                },
            )
        },
        floatingActionButtonPosition = androidx.compose.material3.FabPosition.Center,
        floatingActionButton = { DetailButtons(back, alert = dirty, onSave = { save() }) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(start = edge, top = edge, end = edge, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SharedByHeader(c.from, c.updatedAt, R.string.share_ticket_by)
            c.listName?.let { InfoField(stringResource(R.string.checkout_list), it) }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StorePicker(stores, storeId, snapshot.store(storeId)?.name, { storeId = it }, onCreateStore)
                    OutlinedTextField(
                        value = total,
                        onValueChange = { total = it },
                        label = { Text(stringResource(R.string.checkout_total)) },
                        suffix = { Text("€") },
                        singleLine = true,
                        // Total du ticket en couleur d'accent (0.6.21, demande de Greg).
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.primary, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold).numbers(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                PhotoSlot(stringResource(R.string.checkout_ticket), ticket, loadPhoto, onAddTicket, Modifier.width(110.dp), aspect = 0.6f, whole = true) { ticket = it }
            }
            Row(Modifier.fillMaxWidth().clickable { otherItems = !otherItems }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = otherItems, onCheckedChange = { otherItems = it })
                Text(stringResource(R.string.checkout_other_items), style = MaterialTheme.typography.bodyMedium)
            }
            OutlinedTextField(
                value = notes, onValueChange = { notes = it }, label = { Text(stringResource(R.string.card_notes)) },
                modifier = Modifier.fillMaxWidth(),
            )
            // Le titre reste collé à ses lignes en Précision.
            Column(verticalArrangement = Arrangement.spacedBy(if (precision) 0.dp else 12.dp)) {
                GroupHeader(pluralStringResource(R.plurals.checkout_items, items.size, items.size), start = 0.dp)
                RowGroup(items.withIndex().toList(), 14.dp) { (i, item) ->
                    ListItem(
                        headlineContent = { Text(name(item)) },
                        supportingContent = listOfNotNull(snapshot.product(item.productId)?.brand, item.unit, item.notes)
                            .joinToString(" · ").takeIf { it.isNotEmpty() }?.let { { Text(it) } },
                        trailingContent = { QuantityStepper(item.quantity ?: 1.0, onMinus = { setQuantity(i, (item.quantity ?: 1.0) - 1) }, onPlus = { setQuantity(i, (item.quantity ?: 1.0) + 1) }) },
                    )
                }
            }
            // Ajout une fois rentré (demande de Greg) : depuis le catalogue, ou en texte libre.
            AccentButton(stringResource(R.string.checkout_add_items), { browsing = true }, Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newItem, onValueChange = { newItem = it }, label = { Text(stringResource(R.string.checkout_free_item)) },
                    singleLine = true, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { items = items + CheckoutItem(name = newItem.trim()); newItem = "" }, enabled = newItem.isNotBlank()) {
                    Text(stringResource(R.string.browse_add))
                }
            }
            if (c.from == null) {
                ShareField(shares, ShareKind.TICKET) { shares = it }
                // Comptes réglés (0.8.1, demande de Greg) : enregistre, puis verrouille.
                AccentButton(stringResource(R.string.checkout_settle), { onSettle(edited(), ticket) }, Modifier.fillMaxWidth(), icon = R.drawable.ic_lock)
                Text(stringResource(R.string.checkout_settle_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                ReceivedActions(R.string.share_hide_ticket, onHide)
            }
        }
    }

    if (browsing) {
        val quantities = items.filter { it.productId != null }.groupBy { it.productId!! }.mapValues { (_, l) -> l.sumOf { it.quantity ?: 1.0 } }
        BrowseDialog(
            snapshot, day(c.at), quantities, loadPhoto,
            onStep = { p, delta ->
                val i = items.indexOfFirst { it.productId == p.id }
                if (i < 0) {
                    if (delta > 0) items = items + CheckoutItem(productId = p.id, name = p.name, quantity = delta.takeIf { it != 1.0 }, unit = p.defaultUnit)
                } else {
                    setQuantity(i, (items[i].quantity ?: 1.0) + delta)
                }
            },
            layout = browseLayout,
            onLayout = onBrowseLayout,
            onDismiss = { browsing = false },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.checkout_delete_title)) },
            text = { Text(stringResource(R.string.checkout_delete_text)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Un ticket que l'on ne peut pas modifier (0.8.1) : soldé, ou reçu en lecture seule. */
@Composable
fun LockedCheckoutScreen(
    c: Checkout,
    snapshot: Snapshot,
    readOnly: Boolean,
    loadPhoto: PhotoLoader,
    onBack: () -> Unit,
    onReopen: () -> Unit,
    onHide: () -> Unit,
) {
    val shop = snapshot.store(c.storeId)
    val ticket = snapshot.photo(MarkGoFolder.CHECKOUTS, c.id, Slot.TICKET)
    var viewing by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            DetailTopBar(
                day(c.at),
                icon = {
                    EntityIcon(
                        IconShape.Store, shop?.name ?: "?", shop?.color, shop?.textColor, shop?.iconText,
                        shop?.let { snapshot.photo(MarkGoFolder.STORES, it.id, Slot.ICON) }, loadPhoto, height = 40.dp, bgColor = shop?.bgColor,
                    )
                },
                actions = { if (!c.canEdit) LockMark(if (c.isSettled) R.string.checkout_settled else R.string.share_right_read) },
            )
        },
        floatingActionButtonPosition = androidx.compose.material3.FabPosition.Center,
        floatingActionButton = { DetailButtons(onBack) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = edge, top = edge, end = edge, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(edge),
        ) {
            SharedByHeader(c.from, c.updatedAt, R.string.share_ticket_by)
            c.settledAt?.let { at ->
                val accent = MaterialTheme.colorScheme.primary
                Row(
                    Modifier.fillMaxWidth()
                        .background(accent.copy(alpha = 0.12f), androidx.compose.foundation.shape.RoundedCornerShape(if (precision) 4.dp else 12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconRes(R.drawable.ic_lock, null)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.checkout_settled), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(if (c.from == null) R.string.checkout_settled_on else R.string.checkout_settled_on_other, SETTLED_FORMAT.format(at.atZone(ZoneId.systemDefault()))),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (c.from == null && !readOnly) androidx.compose.material3.OutlinedButton(onClick = onReopen) { Text(stringResource(R.string.checkout_reopen), color = MaterialTheme.colorScheme.onSurface) }
                }
            }
            val fields = listOf(
                R.string.checkout_total_short to c.total?.let(::euros),
                R.string.card_store to shop?.name,
                R.string.checkout_list to c.listName,
                R.string.checkout_other_short to stringResource(R.string.yes).takeIf { c.otherItems },
                R.string.card_notes to c.notes,
                R.string.share_field_from to c.from?.let { shareNames(null, it) },
                R.string.share_ticket_with to shareState(c.shares),
            )
            if (wallet) FieldsPanel(fields.mapNotNull { (label, value) -> infoField(label, value) })
            else fields.forEach { (label, value) -> InfoField(stringResource(label), value) }
            ticket?.let { PhotoThumb(it, loadPhoto, Modifier.width(110.dp), aspect = 0.6f, whole = true) { viewing = true } }
            if (c.items.isNotEmpty()) {
                Column {
                    GroupHeader(pluralStringResource(R.plurals.checkout_items, c.items.size, c.items.size), start = 0.dp)
                    RowGroup(c.items, 14.dp) { item ->
                        ListItem(
                            headlineContent = { Text(snapshot.product(item.productId)?.name ?: item.name ?: "?") },
                            supportingContent = listOfNotNull(item.unit, item.notes).joinToString(" · ").takeIf { it.isNotEmpty() }?.let { { Text(it) } },
                            trailingContent = { Text(quantityText(item.quantity ?: 1.0, null) ?: "1") },
                        )
                    }
                }
            }
            if (c.from != null && !readOnly) ReceivedActions(R.string.share_hide_ticket, onHide)
        }
    }
    if (viewing) ticket?.let { PhotoViewer(it, loadPhoto, stringResource(R.string.checkout_ticket), onDismiss = { viewing = false }) }
}
