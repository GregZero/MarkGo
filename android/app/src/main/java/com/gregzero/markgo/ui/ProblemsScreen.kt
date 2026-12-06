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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.ConflictDetail
import com.gregzero.markgo.core.ConflictNewest
import com.gregzero.markgo.core.Problem
import com.gregzero.markgo.core.Snapshot
import com.gregzero.markgo.core.SyncConflict
import com.gregzero.markgo.core.Timestamps
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private val DATE_TIME = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(Locale.FRANCE)

/** Noms des champs affichés dans les différences entre deux versions. */
private val FIELD_LABELS = mapOf(
    "name" to "Nom", "notes" to "Notes", "storeId" to "Magasin", "productId" to "Article", "barcode" to "Code-barres",
    "cardNumber" to "Numéro", "account" to "Compte", "color" to "Couleur", "textColor" to "Couleur du texte",
    "bgColor" to "Fond de l'icône", "iconText" to "Texte de l'icône", "favorite" to "Favorite", "deletedAt" to "Supprimé le",
    "address" to "Adresse", "brand" to "Marque", "category" to "Rayon", "defaultUnit" to "Unité", "unit" to "Unité",
    "quantity" to "Quantité", "checked" to "Coché", "checkedAt" to "Coché le", "archived" to "Archivée", "demo" to "Démo",
)

/** Conflits Syncthing, fichiers illisibles et listes incomplètes (DATA_FORMAT.md § 6.3, § 6.4). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProblemsScreen(
    snapshot: Snapshot,
    readOnly: Boolean,
    onBack: () -> Unit,
    loadDetail: suspend (SyncConflict) -> ConflictDetail?,
    onResolve: (SyncConflict, Boolean) -> Unit,
    onDeleteFile: (Problem) -> Unit,
) {
    var deleting by remember { mutableStateOf<Problem?>(null) }
    val nothing = snapshot.conflicts.isEmpty() && snapshot.problems.isEmpty() && snapshot.ignoredListFolders.isEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.problems_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { IconRes(R.drawable.ic_back, stringResource(R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (nothing) {
                item {
                    Text(stringResource(R.string.problems_none), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(32.dp))
                }
            }
            if (snapshot.conflicts.isNotEmpty()) {
                item {
                    Section(stringResource(R.string.problems_conflicts, snapshot.conflicts.size))
                    Hint(stringResource(R.string.problems_hint))
                }
                items(snapshot.conflicts, key = { it.copyPath }) { conflict ->
                    ConflictCard(snapshot, conflict, readOnly, loadDetail, onResolve)
                }
            }
            if (snapshot.problems.isNotEmpty()) {
                item {
                    Section(stringResource(R.string.problems_files, snapshot.problems.size))
                    Hint(stringResource(R.string.problems_files_hint))
                }
                items(snapshot.problems, key = { "p" + it.path }) { problem ->
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(problem.path, style = MaterialTheme.typography.labelMedium)
                            Text(problem.message, modifier = Modifier.padding(top = 4.dp))
                            problem.detail?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (!readOnly) {
                                TextButton(onClick = { deleting = problem }, modifier = Modifier.align(Alignment.End)) {
                                    Text(stringResource(R.string.problems_delete_file))
                                }
                            }
                        }
                    }
                }
            }
            if (snapshot.ignoredListFolders.isNotEmpty()) {
                item {
                    Section(stringResource(R.string.problems_lists, snapshot.ignoredListFolders.size))
                    Hint(stringResource(R.string.problems_lists_hint))
                }
                items(snapshot.ignoredListFolders, key = { "l$it" }) { id ->
                    Text("lists/$id", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }

    deleting?.let { problem ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.problems_delete_title)) },
            text = { Text(stringResource(R.string.problems_delete_text, problem.path)) },
            confirmButton = {
                TextButton(onClick = { deleting = null; onDeleteFile(problem) }) { Text(stringResource(R.string.problems_delete_file)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun ConflictCard(
    snapshot: Snapshot,
    conflict: SyncConflict,
    readOnly: Boolean,
    loadDetail: suspend (SyncConflict) -> ConflictDetail?,
    onResolve: (SyncConflict, Boolean) -> Unit,
) {
    var detail by remember(conflict) { mutableStateOf<ConflictDetail?>(null) }
    LaunchedEffect(conflict) { detail = loadDetail(conflict) }
    val d = detail

    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(title(snapshot, d), style = MaterialTheme.typography.titleMedium)
            Text(conflict.originalPath, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (d == null) {
                Text(stringResource(R.string.problems_loading), modifier = Modifier.padding(top = 8.dp))
                return@Column
            }
            if (d.differences.isEmpty() && d.original != null && d.copy != null) {
                Text(stringResource(R.string.problems_same), modifier = Modifier.padding(top = 8.dp))
            }
            Version(
                label = stringResource(R.string.problems_original),
                newest = conflict.newest == ConflictNewest.ORIGINAL,
                raw = d.original,
                values = d.differences.map { it.field to it.original },
                snapshot = snapshot,
                onKeep = if (readOnly || d.original == null) null else ({ onResolve(conflict, false) }),
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Version(
                label = if (conflict.device != null && conflict.date != null) {
                    stringResource(R.string.problems_copy_from, conflict.device!!, conflict.date!!)
                } else {
                    stringResource(R.string.problems_copy)
                },
                newest = conflict.newest == ConflictNewest.COPY,
                raw = d.copy,
                values = d.differences.map { it.field to it.copy },
                snapshot = snapshot,
                onKeep = if (readOnly || d.copy == null) null else ({ onResolve(conflict, true) }),
            )
            if (!readOnly) {
                Text(
                    stringResource(R.string.problems_keep_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun Version(
    label: String,
    newest: Boolean,
    raw: JsonObject?,
    values: List<Pair<String, String?>>,
    snapshot: Snapshot,
    onKeep: (() -> Unit)?,
) {
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            if (newest) "$label · ${stringResource(R.string.problems_newest)}" else label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
        if (raw == null) {
            Text(stringResource(R.string.problems_unreadable_version), color = MaterialTheme.colorScheme.error)
            return@Column
        }
        updatedAt(raw)?.let { Text(stringResource(R.string.problems_modified, it), style = MaterialTheme.typography.bodySmall) }
        for ((field, value) in values) {
            Row {
                Text("${FIELD_LABELS[field] ?: field} : ", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(value?.let { readable(snapshot, field, it) } ?: stringResource(R.string.problems_empty_value), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (onKeep != null) {
            OutlinedButton(onClick = onKeep, modifier = Modifier.padding(top = 4.dp)) { Text(stringResource(R.string.problems_keep)) }
        }
    }
}

@Composable
private fun Section(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

/** Nom de l'objet en conflit : son nom, sinon celui de son article (élément de liste), sinon son fichier. */
private fun title(snapshot: Snapshot, d: ConflictDetail?): String {
    val raw = d?.original ?: d?.copy
    return raw?.string("name") ?: d?.copy?.string("name") ?: snapshot.product(raw?.string("productId"))?.name
        ?: d?.conflict?.originalPath?.substringAfterLast('/') ?: ""
}

private fun updatedAt(raw: JsonObject): String? =
    raw.string("updatedAt")?.let { runCatching { DATE_TIME.format(Timestamps.parse(it).atZone(ZoneId.systemDefault())) }.getOrNull() }

/** Valeur lisible : nom du magasin ou de l'article, oui/non, date, objet JSON sans accolades. */
private fun readable(snapshot: Snapshot, field: String, value: String): String = when {
    field == "storeId" -> snapshot.stores[value]?.value?.name ?: value
    field == "productId" -> snapshot.products[value]?.value?.name ?: value
    value == "true" -> "oui"
    value == "false" -> "non"
    field.endsWith("At") -> runCatching { DATE_TIME.format(Timestamps.parse(value).atZone(ZoneId.systemDefault())) }.getOrDefault(value)
    value.startsWith("{") -> value.removePrefix("{").removeSuffix("}").replace("\"", "").replace(",", ", ").replace(":", " : ")
    else -> value
}
