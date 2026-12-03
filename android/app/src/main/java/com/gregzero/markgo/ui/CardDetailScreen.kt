package com.gregzero.markgo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.BarcodeFormats
import com.gregzero.markgo.core.Card
import com.gregzero.markgo.core.Store
import com.gregzero.markgo.core.Stored

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardDetailScreen(
    stored: Stored<Card>,
    store: Store?,
    readOnly: Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
) {
    val card = stored.value
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(card.name, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) { IconRes(R.drawable.ic_back, stringResource(R.string.action_back)) }
                },
                actions = {
                    if (!readOnly) {
                        IconButton(onClick = onToggleFavorite) {
                            IconRes(
                                R.drawable.ic_star,
                                stringResource(R.string.action_favorite),
                                if (card.favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                        IconButton(onClick = onEdit) { IconRes(R.drawable.ic_edit, stringResource(R.string.action_edit)) }
                        IconButton(onClick = { confirmDelete = true }) {
                            IconRes(R.drawable.ic_delete, stringResource(R.string.action_delete))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardBadge(card.name, card.color, size = 64.dp)
                Column(Modifier.padding(start = 16.dp)) {
                    Text(card.name, style = MaterialTheme.typography.headlineSmall)
                    store?.let { Text(it.name, style = MaterialTheme.typography.bodyLarge) }
                }
            }

            card.barcode?.let { barcode ->
                // Le rendu graphique du code-barres (ZXing) arrive en 0.4.0 ; en attendant, la valeur en grand.
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.card_barcode), style = MaterialTheme.typography.labelLarge)
                        SelectionContainer {
                            Text(
                                barcode.value,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 26.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        Text(
                            if (BarcodeFormats.isKnown(barcode.format)) barcode.format
                            else stringResource(R.string.card_barcode_unknown_format, barcode.format),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }

            Field(stringResource(R.string.card_number), card.cardNumber)
            card.account?.takeUnless { it.isEmpty }?.let { account ->
                Text(stringResource(R.string.card_account), style = MaterialTheme.typography.titleMedium)
                Field(stringResource(R.string.card_login), account.login)
                Field(stringResource(R.string.card_url), account.url)
                Field(stringResource(R.string.card_account_notes), account.notes)
            }
            Field(stringResource(R.string.card_notes), card.notes)
        }
    }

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

@Composable
private fun Field(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer { Text(value, style = MaterialTheme.typography.bodyLarge) }
    }
}
