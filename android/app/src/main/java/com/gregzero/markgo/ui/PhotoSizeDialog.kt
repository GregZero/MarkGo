package com.gregzero.markgo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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

/** Taille des nouvelles photos de cet appareil, et réduction des photos déjà enregistrées (0.6.5). */
@Composable
fun PhotoSizeDialog(
    current: PhotoSize,
    readOnly: Boolean,
    onSelect: (PhotoSize) -> Unit,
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
        title = { Text(stringResource(R.string.photo_size_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.photo_size_hint), style = MaterialTheme.typography.bodySmall)
                PhotoSize.entries.forEach { size ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = size == current, onClick = { onSelect(size) }).padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = size == current, onClick = null)
                        Text(
                            stringResource(sizeLabel(size), size.cardSide, size.productSide),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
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

private fun sizeLabel(size: PhotoSize) = when (size) {
    PhotoSize.NORMAL -> R.string.photo_size_normal
    PhotoSize.REDUCED -> R.string.photo_size_reduced
    PhotoSize.SMALL -> R.string.photo_size_small
}
