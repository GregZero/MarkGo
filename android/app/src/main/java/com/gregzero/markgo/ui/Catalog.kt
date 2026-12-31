package com.gregzero.markgo.ui

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.MarkGoFolder
import com.gregzero.markgo.core.PhotoSlot
import com.gregzero.markgo.core.Product
import com.gregzero.markgo.core.Snapshot
import com.gregzero.markgo.core.AISLE_TO_COMPLETE
import com.gregzero.markgo.core.aisle

/*
 * Parcourir le catalogue par rayon (0.5.3), dans l'onglet Articles et depuis une liste. Même règle que la page web :
 * rayon null = tous ; un article sans rayon est dans « À compléter » (0.7.2, demande de Greg).
 */

/** Articles qui correspondent au texte [query] (cherché dans [text]) et au rayon [category]. */
internal fun filterProducts(all: List<Product>, query: String, category: String?, text: (Product) -> String): List<Product> {
    val q = query.trim().lowercase()
    return all.filter { p ->
        (category == null || p.aisle == category) && (q.isEmpty() || text(p).lowercase().contains(q))
    }
}

/** Articles groupés par rayon, dans l'ordre des rayons ([rank], Réglages › Catégories, 0.6.11). */
internal fun groupByCategory(products: List<Product>, rank: (String?) -> Int): List<Pair<String, List<Product>>> =
    products.groupBy { it.aisle }.toList()
        .sortedWith(compareBy<Pair<String, List<Product>>> { rank(it.first) }.thenBy(com.gregzero.markgo.core.FrenchOrder) { it.first })

/**
 * Filtre par rayon en liste déroulante (0.6.10, demande de Greg, au lieu des puces) : « Tous », chaque rayon avec son
 * nombre d'articles.
 */
@Composable
internal fun CategoryFilter(all: List<Product>, selected: String?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier, order: List<String> = emptyList()) {
    val counts = all.groupingBy { it.aisle }.eachCount()
    val options = buildList<Pair<String?, String>> {
        add(null to stringResource(R.string.category_all, all.size))
        val rank = order.withIndex().associate { (i, n) -> n to i }
        counts.keys.sortedWith(compareBy<String> { rank[it] ?: Int.MAX_VALUE }.thenBy(com.gregzero.markgo.core.FrenchOrder) { it })
            .forEach { add(it to "$it (${counts[it]})") }
    }
    Dropdown(null, selected, options, onSelect, modifier, compact = true)
}

/**
 * Choix d'une catégorie en liste déroulante (0.6.10), avec « + Nouveau… » qui demande un nom ; même sélecteur pour
 * les rayons des articles et les types de magasin (0.6.11). [category] : "" = aucun type, ou « À compléter » pour un
 * article, qui a toujours un rayon (0.7.2, demande de Greg) ; [categories] dans l'ordre voulu.
 */
@Composable
internal fun CategoryPicker(
    category: String,
    categories: List<String>,
    modifier: Modifier = Modifier.fillMaxWidth(),
    storeType: Boolean = false,
    onChange: (String) -> Unit,
) {
    var creating by rememberSaveable { mutableStateOf(false) }
    val current = category.trim().ifEmpty { if (storeType) "" else AISLE_TO_COMPLETE }
    val options = buildList<Pair<String, String>> {
        if (storeType) add("" to stringResource(R.string.type_unset))
        (categories + listOfNotNull(AISLE_TO_COMPLETE.takeUnless { storeType }, current.ifEmpty { null })).distinct().forEach { add(it to it) }
    }
    Dropdown(
        stringResource(if (storeType) R.string.type_choose else R.string.category_choose), current, options, onChange, modifier,
        extra = stringResource(if (storeType) R.string.type_new else R.string.category_new), onExtra = { creating = true },
    )
    if (creating) {
        var name by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text(stringResource(if (storeType) R.string.type_new_title else R.string.category_new_title)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            },
            confirmButton = {
                TextButton(onClick = { creating = false; onChange(name.trim()) }, enabled = name.isNotBlank()) {
                    Text(stringResource(R.string.ok))
                }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Mises en page pour parcourir le catalogue depuis une liste (0.6.6), au choix et mémorisée sur l'appareil. */
enum class BrowseLayout { ROWS, GRID, SECTIONS }

/** Affichages de l'onglet Listes. */
internal val LIST_LAYOUTS = listOf(BrowseLayout.ROWS, BrowseLayout.GRID)

/** Bouton de la barre du haut : montre l'affichage en cours, chaque appui passe au suivant (Lignes → Grille → Groupes). */
@Composable
fun LayoutToggle(layout: BrowseLayout, sectionsLabel: Int = R.string.layout_sections, options: List<BrowseLayout> = BrowseLayout.entries, onChange: (BrowseLayout) -> Unit) {
    val next = options[(options.indexOf(layout) + 1) % options.size]
    val icon = when (layout) {
        BrowseLayout.ROWS -> R.drawable.ic_layout_rows
        BrowseLayout.GRID -> R.drawable.ic_layout_grid
        BrowseLayout.SECTIONS -> R.drawable.ic_layout_sections
    }
    fun label(l: BrowseLayout) = if (l == BrowseLayout.SECTIONS) sectionsLabel else layoutLabel(l)
    val description = stringResource(R.string.layout_toggle, stringResource(label(layout)), stringResource(label(next)))
    IconButton(onClick = { onChange(next) }) { IconRes(icon, description) }
}

internal fun layoutLabel(layout: BrowseLayout) = when (layout) {
    BrowseLayout.ROWS -> R.string.browse_layout_rows
    BrowseLayout.GRID -> R.string.browse_layout_grid
    BrowseLayout.SECTIONS -> R.string.layout_sections
}

/**
 * Écrans dont l'affichage se règle séparément (0.6.8, demande de Greg) ; [key] : préférence de l'appareil.
 * « Parcourir » garde la clé de 0.6.6 ; les autres partent de sa valeur tant qu'ils n'ont pas été réglés.
 */
enum class LayoutScreen(val key: String, val label: Int) {
    CARDS("layout_cards", com.gregzero.markgo.R.string.tab_cards),
    STORES("layout_stores", com.gregzero.markgo.R.string.tab_stores),
    PRODUCTS("layout_products", com.gregzero.markgo.R.string.tab_products),
    LISTS("layout_lists", com.gregzero.markgo.R.string.tab_lists),
    PURCHASES("layout_purchases", com.gregzero.markgo.R.string.tab_purchases),
    BROWSE("browse_layout", com.gregzero.markgo.R.string.layout_browse),
}

/**
 * Parcourir le catalogue et ajouter des articles à une liste (ou à un achat), en plein écran ; reste ouvert pour en
 * ajouter plusieurs. Trois mises en page : grandes lignes, grille de photos, rayons repliables. Chaque ligne montre
 * « − quantité + » : la quantité réellement présente (0 si absent) ; plus ajoute, moins retire, à zéro l'article sort
 * (0.6.15, demande de Greg).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun BrowseDialog(
    snapshot: Snapshot,
    listName: String,
    /** Quantité de chaque article du catalogue présente dans la liste (absent : 0). */
    quantities: Map<String, Double>,
    loadPhoto: PhotoLoader,
    /** Change la quantité d'un article de [delta] ; à zéro ou moins, l'article sort de la liste. */
    onStep: (Product, Double) -> Unit,
    /** Mise en page, réglage commun à tous les écrans (0.6.7). */
    layout: BrowseLayout,
    onLayout: (BrowseLayout) -> Unit,
    onDismiss: () -> Unit,
    /** Texte cherché sans article du même nom : créer l'article (ou, pour un code-barres inconnu, le scanner). */
    onCreate: ((String) -> Unit)? = null,
    /** Type du magasin de la liste : ses rayons d'abord, les autres en dessous (0.6.11). */
    storeType: String? = null,
    /** Petite icône sur la ligne « Filtrer » : créer directement un article, fiche complète (0.6.21). */
    onNewProduct: (() -> Unit)? = null,
    /** Unité de chaque article présent dans la liste (absente : pièces). */
    units: Map<String, String?> = emptyMap(),
    /** Pastille « 2 kg ▾ » : régler la quantité et l'unité d'un article de la liste (0.6.22). */
    onSetQuantity: ((Product, Double, String?) -> Unit)? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var unitFor by remember { mutableStateOf<Product?>(null) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var added by rememberSaveable { mutableIntStateOf(0) }
    var open by rememberSaveable { mutableStateOf(setOf<String>()) }
    var viewing by remember { mutableStateOf<Pair<String, String>?>(null) }
    val all = snapshot.activeProducts().sortedWith(com.gregzero.markgo.core.FrenchOrder.by { it.name })
    if (category != null && all.none { it.aisle == category }) category = null
    // Les rayons repliables montrent tous les rayons : le filtre par puce n'y sert pas.
    val chosen = if (layout == BrowseLayout.SECTIONS) null else category
    val products = filterProducts(all, query, chosen) { "${it.name} ${it.brand.orEmpty()} ${it.notes.orEmpty()} ${it.barcode?.value.orEmpty()}" }
    val (linked, otherAisles) = remember(snapshot, storeType) { com.gregzero.markgo.core.Categories.aisles(snapshot, storeType) }
    val rank = remember(linked, otherAisles) { (linked + otherAisles).withIndex().associate { (i, n) -> n to i } }
    val groups = if (chosen == null) groupByCategory(products) { rank[it] ?: Int.MAX_VALUE } else listOf(chosen to products)
    // Premier groupe des « autres rayons », quand la liste a un magasin dont le type a des rayons liés.
    val firstOther = if (linked.isEmpty() || chosen != null) null else groups.firstOrNull { it.first !in linked }?.first
    val otherLabel = stringResource(R.string.aisles_other)
    fun photo(p: Product) = snapshot.photo(MarkGoFolder.PRODUCTS, p.id, PhotoSlot.PHOTO)
    fun qty(p: Product) = quantities[p.id] ?: 0.0
    fun step(p: Product, delta: Double) {
        val before = qty(p)
        if (before <= 0.0 && delta < 0) return
        val after = before + delta
        if (before <= 0.0 && after > 0.0) added++
        if (before > 0.0 && after <= 0.0 && added > 0) added--
        onStep(p, delta)
    }
    fun add(p: Product) = step(p, 1.0)
    fun remove(p: Product) = step(p, -qty(p))

    // Écran étroit ou grande taille d'interface : les boutons passent sous le nom, qui garde sa place.
    val narrow = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } < 350.dp
    FullScreenDialog(onDismiss) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.browse_title_list, listName), maxLines = if (wallet) 2 else 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        BackButton(onDismiss)
                    },
                    actions = { LayoutToggle(layout, onChange = onLayout) },
                )
            },
            bottomBar = {
                Surface(tonalElevation = 3.dp, color = if (wallet && !precision) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface) {
                    if (precision) PanelLine(0.dp)
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = edge, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(pluralStringResource(R.plurals.browse_added, added, added), style = LocalTextStyle.current.numbers(), modifier = Modifier.weight(1f))
                        Button(onClick = onDismiss) { Text(stringResource(R.string.browse_done)) }
                    }
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).then(if (wallet) Modifier.consumeWindowInsets(padding).imePadding() else Modifier)) {
                Row(Modifier.fillMaxWidth().padding(start = edge, end = if (onNewProduct != null && !precision) 4.dp else edge, top = if (precision) 10.dp else 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (precision) 8.dp else 0.dp)) {
                    SearchField(query, { query = it }, stringResource(R.string.browse_filter), Modifier.weight(1f))
                    if (onNewProduct != null) {
                        AccentIconButton(onNewProduct, R.drawable.ic_product_add, stringResource(R.string.product_new_title))
                    }
                }
                if (layout != BrowseLayout.SECTIONS) {
                    CategoryFilter(all, category, { category = it }, Modifier.fillMaxWidth().padding(horizontal = edge, vertical = 4.dp), linked + otherAisles)
                }
                val typed = query.trim()
                if (onCreate != null && typed.isNotEmpty() && all.none { it.name.equals(typed, ignoreCase = true) || it.barcode?.value == typed }) {
                    val barcode = typed.matches(Regex("^\\d{8,14}$"))
                    ListItem(
                        modifier = Modifier.clickable { onCreate(typed); query = "" },
                        headlineContent = {
                            Text(
                                stringResource(if (barcode) R.string.add_create_barcode else R.string.list_create_product, typed),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        },
                    )
                }
                if (products.isEmpty()) {
                    Text(
                        stringResource(if (all.isEmpty()) R.string.products_empty else R.string.products_no_match),
                        modifier = Modifier.padding(16.dp),
                    )
                }
                when (layout) {
                    BrowseLayout.ROWS -> LazyColumn(Modifier.weight(1f)) {
                        groups.forEach { (c, group) ->
                            if (c == firstOther) item(key = "other") { OtherAislesHeader(otherLabel) }
                            if (chosen == null) item(key = "h:$c") { GroupHeader(c) }
                            itemsIndexed(group, key = { _, p -> p.id }) { i, p -> BrowseRow(i, group.size, headed = chosen == null) {
                                val ph = photo(p)
                                ListItem(
                                    leadingContent = {
                                        Box(if (ph != null) Modifier.clickable { viewing = ph to p.name } else Modifier) {
                                            EntityIcon(IconShape.Product, p.name, p.color, p.textColor, null, ph, loadPhoto, height = if (wallet) 38.dp else 52.dp, bgColor = p.bgColor)
                                        }
                                    },
                                    headlineContent = { Text(p.name) },
                                    supportingContent = listOfNotNull(p.brand, p.defaultUnit).joinToString(" · ").takeIf { it.isNotEmpty() }?.let { { Text(it) } },
                                    trailingBelow = narrow,
                                    trailingContent = { QuantityStepper(qty(p), onMinus = { step(p, -1.0) }, onPlus = { step(p, 1.0) }, units[p.id], onSetQuantity?.let { { unitFor = p } }) },
                                )
                                if (!wallet) HorizontalDivider()
                            } }
                        }
                    }
                    BrowseLayout.GRID -> LazyVerticalGrid(
                        columns = GridCells.Adaptive(104.dp),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(if (wallet) edge else 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        groups.forEach { (c, group) ->
                            if (c == firstOther) item(key = "other", span = { GridItemSpan(maxLineSpan) }) { OtherAislesHeader(otherLabel, start = if (wallet) 0.dp else 16.dp) }
                            if (chosen == null) {
                                item(key = "h:$c", span = { GridItemSpan(maxLineSpan) }) { GroupHeader(c, start = if (wallet) 0.dp else 16.dp) }
                            }
                            items(group, key = { it.id }) { p ->
                                val ph = photo(p)
                                val q = qty(p)
                                GridTile(
                                    p, ph, q, loadPhoto,
                                    Modifier.combinedClickable(
                                        onClick = { if (q <= 0.0) add(p) else remove(p) },
                                        onLongClick = { ph?.let { viewing = it to p.name } },
                                    ),
                                )
                            }
                        }
                    }
                    BrowseLayout.SECTIONS -> LazyColumn(Modifier.weight(1f)) {
                        groups.forEach { (c, group) ->
                            if (c == firstOther) item(key = "other") { OtherAislesHeader(otherLabel) }
                            // Une recherche ouvre tous les rayons qui ont un résultat.
                            val expanded = query.isNotBlank() || c in open
                            item(key = "h:$c") {
                                Row(
                                    Modifier.sectionBand(expanded)
                                        .clickable { open = if (c in open) open - c else open + c }
                                        .padding(horizontal = edge, vertical = if (precision) 11.dp else 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(if (expanded) "▾" else "▸", modifier = Modifier.padding(end = 8.dp))
                                    Text(c, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    Text(
                                        pluralStringResource(R.plurals.browse_count, group.size, group.size),
                                        style = MaterialTheme.typography.bodySmall.numbers(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (!wallet) HorizontalDivider()
                            }
                            if (expanded) {
                                itemsIndexed(group, key = { _, p -> p.id }) { i, p -> BrowseRow(i, group.size) {
                                    ListItem(
                                        leadingContent = { EntityIcon(IconShape.Product, p.name, p.color, p.textColor, null, photo(p), loadPhoto, height = 36.dp, bgColor = p.bgColor) },
                                        headlineContent = { Text(p.name) },
                                        trailingBelow = narrow,
                                    trailingContent = { QuantityStepper(qty(p), onMinus = { step(p, -1.0) }, onPlus = { step(p, 1.0) }, units[p.id], onSetQuantity?.let { { unitFor = p } }) },
                                    )
                                } }
                            }
                        }
                    }
                }
            }
        }
    }
    viewing?.let { (ph, name) -> PhotoViewer(ph, loadPhoto, name, onDismiss = { viewing = null }) }
    unitFor?.let { p ->
        UnitDialog(p.name, qty(p), units[p.id], onDismiss = { unitFor = null }) { q, u ->
            unitFor = null
            onSetQuantity?.invoke(p, q, u)
        }
    }
}

/** Ligne de Parcourir, dans le pavé de son rayon en Portefeuille. */
@Composable
private fun BrowseRow(index: Int, count: Int, headed: Boolean = true, content: @Composable () -> Unit) {
    if (wallet) PanelRow(index, count, 74.dp, headed = headed, content = content) else Column { content() }
}

/** Vignette de la grille : photo (ou initiale), nom, quantité ; cadre et coche verts si l'article est dans la liste. */
@Composable
private fun GridTile(p: Product, photo: String?, quantity: Double, loadPhoto: PhotoLoader, modifier: Modifier) {
    val inList = quantity > 0.0
    val image by produceState<ImageBitmap?>(null, photo) { value = photo?.let { loadPhoto(it, ICON_DECODE_SIDE) } }
    val primary = MaterialTheme.colorScheme.primary
    OutlinedCard(
        modifier = modifier,
        border = BorderStroke(if (inList) 2.dp else 1.dp, if (inList) primary else if (wallet && !precision) Color.Transparent else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box {
            Box(
                Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = image
                if (bitmap != null) {
                    Image(bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text(
                        p.name.take(1).uppercase(),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (inList) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp).background(primary, dotShape),
                    contentAlignment = Alignment.Center,
                ) { Text("✓", color = MaterialTheme.colorScheme.onPrimary) }
            }
        }
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(p.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val qty = if (inList) quantityText(quantity, p.defaultUnit) else p.brand
            Text(qty.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/**
 * « − quantité + » : la quantité présente dans la liste, 0 si l'article n'y est pas (0.6.15). Avec [onQuantity], le
 * nombre devient une pastille « 2 kg ▾ » (« 2 u ▾ » sans unité) qui ouvre le réglage de la quantité et de l'unité
 * (0.6.22, demande de Greg).
 */
@Composable
internal fun QuantityStepper(
    quantity: Double,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    unit: String? = null,
    onQuantity: (() -> Unit)? = null,
    minusEnabled: Boolean = quantity > 0.0,
) {
    if (wallet) {
        WalletStepper(quantity, onMinus, onPlus, unit, onQuantity, minusEnabled)
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedIconButton(onClick = onMinus, enabled = minusEnabled) { Text("−", style = MaterialTheme.typography.titleMedium) }
        if (onQuantity != null && quantity > 0.0) {
            Surface(
                onClick = onQuantity,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                modifier = Modifier.padding(horizontal = 4.dp),
            ) {
                Text(
                    unitLabel(quantity, unit) + " ▾",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        } else {
            Text(
                quantityText(quantity, null).orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                color = if (quantity > 0.0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.widthIn(min = 28.dp).padding(horizontal = 4.dp),
            )
        }
        if (quantity > 0.0) {
            OutlinedIconButton(onClick = onPlus) { Text("+", style = MaterialTheme.typography.titleMedium) }
        } else {
            FilledIconButton(onClick = onPlus) { Text("+", style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/** [QuantityStepper] en Portefeuille : ronds doux (carrés en Précision), pastille en contour, et « + » plein tant que l'article n'y est pas. */
@Composable
private fun WalletStepper(quantity: Double, onMinus: () -> Unit, onPlus: () -> Unit, unit: String?, onQuantity: (() -> Unit)?, minusEnabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val number = MaterialTheme.typography.titleSmall.numbers()
    val button = Modifier.size(if (precision) 36.dp else 38.dp)
    val soft = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(
        containerColor = colors.surfaceContainerHighest, contentColor = colors.onSurface,
        disabledContainerColor = colors.surfaceContainerHighest, disabledContentColor = colors.onSurfaceVariant.copy(alpha = 0.6f),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledIconButton(onClick = onMinus, enabled = minusEnabled, colors = soft, shape = dotShape, modifier = button) { Text("−", style = MaterialTheme.typography.titleMedium) }
        if (onQuantity != null && quantity > 0.0) {
            Surface(onClick = onQuantity, shape = dotShape, color = Color.Transparent, border = if (precision) BorderStroke(1.dp, colors.primary) else BorderStroke(1.5.dp, colors.onSurface), modifier = Modifier.padding(horizontal = 5.dp)) {
                Text(unitLabel(quantity, unit) + " ▾", style = number, maxLines = 1, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
            }
        } else {
            Text(
                quantityText(quantity, null).orEmpty(), style = number,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.widthIn(min = 32.dp).padding(horizontal = 4.dp),
            )
        }
        if (quantity > 0.0) FilledIconButton(onClick = onPlus, colors = soft, shape = dotShape, modifier = button) { Text("+", style = MaterialTheme.typography.titleMedium) }
        else FilledIconButton(onClick = onPlus, shape = dotShape, modifier = button) { Text("+", style = MaterialTheme.typography.titleMedium) }
    }
}

/** « 2 kg », et « 2 u » quand il n'y a pas d'unité (pièces) : le « u » n'est qu'un affichage, rien n'est écrit (0.6.22). */
internal fun unitLabel(quantity: Double, unit: String?): String = quantityText(quantity, unit?.takeIf { it.isNotBlank() } ?: "u").orEmpty()

/** Unités proposées d'un appui ; « u » = pièces, enregistré sans unité. */
private val COMMON_UNITS = listOf("u", "kg", "g", "L", "cl", "lot")

/** Réglage de la quantité et de l'unité, ouvert par la pastille « 2 kg ▾ » (0.6.22, demande de Greg). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun UnitDialog(title: String, quantity: Double, unit: String?, onDismiss: () -> Unit, onSave: (Double, String?) -> Unit) {
    var qty by rememberSaveable { mutableStateOf(quantityText(quantity, null).orEmpty()) }
    var u by rememberSaveable { mutableStateOf(unit.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qty, onValueChange = { qty = it }, label = { Text(stringResource(R.string.list_qty)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal), modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(value = u, onValueChange = { u = it }, label = { Text(stringResource(R.string.list_unit)) }, singleLine = true, modifier = Modifier.weight(1f))
                }
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    COMMON_UNITS.forEach { c ->
                        val value = if (c == "u") "" else c
                        androidx.compose.material3.FilterChip(selected = u.trim() == value, onClick = { u = value }, label = { Text(c) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(parseQuantity(qty) ?: quantity, u.clean()) }, enabled = parseQuantity(qty) != null) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Séparation avant les rayons qui ne sont pas liés au type du magasin de la liste (0.6.11). */
@Composable
private fun OtherAislesHeader(text: String, start: androidx.compose.ui.unit.Dp = edge) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        if (!wallet) HorizontalDivider(thickness = 2.dp)
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            color = if (precision) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = start + if (wallet) 4.dp else 0.dp, top = 8.dp),
        )
    }
}

/**
 * Titre d'un groupe dans une liste (rayon, jour, section de la corbeille ou des problèmes) : petites capitales grises,
 * comme `h3.group` sur la page web (0.6.7). [start] : 0 dans un contenu déjà décalé.
 * En Précision, un bandeau collé au pavé qui suit ([attached]), espacé de ce qui précède sauf si [first].
 */
@Composable
internal fun GroupHeader(
    text: String, start: androidx.compose.ui.unit.Dp = edge, aside: String? = null, strongAside: Boolean = true, first: Boolean = start == 0.dp, attached: Boolean = true,
) {
    if (precision) {
        Row(
            Modifier.padding(start = start, end = start, top = if (first) 0.dp else 12.dp).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHighest, bandShape(attached))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            aside?.let { Aside(it, strongAside) }
        }
        return
    }
    // Portefeuille (0.7.0) : en gris, sans capitales, le complément (total, nombre) à droite.
    if (wallet) {
        Row(Modifier.fillMaxWidth().padding(start = start + 4.dp, end = start + 4.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            aside?.let { Aside(it, strongAside) }
        }
        return
    }
    Text(
        text.uppercase(java.util.Locale.FRANCE),
        style = MaterialTheme.typography.labelMedium,
        // Noms de catégories en couleur d'accent partout (0.6.21, demande de Greg).
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = start, top = 16.dp, bottom = 4.dp),
    )
}

/** Coins d'un bandeau de groupe en Précision : ceux du bas restent droits quand il est collé à ses lignes. */
internal fun bandShape(attached: Boolean) = (if (attached) 0.dp else 4.dp).let { androidx.compose.foundation.shape.RoundedCornerShape(4.dp, 4.dp, it, it) }
