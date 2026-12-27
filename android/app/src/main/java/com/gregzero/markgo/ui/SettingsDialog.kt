package com.gregzero.markgo.ui

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import com.gregzero.markgo.ui.theme.Style
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import com.gregzero.markgo.ui.theme.Accent
import com.gregzero.markgo.ui.theme.ThemeMode
import com.gregzero.markgo.ui.theme.ThemeSettings
import com.gregzero.markgo.ui.theme.dynamicColorsAvailable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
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
 * Réglages généraux de cet appareil (0.6.10, renommés en 0.6.19) : thème, taille de l'interface, taille des nouvelles
 * photos. Rien n'est écrit dans le dossier synchronisé. Depuis 0.6.19 (demande de Greg), l'affichage de chaque onglet est
 * dans ⋮ › Réglages de l'onglet, Changer de dossier dans ⋮ › Données, Réduire les photos existantes dans ⋮ › Outils.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
    theme: ThemeSettings,
    onSetTheme: (ThemeSettings) -> Unit,
    uiScale: UiScale,
    onSetUiScale: (UiScale) -> Unit,
    tabNames: Boolean,
    onSetTabNames: (Boolean) -> Unit,
    bigTabIcons: Boolean,
    onSetBigTabIcons: (Boolean) -> Unit,
    photoSize: PhotoSize,
    onSetPhotoSize: (PhotoSize) -> Unit,
    onDismiss: () -> Unit,
) {
    FullScreenSettings(stringResource(R.string.settings_title), onDismiss) {
        if (wallet) {
            WalletSettings(theme, onSetTheme, uiScale, onSetUiScale, tabNames, onSetTabNames, bigTabIcons, onSetBigTabIcons, photoSize, onSetPhotoSize)
            return@FullScreenSettings
        }
        Text(stringResource(R.string.settings_display), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.style_title), style = MaterialTheme.typography.titleSmall)
        StyleTiles(theme, onSetTheme)
        ThemeSection(theme, onSetTheme)
        Text(
            stringResource(R.string.ui_scale_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(stringResource(R.string.ui_scale_hint), style = MaterialTheme.typography.bodySmall)
        UiScale.entries.forEach { scale ->
            Choice(stringResource(scale.label), scale == uiScale) { onSetUiScale(scale) }
        }
        SwitchRow(stringResource(R.string.tab_names), stringResource(R.string.tab_names_hint), tabNames, onChange = onSetTabNames)
        SwitchRow(stringResource(R.string.big_tab_icons), stringResource(R.string.big_tab_icons_hint), bigTabIcons, enabled = !tabNames, onChange = onSetBigTabIcons)
        Text(
            stringResource(R.string.settings_photos),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 24.dp),
        )
        Text(stringResource(R.string.photo_size_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        Text(stringResource(R.string.photo_size_hint), style = MaterialTheme.typography.bodySmall)
        PhotoSize.entries.forEach { size ->
            Choice(stringResource(sizeLabel(size), size.cardSide, size.productSide), size == photoSize) { onSetPhotoSize(size) }
        }
    }
}

/** Réglages › Style (0.7.0, demande de Greg) : Portefeuille, Précision (0.7.1) ou Classique, chacun avec un petit aperçu. */
@Composable
private fun StyleTiles(theme: ThemeSettings, onSet: (ThemeSettings) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Style.entries.forEach { style ->
            val selected = style == theme.style
            val shape = if (precision) buttonShape else RoundedCornerShape(16.dp)
            Column(
                Modifier.weight(1f).clip(shape).background(if (wallet) colors.surface else colors.surfaceContainer)
                    .border(if (selected || !precision) 2.dp else 1.dp, if (selected) colors.primary else if (precision) colors.outlineVariant else Color.Transparent, shape)
                    .selectable(selected, role = Role.RadioButton) { onSet(theme.copy(style = style)) }.padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                StylePreview(style)
                Text(stringResource(style.label), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
            }
        }
    }
}

/** Aperçu d'un style : cartes pleines empilées, bandeau bleu et lignes, ou lignes encadrées. Mêmes dessins que la page web. */
@Composable
private fun StylePreview(style: Style) {
    if (style == Style.PRECISION) {
        Column(Modifier.fillMaxWidth().height(86.dp).background(Color(0xFFE8ECF2))) {
            Box(Modifier.fillMaxWidth().height(20.dp).background(com.gregzero.markgo.ui.theme.PRECISION_BLUE))
            Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                listOf(0xFFB3202C, 0xFF0A6B57, 0xFF5A3D86).forEach { color ->
                    Box(Modifier.fillMaxWidth().weight(1f).background(Color.White)) { Box(Modifier.size(9.dp, 14.dp).fillMaxHeight().background(Color(color))) }
                }
            }
        }
        return
    }
    val wallet = style == Style.WALLET
    Column(
        Modifier.fillMaxWidth().height(86.dp).background(Color(if (wallet) 0xFFE9E8E6 else 0xFFFFFFFF), RoundedCornerShape(12.dp)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        @Composable
        fun Modifier.card(color: Long) = background(Color(color), RoundedCornerShape(5.dp))
        if (wallet) {
            Box(Modifier.fillMaxWidth().weight(1.3f)) {
                Box(Modifier.fillMaxSize().card(0xFFB3202C))
                Box(Modifier.fillMaxSize().padding(top = 13.dp).card(0xFF9C5518))
            }
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.weight(1f).fillMaxHeight().card(0xFF1F4E9E))
                Box(Modifier.weight(1f).fillMaxHeight().card(0xFF0F6B57))
            }
        } else {
            repeat(3) {
                Row(
                    Modifier.fillMaxWidth().weight(1f).border(1.dp, Color(0xFFD5D8D2), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Box(Modifier.size(12.dp, 9.dp).background(Color(0xFF2E7D32), RoundedCornerShape(2.dp))) }
            }
        }
    }
}

/** Réglages généraux dans le style Portefeuille : choix en segments, interrupteurs dans des pavés. Mêmes réglages. */
@Composable
private fun WalletSettings(
    theme: ThemeSettings, onSetTheme: (ThemeSettings) -> Unit, uiScale: UiScale, onSetUiScale: (UiScale) -> Unit, tabNames: Boolean, onSetTabNames: (Boolean) -> Unit,
    bigTabIcons: Boolean, onSetBigTabIcons: (Boolean) -> Unit, photoSize: PhotoSize, onSetPhotoSize: (PhotoSize) -> Unit,
) {
    @Composable
    fun part(text: Int) = Text(stringResource(text), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = if (precision) 0.dp else 4.dp, top = 10.dp))
    @Composable
    fun title(text: Int) {
        if (precision) Box(Modifier.padding(top = 6.dp, bottom = 6.dp)) { SectionTitle(stringResource(text)) }
        else GroupHeader(stringResource(text), start = 0.dp)
    }
    // « Automatique (comme le téléphone) » : le début suffit dans un segment.
    @Composable
    fun short(text: Int) = stringResource(text).substringBefore(" (")
    part(R.string.settings_display)
    title(R.string.style_title)
    StyleTiles(theme, onSetTheme)
    title(R.string.theme_title)
    Segments(ThemeMode.entries.map { it to short(it.label) }, theme.mode) { onSetTheme(theme.copy(mode = it)) }
    Panel(Modifier.padding(top = 12.dp)) {
        val inside = Modifier.padding(horizontal = edge, vertical = 4.dp)
        Box(inside) {
            SwitchRow(stringResource(R.string.theme_black), stringResource(R.string.theme_black_hint), theme.black, enabled = theme.mode != ThemeMode.LIGHT) { onSetTheme(theme.copy(black = it)) }
        }
        if (dynamicColorsAvailable) {
            PanelLine(16.dp)
            Box(inside) { SwitchRow(stringResource(R.string.theme_dynamic), stringResource(R.string.theme_dynamic_hint), theme.dynamic) { onSetTheme(theme.copy(dynamic = it)) } }
        }
        PanelLine(16.dp)
        val dynamic = theme.dynamic && dynamicColorsAvailable
        Column(Modifier.padding(horizontal = edge, vertical = 12.dp).alpha(if (dynamic) 0.45f else 1f)) {
            Text(stringResource(R.string.theme_buttons), fontWeight = nameWeight)
            AccentChoices(theme, !dynamic, onSetTheme)
        }
    }
    title(R.string.ui_scale_title)
    Segments(UiScale.entries.map { it to stringResource(it.label) }, uiScale, onSetUiScale)
    Text(stringResource(R.string.ui_scale_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp))
    Panel(Modifier.padding(top = 6.dp)) {
        val inside = Modifier.padding(horizontal = edge, vertical = 4.dp)
        Box(inside) { SwitchRow(stringResource(R.string.tab_names), stringResource(R.string.tab_names_hint), tabNames, onChange = onSetTabNames) }
        PanelLine(16.dp)
        Box(inside) { SwitchRow(stringResource(R.string.big_tab_icons), stringResource(R.string.big_tab_icons_hint), bigTabIcons, enabled = !tabNames, onChange = onSetBigTabIcons) }
    }
    part(R.string.settings_photos)
    title(R.string.photo_size_title)
    Panel {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            PhotoSize.entries.forEach { size -> Choice(stringResource(sizeLabel(size), size.cardSide, size.productSide), size == photoSize) { onSetPhotoSize(size) } }
        }
    }
    Text(stringResource(R.string.photo_size_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 24.dp))
}

/** Couleurs des boutons proposées dans le style en cours. */
@Composable
private fun AccentChoices(theme: ThemeSettings, enabled: Boolean, onSet: (ThemeSettings) -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Accent.of(theme.style).forEach { accent ->
            // Le « noir » devient blanc en sombre.
            val color = accent.fill(theme.style, accent == Accent.INK && dark)
            val selected = accent == theme.accent
            Column(
                Modifier.selectable(selected = selected, enabled = enabled, onClick = { onSet(theme.copy(accent = accent)) }).padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(40.dp)
                        .then(if (selected) Modifier.border(2.dp, if (precision) MaterialTheme.colorScheme.onSurface else color, dotShape).padding(4.dp) else Modifier)
                        .background(color, dotShape),
                )
                Text(stringResource(accent.label), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/**
 * ⋮ › Réglages de l'onglet (0.6.19, demande de Greg) : tout l'affichage propre à l'onglet ouvert, réglé séparément pour
 * chaque onglet : infos sous le nom (ou nom seul), lignes compactes.
 */
@Composable
fun TabSettingsDialog(
    tab: Tab,
    cardDisplay: CardDisplay,
    onSetCardDisplay: (CardDisplay) -> Unit,
    display: TabDisplay,
    onSetDisplay: (TabDisplay) -> Unit,
    onDismiss: () -> Unit,
) {
    FullScreenSettings(stringResource(R.string.tab_settings_title, stringResource(tab.label)), onDismiss) {
        // Plus de « Disposition » (0.6.20, demande de Greg) : le bouton d'affichage de l'onglet suffit.
        val group: @Composable (@Composable () -> Unit) -> Unit = { rows ->
            if (wallet) Panel { Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) { rows() } } else rows()
        }
        // Achats : les infos (total, articles) restent toujours affichées.
        if (tab != Tab.Purchases) {
            if (precision) SectionTitle(stringResource(R.string.card_info_title))
            else if (wallet) GroupHeader(stringResource(R.string.card_info_title), start = 0.dp)
            else Text(stringResource(R.string.card_info_title), style = MaterialTheme.typography.titleSmall)
        }
        if (tab == Tab.Cards) group {
            CardInfo.entries.forEach { info ->
                Choice(stringResource(info.label), info == cardDisplay.info) { onSetCardDisplay(cardDisplay.copy(info = info)) }
            }
        } else if (tab != Tab.Purchases) group {
            Choice(stringResource(R.string.tab_info_name_only), !display.info) { onSetDisplay(display.copy(info = false)) }
            Choice(stringResource(tabInfoLabel(tab)), display.info) { onSetDisplay(display.copy(info = true)) }
        }
        val compact = if (tab == Tab.Cards) cardDisplay.compact else display.compact
        if (wallet) Spacer(Modifier.height(12.dp))
        group {
            SwitchRow(stringResource(R.string.card_compact), stringResource(R.string.card_compact_hint), compact) {
                if (tab == Tab.Cards) onSetCardDisplay(cardDisplay.copy(compact = it)) else onSetDisplay(display.copy(compact = it))
            }
        }
    }
}

private fun tabInfoLabel(tab: Tab) = when (tab) {
    Tab.Stores -> R.string.tab_info_stores
    Tab.Products -> R.string.tab_info_products
    else -> R.string.tab_info_lists
}

/** Écran de réglages plein écran avec le bouton retour (0.6.12, demande de Greg). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun FullScreenSettings(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    FullScreenDialog(onDismiss) {
        androidx.compose.material3.Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    navigationIcon = { BackButton(onDismiss) },
                    title = { Text(title) },
                )
            },
        ) { padding ->
            Column(
                Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = edge, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) { content() }
        }
    }
}

/** Réglages › Thème (0.6.10) : clair, sombre ou automatique, noir pur, couleurs du fond d'écran ou accent. */
@Composable
private fun ThemeSection(theme: ThemeSettings, onSet: (ThemeSettings) -> Unit) {
    Text(stringResource(R.string.theme_title), style = MaterialTheme.typography.titleSmall)
    ThemeMode.entries.forEach { mode ->
        Choice(stringResource(mode.label), mode == theme.mode) { onSet(theme.copy(mode = mode)) }
    }
    SwitchRow(stringResource(R.string.theme_black), stringResource(R.string.theme_black_hint), theme.black, enabled = theme.mode != ThemeMode.LIGHT) {
        onSet(theme.copy(black = it))
    }
    Text(stringResource(R.string.theme_colors), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
    val dynamic = theme.dynamic && dynamicColorsAvailable
    if (dynamicColorsAvailable) {
        SwitchRow(stringResource(R.string.theme_dynamic), stringResource(R.string.theme_dynamic_hint), theme.dynamic) {
            onSet(theme.copy(dynamic = it))
        }
    }
    Text(
        stringResource(if (dynamicColorsAvailable) R.string.theme_accent else R.string.theme_accent_only),
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = 4.dp),
    )
    // Accents grisés tant que les couleurs du fond d'écran sont actives.
    Box(Modifier.alpha(if (dynamic) 0.45f else 1f)) { AccentChoices(theme, !dynamic, onSet) }
}

/** Ligne avec interrupteur : libellé, explication, toute la ligne est cliquable. */
@Composable
private fun SwitchRow(label: String, hint: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, onValueChange = onChange).padding(vertical = 6.dp)
            .alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = if (wallet) nameWeight else null)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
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
