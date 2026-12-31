package com.gregzero.markgo.ui

import android.Manifest
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Account
import com.gregzero.markgo.core.Barcode
import com.gregzero.markgo.core.BarcodeFormats
import com.gregzero.markgo.core.Card
import com.gregzero.markgo.core.Store
import com.gregzero.markgo.core.PhotoSlot
import com.gregzero.markgo.core.Stored
import com.gregzero.markgo.core.iconLabel
import com.gregzero.markgo.core.PhotoColors

@Composable
fun CardEditScreen(
    original: Stored<Card>?,
    stores: List<Store>,
    onBack: () -> Unit,
    /** Photos actuelles de la carte (nom → chemin), vides pour une nouvelle carte. */
    photos: Map<String, String?>,
    onSave: (Card, Stored<Card>?, Map<String, String?>) -> Unit,
    onCreateStore: (String) -> String,
    onAddPhoto: PhotoInput,
    onAddIconPhoto: PhotoInput,
    loadPhoto: PhotoLoader,
    /** Types de magasin, dans l'ordre (0.6.11). */
    storeTypes: List<String> = emptyList(),
    onExtractColors: ((PhotoSource, (PhotoColors.Result?) -> Unit) -> Unit)? = null,
) {
    val card = original?.value
    var name by rememberSaveable { mutableStateOf(card?.name ?: "") }
    var storeId by rememberSaveable { mutableStateOf(card?.storeId) }
    var photoFront by rememberSaveable { mutableStateOf(photos[PhotoSlot.FRONT]) }
    var photoBack by rememberSaveable { mutableStateOf(photos[PhotoSlot.BACK]) }
    var scanning by rememberSaveable { mutableStateOf(false) }
    var barcodeValue by rememberSaveable { mutableStateOf(card?.barcode?.value ?: "") }
    var barcodeFormat by rememberSaveable { mutableStateOf(card?.barcode?.format ?: "EAN_13") }
    var cardNumber by rememberSaveable { mutableStateOf(card?.cardNumber ?: "") }
    var url by rememberSaveable { mutableStateOf(card?.account?.url ?: "") }
    var notes by rememberSaveable { mutableStateOf(card?.notes ?: "") }
    var color by rememberSaveable { mutableStateOf(card?.color) }
    var textColor by rememberSaveable { mutableStateOf(card?.textColor) }
    var bgColor by rememberSaveable { mutableStateOf(card?.bgColor) }
    var iconText by rememberSaveable { mutableStateOf(card?.iconText ?: "") }
    var iconPhoto by rememberSaveable { mutableStateOf(photos[PhotoSlot.ICON]) }
    var favorite by rememberSaveable { mutableStateOf(card?.favorite ?: false) }
    var type by rememberSaveable { mutableStateOf(card?.type ?: "") }
    var shares by rememberSaveable(stateSaver = SharesSaver) { mutableStateOf(card?.shares.orEmpty()) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    var newStoreDialog by rememberSaveable { mutableStateOf(false) }
    // Nom du magasin tout juste créé, affiché avant que la relecture du dossier ne le fasse apparaître.
    var newStoreName by rememberSaveable { mutableStateOf<String?>(null) }

    fun save() {
        if (name.isBlank()) {
            showErrors = true
            return
        }
        val base = card ?: Card.create(name.trim())
        // Seule l'adresse du site est gérée ; un ancien identifiant ou des notes de compte restent dans le fichier.
        val account = (card?.account ?: Account()).copy(url = url.clean()).takeUnless { it.isEmpty }
        onSave(
            base.copy(
                name = name.trim(),
                storeId = storeId,
                barcode = barcodeValue.clean()?.let { Barcode(it, barcodeFormat) },
                cardNumber = cardNumber.clean(),
                // Garde les champs du compte que cette version ne connaît pas (via raw) et remplace les autres.
                account = account,
                color = color,
                textColor = textColor,
                bgColor = bgColor,
                iconText = iconText.clean(),
                notes = notes.clean(),
                favorite = favorite,
                // Type propre à une carte sans magasin (0.6.11) ; avec un magasin, c'est celui du magasin.
                type = if (storeId == null) type.clean() else card?.type,
                shares = shares.ifEmpty { null },
            ),
            original,
            mapOf(PhotoSlot.FRONT to photoFront, PhotoSlot.BACK to photoBack, PhotoSlot.ICON to iconPhoto),
        )
    }

    // Valeurs à l'ouverture, pour avertir en quittant sans enregistrer (0.6.16).
    val initialFields = remember { listOf<Any?>(name, storeId, photoFront, photoBack, barcodeValue, barcodeFormat, cardNumber, url, notes, color, textColor, bgColor, iconText, iconPhoto, favorite, type, shares) }
    if (scanning) {
        ScanScreen(
            onResult = { code ->
                barcodeValue = code.value
                barcodeFormat = code.format
                scanning = false
            },
            onCancel = { scanning = false },
        )
        return
    }
    val dirty = listOf<Any?>(name, storeId, photoFront, photoBack, barcodeValue, barcodeFormat, cardNumber, url, notes, color, textColor, bgColor, iconText, iconPhoto, favorite, type, shares) != initialFields
    val back = leaveGuard(dirty, ::save, onBack)

    Scaffold(
        topBar = {
            DetailTopBar(
                if (card == null) stringResource(R.string.edit_new_title) else stringResource(R.string.edit_title, card.name),
                icon = {
                    // Suit en direct le nom, le texte, la photo et les couleurs choisis (0.6.24, demande de Greg).
                    EntityIcon(IconShape.Card, name.ifBlank { "?" }, color, textColor, iconText, iconPhoto, loadPhoto, height = 40.dp, bgColor = bgColor)
                },
                actions = {},
            )
        },
        floatingActionButtonPosition = androidx.compose.material3.FabPosition.Center,
        floatingActionButton = { DetailButtons(back, alert = dirty, onSave = ::save) },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding()
                .verticalScroll(rememberScrollState()).padding(start = edge, top = edge, end = edge, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.edit_name)) },
                isError = showErrors && name.isBlank(),
                supportingText = if (showErrors && name.isBlank()) {
                    { Text(stringResource(R.string.edit_name_required)) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            Picker(
                label = stringResource(R.string.card_store),
                selected = stores.firstOrNull { it.id == storeId }?.name
                    ?: newStoreName?.takeIf { storeId != null }
                    ?: stringResource(R.string.edit_no_store),
                options = listOf<Pair<String?, String>>(null to stringResource(R.string.edit_no_store)) +
                    stores.map { it.id to it.name } +
                    (NEW_STORE to stringResource(R.string.edit_new_store_option)),
                onSelect = { if (it == NEW_STORE) newStoreDialog = true else storeId = it },
                highlightLast = true,
            )
            val store = stores.firstOrNull { it.id == storeId }
            if (storeId == null) {
                CategoryPicker(type, storeTypes, storeType = true) { type = it }
            } else {
                Text(
                    store?.type?.let { stringResource(R.string.type_from_store, it) } ?: stringResource(R.string.type_from_store_none),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (card?.from == null) ShareField(shares, ShareKind.CARD) { shares = it }

            Row(verticalAlignment = Alignment.Top) {
                OutlinedTextField(
                    value = barcodeValue,
                    textStyle = androidx.compose.material3.LocalTextStyle.current.numbers(),
                    onValueChange = { barcodeValue = it },
                    label = { Text(stringResource(R.string.edit_barcode_value)) },
                    supportingText = { Text(stringResource(R.string.edit_barcode_hint)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                ScanFieldButton { scanning = true }
            }
            Picker(
                label = stringResource(R.string.edit_barcode_format),
                selected = barcodeFormat,
                options = (BarcodeFormats.ALL + barcodeFormat).distinct().map { it to it },
                onSelect = { barcodeFormat = it },
            )

            OutlinedTextField(
                value = cardNumber,
                textStyle = androidx.compose.material3.LocalTextStyle.current.numbers(),
                onValueChange = { cardNumber = it },
                label = { Text(stringResource(R.string.card_number)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            SectionTitle(stringResource(R.string.card_photos))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PhotoSlot(stringResource(R.string.photo_front), photoFront, loadPhoto, onAddPhoto, Modifier.weight(1f)) { photoFront = it }
                PhotoSlot(stringResource(R.string.photo_back), photoBack, loadPhoto, onAddPhoto, Modifier.weight(1f)) { photoBack = it }
            }

            IconEditor(name, IconDraft(color, textColor, iconText, iconPhoto, bgColor), loadPhoto, onAddIconPhoto, photoFront, onExtractColors) {
                bgColor = it.bgColor
                color = it.color
                textColor = it.textColor
                iconText = it.iconText
                iconPhoto = it.iconPhoto
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.card_favorite))
                    Text(
                        stringResource(R.string.card_favorite_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = favorite, onCheckedChange = { favorite = it })
            }

            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text(stringResource(R.string.card_url)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.card_notes)) },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (newStoreDialog) {
        NewStoreDialog(
            onDismiss = { newStoreDialog = false },
            onCreate = { name ->
                newStoreDialog = false
                newStoreName = name.trim()
                storeId = onCreateStore(name)
            },
        )
    }
}

private const val NEW_STORE = "\u0000new-store"

/**
 * Choix du magasin avec « + Nouveau magasin… » en dernier (comme dans la fiche carte), pour les passages en caisse
 * (0.6.16, demande de Greg). [onCreateStore] crée le magasin et renvoie son id ; null : pas de création possible.
 */
@Composable
internal fun StorePicker(
    stores: List<Store>,
    storeId: String?,
    fallbackName: String?,
    onSelect: (String?) -> Unit,
    onCreateStore: ((String) -> String)?,
    label: String = stringResource(R.string.card_store),
    none: String = stringResource(R.string.edit_no_store),
) {
    var dialog by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf<String?>(null) }
    Picker(
        label = label,
        selected = stores.firstOrNull { it.id == storeId }?.name ?: fallbackName ?: newName?.takeIf { storeId != null } ?: none,
        options = listOf<Pair<String?, String>>(null to none) + stores.map { it.id to it.name } +
            listOfNotNull(onCreateStore?.let { NEW_STORE to stringResource(R.string.edit_new_store_option) }),
        onSelect = { if (it == NEW_STORE) dialog = true else onSelect(it) },
        highlightLast = onCreateStore != null,
    )
    if (dialog && onCreateStore != null) {
        NewStoreDialog(onDismiss = { dialog = false }, onCreate = { name ->
            dialog = false
            newName = name.trim()
            onSelect(onCreateStore(name))
        })
    }
}

@Composable
private fun NewStoreDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_new_store)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.store_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Menu « Prendre une photo / Choisir une image », encadré comme les autres en Portefeuille. */
@Composable
private fun PhotoMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    if (wallet) FramedMenu(expanded, onDismiss, content) else DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, content = content)
}

/** Emplacement de photo : prise de vue ou choix d'une image, et retrait. */
@Composable
internal fun PhotoSlot(
    label: String,
    hash: String?,
    loadPhoto: PhotoLoader,
    onAddPhoto: PhotoInput,
    modifier: Modifier,
    /** Largeur / hauteur du cadre ; [whole] : photo entière, sans rognage (articles, 0.6.10). */
    aspect: Float = 1.586f,
    whole: Boolean = false,
    /** Sans photo, un appui ouvre directement l'appareil photo, sans le choix d'une image (ticket en caisse, 0.6.22). */
    cameraOnly: Boolean = false,
    /** Libellé sous la photo ; sans photo, il est dans le cadre. */
    caption: Boolean = true,
    onChange: (String?) -> Unit,
) {
    val context = LocalContext.current
    var pendingUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var menu by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf(false) }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingUri
        if (ok && uri != null) onAddPhoto(PhotoSource.Picked(uri)) { onChange(it) }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pendingUri = newCaptureUri(context).also { take.launch(it) }
        else Toast.makeText(context, R.string.camera_permission_denied, Toast.LENGTH_SHORT).show()
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onAddPhoto(PhotoSource.Picked(uri)) { onChange(it) }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            if (hash != null) {
                PhotoThumb(hash, loadPhoto, Modifier.fillMaxWidth(), aspect, whole) { viewer = true }
            } else {
                // Cadre en pointillés et libellé en accent (0.6.25, demande de Greg).
                val line = softAccent()
                Box(
                    Modifier.fillMaxWidth().aspectRatio(aspect).clip(if (precision) buttonShape else RoundedCornerShape(12.dp))
                        .clickable { if (cameraOnly) cameraPermission.launch(Manifest.permission.CAMERA) else menu = true }
                        .drawBehind {
                            val w = 1.dp.toPx()
                            drawRoundRect(
                                line,
                                topLeft = Offset(w / 2, w / 2),
                                size = Size(size.width - w, size.height - w),
                                cornerRadius = CornerRadius(12.dp.toPx()),
                                style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(4.dp),
                    )
                }
            }
            PhotoMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.photo_take)) }, onClick = {
                    menu = false
                    cameraPermission.launch(Manifest.permission.CAMERA)
                })
                DropdownMenuItem(text = { Text(stringResource(R.string.photo_pick)) }, onClick = {
                    menu = false
                    pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                })
                if (hash != null) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.photo_edit)) }, onClick = {
                        menu = false
                        onAddPhoto(PhotoSource.Existing(hash)) { onChange(it) }
                    })
                    DropdownMenuItem(text = { Text(stringResource(R.string.photo_remove)) }, onClick = {
                        menu = false
                        onChange(null)
                    })
                }
            }
        }
        if (hash != null && caption) Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
    }
    // Toucher une photo l'affiche en grand, avec ses options en bas (0.6.4).
    if (viewer && hash != null) {
        PhotoViewer(hash, loadPhoto, label, onDismiss = { viewer = false }) {
            ViewerAction(stringResource(R.string.photo_edit_short)) {
                viewer = false
                onAddPhoto(PhotoSource.Existing(hash)) { onChange(it) }
            }
            ViewerAction(stringResource(R.string.photo_take_short)) {
                viewer = false
                cameraPermission.launch(Manifest.permission.CAMERA)
            }
            ViewerAction(stringResource(R.string.photo_pick_short)) {
                viewer = false
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            ViewerAction(stringResource(R.string.photo_remove)) {
                viewer = false
                onChange(null)
            }
        }
    }
}

/** Fichier temporaire du cache pour la prise de vue (partagé par le FileProvider déclaré dans le manifeste). */
private fun newCaptureUri(context: Context): Uri {
    val dir = File(context.cacheDir, "photos").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val file = File(dir, "capture-${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
}

internal fun String.clean(): String? = trim().takeIf { it.isNotEmpty() }

/** Champ en lecture seule qui ouvre un menu de choix. */
@Composable
internal fun <T> Picker(label: String, selected: String, options: List<Pair<T, String>>, onSelect: (T) -> Unit, highlightLast: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { Text(if (open) "▴" else "▾") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        // Couche transparente qui capte le toucher, le champ en lecture seule le consommant sinon.
        Box(Modifier.matchParentSize().clickable { open = true })
        FramedMenu(expanded = open, onDismiss = { open = false }) {
            options.forEachIndexed { i, (value, text) ->
                // « + Nouveau magasin… » en gras et en couleur d'accent (0.6.12).
                val extra = highlightLast && i == options.lastIndex
                DropdownMenuItem(
                    text = {
                        Text(
                            text,
                            color = if (extra) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Unspecified,
                            fontWeight = if (extra) androidx.compose.ui.text.font.FontWeight.Bold else null,
                        )
                    },
                    onClick = { open = false; onSelect(value) },
                )
            }
        }
    }
}

/** État modifiable de l'icône d'une carte ou d'un magasin. */
class IconDraft(
    val color: String?,
    val textColor: String?,
    val iconText: String,
    val iconPhoto: String?,
    val bgColor: String? = null,
)

/** Section « Icône » : texte libre, petite photo, puis les trois couleurs nommées (0.6.11). L'aperçu est dans la barre du haut (0.6.25). */
@Composable
internal fun IconEditor(
    name: String,
    draft: IconDraft,
    loadPhoto: PhotoLoader,
    onAddIconPhoto: PhotoInput,
    /** Photo d'où tirer les couleurs (recto de la carte) ; sinon appareil photo ou galerie. */
    colorPhoto: String? = null,
    onExtractColors: ((PhotoSource, (PhotoColors.Result?) -> Unit) -> Unit)? = null,
    onChange: (IconDraft) -> Unit,
) {
    SectionTitle(stringResource(R.string.icon_title))
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = draft.iconText,
            onValueChange = { onChange(IconDraft(draft.color, draft.textColor, it.take(12), draft.iconPhoto, draft.bgColor)) },
            label = { Text(stringResource(R.string.icon_text)) },
            placeholder = { Text(iconLabel(name, null)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        PhotoSlot(stringResource(R.string.icon_photo), draft.iconPhoto, loadPhoto, onAddIconPhoto, Modifier.width(88.dp).padding(top = labelSpace()), aspect = 88f / 56f, caption = false) {
            onChange(IconDraft(draft.color, draft.textColor, draft.iconText, it, draft.bgColor))
        }
    }
    ColorEditor(draft, colorPhoto, onExtractColors, onChange)
}

/**
 * Couleurs de l'icône, claires et compactes (0.6.11, demande de Greg) : trois lignes nommées Contour / Lettre / Fond
 * avec la couleur actuelle ; un appui ouvre la palette. « Couleurs depuis une photo » remplit les trois.
 */
@Composable
internal fun ColorEditor(
    draft: IconDraft,
    colorPhoto: String?,
    onExtractColors: ((PhotoSource, (PhotoColors.Result?) -> Unit) -> Unit)?,
    onChange: (IconDraft) -> Unit,
) {
    var picking by remember { mutableStateOf<Int?>(null) }
    var fromPhotoMenu by remember { mutableStateOf(false) }
    var extracted by remember { mutableStateOf(false) }
    fun applyColors(r: PhotoColors.Result?) {
        if (r == null) return
        onChange(IconDraft(r.outline, r.letter, draft.iconText, draft.iconPhoto, r.background))
        extracted = true
    }
    val picker = rememberPhotoPicker { uri -> onExtractColors?.invoke(PhotoSource.Picked(uri), ::applyColors) }
    SectionTitle(stringResource(R.string.color_title))
    Column(if (wallet) Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, panelShape).panelBorder() else Modifier.fillMaxWidth().border(1.dp, softAccent(), RoundedCornerShape(12.dp))) {
        ColorLine(stringResource(R.string.color_outline), draft.color, stringResource(R.string.edit_no_color)) { picking = 0 }
        if (wallet) PanelLine(16.dp)
        ColorLine(stringResource(R.string.color_letter), draft.textColor, stringResource(R.string.edit_text_color_same)) { picking = 1 }
        if (wallet) PanelLine(16.dp)
        ColorLine(stringResource(R.string.color_background), draft.bgColor, stringResource(R.string.edit_bg_none)) { picking = 2 }
    }
    if (onExtractColors != null) {
        Box {
            AccentButton(
                stringResource(R.string.color_from_photo),
                onClick = { if (colorPhoto != null) onExtractColors(PhotoSource.Existing(colorPhoto), ::applyColors) else fromPhotoMenu = true },
                modifier = Modifier.fillMaxWidth(),
            )
            PhotoMenu(fromPhotoMenu, { fromPhotoMenu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.photo_take)) }, onClick = { fromPhotoMenu = false; picker.take() })
                DropdownMenuItem(text = { Text(stringResource(R.string.photo_pick)) }, onClick = { fromPhotoMenu = false; picker.pick() })
            }
        }
        if (extracted) Text(stringResource(R.string.color_from_photo_done), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    picking?.let { which ->
        val (label, none, current) = when (which) {
            0 -> Triple(R.string.color_outline, R.string.edit_no_color, draft.color)
            1 -> Triple(R.string.color_letter, R.string.edit_text_color_same, draft.textColor)
            else -> Triple(R.string.color_background, R.string.edit_bg_none, draft.bgColor)
        }
        PaletteDialog(stringResource(R.string.color_pick_title, stringResource(label)), current, stringResource(none), onDismiss = { picking = null }) { hex ->
            picking = null
            onChange(
                when (which) {
                    0 -> IconDraft(hex, draft.textColor, draft.iconText, draft.iconPhoto, draft.bgColor)
                    1 -> IconDraft(draft.color, hex, draft.iconText, draft.iconPhoto, draft.bgColor)
                    else -> IconDraft(draft.color, draft.textColor, draft.iconText, draft.iconPhoto, hex)
                },
            )
        }
    }
}

/** Une ligne de couleur : nom, pastille de la couleur actuelle (ou le choix « vide » en texte), flèche. */
@Composable
private fun ColorLine(label: String, hex: String?, none: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (hex == null) {
            Text(none, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Swatch(hex, 26.dp, selected = false)
        }
        Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
internal fun Swatch(hex: String, size: androidx.compose.ui.unit.Dp, selected: Boolean, onClick: (() -> Unit)? = null) {
    Box(
        Modifier.size(size)
            .background(parseColor(hex)!!, dotShape)
            .then(
                if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, dotShape)
                // Contour fin pour voir le blanc sur fond clair et le gris sur fond sombre.
                else Modifier.border(1.dp, MaterialTheme.colorScheme.outline, dotShape),
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    )
}

/** Palette complète : en tête le choix « vide » (Aucune, Comme le contour, Transparent), puis les couleurs sur 2 lignes. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PaletteDialog(title: String, selected: String?, none: String, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                androidx.compose.material3.FilterChip(selected = selected == null, onClick = { onPick(null) }, label = { Text(none) })
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    maxItemsInEachRow = 7,
                ) {
                    CARD_COLORS.forEach { hex -> Swatch(hex, 34.dp, hex.equals(selected, ignoreCase = true)) { onPick(hex) } }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Prise de vue ou choix d'une image dans la galerie, qui rend l'adresse de l'image. */
internal class PhotoPicker(val take: () -> Unit, val pick: () -> Unit)

@Composable
internal fun rememberPhotoPicker(onPicked: (Uri) -> Unit): PhotoPicker {
    val context = LocalContext.current
    var pendingUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingUri
        if (ok && uri != null) onPicked(uri)
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pendingUri = newCaptureUri(context).also { take.launch(it) }
        else Toast.makeText(context, R.string.camera_permission_denied, Toast.LENGTH_SHORT).show()
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) onPicked(uri) }
    return PhotoPicker(
        take = { cameraPermission.launch(Manifest.permission.CAMERA) },
        pick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
    )
}
