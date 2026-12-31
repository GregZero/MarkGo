package com.gregzero.markgo.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Display
import com.gregzero.markgo.core.MarkGoFolder
import com.gregzero.markgo.core.Origin
import com.gregzero.markgo.core.Person
import com.gregzero.markgo.core.ShareInfo
import com.gregzero.markgo.core.SharedFolderStore
import com.gregzero.markgo.core.ShareRight
import com.gregzero.markgo.core.ShoppingList
import com.gregzero.markgo.core.Snapshot
import com.gregzero.markgo.core.contrastRatio
import com.gregzero.markgo.core.iconLabel
import java.time.Instant

// Partages (0.8.0, DATA_FORMAT.md § 13) : mêmes écrans et mêmes textes que la page web (web/js/app.js).

/** Personnes à montrer à droite d'une fiche ; [received] : la fiche vient d'elles (pastille pleine), sinon je la leur partage (contour). */
class ShareBadge(val people: List<Person>, val received: Boolean)

internal fun Snapshot.badge(shares: List<ShareRight>?, from: Origin?): ShareBadge? = when {
    from != null -> ShareBadge(listOf(person(from.by)), received = true)
    shares.isNullOrEmpty() -> null
    else -> sharedWith(shares).takeIf { it.isNotEmpty() }?.let { ShareBadge(it, received = false) }
}

private fun Snapshot.openShares() = sharing.shares.filter { it.error == null }

private fun Snapshot.shareNames(shares: List<ShareRight>?, from: Origin?): String? {
    val ids = if (from != null) listOf(from.share) else shares.orEmpty().map { it.id }
    return openShares().filter { it.id in ids }.joinToString(", ") { it.name }.ifEmpty { null }
}

/** Ligne d'une liste dans l'onglet : « de Léa » ou « Maison ». */
internal fun Snapshot.shareLabel(list: ShoppingList, fromLabel: (String) -> String): String? =
    list.from?.let { fromLabel(person(it.by).name) } ?: shareNames(list.shares, null)

/** Ce que les écrans doivent savoir des partages, et de quoi ajouter un dossier partagé depuis n'importe où. */
class SharingScope(val snapshot: Snapshot?, val readOnly: Boolean, val choose: (target: String?) -> Unit, val profile: () -> Unit)

internal val LocalSharing = staticCompositionLocalOf { SharingScope(null, true, {}, {}) }

private enum class Flow { None, Profile, ProfileThenChoose }

/** Fenêtres du pseudo et du choix d'un dossier partagé, ouvertes depuis « Partage et dossiers » ou un champ « Partager avec ». */
@Composable
internal fun ProvideSharing(vm: AppViewModel, state: UiState, snapshot: Snapshot, readOnly: Boolean, content: @Composable () -> Unit) {
    var flow by rememberSaveable { mutableStateOf(Flow.None) }
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? -> if (uri != null) vm.openShare(uri, target) }
    val me = snapshot.sharing.me
    val scope = remember(snapshot, readOnly) {
        SharingScope(
            snapshot, readOnly,
            choose = {
                target = it
                if (me == null || me.demo) flow = Flow.ProfileThenChoose else picker.launch(null)
            },
            profile = { flow = Flow.Profile },
        )
    }
    CompositionLocalProvider(LocalSharing provides scope) { content() }
    if (flow != Flow.None) ProfileDialog(me, { flow = Flow.None }) { name, color ->
        vm.saveProfile(name, color)
        if (flow == Flow.ProfileThenChoose) picker.launch(null)
        flow = Flow.None
    }
    state.emptyShare?.let { empty ->
        AlertDialog(
            onDismissRequest = vm::cancelShare,
            title = { Text(stringResource(R.string.share_prepare_title)) },
            text = { Text(stringResource(R.string.share_prepare_text, empty.name)) },
            confirmButton = { TextButton(onClick = { vm.openShare(empty.uri, empty.target, prepare = true) }) { Text(stringResource(R.string.share_prepare_ok)) } },
            dismissButton = { TextButton(onClick = vm::cancelShare) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileDialog(me: Person?, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(me?.name.orEmpty()) }
    var color by rememberSaveable { mutableStateOf(me?.color ?: "#1976D2") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Avatar(Person("", name, color), full = true, size = 38.dp, ring = null)
                    OutlinedTextField(name, { name = it.take(20) }, Modifier.weight(1f), label = { Text(stringResource(R.string.profile_name)) }, singleLine = true)
                }
                Text(stringResource(R.string.profile_color), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CARD_COLORS.forEach { hex -> Swatch(hex, 30.dp, hex.equals(color, ignoreCase = true)) { color = hex } }
                }
                Hint(stringResource(R.string.profile_hint))
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim(), color) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun NameDialog(title: Int, ok: Int, hint: Int, value: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(value) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.share_name)) },
                    placeholder = { Text(stringResource(R.string.share_name_example)) }, singleLine = true,
                )
                Hint(stringResource(hint))
            }
        },
        confirmButton = { TextButton(onClick = { onOk(name.trim()) }, enabled = name.isNotBlank()) { Text(stringResource(ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

// --- Pastilles ---

private const val WHITE = "#FFFFFF"
private const val GREY = "#455A64"

/** Pastille ronde à l'initiale d'une personne : pleine si ça vient d'elle, en contour si je partage avec elle. */
@Composable
internal fun Avatar(person: Person, full: Boolean, size: Dp = 21.dp, ring: Color? = MaterialTheme.colorScheme.surface) {
    val hex = person.color?.takeIf { parseColor(it) != null }?.takeIf { full || contrastRatio(it, WHITE) >= 1.6 } ?: GREY
    val fill = parseColor(hex)!!
    // Même encre que la page web (contrastColor de core.js).
    val ink = if (0.299f * fill.red + 0.587f * fill.green + 0.114f * fill.blue > 150 / 255f) Color(0xFF212121) else Color.White
    Disc(iconLabel(person.name, null), fill, ink, full, size, ring, size * 0.55f, person.name)
}

@Composable
private fun Disc(text: String, color: Color, ink: Color, full: Boolean, size: Dp, ring: Color?, textSize: Dp, description: String) {
    val fontSize = with(LocalDensity.current) { textSize.toSp() }
    Box(
        Modifier.clearAndSetSemantics { contentDescription = description }
            .then(if (ring != null) Modifier.background(ring, CircleShape).padding(2.dp) else Modifier)
            .size(size).background(if (full) color else Color.White, CircleShape)
            .then(if (full) Modifier else Modifier.border(2.dp, color, CircleShape)),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (full) ink else color, style = TextStyle(fontSize = fontSize, lineHeight = fontSize, fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false)
    }
}

/** Deux pastilles au plus, l'une sur l'autre ; au-delà, la première puis « +n ». */
@Composable
internal fun Avatars(badge: ShareBadge, modifier: Modifier = Modifier, ring: Color = MaterialTheme.colorScheme.surface) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy((-11).dp)) {
        val many = badge.people.size > 2
        (if (many) badge.people.take(1) else badge.people).forEach { Avatar(it, badge.received, ring = ring) }
        if (many) Disc("+${badge.people.size - 1}", Color(0xFF546E7A), Color.White, false, 21.dp, ring, 9.dp, badge.people.drop(1).joinToString(", ") { it.name })
    }
}

/** Cadenas de la barre du haut d'une fiche reçue en lecture seule. */
@Composable
internal fun LockMark(label: Int = R.string.share_right_read) {
    Icon(painterResource(R.drawable.ic_lock), stringResource(label), Modifier.padding(horizontal = 12.dp).size(22.dp))
}

// --- Fiches ---

@Composable
internal fun badge(shares: List<ShareRight>?, from: Origin?): ShareBadge? = LocalSharing.current.snapshot?.badge(shares, from)

@Composable
private fun joinNames(names: List<String>): String? = when (names.size) {
    0 -> null
    1 -> names[0]
    else -> stringResource(R.string.share_line_and, names.dropLast(1).joinToString(", "), names.last())
}

/** Noms des partages d'une fiche : « Maison, Famille ». */
@Composable
internal fun shareNames(shares: List<ShareRight>?, from: Origin?): String? = LocalSharing.current.snapshot?.shareNames(shares, from)

/** Ma fiche partagée : « Maison (lecture seule), Famille (modification) ». */
@Composable
internal fun shareState(shares: List<ShareRight>?): String? {
    val snapshot = LocalSharing.current.snapshot ?: return null
    val edit = stringResource(R.string.share_right_edit).lowercase()
    val read = stringResource(R.string.share_right_read).lowercase()
    return snapshot.openShares().mapNotNull { s -> shares?.firstOrNull { it.id == s.id }?.let { "${s.name} (${if (it.right == ShareRight.EDIT) edit else read})" } }
        .joinToString(", ").ifEmpty { null }
}

/** « Partagée avec Léa et Tom », ou « Partagée par Léa, lecture seule ». */
@Composable
internal fun shareLine(shares: List<ShareRight>?, from: Origin?): String? {
    val snapshot = LocalSharing.current.snapshot ?: return null
    if (from != null) {
        return stringResource(if (from.right == ShareRight.EDIT) R.string.share_line_by else R.string.share_line_by_read, snapshot.person(from.by).name)
    }
    if (shares.isNullOrEmpty()) return null
    return joinNames(snapshot.sharedWith(shares).map { it.name })?.let { stringResource(R.string.share_line_with, it) }
}

/** Haut d'une fiche reçue : qui la partage, le droit et la date. */
@Composable
internal fun SharedByHeader(from: Origin?, updatedAt: Instant?, line: Int = R.string.share_line_by) {
    val snapshot = LocalSharing.current.snapshot
    if (from == null || snapshot == null) return
    val person = snapshot.person(from.by)
    val right = stringResource(if (from.right == ShareRight.EDIT) R.string.share_right_edit else R.string.share_right_read)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Avatar(person, full = true, size = 38.dp, ring = null)
        Column {
            Text(stringResource(line, person.name), style = MaterialTheme.typography.titleSmall)
            Hint(updatedAt?.let { stringResource(R.string.share_state, right, Display.ago(it)) } ?: right)
        }
    }
}

/** Bas d'une fiche reçue : en garder une copie, la masquer. */
@Composable
internal fun ReceivedActions(hide: Int, onHide: () -> Unit, onKeepCopy: (() -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onKeepCopy != null) OutlinedButton(onClick = onKeepCopy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.share_keep)) }
        OutlinedButton(onClick = onHide, modifier = Modifier.fillMaxWidth()) { Text(stringResource(hide)) }
    }
}

/** Personne qui a ajouté [item], si ce n'est ni moi ni celle qui partage la liste ([owner]). */
internal fun addedBy(snapshot: Snapshot, owner: String?, item: com.gregzero.markgo.core.ListItem): Person? =
    item.addedBy?.takeIf { it != snapshot.sharing.me?.id && it != owner }?.let(snapshot::person)

/** « ajouté par Léa » ou « coché par Tom ». */
@Composable
internal fun itemAuthor(snapshot: Snapshot, owner: String?, item: com.gregzero.markgo.core.ListItem): String? {
    if (snapshot.isPaid(item)) return null
    if (item.checked) return item.checkedBy?.takeIf { it != snapshot.sharing.me?.id }?.let { stringResource(R.string.share_checked_by, snapshot.person(it).name) }
    return addedBy(snapshot, owner, item)?.let { stringResource(R.string.share_added_by, it.name) }
}

internal val SharesSaver = listSaver<List<ShareRight>, String>(save = { l -> l.flatMap { listOf(it.id, it.right) } }, restore = { l -> l.chunked(2).map { ShareRight(it[0], it[1]) } })

/** Sous « Partager avec » : ce que permet chaque droit, puis sans partage, et sans dossier partagé. */
internal enum class ShareKind(val read: Int, val edit: Int, val none: Int = R.string.share_hint_none, val noShare: Int = R.string.share_hint_no_share) {
    CARD(R.string.share_hint_card_read, R.string.share_hint_card_edit),
    LIST(R.string.share_hint_list_read, R.string.share_hint_list_edit),
    STORE(R.string.share_hint_store_read, R.string.share_hint_card_edit),
    TICKET(R.string.share_hint_ticket_read, R.string.share_hint_ticket_edit, R.string.share_hint_ticket_none, R.string.share_hint_ticket_no_share),
}

/** « Partager avec » : un droit par partage ouvert. Un partage fermé sur cet appareil garde le sien. */
@Composable
internal fun ShareField(shares: List<ShareRight>, kind: ShareKind, onChange: (List<ShareRight>) -> Unit) {
    val scope = LocalSharing.current
    val snapshot = scope.snapshot ?: return
    if (scope.readOnly) return
    val rows = snapshot.openShares().filter { !it.readOnly }
    val rights = listOf("" to stringResource(R.string.share_right_none), ShareRight.READ to stringResource(R.string.share_right_read), ShareRight.EDIT to stringResource(R.string.share_right_edit))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(stringResource(R.string.share_with))
        rows.forEach { s ->
            val others = snapshot.sharedWith(listOf(ShareRight(s.id!!, ShareRight.READ)))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.widthIn(min = 36.dp), contentAlignment = Alignment.Center) {
                    if (others.isEmpty()) Icon(painterResource(R.drawable.ic_folder), null, Modifier.size(24.dp))
                    else Avatars(ShareBadge(others, received = true), ring = MaterialTheme.colorScheme.background)
                }
                Column(Modifier.weight(1f)) {
                    Text(s.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Hint(others.joinToString(", ") { it.name }.ifEmpty { stringResource(R.string.share_nobody) })
                }
                Dropdown(
                    null, shares.firstOrNull { it.id == s.id }?.right.orEmpty(), rights,
                    { right -> onChange(shares.filter { it.id != s.id } + if (right.isEmpty()) emptyList() else listOf(ShareRight(s.id!!, right))) },
                    Modifier.width(142.dp), compact = true,
                )
            }
        }
        Hint(
            stringResource(
                when {
                    shares.any { it.right == ShareRight.EDIT } -> kind.edit
                    shares.isNotEmpty() -> kind.read
                    rows.isNotEmpty() -> kind.none
                    else -> kind.noShare
                },
            ),
        )
        if (rows.isEmpty()) AccentButton(stringResource(R.string.share_add), { scope.choose(null) }, Modifier.fillMaxWidth(), icon = R.drawable.ic_add)
    }
}

/** « Avec Léa et Tom ». */
@Composable
private fun with(people: List<Person>): String = joinNames(people.map { it.name })?.let { stringResource(R.string.share_with_people, it) } ?: stringResource(R.string.shares_alone)

// --- Écran « Partage et dossiers » ---

/** Mon pseudo, mon dossier personnel et les dossiers partagés, en un seul écran (0.8.1, demande de Greg). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SharesScreen(
    snapshot: Snapshot,
    readOnly: Boolean,
    /** Dossiers choisis, par clé ; « » pour le personnel. */
    folderNames: Map<String, String>,
    onBack: () -> Unit,
    onChangePersonal: () -> Unit,
    onForget: (String) -> Unit,
    onRename: (ShareInfo, String) -> Unit,
    /** Id du partage, et sa clé s'il est ouvert ici. */
    onLeave: (String?, String?) -> Unit,
    onShow: (String) -> Unit,
) {
    val scope = LocalSharing.current
    val sharing = snapshot.sharing
    val opened = sharing.shares.map { it.id }.toSet()
    // Rejoints sur un autre de mes appareils, à ouvrir ici aussi.
    val missing = sharing.joined.filter { (id, name) -> id !in opened && !name.endsWith("(démo)") }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var leaving by rememberSaveable { mutableStateOf<String?>(null) }
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.shares_title)) }, navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = edge).padding(bottom = 32.dp)) {
            GroupHeader(stringResource(R.string.profile_name), start = 0.dp, first = false)
            RowGroup(listOf(sharing.me), inset = 66.dp) { me ->
                Place(
                    me?.name ?: stringResource(R.string.shares_me_choose), listOf(stringResource(R.string.shares_me_hint)),
                    icon = { if (me != null) Avatar(me, full = true, size = 38.dp, ring = null) else FolderMark(R.drawable.ic_people) },
                    onClick = scope.profile.takeUnless { readOnly },
                )
            }
            GroupHeader(stringResource(R.string.folder_personal), start = 0.dp, first = false)
            RowGroup(listOf(Unit), inset = 66.dp) {
                Place(folderNames[""] ?: "MarkGo", listOf(stringResource(R.string.shares_mine_hint)), below = { PlaceButton(R.string.folder_change, onChangePersonal) })
            }
            GroupHeader(stringResource(R.string.shares_group), start = 0.dp, first = false)
            RowGroup(sharing.shares + missing, inset = 66.dp) { s ->
                if (s is ShareInfo) {
                    val demo = s.key == SharedFolderStore.DEMO_KEY
                    val where = folderNames[s.key]?.takeIf { it != s.name }?.let { stringResource(R.string.folder_at, it) }
                    Place(
                        s.name, listOfNotNull(where) + shareLines(snapshot, s),
                        trailing = if (demo || readOnly || s.left) null else ({
                            ShareMenu(s.name, onRename = { renaming = s.key }.takeIf { s.error == null && !s.readOnly }, onLeave = { leaving = s.key })
                        }),
                        below = {
                            if (s.left) PlaceButton(R.string.shares_forget) { onForget(s.key) }
                            else if (!demo && !readOnly) PlaceButton(R.string.folder_change) { scope.choose(s.id) }
                        },
                    )
                } else {
                    val (id, name) = @Suppress("UNCHECKED_CAST") (s as Pair<String, String>)
                    Place(
                        name, listOf(stringResource(R.string.share_elsewhere)),
                        trailing = if (readOnly) null else ({ ShareMenu(name, null, onLeave = { leaving = id }) }),
                        below = { if (!readOnly) PlaceButton(R.string.share_choose) { scope.choose(id) } },
                    )
                }
            }
            if (!readOnly) Button(onClick = { scope.choose(null) }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Icon(painterResource(R.drawable.ic_add), null, Modifier.padding(end = 8.dp).size(18.dp))
                Text(stringResource(R.string.share_add))
            }
            Hint(stringResource(R.string.shares_help), Modifier.padding(top = 12.dp))
            Hint(stringResource(R.string.shares_help_more), Modifier.padding(top = 8.dp))
            if (sharing.hidden.isNotEmpty()) {
                GroupHeader(stringResource(R.string.shares_hidden, sharing.hidden.size), start = 0.dp, first = false)
                RowGroup(sharing.hidden, inset = 66.dp) { h ->
                    val shape = when (h.dir) {
                        MarkGoFolder.CARDS -> IconShape.Card
                        MarkGoFolder.STORES -> IconShape.Store
                        else -> IconShape.List
                    }
                    Place(
                        h.at?.let { stringResource(R.string.share_ticket_of, ticketDay(Instant.parse(it)).lowercase()) } ?: h.name, listOf(stringResource(R.string.share_from, snapshot.person(h.by).name)),
                        icon = { OutlineIcon(shape, iconLabel(h.name, null), null, height = 32.dp) },
                        trailing = if (readOnly) null else ({ TextButton(onClick = { onShow(h.id) }) { Text(stringResource(R.string.shares_show)) } }),
                    )
                }
            }
        }
    }
    sharing.shares.firstOrNull { it.key == renaming }?.let { s ->
        NameDialog(R.string.shares_rename_title, R.string.shares_rename, R.string.shares_rename_hint, s.name, { renaming = null }) { renaming = null; onRename(s, it) }
    }
    leaving?.let { key ->
        val open = sharing.shares.firstOrNull { it.key == key }
        val id = open?.id ?: key.takeIf { open == null }
        val name = open?.name ?: missing.firstOrNull { it.first == key }?.second ?: return@let
        AlertDialog(
            onDismissRequest = { leaving = null },
            title = { Text(stringResource(R.string.shares_leave_title, name)) },
            text = { Text(stringResource(R.string.shares_leave_text)) },
            confirmButton = { TextButton(onClick = { leaving = null; onLeave(id, open?.key) }) { Text(stringResource(R.string.shares_leave_ok)) } },
            dismissButton = { TextButton(onClick = { leaving = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Personnes et nombre de fiches d'un partage, ou ce qui empêche de le lire. */
@Composable
private fun shareLines(snapshot: Snapshot, s: ShareInfo): List<String> {
    s.error?.let { return listOf(it) }
    val counts = listOfNotNull(
        s.sent.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.shares_sent, it, it) },
        s.received.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.shares_received, it, it) },
    ).joinToString(", ").ifEmpty { stringResource(R.string.shares_nothing) }
    return listOf(with(snapshot.sharedWith(listOf(ShareRight(s.id!!, ShareRight.READ)))), if (s.readOnly) stringResource(R.string.shares_newer) else counts)
}

@Composable
private fun PlaceButton(text: Int, onClick: () -> Unit) =
    OutlinedButton(onClick = onClick, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) { Text(stringResource(text), color = MaterialTheme.colorScheme.onSurface) }

@Composable
private fun ShareMenu(name: String, onRename: (() -> Unit)?, onLeave: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { IconRes(R.drawable.ic_more, stringResource(R.string.share_options, name)) }
        FramedMenu(open, { open = false }) {
            onRename?.let { DropdownMenuItem(text = { Text(stringResource(R.string.shares_rename)) }, onClick = { open = false; it() }) }
            DropdownMenuItem(text = { Text(stringResource(R.string.shares_leave)) }, onClick = { open = false; onLeave() })
        }
    }
}

@Composable
private fun FolderMark(icon: Int = R.drawable.ic_folder) {
    val accent = MaterialTheme.colorScheme.primary
    Box(Modifier.size(38.dp).background(accent.copy(alpha = 0.14f), RoundedCornerShape(if (precision) 4.dp else 10.dp)), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(24.dp), tint = accent)
    }
}

@Composable
private fun Place(
    name: String, lines: List<String>, icon: @Composable () -> Unit = { FolderMark() }, trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null, below: @Composable () -> Unit = {},
) {
    ListItem(
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
        leadingContent = icon,
        supportingContent = { Column { lines.forEach { Text(it) }; below() } },
        trailingContent = trailing,
    ) { Text(name) }
}
