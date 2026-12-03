package com.gregzero.markgo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Card
import com.gregzero.markgo.core.DemoData
import com.gregzero.markgo.core.Snapshot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardListScreen(
    snapshot: Snapshot,
    readOnly: Boolean,
    banners: @Composable () -> Unit,
    onOpen: (String) -> Unit,
    onAdd: () -> Unit,
    onRefresh: () -> Unit,
    onChangeFolder: () -> Unit,
    onAddDemo: () -> Unit,
    onRemoveDemo: () -> Unit,
    onImportLoyalty: () -> Unit,
) {
    // Épinglées d'abord, puis par nom.
    val cards = remember(snapshot) {
        snapshot.activeCards().sortedWith(compareBy<Card>({ !it.favorite }, { it.name.lowercase() }))
    }
    var menu by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.cards_title)) },
                actions = {
                    IconButton(onClick = onRefresh) { IconRes(R.drawable.ic_refresh, stringResource(R.string.action_refresh)) }
                    Box {
                        IconButton(onClick = { menu = true }) { IconRes(R.drawable.ic_more, stringResource(R.string.action_more)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.folder_change)) },
                                onClick = { menu = false; onChangeFolder() },
                            )
                            if (!readOnly) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.import_loyalty)) },
                                    onClick = { menu = false; onImportLoyalty() },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.demo_add)) },
                                    onClick = { menu = false; onAddDemo() },
                                )
                                if (DemoData.hasActive(snapshot)) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.demo_remove)) },
                                        onClick = { menu = false; onRemoveDemo() },
                                    )
                                }
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.about_version, appVersion())) },
                                onClick = { menu = false },
                                enabled = false,
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (!readOnly) {
                FloatingActionButton(onClick = onAdd) { IconRes(R.drawable.ic_add, stringResource(R.string.action_add_card)) }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 88.dp),
        ) {
            item { Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { banners() } }
            if (cards.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.cards_empty),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                    )
                }
            }
            items(cards, key = { it.id }) { card ->
                ListItem(
                    modifier = Modifier.clickable { onOpen(card.id) },
                    leadingContent = { CardBadge(card.name, card.color) },
                    supportingContent = {
                        val store = snapshot.store(card.storeId)?.name
                        val code = card.cardNumber ?: card.barcode?.value
                        val demo = if (card.demo) stringResource(R.string.demo_label) else null
                        listOfNotNull(demo, store, code).joinToString(" · ").takeIf { it.isNotEmpty() }?.let { Text(it, maxLines = 1) }
                    },
                    trailingContent = if (card.favorite) {
                        { IconRes(R.drawable.ic_star, null, MaterialTheme.colorScheme.primary) }
                    } else null,
                ) {
                    Text(card.name)
                }
                HorizontalDivider(modifier = Modifier.padding(start = 80.dp))
            }
        }
    }
}
