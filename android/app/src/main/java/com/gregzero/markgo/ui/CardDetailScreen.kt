package com.gregzero.markgo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ElevatedCard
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Card
import com.gregzero.markgo.core.PhotoSlot
import com.gregzero.markgo.core.Store
import com.gregzero.markgo.core.Stored

@Composable
fun CardDetailScreen(
    stored: Stored<Card>,
    store: Store?,
    readOnly: Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
    loadPhoto: PhotoLoader,
    /** Chemin de la photo nommée (front, back, icon) de la carte, ou null. */
    photo: (String) -> String?,
    /** Carte reçue d'un partage (0.8.0) : la copier chez moi, ou ne plus la voir. */
    onKeepCopy: () -> Unit = {},
    onHide: () -> Unit = {},
) {
    val card = stored.value
    var confirmDelete by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    var viewing by remember { mutableStateOf<String?>(null) }
    val link = card.account?.url?.trim()?.takeUnless { it.isEmpty() }
    val openLink = { link?.let { runCatching { uriHandler.openUri(if ("://" in it) it else "https://$it") } }; Unit }
    if (fullscreen && card.barcode != null) {
        BarcodeFullscreen(card) { fullscreen = false }
        return
    }

    Scaffold(
        topBar = {
            DetailTopBar(
                card.name,
                icon = {
                    EntityIcon(IconShape.Card, card.name, card.color, card.textColor, card.iconText, photo(PhotoSlot.ICON), loadPhoto, height = 40.dp, bgColor = card.bgColor)
                },
                actions = {
                    if (!card.canEdit) LockMark()
                    if (!readOnly) {
                        IconButton(onClick = onToggleFavorite) {
                            IconRes(
                                R.drawable.ic_star,
                                stringResource(R.string.action_favorite),
                                if (card.favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                        if (card.canEdit) IconButton(onClick = onEdit) { IconRes(R.drawable.ic_edit, stringResource(R.string.action_edit)) }
                        if (card.from == null) IconButton(onClick = { confirmDelete = true }) {
                            IconRes(R.drawable.ic_delete, stringResource(R.string.action_delete))
                        }
                    }
                },
            )
        },
        floatingActionButtonPosition = androidx.compose.material3.FabPosition.Center,
        floatingActionButton = { DetailButtons(onBack) },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = edge, top = edge, end = edge, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(edge),
        ) {
            SharedByHeader(card.from, card.updatedAt)
            val shareState = shareState(card.shares)
            val fromShare = card.from?.let { shareNames(null, it) }
            if (wallet) {
                // Portefeuille (0.7.0) : un ticket aux couleurs de la carte, puis les informations dans un pavé.
                CardTicket(Plastic(card.color, card.textColor, card.bgColor, card.name, card.iconText, null), card.favorite, card.barcode) { fullscreen = true }
                FieldsPanel(
                    listOfNotNull(
                        infoField(R.string.card_store, store?.name),
                        infoField(R.string.store_type, store?.type ?: card.type.takeIf { store == null }),
                        infoField(R.string.share_field_from, fromShare),
                        infoField(R.string.share_field_with, shareState),
                        infoField(R.string.card_number, card.cardNumber),
                        infoField(R.string.card_url, link, openLink),
                        infoField(R.string.card_notes, card.notes),
                    ),
                )
            } else {
                ClassicCardFields(card, store, link, openLink) { fullscreen = true }
                Field(stringResource(R.string.share_field_from), fromShare)
                Field(stringResource(R.string.share_field_with), shareState)
            }

            val photos = listOfNotNull(photo(PhotoSlot.FRONT), photo(PhotoSlot.BACK))
            if (photos.isNotEmpty()) {
                if (wallet) GroupHeader(stringResource(R.string.card_photos), start = 0.dp, attached = false)
                else Text(stringResource(R.string.card_photos), style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    photos.forEach { hash -> PhotoThumb(hash, loadPhoto, Modifier.weight(1f)) { viewing = hash } }
                    if (photos.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (card.from != null && !readOnly) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onKeepCopy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.share_keep)) }
                    OutlinedButton(onClick = onHide, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.share_hide_card)) }
                }
            }
        }
    }

    viewing?.let { PhotoViewer(it, loadPhoto, card.name, onDismiss = { viewing = null }) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_text, card.name)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/** Magasin, code-barres, numéro, lien et notes en Classique. */
@Composable
private fun ClassicCardFields(card: Card, store: Store?, link: String?, openLink: () -> Unit, onFullscreen: () -> Unit) {
    store?.let { Text(it.name, style = MaterialTheme.typography.bodyLarge) }

    card.barcode?.let { barcode ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BarcodeImage(barcode, Modifier.fillMaxWidth().clickable { onFullscreen() })
            TextButton(onClick = { onFullscreen() }) { Text(stringResource(R.string.fullscreen_open)) }
        }
    }

    Field(stringResource(R.string.card_number), card.cardNumber)
    link?.let { url ->
        Column {
            Text(stringResource(R.string.card_url), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                url,
                style = externalLinkStyle(),
                modifier = Modifier.clickable(onClick = openLink),
            )
        }
    }
    Field(stringResource(R.string.card_notes), card.notes)
}

@Composable
private fun Field(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer { Text(value, style = MaterialTheme.typography.bodyLarge) }
    }
}
