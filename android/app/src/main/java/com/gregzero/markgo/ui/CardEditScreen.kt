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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

@OptIn(ExperimentalMaterial3Api::class)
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
            ),
            original,
            mapOf(PhotoSlot.FRONT to photoFront, PhotoSlot.BACK to photoBack, PhotoSlot.ICON to iconPhoto),
        )
    }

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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (card == null) R.string.edit_new_title else R.string.edit_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { IconRes(R.drawable.ic_back, stringResource(R.string.action_back)) }
                },
                actions = { TextButton(onClick = ::save) { Text(stringResource(R.string.save)) } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding()
                .verticalScroll(rememberScrollState()).padding(16.dp),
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
                    (NEW_STORE to stringResource(R.string.edit_new_store)),
                onSelect = { if (it == NEW_STORE) newStoreDialog = true else storeId = it },
            )

            Row(verticalAlignment = Alignment.Top) {
                OutlinedTextField(
                    value = barcodeValue,
                    onValueChange = { barcodeValue = it },
                    label = { Text(stringResource(R.string.edit_barcode_value)) },
                    supportingText = { Text(stringResource(R.string.edit_barcode_hint)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = { scanning = true }, modifier = Modifier.padding(start = 8.dp, top = 8.dp)) {
                    Text(stringResource(R.string.scan_action))
                }
            }
            Picker(
                label = stringResource(R.string.edit_barcode_format),
                selected = barcodeFormat,
                options = (BarcodeFormats.ALL + barcodeFormat).distinct().map { it to it },
                onSelect = { barcodeFormat = it },
            )

            OutlinedTextField(
                value = cardNumber,
                onValueChange = { cardNumber = it },
                label = { Text(stringResource(R.string.card_number)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(stringResource(R.string.card_photos), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PhotoSlot(stringResource(R.string.photo_front), photoFront, loadPhoto, onAddPhoto, Modifier.weight(1f)) { photoFront = it }
                PhotoSlot(stringResource(R.string.photo_back), photoBack, loadPhoto, onAddPhoto, Modifier.weight(1f)) { photoBack = it }
            }

            IconEditor(IconShape.Card, name, IconDraft(color, textColor, iconText, iconPhoto, bgColor), loadPhoto, onAddIconPhoto) {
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
                Surface(
                    modifier = Modifier.fillMaxWidth().aspectRatio(aspect).clickable { menu = true },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Box(contentAlignment = Alignment.Center) { IconRes(R.drawable.ic_add, label) }
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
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
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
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
internal fun <T> Picker(label: String, selected: String, options: List<Pair<T, String>>, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        // Couche transparente qui capte le toucher, le champ en lecture seule le consommant sinon.
        Box(Modifier.matchParentSize().clickable { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (value, text) ->
                DropdownMenuItem(text = { Text(text) }, onClick = { open = false; onSelect(value) })
            }
        }
    }
}

@Composable
internal fun ColorRow(selected: String?, noneLabel: Int = R.string.edit_no_color, onSelect: (String?) -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = { onSelect(null) }) { Text(stringResource(noneLabel)) }
        CARD_COLORS.forEach { hex ->
            val isSelected = hex.equals(selected, ignoreCase = true)
            Box(
                Modifier.size(36.dp)
                    .background(parseColor(hex)!!, CircleShape)
                    .then(
                        if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        // Contour fin pour voir le blanc sur fond clair et le gris sur fond sombre.
                        else Modifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    )
                    .clickable { onSelect(hex) },
            )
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

/** Section « Icône » : aperçu, texte libre, petite photo, couleurs du contour et du texte. */
@Composable
internal fun IconEditor(
    shape: IconShape,
    name: String,
    draft: IconDraft,
    loadPhoto: PhotoLoader,
    onAddIconPhoto: PhotoInput,
    onChange: (IconDraft) -> Unit,
) {
    Text(stringResource(R.string.icon_title), style = MaterialTheme.typography.titleSmall)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        EntityIcon(shape, name.ifBlank { "?" }, draft.color, draft.textColor, draft.iconText, draft.iconPhoto, loadPhoto, height = 56.dp, bgColor = draft.bgColor)
        OutlinedTextField(
            value = draft.iconText,
            onValueChange = { onChange(IconDraft(draft.color, draft.textColor, it.take(12), draft.iconPhoto, draft.bgColor)) },
            label = { Text(stringResource(R.string.icon_text)) },
            placeholder = { Text(iconLabel(name, null)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        PhotoSlot(stringResource(R.string.icon_photo), draft.iconPhoto, loadPhoto, onAddIconPhoto, Modifier.width(88.dp)) {
            onChange(IconDraft(draft.color, draft.textColor, draft.iconText, it, draft.bgColor))
        }
    }
    Text(stringResource(R.string.edit_color), style = MaterialTheme.typography.titleSmall)
    ColorRow(draft.color) { onChange(IconDraft(it, draft.textColor, draft.iconText, draft.iconPhoto, draft.bgColor)) }
    Text(stringResource(R.string.edit_text_color), style = MaterialTheme.typography.titleSmall)
    ColorRow(draft.textColor, noneLabel = R.string.edit_text_color_same) {
        onChange(IconDraft(draft.color, it, draft.iconText, draft.iconPhoto, draft.bgColor))
    }
    Text(stringResource(R.string.edit_bg_color), style = MaterialTheme.typography.titleSmall)
    ColorRow(draft.bgColor, noneLabel = R.string.edit_bg_none) {
        onChange(IconDraft(draft.color, draft.textColor, draft.iconText, draft.iconPhoto, it))
    }
}
