package com.gregzero.markgo.ui

import android.net.Uri
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Barcode
import com.gregzero.markgo.core.BarcodeFormats
import com.gregzero.markgo.core.PhotoSlot
import com.gregzero.markgo.core.Product
import com.gregzero.markgo.core.Store
import com.gregzero.markgo.core.Stored
import com.gregzero.markgo.core.Timestamps
import com.gregzero.markgo.core.newId

/** Création ([original] nul, éventuellement avec un code-barres [preset]) ou modification d'un article du catalogue. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductEditScreen(
    original: Stored<Product>?,
    preset: Barcode?,
    stores: List<Store>,
    categories: List<String>,
    /** Photo actuelle de l'article (chemin), nulle pour un nouvel article. */
    photo: String?,
    onBack: () -> Unit,
    onSave: (Product, Stored<Product>?, Map<String, String?>) -> Unit,
    onDelete: (Stored<Product>) -> Unit,
    onAddPhoto: (Uri, (String) -> Unit) -> Unit,
    loadPhoto: PhotoLoader,
) {
    val product = original?.value
    var name by rememberSaveable { mutableStateOf(product?.name ?: "") }
    var barcodeValue by rememberSaveable { mutableStateOf(product?.barcode?.value ?: preset?.value ?: "") }
    var barcodeFormat by rememberSaveable { mutableStateOf(product?.barcode?.format ?: preset?.format ?: "EAN_13") }
    var category by rememberSaveable { mutableStateOf(product?.category ?: "") }
    var unit by rememberSaveable { mutableStateOf(product?.defaultUnit ?: "") }
    var storeId by rememberSaveable { mutableStateOf(product?.storeId) }
    var notes by rememberSaveable { mutableStateOf(product?.notes ?: "") }
    var photoKey by rememberSaveable { mutableStateOf(photo) }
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
                barcode = barcodeValue.clean()?.let { Barcode(it, barcodeFormat) },
                category = category.clean(),
                defaultUnit = unit.clean(),
                storeId = storeId,
                notes = notes.clean(),
            ),
            original,
            mapOf(PhotoSlot.PHOTO to photoKey),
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
                title = { Text(stringResource(if (product == null) R.string.product_new_title else R.string.product_edit_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { IconRes(R.drawable.ic_back, stringResource(R.string.action_back)) }
                },
                actions = {
                    if (original != null) {
                        IconButton(onClick = { confirmDelete = true }) {
                            IconRes(R.drawable.ic_delete, stringResource(R.string.action_delete))
                        }
                    }
                    TextButton(onClick = ::save) { Text(stringResource(R.string.save)) }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding()
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    modifier = Modifier.weight(1f),
                )
                PhotoSlot(stringResource(R.string.product_photo), photoKey, loadPhoto, onAddPhoto, Modifier.width(96.dp)) { photoKey = it }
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
            if (barcodeValue.isNotBlank()) {
                Picker(
                    label = stringResource(R.string.edit_barcode_format),
                    selected = barcodeFormat,
                    options = (BarcodeFormats.ALL + barcodeFormat).distinct().map { it to it },
                    onSelect = { barcodeFormat = it },
                )
            }

            OutlinedTextField(
                value = category,
                onValueChange = { category = it },
                label = { Text(stringResource(R.string.product_category)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            val others = categories.filter { it != category.trim() }
            if (others.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    others.forEach { c -> AssistChip(onClick = { category = c }, label = { Text(c) }) }
                }
            }
            OutlinedTextField(
                value = unit,
                onValueChange = { unit = it },
                label = { Text(stringResource(R.string.product_unit)) },
                placeholder = { Text(stringResource(R.string.product_unit_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Picker(
                label = stringResource(R.string.product_store),
                selected = stores.firstOrNull { it.id == storeId }?.name ?: stringResource(R.string.product_no_store),
                options = listOf<Pair<String?, String>>(null to stringResource(R.string.product_no_store)) + stores.map { it.id to it.name },
                onSelect = { storeId = it },
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.product_notes)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            if (preset != null && original == null) {
                Text(
                    stringResource(R.string.product_from_scan),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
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
