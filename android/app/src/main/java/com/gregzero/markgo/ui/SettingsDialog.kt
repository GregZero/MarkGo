package com.gregzero.markgo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.media.PhotoSize

/**
 * Réglages de cet appareil (0.7.0) : taille de l'interface, taille des nouvelles photos et réduction des photos déjà
 * enregistrées. Rien n'est écrit dans le dossier synchronisé, sauf par « Réduire les photos existantes ».
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
    uiScale: UiScale,
    onSetUiScale: (UiScale) -> Unit,
    layouts: Map<LayoutScreen, BrowseLayout>,
    onSetLayout: (LayoutScreen, BrowseLayout) -> Unit,
    photoSize: PhotoSize,
    readOnly: Boolean,
    onSetPhotoSize: (PhotoSize) -> Unit,
    onShrink: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.photo_shrink)) },
            text = { Text(stringResource(R.string.photo_shrink_confirm)) },
            confirmButton = { TextButton(onClick = { confirm = false; onShrink(); onDismiss() }) { Text(stringResource(R.string.photo_shrink_go)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.ui_scale_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.ui_scale_hint), style = MaterialTheme.typography.bodySmall)
                UiScale.entries.forEach { scale ->
                    Choice(stringResource(scale.label), scale == uiScale) { onSetUiScale(scale) }
                }
                Text(
                    stringResource(R.string.layout_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 16.dp),
                )
                Text(stringResource(R.string.layout_hint), style = MaterialTheme.typography.bodySmall)
                LayoutScreen.entries.forEach { screen ->
                    val current = layouts[screen] ?: BrowseLayout.ROWS
                    Text(stringResource(screen.label), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        BrowseLayout.entries.forEachIndexed { i, l ->
                            SegmentedButton(
                                selected = l == current,
                                onClick = { onSetLayout(screen, l) },
                                shape = SegmentedButtonDefaults.itemShape(i, BrowseLayout.entries.size),
                                icon = {},
                            ) { Text(stringResource(layoutLabel(l)), maxLines = 1) }
                        }
                    }
                }
                Text(
                    stringResource(R.string.photo_size_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 16.dp),
                )
                Text(stringResource(R.string.photo_size_hint), style = MaterialTheme.typography.bodySmall)
                PhotoSize.entries.forEach { size ->
                    Choice(stringResource(sizeLabel(size), size.cardSide, size.productSide), size == photoSize) { onSetPhotoSize(size) }
                }
                if (!readOnly) {
                    OutlinedButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(stringResource(R.string.photo_shrink))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.browse_done)) } },
    )
}

/** Ligne d'un choix unique : bouton radio et libellé, toute la ligne est cliquable. */
@Composable
fun Choice(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, onClick = onSelect).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = 8.dp))
    }
}

private fun sizeLabel(size: PhotoSize) = when (size) {
    PhotoSize.NORMAL -> R.string.photo_size_normal
    PhotoSize.REDUCED -> R.string.photo_size_reduced
    PhotoSize.SMALL -> R.string.photo_size_small
}

internal fun layoutLabel(layout: BrowseLayout) = when (layout) {
    BrowseLayout.ROWS -> R.string.browse_layout_rows
    BrowseLayout.GRID -> R.string.browse_layout_grid
    BrowseLayout.SECTIONS -> R.string.layout_sections
}
