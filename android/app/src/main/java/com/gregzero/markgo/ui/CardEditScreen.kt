package com.gregzero.markgo.ui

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
import com.gregzero.markgo.core.Stored

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardEditScreen(
    original: Stored<Card>?,
    stores: List<Store>,
    onBack: () -> Unit,
    onSave: (Card, Stored<Card>?) -> Unit,
    onCreateStore: (String) -> String,
) {
    val card = original?.value
    var name by rememberSaveable { mutableStateOf(card?.name ?: "") }
    var storeId by rememberSaveable { mutableStateOf(card?.storeId) }
    var barcodeValue by rememberSaveable { mutableStateOf(card?.barcode?.value ?: "") }
    var barcodeFormat by rememberSaveable { mutableStateOf(card?.barcode?.format ?: "EAN_13") }
    var cardNumber by rememberSaveable { mutableStateOf(card?.cardNumber ?: "") }
    var login by rememberSaveable { mutableStateOf(card?.account?.login ?: "") }
    var url by rememberSaveable { mutableStateOf(card?.account?.url ?: "") }
    var accountNotes by rememberSaveable { mutableStateOf(card?.account?.notes ?: "") }
    var notes by rememberSaveable { mutableStateOf(card?.notes ?: "") }
    var color by rememberSaveable { mutableStateOf(card?.color) }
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
        val account = Account(login.clean(), url.clean(), accountNotes.clean()).takeUnless { it.isEmpty }
        onSave(
            base.copy(
                name = name.trim(),
                storeId = storeId,
                barcode = barcodeValue.clean()?.let { Barcode(it, barcodeFormat) },
                cardNumber = cardNumber.clean(),
                // Garde les champs du compte que cette version ne connaît pas (via raw) et remplace les autres.
                account = account,
                color = color,
                notes = notes.clean(),
                favorite = favorite,
            ),
            original,
        )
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

            OutlinedTextField(
                value = barcodeValue,
                onValueChange = { barcodeValue = it },
                label = { Text(stringResource(R.string.edit_barcode_value)) },
                supportingText = { Text(stringResource(R.string.edit_barcode_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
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

            Text(stringResource(R.string.edit_color), style = MaterialTheme.typography.titleSmall)
            ColorRow(color) { color = it }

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

            Text(stringResource(R.string.card_account), style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                value = login,
                onValueChange = { login = it },
                label = { Text(stringResource(R.string.card_login)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text(stringResource(R.string.card_url)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = accountNotes,
                onValueChange = { accountNotes = it },
                label = { Text(stringResource(R.string.card_account_notes)) },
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

private fun String.clean(): String? = trim().takeIf { it.isNotEmpty() }

/** Champ en lecture seule qui ouvre un menu de choix. */
@Composable
private fun <T> Picker(label: String, selected: String, options: List<Pair<T, String>>, onSelect: (T) -> Unit) {
    var open by androidx.compose.runtime.remember { mutableStateOf(false) }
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
private fun ColorRow(selected: String?, onSelect: (String?) -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = { onSelect(null) }) { Text(stringResource(R.string.edit_no_color)) }
        CARD_COLORS.forEach { hex ->
            val isSelected = hex.equals(selected, ignoreCase = true)
            Box(
                Modifier.size(36.dp)
                    .background(parseColor(hex)!!, CircleShape)
                    .then(
                        if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        else Modifier,
                    )
                    .clickable { onSelect(hex) },
            )
        }
    }
}
