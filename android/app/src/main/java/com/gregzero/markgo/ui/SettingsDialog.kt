package com.gregzero.markgo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Switch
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
        Text(stringResource(R.string.settings_display), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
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
        // Achats : les infos (total, articles) restent toujours affichées.
        if (tab != Tab.Purchases) Text(stringResource(R.string.card_info_title), style = MaterialTheme.typography.titleSmall)
        if (tab == Tab.Cards) {
            CardInfo.entries.forEach { info ->
                Choice(stringResource(info.label), info == cardDisplay.info) { onSetCardDisplay(cardDisplay.copy(info = info)) }
            }
        } else if (tab != Tab.Purchases) {
            Choice(stringResource(R.string.tab_info_name_only), !display.info) { onSetDisplay(display.copy(info = false)) }
            Choice(stringResource(tabInfoLabel(tab)), display.info) { onSetDisplay(display.copy(info = true)) }
        }
        val compact = if (tab == Tab.Cards) cardDisplay.compact else display.compact
        SwitchRow(stringResource(R.string.card_compact), stringResource(R.string.card_compact_hint), compact) {
            if (tab == Tab.Cards) onSetCardDisplay(cardDisplay.copy(compact = it)) else onSetDisplay(display.copy(compact = it))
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
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        androidx.compose.material3.Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                androidx.compose.material3.TopAppBar(
                    navigationIcon = { BackButton(onDismiss) },
                    title = { Text(title) },
                )
            },
        ) { padding ->
            Column(
                Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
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
    Row(Modifier.fillMaxWidth().alpha(if (dynamic) 0.45f else 1f), horizontalArrangement = Arrangement.SpaceBetween) {
        Accent.entries.forEach { accent ->
            val color = Color(accent.light)
            val selected = accent == theme.accent
            Column(
                Modifier.selectable(selected = selected, enabled = !dynamic, onClick = { onSet(theme.copy(accent = accent)) }).padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(40.dp)
                        .then(if (selected) Modifier.border(2.dp, color, CircleShape).padding(4.dp) else Modifier)
                        .background(color, CircleShape),
                )
                Text(stringResource(accent.label), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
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
            Text(label)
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
