package com.gregzero.markgo.ui

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.luminance
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Display
import com.gregzero.markgo.core.History
import com.gregzero.markgo.core.Histories
import com.gregzero.markgo.core.MarkGoFolder
import com.gregzero.markgo.core.PhotoSlot
import com.gregzero.markgo.core.Product
import com.gregzero.markgo.core.aisle
import com.gregzero.markgo.core.ShoppingList
import com.gregzero.markgo.core.Snapshot
import com.gregzero.markgo.core.Store

/*
 * Fiches d'affichage (0.6.11, demande de Greg) : un appui sur un magasin ou un article montre d'abord ses informations ;
 * la modification passe par le crayon de la barre du haut, comme pour les cartes.
 */

/** Libellé et valeur, masqué si la valeur est vide. */
@Composable
internal fun InfoField(label: String, value: String?, onClick: (() -> Unit)? = null) {
    if (value.isNullOrBlank()) return
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        InfoValue(value, onClick)
    }
}

/** Valeur d'un champ : un lien si [onClick], sinon un texte à sélectionner. */
@Composable
internal fun InfoValue(value: String, onClick: (() -> Unit)?) {
    if (onClick != null) {
        Text(value, style = externalLinkStyle(), modifier = Modifier.clickable(onClick = onClick))
    } else {
        SelectionContainer { Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = if (wallet) nameWeight else null) }
    }
}

/**
 * Lien vers l'extérieur de l'appli (adresse, site web) : bleu souligné comme un lien de page web (0.6.20, demande de
 * Greg). La couleur d'accent reste pour la navigation dans l'appli.
 */
@Composable
internal fun externalLinkStyle(): androidx.compose.ui.text.TextStyle {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return MaterialTheme.typography.bodyLarge.copy(
        color = if (dark) androidx.compose.ui.graphics.Color(0xFF8AB4F8) else androidx.compose.ui.graphics.Color(0xFF1A0DAB),
        textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
    )
}

@Composable
fun StoreDetailScreen(
    store: Store,
    snapshot: Snapshot,
    readOnly: Boolean,
    loadPhoto: PhotoLoader,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenCard: (String) -> Unit,
    onOpenList: (String) -> Unit,
    onOpenCheckout: (String) -> Unit = {},
    onKeepCopy: () -> Unit = {},
    onHide: () -> Unit = {},
) {
    val context = LocalContext.current
    val recent = snapshot.activeCheckouts().filter { it.storeId == store.id }.take(RECENT_PURCHASES)
    val cards = snapshot.activeCards().filter { it.storeId == store.id }.sortedWith(compareBy<com.gregzero.markgo.core.Card> { !it.favorite }.thenBy(com.gregzero.markgo.core.FrenchOrder) { it.name })
    // Listes en cours qui ont des articles à acheter dont le magasin habituel est celui-ci (0.6.21, demande de Greg : une
    // liste n'est pas rattachée à un magasin), avec leur nombre.
    val forStore = snapshot.activeLists().associateWith { l ->
        snapshot.listItems(l.id).count { !it.checked && snapshot.product(it.productId)?.storeId == store.id }
    }
    val lists = forStore.filterValues { it > 0 }.keys.sortedWith(com.gregzero.markgo.core.FrenchOrder.by { it.name })
    val usual = snapshot.activeProducts().count { it.storeId == store.id }
    val site = webLink(store.address)
    val openAddress = {
        val target = site ?: ("geo:0,0?q=" + Uri.encode(store.address))
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
        Unit
    }
    Scaffold(
        topBar = {
            DetailTopBar(
                store.name,
                icon = {
                    EntityIcon(
                        IconShape.Store, store.name, store.color, store.textColor, store.iconText,
                        snapshot.photo(MarkGoFolder.STORES, store.id, PhotoSlot.ICON), loadPhoto, height = 40.dp, bgColor = store.bgColor,
                    )
                },
                actions = {
                    if (!store.canEdit) LockMark()
                    else if (!readOnly) IconButton(onClick = onEdit) { IconRes(R.drawable.ic_edit, stringResource(R.string.action_edit)) }
                },
            )
        },
        floatingActionButtonPosition = androidx.compose.material3.FabPosition.Center,
        floatingActionButton = { DetailButtons(onBack) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = edge, top = edge, end = edge, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(edge),
        ) {
            SharedByHeader(store.from, store.updatedAt)
            val fromShare = store.from?.let { shareNames(null, it) }
            val shareState = shareState(store.shares)
            // Adresse : un appui l'ouvre dans l'application de cartes, ou dans le navigateur si c'est un site web.
            if (wallet) {
                FieldsPanel(
                    listOfNotNull(
                        infoField(R.string.store_type, store.type),
                        infoField(R.string.store_address, store.address, openAddress),
                        infoField(R.string.store_notes, store.notes),
                        infoField(R.string.share_field_from, fromShare),
                        infoField(R.string.share_field_with, shareState),
                    ),
                )
            } else {
                store.type?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                InfoField(stringResource(R.string.store_address), store.address, openAddress)
                InfoField(stringResource(R.string.store_notes), store.notes)
                InfoField(stringResource(R.string.share_field_from), fromShare)
                InfoField(stringResource(R.string.share_field_with), shareState)
            }
            if (usual > 0) Text(pluralStringResource(R.plurals.store_products, usual, usual), style = MaterialTheme.typography.bodyMedium, color = if (wallet) MaterialTheme.colorScheme.onSurfaceVariant else androidx.compose.ui.graphics.Color.Unspecified, modifier = Modifier.padding(horizontal = if (wallet) 4.dp else 0.dp))
            if (cards.isNotEmpty()) {
                Column {
                    GroupHeader(stringResource(R.string.store_detail_cards), start = 0.dp)
                    if (wallet && !precision) {
                        // La carte elle-même, en petit.
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            cards.forEach { c ->
                                PlasticCard(c.plastic(snapshot), c.name, null, c.favorite, loadPhoto, Modifier.fillMaxWidth().height(82.dp), mini = true) { shape -> clip(shape).clickable { onOpenCard(c.id) } }
                            }
                        }
                    } else RowGroup(cards, 70.dp) { c ->
                        ListItem(
                            modifier = Modifier.clickable { onOpenCard(c.id) },
                            leadingContent = {
                                EntityIcon(IconShape.Card, c.name, c.color, c.textColor, c.iconText, snapshot.photo(MarkGoFolder.CARDS, c.id, PhotoSlot.ICON), loadPhoto, height = 36.dp, bgColor = c.bgColor)
                            },
                            headlineContent = { Text(c.name) },
                        )
                    }
                }
            }
            if (lists.isNotEmpty()) {
                Column {
                    GroupHeader(stringResource(R.string.store_detail_lists), start = 0.dp)
                    RowGroup(lists, 70.dp) { l ->
                        ListItem(
                            modifier = Modifier.clickable { onOpenList(l.id) },
                            leadingContent = { ListIcon(l, 32.dp) },
                            headlineContent = { Text(l.name) },
                            supportingContent = forStore[l]?.takeIf { it > 0 }?.let { n -> { Text(pluralStringResource(R.plurals.store_list_items, n, n)) } },
                        )
                    }
                }
            }
            // Derniers passages en caisse dans ce magasin (0.6.15).
            if (recent.isNotEmpty()) {
                Column {
                    GroupHeader(stringResource(R.string.recent_purchases), start = 0.dp)
                    RowGroup(recent, 72.dp, divider = {}) { c -> CheckoutRow(snapshot, c, loadPhoto) { onOpenCheckout(c.id) } }
                }
            }
            if (store.from != null && !readOnly) ReceivedActions(R.string.share_hide_store, onHide, onKeepCopy)
        }
    }
}

/** Couleurs officielles du Nutri-Score, de A à E. */
private val NUTRI_COLORS = listOf(0xFF038141, 0xFF85BB2F, 0xFFFECB02, 0xFFEE8100, 0xFFE63E11)
/** Couleurs du groupe NOVA, de 1 à 4. */
private val NOVA_COLORS = listOf(0xFF00AA00, 0xFFFFCC00, 0xFFFF6600, 0xFFFF0000)

/** Nutri-Score, NOVA et additifs d'Open Food Facts (0.6.21, demande de Greg), source citée. */
@Composable
private fun FactsRow(f: com.gregzero.markgo.core.OffProduct) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.product_facts), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            @Composable
            fun badge(text: String, color: Long) = Text(
                text,
                color = androidx.compose.ui.graphics.Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.background(androidx.compose.ui.graphics.Color(color), androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
            )
            f.nutriScore?.let { badge("Nutri-Score " + it.uppercase(), NUTRI_COLORS["abcde".indexOf(it)]) }
            f.nova?.let { badge("NOVA $it", NOVA_COLORS[it - 1]) }
        }
        if (f.additives.isNotEmpty()) {
            Text(pluralStringResource(R.plurals.product_additives, f.additives.size, f.additives.size) + " : " + f.additives.joinToString(", "), style = MaterialTheme.typography.bodyMedium)
        }
        Text(stringResource(R.string.product_facts_source), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Photo, marque, rayon et autres champs d'un article en Classique. */
@Composable
private fun ClassicProductFields(product: Product, snapshot: Snapshot, photo: String?, loadPhoto: PhotoLoader, onPhoto: () -> Unit) {
    if (photo != null || product.brand != null) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Un appui sur la photo l'affiche en grand.
            if (photo != null) PhotoThumb(photo, loadPhoto, Modifier.width(120.dp), 1f, true) { onPhoto() }
            product.brand?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    InfoField(stringResource(R.string.product_category), product.aisle)
    InfoField(stringResource(R.string.product_barcode), product.barcode?.let { "${it.value} (${it.format})" })
    InfoField(stringResource(R.string.product_unit), product.defaultUnit)
    InfoField(stringResource(R.string.product_store), snapshot.store(product.storeId)?.name)
    InfoField(stringResource(R.string.product_notes), product.notes)
}

/** Nombre de « Derniers achats » montrés sur les fiches magasin et article. */
private const val RECENT_PURCHASES = 5

@Composable
fun ProductDetailScreen(
    product: Product,
    snapshot: Snapshot,
    history: History,
    readOnly: Boolean,
    loadPhoto: PhotoLoader,
    lists: List<ShoppingList>,
    lastListId: String?,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onAddToList: (String, Product) -> Unit,
    onOpenCheckout: (String) -> Unit = {},
    /** Nutri-Score, NOVA et additifs d'Open Food Facts (0.6.21), lus en ligne à l'ouverture de la fiche. */
    onLookupFacts: (String, (com.gregzero.markgo.core.OffProduct?) -> Unit) -> Unit = { _, _ -> },
    /** Article venu d'un partage (0.8.0), absent de mon catalogue : l'y ajouter. */
    onAdopt: () -> Unit = {},
) {
    var viewing by remember { mutableStateOf(false) }
    var addToList by remember { mutableStateOf(false) }
    var facts by remember(product.barcode?.value) { mutableStateOf<com.gregzero.markgo.core.OffProduct?>(null) }
    androidx.compose.runtime.LaunchedEffect(product.barcode?.value) { product.barcode?.value?.let { code -> onLookupFacts(code) { facts = it } } }
    val photo = snapshot.photo(MarkGoFolder.PRODUCTS, product.id, PhotoSlot.PHOTO)
    val purchases = remember(snapshot, history, product.id) { Histories.purchases(snapshot, history).filter { it.productId == product.id } }
    Scaffold(
        topBar = {
            DetailTopBar(
                product.name,
                icon = { EntityIcon(IconShape.Product, product.name, product.color, product.textColor, null, photo, loadPhoto, height = 40.dp, bgColor = product.bgColor) },
                actions = {
                    if (!readOnly && !product.foreign) IconButton(onClick = onEdit) { IconRes(R.drawable.ic_edit, stringResource(R.string.action_edit)) }
                },
            )
        },
        floatingActionButtonPosition = androidx.compose.material3.FabPosition.Center,
        floatingActionButton = { DetailButtons(onBack) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = edge, top = edge, end = edge, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(edge),
        ) {
            if (wallet) {
                // Portefeuille (0.7.0) : photo à gauche, marque et rayon à côté, le reste dans un second pavé.
                val top = listOfNotNull(infoField(R.string.product_brand, product.brand), infoField(R.string.product_category, product.aisle))
                if (photo != null) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        PhotoThumb(photo, loadPhoto, Modifier.width(124.dp), 1f, true) { viewing = true }
                        FieldsPanel(top, Modifier.weight(1f), stacked = true)
                    }
                } else {
                    FieldsPanel(top)
                }
                FieldsPanel(
                    listOfNotNull(
                        infoField(R.string.product_barcode, product.barcode?.let { "${it.value} (${it.format})" }),
                        infoField(R.string.product_unit, product.defaultUnit),
                        infoField(R.string.product_store, snapshot.store(product.storeId)?.name),
                        infoField(R.string.product_notes, product.notes),
                    ),
                )
            } else ClassicProductFields(product, snapshot, photo, loadPhoto) { viewing = true }
            facts?.takeIf { it.nutriScore != null || it.nova != null || it.additives.isNotEmpty() }?.let { f -> if (wallet) Panel { Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) { FactsRow(f) } } else FactsRow(f) }
            if (purchases.isNotEmpty()) {
                val times = pluralStringResource(R.plurals.times, purchases.size, purchases.size)
                Text(
                    stringResource(R.string.product_bought, times, Display.ago(purchases.last().at)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Derniers achats (0.6.15) : date, magasin, quantité ; un appui ouvre le passage en caisse.
                Column {
                    GroupHeader(stringResource(R.string.recent_purchases), start = 0.dp)
                    val format = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM yyyy", java.util.Locale.FRANCE)
                    RowGroup(purchases.asReversed().take(RECENT_PURCHASES), 74.dp) { p ->
                        // Icône du magasin du passage (0.6.20, elle manquait).
                        val store = snapshot.store(p.storeId)
                        ListItem(
                            modifier = p.checkoutId?.let { id -> Modifier.clickable { onOpenCheckout(id) } } ?: Modifier,
                            leadingContent = {
                                if (store != null) {
                                    EntityIcon(
                                        IconShape.Store, store.name, store.color, store.textColor, store.iconText,
                                        snapshot.photo(MarkGoFolder.STORES, store.id, PhotoSlot.ICON), loadPhoto, height = 36.dp, bgColor = store.bgColor,
                                    )
                                } else {
                                    OutlineIcon(IconShape.Store, "?", null, height = 36.dp)
                                }
                            },
                            headlineContent = { Text(format.format(p.at.atZone(java.time.ZoneId.systemDefault())).replaceFirstChar { it.uppercase() }) },
                            supportingContent = listOfNotNull(snapshot.store(p.storeId)?.name, quantityText(p.quantity, null))
                                .joinToString(" · ").takeIf { it.isNotEmpty() }?.let { { Text(it) } },
                        )
                    }
                }
            }
            if (!readOnly && product.foreign) {
                OutlinedButton(onClick = onAdopt, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.share_adopt_product)) }
            }
            if (!readOnly) {
                Button(onClick = { addToList = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_to_list_action)) }
            }
        }
    }
    if (viewing && photo != null) PhotoViewer(photo, loadPhoto, product.name, onDismiss = { viewing = false })
    if (addToList) {
        AddToListDialog(product, lists, lastListId, onDismiss = { addToList = false }) { listId ->
            addToList = false
            onAddToList(listId, product)
        }
    }
}
