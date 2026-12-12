package com.gregzero.markgo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Snapshot
import com.gregzero.markgo.data.Perf
import kotlinx.coroutines.delay
import java.util.Locale

/** Temps mesurés dans l'appli (0.6.3), pour trouver ce qui ralentit avec le dossier de ce téléphone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerfScreen(snapshot: Snapshot, onBack: () -> Unit) {
    var stats by remember { mutableStateOf(Perf.all()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            stats = Perf.all()
        }
    }
    val itemCount = snapshot.lists.values.sumOf { it.items.size }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.perf_title)) },
                navigationIcon = { IconButton(onClick = onBack) { IconRes(R.drawable.ic_back, stringResource(R.string.action_back)) } },
                actions = { TextButton(onClick = { Perf.reset(); stats = Perf.all() }) { Text(stringResource(R.string.perf_reset)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(stringResource(R.string.perf_hint), style = MaterialTheme.typography.bodySmall)
                Text(
                    stringResource(
                        R.string.perf_folder, snapshot.cards.size, snapshot.stores.size, snapshot.products.size,
                        snapshot.lists.size, itemCount, snapshot.photos.size,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (stats.isEmpty()) item { Text(stringResource(R.string.perf_empty)) }
            items(stats.entries.toList(), key = { it.key }) { (name, s) ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(name, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (s.totalNanos == 0L) {
                                Text(stringResource(R.string.perf_count, s.count), style = MaterialTheme.typography.bodySmall)
                            } else {
                                Text(
                                    stringResource(R.string.perf_line, s.count, ms(s.meanMs), ms(s.maxMs), ms(s.lastMs), ms(s.totalMs)),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun ms(value: Double) = String.format(Locale.FRANCE, if (value < 10) "%.1f" else "%.0f", value)
