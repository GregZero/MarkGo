package com.gregzero.markgo.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.launch
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Barcode
import com.gregzero.markgo.core.OffProduct
import com.gregzero.markgo.core.ShoppingList
import com.gregzero.markgo.core.BarcodeFormats
import com.gregzero.markgo.core.PhotoSlot
import com.gregzero.markgo.core.Product
import com.gregzero.markgo.core.Store
import com.gregzero.markgo.core.Stored
import com.gregzero.markgo.core.Timestamps
import com.gregzero.markgo.core.newId

/** Appli Yuka sur Android. */
private const val YUKA_PACKAGE = "io.yuka.android"

/** Création ([original] nul, éventuellement avec un code-barres [preset]) ou modification d'un article du catalogue. */
@Composable
fun ProductEditScreen(
    original: Stored<Product>?,
    preset: Barcode?,
    stores: List<Store>,
    categories: List<String>,
    /** Photo actuelle de l'article (chemin), ou clé provisoire de celle prise dans l'ajout rapide (0.6.24). */
    photo: String?,
    onBack: () -> Unit,
    onSave: (Product, Stored<Product>?, Map<String, String?>) -> Unit,
    onDelete: (Stored<Product>) -> Unit,
    onAddPhoto: PhotoInput,
    loadPhoto: PhotoLoader,
    lists: List<ShoppingList> = emptyList(),
    lastListId: String? = null,
    onAddToList: (String, Product) -> Unit = { _, _ -> },
    /** Recherche Open Food Facts : code, puis (produit, clé de la photo, erreur). */
    onLookup: (String, (OffProduct?, String?, String?) -> Unit) -> Unit = { _, _ -> },
    photoBytes: suspend (String) -> ByteArray? = { null },
    onExtractColors: ((PhotoSource, (com.gregzero.markgo.core.PhotoColors.Result?) -> Unit) -> Unit)? = null,
    /** Nom et rayon préremplis d'un nouvel article (ajout rapide › Fiche complète, 0.6.20). */
    presetName: String? = null,
    presetCategory: String? = null,
    /** « + Nouveau magasin… » : crée le magasin et renvoie son id. */
    onCreateStore: ((String) -> String)? = null,
) {
    val product = original?.value
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(product?.name ?: presetName ?: "") }
    var brand by rememberSaveable { mutableStateOf(product?.brand ?: "") }
    var offStatus by rememberSaveable { mutableStateOf<String?>(null) }
    var addToList by rememberSaveable { mutableStateOf(false) }
    var barcodeValue by rememberSaveable { mutableStateOf(product?.barcode?.value ?: preset?.value ?: "") }
    var barcodeFormat by rememberSaveable { mutableStateOf(product?.barcode?.format ?: preset?.format ?: "EAN_13") }
    var category by rememberSaveable { mutableStateOf(product?.category ?: presetCategory ?: "") }
    var unit by rememberSaveable { mutableStateOf(product?.defaultUnit ?: "") }
    var storeId by rememberSaveable { mutableStateOf(product?.storeId) }
    var notes by rememberSaveable { mutableStateOf(product?.notes ?: "") }
    var photoKey by rememberSaveable { mutableStateOf(photo) }
    var color by rememberSaveable { mutableStateOf(product?.color) }
    var textColor by rememberSaveable { mutableStateOf(product?.textColor) }
    var bgColor by rememberSaveable { mutableStateOf(product?.bgColor) }
    var scanning by rememberSaveable { mutableStateOf(false) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    fun save() {
        if (name.isBlank()) {
            showErrors = true
            return
        }
        val now = Timestamps.now()
        val base = product ?: Product(id = newId(), name = name.trim(), createdAt = now, updatedAt = now)
        onSave(
            base.copy(
                name = name.trim(),
                brand = brand.clean(),
                barcode = barcodeValue.clean()?.let { Barcode(it, barcodeFormat) },
                category = category.clean(),
                defaultUnit = unit.clean(),
                storeId = storeId,
                notes = notes.clean(),
                color = color,
                textColor = textColor,
                bgColor = bgColor,
            ),
            original,
            mapOf(PhotoSlot.PHOTO to photoKey),
        )
    }

    val searching = stringResource(R.string.off_searching)
    val unknown = stringResource(R.string.off_unknown)
    val foundText = stringResource(R.string.off_found)
    val unreachable = stringResource(R.string.off_unreachable)
    /** Pré-remplit les champs vides depuis Open Food Facts (nom, marque, photo). */
    fun lookup() {
        val code = barcodeValue.trim()
        if (code.isEmpty()) return
        offStatus = searching
        onLookup(code) { found, offPhoto, error ->
            when {
                error != null -> offStatus = "$unreachable ($error)"
                found == null -> offStatus = unknown
                else -> {
                    if (name.isBlank()) found.name?.let { name = it }
                    if (brand.isBlank()) found.brand?.let { brand = it }
                    if (photoKey == null && offPhoto != null) photoKey = offPhoto
                    offStatus = "$foundText ${found.source} : " + listOfNotNull(found.name, found.brand).joinToString(" · ")
                }
            }
        }
    }
    // Code inconnu tout juste scanné : on interroge Open Food Facts tout de suite.
    LaunchedEffect(Unit) { if (original == null && preset != null && offStatus == null) lookup() }

    val lensMissing = stringResource(R.string.lens_missing)
    /** Envoie la photo de l'article à Google Lens (ou à l'appli Google, sinon au choix du système). */
    fun openLens(key: String) {
        scope.launch {
            val bytes = photoBytes(key) ?: return@launch
            val dir = File(context.cacheDir, "photos").apply { mkdirs() }
            val file = File(dir, "lens.jpg").apply { writeBytes(bytes) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            fun send(pkg: String?): Boolean {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    if (pkg != null) setPackage(pkg)
                }
                return try {
                    context.startActivity(if (pkg == null) Intent.createChooser(intent, null) else intent)
                    true
                } catch (_: ActivityNotFoundException) {
                    false
                }
            }
            if (!send("com.google.ar.lens") && !send("com.google.android.googlequicksearchbox") && !send(null)) {
                Toast.makeText(context, lensMissing, Toast.LENGTH_LONG).show()
            }
        }
    }

    // Valeurs à l'ouverture, pour avertir en quittant sans enregistrer (0.6.16).
    val initialFields = remember { listOf<Any?>(name, brand, barcodeValue, barcodeFormat, category, unit, storeId, notes, photoKey, color, textColor, bgColor) }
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
    val dirty = listOf<Any?>(name, brand, barcodeValue, barcodeFormat, category, unit, storeId, notes, photoKey, color, textColor, bgColor) != initialFields
    val back = leaveGuard(dirty, ::save, onBack)

    Scaffold(
        topBar = {
            DetailTopBar(
                stringResource(if (product == null) R.string.product_new_title else R.string.product_edit_title),
                icon = {
                    // Suit en direct le nom, le texte, la photo et les couleurs choisis (0.6.24, demande de Greg).
                    EntityIcon(IconShape.Product, name.ifBlank { "?" }, color, textColor, null, photoKey, loadPhoto, height = 40.dp, bgColor = bgColor)
                },
                actions = {
                    if (original != null) {
                        IconButton(onClick = { confirmDelete = true }) {
                            IconRes(R.drawable.ic_delete, stringResource(R.string.action_delete))
                        }
                    }
                    TextButton(onClick = ::save) { IconRes(R.drawable.ic_save, stringResource(R.string.save)) }
                },
            )
        },
        floatingActionButtonPosition = androidx.compose.material3.FabPosition.Center,
        floatingActionButton = { DetailButtons(back, alert = dirty) },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding()
                .verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Photo entière à gauche, nom et marque à droite, alignés en haut (0.6.10, demande de Greg).
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PhotoSlot(
                    stringResource(R.string.product_photo), photoKey, loadPhoto, onAddPhoto,
                    Modifier.width(112.dp).padding(top = 8.dp), aspect = 1f, whole = true,
                ) { photoKey = it }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.product_name)) },
                        isError = showErrors && name.isBlank(),
                        supportingText = if (showErrors && name.isBlank()) {
                            { Text(stringResource(R.string.edit_name_required)) }
                        } else null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = brand,
                        onValueChange = { brand = it },
                        label = { Text(stringResource(R.string.product_brand)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Row(verticalAlignment = Alignment.Top) {
                OutlinedTextField(
                    value = barcodeValue,
                    onValueChange = { barcodeValue = it },
                    label = { Text(stringResource(R.string.product_barcode)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = { scanning = true }, modifier = Modifier.padding(start = 8.dp, top = 8.dp)) {
                    Text(stringResource(R.string.scan_action))
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = ::lookup, enabled = barcodeValue.isNotBlank()) {
                    Text(stringResource(R.string.off_lookup))
                }
                OutlinedButton(onClick = { photoKey?.let(::openLens) }, enabled = photoKey != null) {
                    Text(stringResource(R.string.lens_search))
                }
            }
            offStatus?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Introuvable dans les bases libres : lien discret vers Yuka (0.6.21, demande de Greg ; pas d'API publique, le
            // code se scanne dans Yuka). Ouvre l'appli si elle est installée, sinon sa page sur le Play Store.
            if (offStatus == stringResource(R.string.off_unknown)) {
                Text(
                    stringResource(R.string.yuka_link),
                    style = externalLinkStyle().copy(fontSize = MaterialTheme.typography.bodySmall.fontSize),
                    modifier = Modifier.clickable {
                        val launch = context.packageManager.getLaunchIntentForPackage(YUKA_PACKAGE)
                            ?: android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=$YUKA_PACKAGE"))
                        runCatching { context.startActivity(launch) }
                    },
                )
            }
            if (barcodeValue.isNotBlank()) {
                Picker(
                    label = stringResource(R.string.edit_barcode_format),
                    selected = barcodeFormat,
                    options = (BarcodeFormats.ALL + barcodeFormat).distinct().map { it to it },
                    onSelect = { barcodeFormat = it },
                )
            }

            CategoryPicker(category, categories) { category = it }
            OutlinedTextField(
                value = unit,
                onValueChange = { unit = it },
                label = { Text(stringResource(R.string.product_unit)) },
                placeholder = { Text(stringResource(R.string.product_unit_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            // « + Nouveau magasin… » comme dans la fiche carte (0.6.23, demande de Greg).
            StorePicker(
                stores, storeId, null, { storeId = it }, onCreateStore,
                label = stringResource(R.string.product_store), none = stringResource(R.string.product_no_store),
            )
            // Couleurs de l'icône, comme les cartes et les magasins (0.6.13, demande de Greg) ; « depuis une photo » part
            // de la photo de l'article.
            Text(stringResource(R.string.icon_title), style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EntityIcon(IconShape.Product, name.ifBlank { "?" }, color, textColor, null, photoKey, loadPhoto, height = 48.dp, bgColor = bgColor)
            }
            ColorEditor(IconDraft(color, textColor, "", null, bgColor), photoKey, onExtractColors) {
                color = it.color
                textColor = it.textColor
                bgColor = it.bgColor
            }
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.product_notes)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            if (original != null) {
                OutlinedButton(onClick = { addToList = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.add_to_list_action))
                }
            }
            if (preset != null && original == null) {
                Text(
                    stringResource(R.string.product_from_scan),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (addToList && original != null) {
        AddToListDialog(
            product = original.value,
            lists = lists,
            lastListId = lastListId,
            onDismiss = { addToList = false },
            onPick = { listId -> addToList = false; onAddToList(listId, original.value) },
        )
    }

    if (confirmDelete && original != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.product_delete_title)) },
            text = { Text(stringResource(R.string.product_delete_text, original.value.name)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete(original) }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}
