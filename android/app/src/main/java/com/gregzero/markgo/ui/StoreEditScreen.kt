package com.gregzero.markgo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Store
import com.gregzero.markgo.core.PhotoSlot
import com.gregzero.markgo.core.Stored
import com.gregzero.markgo.core.Timestamps
import com.gregzero.markgo.core.newId

/** Création ([original] nul) ou modification d'un magasin. */
@Composable
fun StoreEditScreen(
    original: Stored<Store>?,
    onBack: () -> Unit,
    /** Photos actuelles du magasin (nom → chemin), vides pour un nouveau magasin. */
    photos: Map<String, String?>,
    onSave: (Store, Stored<Store>?, Map<String, String?>) -> Unit,
    onDelete: (Stored<Store>) -> Unit,
    onAddIconPhoto: PhotoInput,
    loadPhoto: PhotoLoader,
    /** Types de magasin, dans l'ordre (0.6.11). */
    storeTypes: List<String> = emptyList(),
    onExtractColors: ((PhotoSource, (com.gregzero.markgo.core.PhotoColors.Result?) -> Unit) -> Unit)? = null,
) {
    val store = original?.value
    var name by rememberSaveable { mutableStateOf(store?.name ?: "") }
    var address by rememberSaveable { mutableStateOf(store?.address ?: "") }
    var notes by rememberSaveable { mutableStateOf(store?.notes ?: "") }
    var color by rememberSaveable { mutableStateOf(store?.color) }
    var textColor by rememberSaveable { mutableStateOf(store?.textColor) }
    var bgColor by rememberSaveable { mutableStateOf(store?.bgColor) }
    var iconText by rememberSaveable { mutableStateOf(store?.iconText ?: "") }
    var type by rememberSaveable { mutableStateOf(store?.type ?: "") }
    var iconPhoto by rememberSaveable { mutableStateOf(photos[PhotoSlot.ICON]) }
    var shares by rememberSaveable(stateSaver = SharesSaver) { mutableStateOf(store?.shares.orEmpty()) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    fun save() {
        if (name.isBlank()) {
            showErrors = true
            return
        }
        val now = Timestamps.now()
        val base = store ?: Store(id = newId(), name = name.trim(), createdAt = now, updatedAt = now)
        onSave(
            base.copy(
                name = name.trim(),
                address = address.trim().ifEmpty { null },
                notes = notes.trim().ifEmpty { null },
                color = color,
                textColor = textColor,
                bgColor = bgColor,
                iconText = iconText.trim().ifEmpty { null },
                type = type.trim().ifEmpty { null },
                shares = shares.ifEmpty { null },
            ),
            original,
            mapOf(PhotoSlot.ICON to iconPhoto),
        )
    }

    // Valeurs à l'ouverture, pour avertir en quittant sans enregistrer (0.6.16).
    val initialFields = remember { listOf<Any?>(name, address, notes, color, textColor, bgColor, iconText, type, iconPhoto, shares) }
    val dirty = listOf<Any?>(name, address, notes, color, textColor, bgColor, iconText, type, iconPhoto, shares) != initialFields
    val back = leaveGuard(dirty, ::save, onBack)

    Scaffold(
        topBar = {
            DetailTopBar(
                if (store == null) stringResource(R.string.store_new_title) else stringResource(R.string.edit_title, store.name),
                icon = {
                    // Suit en direct le nom, le texte, la photo et les couleurs choisis (0.6.24, demande de Greg).
                    EntityIcon(IconShape.Store, name.ifBlank { "?" }, color, textColor, iconText, iconPhoto, loadPhoto, height = 40.dp, bgColor = bgColor)
                },
                actions = {
                    if (original != null && store?.from == null) {
                        IconButton(onClick = { confirmDelete = true }) {
                            IconRes(R.drawable.ic_delete, stringResource(R.string.action_delete))
                        }
                    }
                },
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
                label = { Text(stringResource(R.string.store_name)) },
                isError = showErrors && name.isBlank(),
                supportingText = if (showErrors && name.isBlank()) {
                    { Text(stringResource(R.string.edit_name_required)) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            // Type de magasin (0.6.11) : les cartes du magasin en héritent.
            CategoryPicker(type, storeTypes, storeType = true) { type = it }
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text(stringResource(R.string.store_address)) },
                modifier = Modifier.fillMaxWidth(),
            )
            IconEditor(name, IconDraft(color, textColor, iconText, iconPhoto, bgColor), loadPhoto, onAddIconPhoto, iconPhoto, onExtractColors) {
                bgColor = it.bgColor
                color = it.color
                textColor = it.textColor
                iconText = it.iconText
                iconPhoto = it.iconPhoto
            }
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.store_notes)) },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            if (store?.from == null) ShareField(shares, ShareKind.STORE) { shares = it }
        }
    }

    if (confirmDelete && original != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.store_delete_title)) },
            text = { Text(stringResource(R.string.store_delete_text, original.value.name)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete(original) }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}
