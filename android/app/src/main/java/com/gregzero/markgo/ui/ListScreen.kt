package com.gregzero.markgo.ui

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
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
import com.gregzero.markgo.core.aisle
import com.gregzero.markgo.core.graphemes
import com.gregzero.markgo.core.iconLabel
import com.gregzero.markgo.core.ShoppingList
import com.gregzero.markgo.core.Snapshot
import com.gregzero.markgo.core.Store
import com.gregzero.markgo.core.Stored
import java.time.Instant
import androidx.compose.ui.focus.focusRequester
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
    val onSaveList: (ListEdit) -> Unit,
    val onArchive: (Boolean) -> Unit,
    val onCopy: (String) -> Unit,
    val onDelete: () -> Unit,
    /** Carte du magasin de la liste, affichée pour la caisse (0.6.11) : compte l'ouverture. */
    val onShowCard: (com.gregzero.markgo.core.Card) -> Unit = {},
    /** Mise en page de « Parcourir », réglage commun (0.6.7). */
    val layout: BrowseLayout = BrowseLayout.ROWS,
    val onSetLayout: (BrowseLayout) -> Unit = {},
    /** « − quantité + » de Parcourir (0.6.15). */
    val onStep: (Product, Double) -> Unit = { _, _ -> },
    /** Pastille « 2 kg ▾ » de Parcourir : quantité totale et unité d'un article (0.6.22). */
    val onSetQuantity: (Product, Double, String?) -> Unit = { _, _, _ -> },
    /** Passer en caisse (0.6.15) : magasin, total, articles hors liste, photo du ticket. */
    val onCheckout: (String?, Double?, Boolean, String?) -> Unit = { _, _, _, _ -> },
    val onAddTicket: PhotoInput = { _, _ -> },
    /** Lien « Payé le … » d'un article déjà passé en caisse (0.6.16) : ouvre le passage. */
    val onOpenCheckout: (String) -> Unit = {},
    /** « + Nouveau magasin… » dans « Passer en caisse » (0.6.16) : crée le magasin, renvoie son id. */
    val onCreateStore: ((String) -> String)? = null,
    /** Ajout rapide › Fiche complète (0.6.20) : nouvel article prérempli (nom, rayon, photo), ajouté à la liste. */
    val onFullProduct: (String, String?, String?) -> Unit = { _, _, _ -> },
    /** Ajout rapide (0.6.20) : nom, rayon, photo prise (0.6.24). */
    val onQuickAdd: (String, String?, String?) -> Unit = { _, _, _ -> },
    /** Photo simple de l'ajout rapide (0.6.24) : réduite, sans recadrage ; renvoie sa clé provisoire. */
    val onQuickPhoto: PhotoInput = { _, _ -> },
    /** Mode « En course » de cette liste sur cet appareil (0.6.20), sinon « Préparation ». */
    val shopping: Boolean = false,
    val onSetShopping: (Boolean) -> Unit = {},
    /** Liste reçue d'un partage (0.8.0) : la copier chez moi, ou ne plus la voir. */
    val onKeepCopy: () -> Unit = {},
    val onHide: () -> Unit = {},
)

private val BOUGHT_FORMAT = DateTimeFormatter.ofPattern("d MMM", Locale.FRANCE)
private val PAID_FORMAT = DateTimeFormatter.ofPattern("d MMM 'à' HH'h'mm", Locale.FRANCE)

/** Vert du bouton « Passer en caisse » (0.6.16, demande de Greg : un petit bouton vert), quel que soit le thème. */
private val CHECKOUT_GREEN = androidx.compose.ui.graphics.Color(0xFF2E7D32)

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
    // Liste reçue en lecture seule (0.8.0) : à consulter seulement.
    val locked = readOnly || !list.canEdit
    val editable = !locked && !list.archived
    val items = snapshot.listItems(list.id)
    val todo = items.filter { !it.checked }
    val done = items.filter { it.checked }
    // Panier : cochés, pas encore payés ; déjà payés : passés en caisse, restés cochés dans la liste (0.6.16).
    val basket = done.filter { !snapshot.isPaid(it) }
    val paid = done.filter { snapshot.isPaid(it) }
    var menu by remember { mutableStateOf(false) }
    var scanning by rememberSaveable { mutableStateOf(false) }
    var editList by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var creating by rememberSaveable { mutableStateOf<String?>(null) }
    // Photo d'article affichée en grand : (chemin, nom de l'article).
    var viewing by remember { mutableStateOf<Pair<String, String>?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var showCard by remember { mutableStateOf<com.gregzero.markgo.core.Card?>(null) }
    var checkingOut by rememberSaveable { mutableStateOf(false) }
    // Article déjà acheté à décocher : confirmation (0.6.17, demande de Greg).
    var uncheckPaid by rememberSaveable { mutableStateOf<String?>(null) }
    var quickAdd by rememberSaveable { mutableStateOf(false) }
    // Saisie de « Passer en caisse » gardée pendant l'affichage de la carte de fidélité (0.6.21).
    var checkoutDraft by remember { mutableStateOf<CheckoutDraft?>(null) }
    // Mode En course (0.6.20, demande de Greg) : écran simplifié, grosses cases, seul l'ajout rapide.
    val shopping = actions.shopping && editable
    // Préparation : un petit crayon gris devant chaque article, à la place de la case (0.7.2, demande de Greg).
    val preparing = !shopping && editable

    if (scanning) {
        ScanScreen(onResult = { scanning = false; actions.onScanned(it) }, onCancel = { scanning = false })
        return
    }
    showCard?.let { card ->
        BarcodeFullscreen(card) { showCard = null }
        return
    }

    // Magasin dont le nom figure dans celui de la liste (0.6.11), et sa carte ; une liste n'a plus d'enseigne à elle (0.7.3, demande de Greg).
    val store = snapshot.activeStores().filter { list.name.contains(it.name, ignoreCase = true) }.maxByOrNull { it.name.length }
    val storeCard = store?.let { s -> snapshot.activeCards().filter { it.storeId == s.id }.sortedBy { !it.favorite }.firstOrNull() }
        ?: snapshot.activeCards().filter { list.name.contains(it.name, ignoreCase = true) }.maxByOrNull { it.name.length }
    val storeType = store?.type
    // Rayons dans l'ordre des catégories, ceux du type du magasin d'abord (0.6.11).
    val rank = remember(snapshot, storeType) { com.gregzero.markgo.core.Categories.aisleRank(snapshot, storeType) }
    fun category(item: MarkGoItem) = snapshot.product(item.productId).aisle // article tapé à la main compris : « À compléter » (0.7.2)
    fun visible(item: MarkGoItem) = query.isBlank() || snapshot.itemName(item).contains(query.trim(), ignoreCase = true) ||
        snapshot.product(item.productId)?.brand?.contains(query.trim(), ignoreCase = true) == true
    val groups = todo.filter(::visible).sortedWith(compareBy<MarkGoItem> { rank(category(it)) }.thenBy(com.gregzero.markgo.core.FrenchOrder) { category(it) })
        .groupBy { category(it) }
    val shownBasket = basket.filter(::visible)
    val shownPaid = paid.filter(::visible)
    // Calculées une fois par relecture du dossier, pas à chaque recomposition (saisie, menus…).
    val suggestions = remember(snapshot, history, list.id, editable, shopping) {
        if (editable && !shopping) Histories.suggestions(snapshot, history, Instant.now(), list.id).take(8) else emptyList()
    }

    Scaffold(
        topBar = {
            DetailTopBar(
                list.name,
                icon = { BadgedIcon(badge(list.shares, list.from)) { ListIcon(list) } },
                // Barre du haut (0.6.16, demande de Greg) : [Passer en caisse (n)] [carte du magasin] [loupe] [⋮], le menu
                // restant fixe et à droite comme sur les autres écrans.
                actions = {
                    // Quatre icônes : un peu plus serrées, pour que le nom de la liste reste lisible sur un petit téléphone.
                    val touch = if (wallet) 40.dp else androidx.compose.material3.LocalMinimumInteractiveComponentSize.current
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalMinimumInteractiveComponentSize provides touch) {
                    // Préparation / En course : un caddie discret à côté de la loupe (0.6.22, demande de Greg) ; coché = En course.
                    if (!list.canEdit) LockMark()
                    if (editable) {
                        BarIconButton(onClick = { actions.onSetShopping(!shopping) }) {
                            ToggleIcon(
                                shopping,
                                if (shopping) R.drawable.ic_cart_on else R.drawable.ic_cart_off,
                                stringResource(if (shopping) R.string.list_mode_shopping_on else R.string.list_mode_shopping_off),
                            )
                        }
                    }
                    storeCard?.let { card ->
                        BarIconButton(onClick = {
                            actions.onShowCard(card)
                            if (card.barcode != null) showCard = card
                        }) {
                            // Fond blanc sur le bandeau bleu de Précision, où une carte bleue se perdrait.
                            Box(if (precision) Modifier.background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(5.dp)).padding(3.dp) else Modifier) {
                                EntityIcon(
                                    IconShape.Card, card.name, card.color, card.textColor, card.iconText,
                                    snapshot.photo(MarkGoFolder.CARDS, card.id, PhotoSlot.ICON), loadPhoto, height = 26.dp, bgColor = card.bgColor,
                                )
                            }
                        }
                    }
                    BarIconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                        ToggleIcon(searching, R.drawable.ic_search, stringResource(R.string.search_open))
                    }
                    if (!readOnly) {
                        Box {
                            IconButton(onClick = { menu = true }) { IconRes(R.drawable.ic_more, stringResource(R.string.list_options)) }
                            FramedMenu(expanded = menu, onDismiss = { menu = false }) {
                                if (list.canEdit) DropdownMenuItem(text = { Text(stringResource(R.string.list_edit)) }, onClick = { menu = false; editList = true })
                                if (list.from != null) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.share_keep)) }, onClick = { menu = false; actions.onKeepCopy() })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.share_hide_list)) }, onClick = { menu = false; actions.onHide() })
                                } else {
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
                    }
                    }
                },
            )
        },
        // Ajouter un article et scanner : boutons flottants en bas à droite, comme dans l'onglet Cartes (0.6.11).
        // Le retour est en bas à gauche (0.6.24, demande de Greg).
        floatingActionButtonPosition = androidx.compose.material3.FabPosition.Center,
        floatingActionButton = {
            // En course (0.6.21, demande de Greg) : « Passer en caisse » toujours visible, grisé tant que rien n'est coché,
            // centré en bas de l'écran (0.6.24) ; à droite, l'ajout rapide en pictogramme seul.
            val checkout: (@Composable () -> Unit)? = if (!editable || !shopping) null else {
                {
                    if (wallet) {
                        WalletButton({ checkingOut = true }, Modifier.width(200.dp).height(56.dp), enabled = basket.isNotEmpty(), primary = true) {
                            Text(stringResource(R.string.checkout_action_count, basket.size), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    } else androidx.compose.material3.Button(
                        onClick = { checkingOut = true },
                        enabled = basket.isNotEmpty(),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.height(56.dp),
                    ) { Text(stringResource(R.string.checkout_action_count, basket.size), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                }
            }
            DetailButtons(actions.onBack, center = checkout) {
                if (editable) {
                    if (shopping) {
                        FloatingActionButton(onClick = { quickAdd = true }) {
                            IconRes(R.drawable.ic_quick_add, stringResource(R.string.quick_add))
                        }
                    } else {
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            FloatingActionButton(onClick = { scanning = true }) {
                                IconRes(R.drawable.ic_scan, stringResource(R.string.list_scan))
                            }
                            FloatingActionButton(onClick = { adding = true }) {
                                IconRes(R.drawable.ic_product_add, stringResource(R.string.list_add_product))
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding(),
            contentPadding = PaddingValues(bottom = 168.dp),
        ) {
            if (searching) item {
                val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                SearchField(query, { query = it }, stringResource(R.string.search_items), Modifier.fillMaxWidth().padding(horizontal = edge, vertical = 4.dp).focusRequester(focus))
                androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            }
            item {
                val archived = listOfNotNull(shareLine(list.shares, list.from), if (list.archived) stringResource(R.string.list_archived_label) else null).joinToString(" · ").ifEmpty { null }
                if (wallet) {
                    // Portefeuille (0.7.0) : l'avancement à droite, et sa barre en course.
                    Column(Modifier.padding(horizontal = if (precision) edge else 20.dp).padding(top = if (precision) 10.dp else 14.dp, bottom = if (shopping) 6.dp else 0.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                archived.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                            )
                            Text(stringResource(R.string.list_progress, done.size, items.size), style = MaterialTheme.typography.bodyMedium.numbers(), fontWeight = if (precision) FontWeight.SemiBold else FontWeight.Bold)
                        }
                        if (shopping) ProgressBar(done.size.toFloat() / items.size.coerceAtLeast(1), Modifier.padding(top = 10.dp), height = 6.dp)
                    }
                    return@item
                }
                // Avancement (le menu ⋮ est dans la barre du haut depuis 0.6.16).
                Text(
                    listOfNotNull(archived, stringResource(R.string.list_progress, done.size, items.size)).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = edge, vertical = 8.dp),
                )
            }
            if (suggestions.isNotEmpty()) {
                item {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = edge),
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
                    Text(stringResource(if (editable) R.string.list_empty_add else R.string.list_empty), modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            groups.forEach { (category, group) ->
                item(key = "g:$category") { GroupHeader(category, aside = if (precision) group.size.toString() else null, strongAside = false) }
                itemsIndexed(group, key = { _, it -> it.id }) { i, item ->
                    ItemPanelRow(i, group.size, shopping, preparing) {
                        ItemRow(
                            snapshot, item, list.from?.by, !locked, loadPhoto, onCheck = { actions.onCheck(item.id, it) },
                            onOpen = { editing = item.id },
                            onPhoto = { viewing = it }, large = shopping, preparing = preparing,
                        )
                    }
                }
            }
            if (shownBasket.isNotEmpty()) {
                item(key = "done") {
                    if (wallet) GroupHeader(stringResource(R.string.list_basket_title), aside = basket.size.toString(), strongAside = false)
                    else GroupHeader(stringResource(R.string.list_basket, basket.size))
                }
                itemsIndexed(shownBasket, key = { _, it -> it.id }) { i, item ->
                    ItemPanelRow(i, shownBasket.size, shopping, preparing) {
                        ItemRow(
                            snapshot, item, list.from?.by, !locked, loadPhoto, onCheck = { actions.onCheck(item.id, it) },
                            onOpen = { editing = item.id },
                            onPhoto = { viewing = it }, large = shopping, preparing = preparing,
                        )
                    }
                }
            }
            if (shownPaid.isNotEmpty()) {
                item(key = "paid") {
                    if (wallet) GroupHeader(stringResource(R.string.list_paid_title), aside = paid.size.toString(), strongAside = false)
                    else GroupHeader(stringResource(R.string.list_paid, paid.size))
                }
                itemsIndexed(shownPaid, key = { _, it -> it.id }) { i, item ->
                    val c = snapshot.checkout(item.checkoutId)
                    // Acheté par quelqu'un d'autre (0.8.0) : son passage en caisse reste dans son dossier.
                    val buyer = item.boughtBy?.takeUnless { it == snapshot.sharing.me?.id }
                    val link = if (buyer != null) {
                        val day = item.boughtAt?.let { BOUGHT_FORMAT.format(it.atZone(java.time.ZoneId.systemDefault())) }
                        val who = snapshot.person(buyer).name
                        (if (day != null) stringResource(R.string.list_bought_on_by, day, who) else stringResource(R.string.list_bought_by, who)) to null
                    } else c?.let { cc ->
                        val text = listOfNotNull(stringResource(R.string.list_paid_on, PAID_FORMAT.format(cc.at.atZone(java.time.ZoneId.systemDefault()))), snapshot.store(cc.storeId)?.name).joinToString(" · ")
                        text to { actions.onOpenCheckout(cc.id) }
                    }
                    ItemPanelRow(i, shownPaid.size, shopping, preparing) {
                        ItemRow(
                            snapshot, item, list.from?.by, !locked, loadPhoto, onCheck = { if (it) actions.onCheck(item.id, true) else uncheckPaid = item.id },
                            onOpen = { editing = item.id }, onPhoto = { viewing = it },
                            paidLink = link, large = shopping, preparing = preparing,
                        )
                    }
                }
            }
        }
    }

    if (adding && editable) {
        // Choisir un article (recherche, rayon) ou le créer s'il n'existe pas ; « − quantité + » sur chaque ligne.
        val toBuy = items.filter { it.productId != null && !snapshot.isPaid(it) }.groupBy { it.productId!! }
        val quantities = toBuy.mapValues { (_, l) -> l.sumOf { it.quantity ?: 1.0 } }
        val units = toBuy.mapValues { (_, l) -> (l.firstOrNull { !it.checked } ?: l.first()).unit }
        BrowseDialog(
            snapshot, list.name, quantities, loadPhoto,
            onStep = actions.onStep,
            units = units,
            onSetQuantity = actions.onSetQuantity,
            layout = actions.layout,
            onLayout = actions.onSetLayout,
            onDismiss = { adding = false },
            storeType = storeType,
            onNewProduct = { adding = false; actions.onFullProduct("", null, null) },
            onCreate = { typed ->
                if (BARCODE_RE.matches(typed)) {
                    adding = false
                    actions.onUnknownBarcode(Barcode(typed, if (typed.length == 8) "EAN_8" else "EAN_13"))
                } else {
                    creating = typed
                }
            },
        )
    }
    if (quickAdd && editable) {
        QuickAddDialog(
            com.gregzero.markgo.core.Categories.names(snapshot, com.gregzero.markgo.core.CategoryKind.AISLE),
            onDismiss = { quickAdd = false },
            onFull = { name, category, photo -> quickAdd = false; actions.onFullProduct(name, category, photo) },
            onScan = { quickAdd = false; scanning = true },
            onPhoto = actions.onQuickPhoto,
            loadPhoto = loadPhoto,
        ) { name, category, photo ->
            quickAdd = false
            actions.onQuickAdd(name, category, photo)
        }
    }
    creating?.let { name ->
        val categories = com.gregzero.markgo.core.Categories.names(snapshot, com.gregzero.markgo.core.CategoryKind.AISLE)
        QuickProductDialog(name, categories, onDismiss = { creating = null }, onFull = { n, c -> creating = null; adding = false; actions.onFullProduct(n, c, null) }) { n, brand, category ->
            creating = null
            actions.onCreateProduct(n, brand, category, null)
        }
    }
    viewing?.let { (photo, name) -> PhotoViewer(photo, loadPhoto, name, onDismiss = { viewing = null }) }
    editing?.let { id ->
        val stored = folder.items[id]
        if (stored == null) editing = null else ItemDialog(snapshot, stored, actions, onDismiss = { editing = null })
    }
    if (checkingOut) {
        val draft = checkoutDraft ?: CheckoutDraft(proposedStore(snapshot, list.id)).also { checkoutDraft = it }
        CheckoutDialog(
            snapshot, list.id, basket.map { snapshot.itemName(it) }, stores, loadPhoto, actions.onAddTicket,
            onDismiss = { checkingOut = false; checkoutDraft = null },
            onCreateStore = actions.onCreateStore,
            draft = draft,
            onShowCard = { card -> actions.onShowCard(card); if (card.barcode != null) showCard = card },
        ) { storeId, total, otherItems, ticket ->
            checkingOut = false
            checkoutDraft = null
            actions.onCheckout(storeId, total, otherItems, ticket)
        }
    }
    if (editList) {
        ListEditDialog(folder.list.value, onDismiss = { editList = false }) {
            editList = false
            actions.onSaveList(it)
        }
    }
    uncheckPaid?.let { id ->
        AlertDialog(
            onDismissRequest = { uncheckPaid = null },
            title = { Text(stringResource(R.string.list_unpaid_title)) },
            text = { Text(stringResource(R.string.list_unpaid_text, folder.items[id]?.value?.let { snapshot.itemName(it) } ?: "")) },
            confirmButton = { TextButton(onClick = { uncheckPaid = null; actions.onCheck(id, false) }) { Text(stringResource(R.string.list_unpaid_ok)) } },
            dismissButton = { TextButton(onClick = { uncheckPaid = null }) { Text(stringResource(R.string.cancel)) } },
        )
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
    /** Personne qui partage la liste, si elle est reçue (0.8.0). */
    owner: String?,
    enabled: Boolean,
    loadPhoto: PhotoLoader,
    onCheck: (Boolean) -> Unit,
    /** Ouvre la petite fenêtre de l'article. */
    onOpen: () -> Unit,
    onPhoto: (Pair<String, String>) -> Unit,
    /** Article déjà payé : « Payé le 19 déc. · Magasin › », qui ouvre le passage en caisse (0.6.16). */
    paidLink: Pair<String, (() -> Unit)?>? = null,
    /** Mode En course (0.6.20) : grosse case et texte plus grand. */
    large: Boolean = false,
    /** Mode Préparation (0.7.2) : un crayon gris à la place de la case. */
    preparing: Boolean = false,
) {
    val product = snapshot.product(item.productId)
    val photo = product?.let { snapshot.photo(MarkGoFolder.PRODUCTS, it.id, PhotoSlot.PHOTO) }
    if (wallet) {
        WalletItemRow(snapshot, item, owner, product, photo, enabled, loadPhoto, onCheck, onOpen, onPhoto, paidLink, large, preparing)
        return
    }
    val author = itemAuthor(snapshot, owner, item)
    val detail = listOfNotNull(product?.brand, quantityText(item.quantity, item.unit), item.notes, author).joinToString(" · ")
    val by = addedBy(snapshot, owner, item)
    androidx.compose.material3.ListItem(
        // En course, seule la case coche (0.6.23, demande de Greg) : un appui sur le reste de la ligne ne fait rien, un
        // appui long ouvre l'article. En préparation, un appui l'ouvre.
        modifier = when {
            !enabled -> Modifier
            large -> Modifier.tapOrHold(onTap = null, onHold = onOpen)
            else -> Modifier.clickable(onClick = onOpen)
        },
        // Cases à cocher seulement en course (0.6.21, demande de Greg) ; en préparation, la liste à remplir.
        leadingContent = if (large) {
            {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Checkbox(checked = item.checked, onCheckedChange = onCheck, enabled = enabled, modifier = Modifier.scale(1.5f).padding(4.dp))
                    by?.let { Avatar(it, full = true) }
                }
            }
        } else if (preparing) {
            {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrepMark()
                    by?.let { Avatar(it, full = true) }
                }
            }
        } else by?.let { { Avatar(it, full = true) } },
        trailingContent = if (photo != null && product != null) {
            {
                Box(Modifier.clickable { onPhoto(photo to product.name) }.padding(4.dp)) {
                    EntityIcon(IconShape.Product, product.name, product.color, product.textColor, null, photo, loadPhoto, height = 40.dp, bgColor = product.bgColor)
                }
            }
        } else null,
        supportingContent = if (detail.isNotEmpty() || paidLink != null) {
            {
                Column {
                    if (detail.isNotEmpty()) Text(detail, style = if (large) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall)
                    paidLink?.let { (text, open) ->
                        Text(
                            if (open == null) text else "$text ›",
                            color = if (open == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = (if (open == null) Modifier else Modifier.clickable(onClick = open)).padding(vertical = 2.dp),
                        )
                    }
                }
            }
        } else null,
    ) {
        Text(
            snapshot.itemName(item),
            // En préparation, mêmes tailles que dans les onglets (0.6.24, demande de Greg).
            style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
            // Barré seulement une fois acheté ; dans le panier, l'article reste lisible (0.6.17, demande de Greg).
            textDecoration = if (paidLink != null) TextDecoration.LineThrough else null,
            color = if (paidLink != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
    HorizontalDivider(Modifier.padding(start = if (large) 72.dp else if (preparing) 52.dp else 16.dp))
}

/** Petit crayon gris d'un article en préparation (0.7.2, demande de Greg). */
@Composable
private fun PrepMark() = androidx.compose.material3.Icon(
    androidx.compose.ui.res.painterResource(R.drawable.ic_edit), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** Ligne d'un article dans le pavé de son rayon en Portefeuille ; telle quelle en Classique. */
@Composable
private fun ItemPanelRow(index: Int, count: Int, shopping: Boolean, preparing: Boolean, content: @Composable () -> Unit) {
    if (wallet) PanelRow(index, count, if (shopping) 62.dp else if (preparing) 46.dp else 14.dp, content = content) else Column { content() }
}

/**
 * [ItemRow] en Portefeuille : en course, la case ronde, la photo, le nom et la quantité à droite ; en préparation, le crayon, le nom,
 * le détail et la photo à droite. Mêmes gestes.
 */
@Composable
private fun WalletItemRow(
    snapshot: Snapshot, item: MarkGoItem, owner: String?, product: Product?, photo: String?, enabled: Boolean, loadPhoto: PhotoLoader, onCheck: (Boolean) -> Unit,
    onOpen: () -> Unit, onPhoto: (Pair<String, String>) -> Unit, paidLink: Pair<String, (() -> Unit)?>?, large: Boolean, preparing: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val quantity = quantityText(item.quantity, item.unit)
    val detail = listOfNotNull(product?.brand, quantity.takeUnless { large }, item.notes).joinToString(" · ")
    val gestures = when {
        !enabled -> Modifier
        large -> Modifier.tapOrHold(onTap = null, onHold = onOpen)
        else -> Modifier.clickable(onClick = onOpen)
    }
    val thumb: @Composable () -> Unit = {
        if (photo != null && product != null) {
            Box(Modifier.clickable { onPhoto(photo to product.name) }) {
                EntityIcon(IconShape.Product, product.name, product.color, product.textColor, null, photo, loadPhoto, height = 34.dp, bgColor = product.bgColor)
            }
        }
    }
    Row(
        gestures.fillMaxWidth().heightIn(min = if (precision) 53.dp else 58.dp).padding(start = if (large) 6.dp else if (precision) 12.dp else 14.dp, end = if (precision) 12.dp else 14.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (large) 8.dp else 12.dp),
    ) {
        if (large) {
            RoundCheck(item.checked, enabled, onCheck)
            thumb()
        } else if (preparing) {
            PrepMark()
        }
        addedBy(snapshot, owner, item)?.let { Avatar(it, full = true) }
        Column(Modifier.weight(1f).padding(start = if (large && photo != null) 4.dp else 0.dp)) {
            Text(
                snapshot.itemName(item), style = type.bodyLarge.copy(fontWeight = nameWeight, fontSize = if (large && precision) 17.sp else if (large) 18.sp else 16.sp, lineHeight = 22.sp),
                textDecoration = if (paidLink != null) TextDecoration.LineThrough else null,
                color = if (item.checked) colors.onSurfaceVariant else colors.onSurface,
            )
            if (detail.isNotEmpty()) Text(detail, style = type.bodySmall, color = colors.onSurfaceVariant)
            itemAuthor(snapshot, owner, item)?.let { Text(it, style = type.bodySmall, color = colors.onSurfaceVariant) }
            paidLink?.let { (text, open) ->
                if (open == null) Text(text, color = colors.onSurfaceVariant, style = type.bodySmall)
                else Text("$text ›", color = colors.onSurface, style = type.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable(onClick = open).padding(vertical = 2.dp))
            }
        }
        if (large) quantity?.let { Aside(it, strong = false) } else thumb()
    }
}

/**
 * Ajout rapide (0.6.20, demande de Greg) : le nom, le rayon prérempli « À compléter » et modifiable ; l'article est créé
 * dans le catalogue et ajouté à la liste. Trois icônes (0.6.24, demande de Greg) : fiche complète (Nouvel article avec ce
 * qui est déjà saisi), scan, et photo prise d'un coup, sans recadrage, à refaire plus tard dans la fiche si besoin.
 */
@Composable
private fun QuickAddDialog(
    categories: List<String>,
    onDismiss: () -> Unit,
    onFull: (String, String?, String?) -> Unit,
    onScan: () -> Unit,
    onPhoto: PhotoInput,
    loadPhoto: PhotoLoader,
    onAdd: (String, String?, String?) -> Unit,
) {
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberPhotoPicker { uri -> onPhoto(PhotoSource.Picked(uri)) { photo = it } }
    var name by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(com.gregzero.markgo.core.AISLE_TO_COMPLETE) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { IconRes(R.drawable.ic_quick_add, null) },
        title = { Text(stringResource(R.string.quick_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.product_name)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                CategoryPicker(category, categories) { category = it }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    val accent = MaterialTheme.colorScheme.primary
                    AccentIconButton({ onFull(name.trim(), category.clean(), photo) }, R.drawable.ic_product_add, stringResource(R.string.quick_add_full), accent)
                    AccentIconButton(onScan, R.drawable.ic_scan, stringResource(R.string.list_scan), accent)
                    // Photo prise : sa vignette remplace l'icône ; un appui la refait.
                    photo?.let { PhotoThumb(it, loadPhoto, Modifier.height(48.dp), 1f, onClick = camera.take) }
                        ?: AccentIconButton(camera.take, R.drawable.ic_camera, stringResource(R.string.photo_take), accent)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(name.trim(), category.clean(), photo) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.list_create_and_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/** Fiche courte d'un nouvel article, créé depuis une liste. */
@Composable
private fun QuickProductDialog(initial: String, categories: List<String>, onDismiss: () -> Unit, onFull: (String, String?) -> Unit, onCreate: (String, String?, String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    var brand by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(com.gregzero.markgo.core.AISLE_TO_COMPLETE) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.product_new_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.product_name)) }, singleLine = true)
                OutlinedTextField(value = brand, onValueChange = { brand = it }, label = { Text(stringResource(R.string.product_brand)) }, singleLine = true)
                CategoryPicker(category, categories) { category = it }
                // Accès à la fiche complète (0.6.21, demande de Greg).
                TextButton(onClick = { onFull(name.trim(), category.clean()) }) { Text(stringResource(R.string.quick_add_full)) }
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
    // « + Nouvelle liste » (0.6.13, demande de Greg) : un champ pour le nom seulement ; la liste est créée et l'article
    // y est ajouté. Le choix revient à [onPick] sous la forme NEW_LIST_PREFIX + nom.
    var creating by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_to_list_title, product.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (creating) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text(stringResource(R.string.list_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    val choices: @Composable (@Composable () -> Unit) -> Unit = { rows -> if (wallet) Panel { rows() } else Column { rows() } }
                    choices {
                    ListItem(
                        modifier = Modifier.clickable { creating = true },
                        leadingContent = if (wallet) {
                            { Box(Modifier.size(34.dp, 28.dp).background(MaterialTheme.colorScheme.primary, if (precision) buttonShape else RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) { Text("+", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleLarge) } }
                        } else null,
                        headlineContent = {
                            Text(
                                stringResource(R.string.add_to_list_new),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            )
                        },
                    )
                    lists.forEach { l ->
                        if (wallet) PanelLine(68.dp)
                        ListItem(
                            modifier = Modifier.clickable { onPick(l.id) },
                            leadingContent = { ListIcon(l, 28.dp) },
                            supportingContent = if (l.id == lastListId) {
                                { Text(stringResource(R.string.add_to_list_last)) }
                            } else null,
                            headlineContent = { Text(l.name) },
                        )
                    }
                    }
                }
            }
        },
        confirmButton = {
            if (creating) {
                TextButton(onClick = { onPick(NEW_LIST_PREFIX + newName.trim()) }, enabled = newName.isNotBlank()) {
                    Text(stringResource(R.string.add_to_list_create))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Préfixe du choix « nouvelle liste » renvoyé par [AddToListDialog]. */
const val NEW_LIST_PREFIX = "\u0000new:"

/**
 * Petite fenêtre d'un article de la liste (0.6.22, demande de Greg) : « − quantité + » comme dans Parcourir, la pastille
 * « 2 kg ▾ » règle l'unité ; précision ; accès à la fiche et retrait. Enregistré à la fermeture si quelque chose a changé.
 */
@Composable
private fun ItemDialog(snapshot: Snapshot, stored: Stored<MarkGoItem>, actions: ListActions, onDismiss: () -> Unit) {
    val item = stored.value
    val product = snapshot.product(item.productId)
    var name by rememberSaveable(item.id) { mutableStateOf(item.name ?: "") }
    var qty by rememberSaveable(item.id) { mutableStateOf(item.quantity ?: 1.0) }
    var unit by rememberSaveable(item.id) { mutableStateOf(item.unit) }
    var notes by rememberSaveable(item.id) { mutableStateOf(item.notes ?: "") }
    var unitDialog by rememberSaveable(item.id) { mutableStateOf(false) }
    fun close() {
        val changed = item.copy(
            name = if (product == null) name.clean() ?: item.name else item.name,
            quantity = qty.takeIf { it != 1.0 || item.quantity != null || unit != null },
            unit = unit,
            notes = notes.clean(),
        )
        onDismiss()
        if (changed != item) actions.onSaveItem(changed, stored)
    }
    AlertDialog(
        onDismissRequest = ::close,
        title = { Text(snapshot.itemName(item), textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (product == null) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.product_name)) }, singleLine = true)
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    QuantityStepper(
                        qty,
                        onMinus = { qty = (qty - 1.0).coerceAtLeast(1.0) },
                        onPlus = { qty += 1.0 },
                        unit = unit,
                        onQuantity = { unitDialog = true },
                        minusEnabled = qty > 1.0,
                    )
                }
                // Libellé au-dessus du champ : trop long pour tenir dedans (0.6.23, texte demandé par Greg).
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.list_item_notes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    if (product == null) {
                        TextButton(onClick = { onDismiss(); actions.onAddToCatalogue(stored) }) { Text(stringResource(R.string.list_add_to_catalogue)) }
                    } else {
                        TextButton(onClick = { close(); actions.onOpenProduct(product.id) }) { Text(stringResource(R.string.list_open_product)) }
                    }
                    TextButton(onClick = { onDismiss(); actions.onDeleteItem(stored) }) {
                        Text(stringResource(R.string.list_remove_item), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = ::close) { Text(stringResource(R.string.ok)) } },
    )
    if (unitDialog) {
        UnitDialog(snapshot.itemName(item), qty, unit, onDismiss = { unitDialog = false }) { q, u ->
            unitDialog = false
            qty = q
            unit = u
        }
    }
}

/** Ce que l'on règle dans la fiche d'une liste : son nom, le texte et les couleurs de son icône (0.7.3). */
class ListEdit(
    val name: String, val color: String?, val textColor: String?, val bgColor: String?, val iconText: String?,
    /** Partages où elle est déposée (0.8.0). */
    val shares: List<com.gregzero.markgo.core.ShareRight>? = null,
) {
    fun applyTo(list: ShoppingList) = list.copy(name = name, color = color, textColor = textColor, bgColor = bgColor, iconText = iconText, shares = shares)
}

/**
 * Création ([list] nulle) ou modification d'une liste : son nom et son icône, comme une carte ou un article mais en plus
 * simple et sans photo ; plus d'enseigne, elle se choisit en caisse (0.7.3, demande de Greg).
 */
@Composable
fun ListEditDialog(list: ShoppingList?, onDismiss: () -> Unit, onSave: (ListEdit) -> Unit) {
    var name by rememberSaveable { mutableStateOf(list?.name ?: "") }
    var iconText by rememberSaveable { mutableStateOf(list?.iconText ?: "") }
    var color by rememberSaveable { mutableStateOf(list?.color) }
    var textColor by rememberSaveable { mutableStateOf(list?.textColor) }
    var bgColor by rememberSaveable { mutableStateOf(list?.bgColor) }
    var shares by rememberSaveable(stateSaver = SharesSaver) { mutableStateOf(list?.shares.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { OutlineIcon(IconShape.List, name.ifBlank { "?" }, color, textColor, iconText, height = 40.dp, bgColor = bgColor) },
        title = { Text(if (list == null) stringResource(R.string.list_new_title) else stringResource(R.string.edit_title, list.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.list_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = iconText,
                    // Trois caractères au plus : la place à gauche des lignes de l'icône.
                    onValueChange = { iconText = graphemes(it).take(3).joinToString("") },
                    label = { Text(stringResource(R.string.list_icon_text)) },
                    placeholder = { Text(iconLabel(name, null)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ColorEditor(IconDraft(color, textColor, iconText, null, bgColor), colorPhoto = null, onExtractColors = null) {
                    color = it.color
                    textColor = it.textColor
                    bgColor = it.bgColor
                }
                if (list?.from == null) ShareField(shares, isCard = false) { shares = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(ListEdit(name.trim(), color, textColor, bgColor, iconText.clean(), shares.ifEmpty { null })) }, enabled = name.isNotBlank()) {
                if (list == null) Text(stringResource(R.string.create)) else IconRes(R.drawable.ic_save, stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
