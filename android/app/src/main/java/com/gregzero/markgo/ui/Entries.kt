package com.gregzero.markgo.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Affichage des listes de l'écran principal (0.6.7) : Lignes, Grille ou Groupes repliables, le même réglage que
 * « Parcourir » (BrowseLayout). Même rendu sur la page web (renderEntries).
 */

/** Une entrée affichable : carte, magasin, article ou liste. */
internal class Entry(
    val key: String,
    val title: String,
    val subtitle: String?,
    /** Icône de la ligne, à la hauteur demandée. */
    val icon: @Composable (Dp) -> Unit,
    /** Photo de la vignette en grille (sinon l'icône). */
    val photo: String? = null,
    /** Vignette au format carte de fidélité plutôt que carrée. */
    val wide: Boolean = false,
    val star: Boolean = false,
    val onClick: (() -> Unit)? = null,
    /** Appui long, avec le remplissage coloré : modifier (0.6.23). */
    val onLongClick: (() -> Unit)? = null,
    /** Glissement vers la droite : ajouter à la liste choisie (articles, 0.6.23). */
    val onSwipe: (() -> Unit)? = null,
    /** Carte pleine (onglet Cartes du style Portefeuille, 0.7.0). */
    val plastic: Plastic? = null,
    /** Avancement d'une liste, de 0 à 1, en Portefeuille. */
    val progress: Float? = null,
    /** Montant à droite de la ligne, en Portefeuille. */
    val aside: String? = null,
    /** Fin du numéro d'une carte, à droite de la ligne en Précision (vide sans numéro) ; nul ailleurs. */
    val number: String? = null,
)

/** Titre de groupe spécial : une légère séparation sans titre (favorites / autres cartes, 0.6.10). */
internal const val SEPARATOR = "\u0000separator"

/** État de l'affichage pour un onglet. */
internal class EntriesStyle(
    val layout: BrowseLayout,
    /** Colonnes de la grille, selon la largeur de l'écran. */
    val columns: Int,
    val loadPhoto: PhotoLoader,
    /** Groupes ouverts (affichage Groupes) et bascule. */
    val open: Set<String>,
    val onToggle: (String) -> Unit,
    /** Lignes serrées, petites icônes (réglage des cartes, 0.6.11). */
    val compact: Boolean = false,
    /** Style Portefeuille (0.7.0) : pavés, cartes pleines. */
    val wallet: Boolean = false,
    /** Favorites empilées en pleine largeur (téléphone), sinon en grille. */
    val stack: Boolean = false,
    /** Style Précision (0.7.1) : cartes en lignes ou en vignettes encadrées, jamais pleines. */
    val precision: Boolean = false,
)

@Composable
private fun Modifier.entryClick(e: Entry, shape: Shape = RectangleShape): Modifier = when {
    e.onLongClick != null -> tapOrHold(e.onClick, e.onLongClick, shape)
    e.onClick != null -> clickable(onClick = e.onClick)
    else -> this
}

/**
 * Entrées groupées ([groups] : titre, entrées). [headers] : titres de groupe en Lignes et Grille ; un titre vide
 * n'en affiche pas. [expandAll] : en Groupes, tout ouvrir (recherche en cours). [count] : « 3 cartes ».
 */
internal fun LazyListScope.entries(
    scope: String,
    groups: List<Pair<String, List<Entry>>>,
    style: EntriesStyle,
    count: @Composable (Int) -> String,
    headers: Boolean = false,
    expandAll: Boolean = false,
    /** Complément de chaque titre (total du mois), à droite en Portefeuille. */
    asides: Map<String, String> = emptyMap(),
) {
    if (style.wallet) {
        walletEntries(scope, groups, style, count, headers, expandAll, asides)
        return
    }
    groups.forEachIndexed { gi, (rawTitle, group) ->
        // Pas de trait fin sous la dernière ligne avant la séparation favorites / autres (0.6.13, demande de Greg).
        val beforeSeparator = groups.getOrNull(gi + 1)?.first == SEPARATOR
        if (rawTitle == SEPARATOR) {
            item(key = "$scope:separator") {
                Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(6.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh))
            }
        }
        val title = if (rawTitle == SEPARATOR) "" else rawTitle
        if (style.layout == BrowseLayout.SECTIONS && title.isNotEmpty()) {
            val expanded = expandAll || title in style.open
            item(key = "$scope:h:$title") {
                SectionHeader(listOfNotNull(title, asides[title]).joinToString(" · "), count(group.size), expanded) { style.onToggle(title) }
            }
            if (expanded) items(group, key = { "$scope:${it.key}" }) { EntryRow(it, 32.dp) }
            return@forEachIndexed
        }
        if (headers && title.isNotEmpty()) item(key = "$scope:h:$title") { GroupHeader(listOfNotNull(title, asides[title]).joinToString(" · ")) }
        if (style.layout == BrowseLayout.GRID) {
            val rows = group.chunked(style.columns)
            items(rows, key = { "$scope:g:${it.first().key}" }) { row ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    row.forEach { e ->
                        SwipeToAdd(e.onSwipe, Modifier.weight(1f), CardDefaults.outlinedShape) { EntryTile(e, style.loadPhoto, Modifier.fillMaxWidth()) }
                    }
                    repeat(style.columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        } else {
            val last = group.lastOrNull()
            items(group, key = { "$scope:${it.key}" }) {
                if (style.compact) SwipeToAdd(it.onSwipe) { CompactRow(it) } else EntryRow(it, 40.dp, divider = !(beforeSeparator && it === last))
            }
        }
    }
}

/** [entries] en Portefeuille : lignes réunies dans un pavé par groupe, cartes pleines empilées ou en grille. */
private fun LazyListScope.walletEntries(
    scope: String,
    groups: List<Pair<String, List<Entry>>>,
    style: EntriesStyle,
    count: @Composable (Int) -> String,
    headers: Boolean,
    expandAll: Boolean,
    asides: Map<String, String>,
) {
    fun rows(group: List<Entry>, inset: Dp, headed: Boolean) = itemsIndexed(group, key = { _, e -> "$scope:${e.key}" }) { i, e ->
        PanelRow(i, group.size, inset, headed = headed) { SwipeToAdd(e.onSwipe) { if (style.compact) CompactRow(e) else EntryLine(e, 40.dp) } }
    }
    val inset = if (style.compact) 58.dp else 78.dp
    groups.forEachIndexed { gi, (title, group) ->
        if (group.isEmpty()) return@forEachIndexed
        if (style.layout == BrowseLayout.SECTIONS && title.isNotEmpty()) {
            val expanded = expandAll || title in style.open
            item(key = "$scope:h:$title") { SectionHeader(listOfNotNull(title, asides[title]).joinToString(" · "), count(group.size), expanded) { style.onToggle(title) } }
            if (expanded) rows(group, inset, headed = true)
            return@forEachIndexed
        }
        val headed = headers && title.isNotEmpty()
        // Sans total, le nombre d'entrées en Précision.
        if (headed) item(key = "$scope:h:$title") {
            GroupHeader(title, aside = asides[title] ?: if (precision) group.size.toString() else null, strongAside = title in asides, first = gi == 0)
        }
        when {
            style.layout != BrowseLayout.GRID -> rows(group, inset, headed)
            style.stack && group.all { it.star && it.plastic != null } -> item(key = "$scope:stack") {
                // Chaque favorite laisse voir le nom de celle du dessous ; en compact, elles sont plus serrées.
                val (height, step) = if (style.compact) 112.dp to 68.dp else 138.dp to 70.dp
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(step - height)) {
                    group.forEach { e -> PlasticEntry(e, style.loadPhoto, Modifier.fillMaxWidth().height(height), stacked = true) }
                }
            }
            else -> {
                val plastic = group.all { it.plastic != null }
                val columns = if (plastic) (style.columns * 2 / 3).coerceAtLeast(2) else style.columns
                itemsIndexed(group.chunked(columns), key = { _, it -> "$scope:g:${it.first().key}" }) { ri, row ->
                    val gap = if (precision && headed && ri == 0) 10.dp else 0.dp
                    Row(Modifier.fillMaxWidth().padding(start = edge, end = edge, top = gap, bottom = if (precision) 10.dp else 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { e ->
                            if (plastic) PlasticEntry(e, style.loadPhoto, Modifier.weight(1f).aspectRatio(if (style.compact) 2.4f else 1.586f), stacked = false)
                            else SwipeToAdd(e.onSwipe, Modifier.weight(1f), MaterialTheme.shapes.medium) { EntryTile(e, style.loadPhoto, Modifier.fillMaxWidth()) }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlasticEntry(e: Entry, loadPhoto: PhotoLoader, modifier: Modifier, stacked: Boolean) =
    PlasticCard(e.plastic!!, e.title, e.subtitle, e.star, loadPhoto, modifier, stacked = stacked) { shape -> entryClick(e, shape) }

@Composable
internal fun EntryRow(e: Entry, iconHeight: Dp, divider: Boolean = true) {
    SwipeToAdd(e.onSwipe) { EntryLine(e, iconHeight) }
    if (divider) HorizontalDivider(modifier = Modifier.padding(start = 80.dp))
}

@Composable
private fun EntryLine(e: Entry, iconHeight: Dp) {
    ListItem(
        modifier = Modifier.entryClick(e),
        leadingContent = { e.icon(iconHeight) },
        // Détails plus petits que le nom (0.6.10, demande de Greg).
        supportingContent = if (!e.subtitle.isNullOrEmpty() || e.progress != null) {
            {
                Column {
                    if (!e.subtitle.isNullOrEmpty()) Text(e.subtitle, maxLines = if ('\n' in e.subtitle) 3 else 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    e.progress?.let { ProgressBar(it, Modifier.padding(top = 6.dp)) }
                }
            }
        } else null,
        trailingContent = if (e.number != null) {
            { NumberAndStar(e.number, e.star) }
        } else if (e.star) {
            { IconRes(com.gregzero.markgo.R.drawable.ic_star, null, MaterialTheme.colorScheme.primary) }
        } else e.aside?.let { { Aside(it) } },
        headlineContent = { Text(e.title) },
    )
}

/** Fin du numéro d'une carte, puis l'étoile dans une colonne fixe pour que les numéros s'alignent (Précision). */
@Composable
private fun NumberAndStar(number: String, star: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(number, style = MaterialTheme.typography.bodyMedium.numbers(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Box(Modifier.size(20.dp)) { if (star) IconRes(com.gregzero.markgo.R.drawable.ic_star, null, MaterialTheme.colorScheme.primary) }
    }
}

/** Ligne serrée (réglage « Affichage compact » des cartes, 0.6.11) : petite icône, nom, détail sur la même ligne. */
@Composable
internal fun CompactRow(e: Entry) {
    Row(
        Modifier.fillMaxWidth().entryClick(e).padding(horizontal = edge, vertical = if (precision) 7.dp else if (wallet) 9.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        e.icon(26.dp)
        // Nom et détail dans une rangée qui prend toute la place : l'étoile reste calée à droite (0.6.16, bug signalé
        // par Greg : avec deux poids, la place non prise par le nom restait vide après l'étoile).
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(e.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            e.subtitle?.takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            }
        }
        if (e.number != null) NumberAndStar(e.number, e.star)
        else if (e.star) IconRes(com.gregzero.markgo.R.drawable.ic_star, null, MaterialTheme.colorScheme.primary)
        e.aside?.let { Aside(it) }
    }
}

/** Bandeau d'un groupe repliable, comme les rayons de « Parcourir ». */
@Composable
internal fun SectionHeader(title: String, count: String, expanded: Boolean, onToggle: () -> Unit) {
    Column {
        Row(
            Modifier.sectionBand(expanded).clickable(onClick = onToggle)
                .padding(horizontal = edge, vertical = if (precision) 11.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (expanded) "▾" else "▸", modifier = Modifier.padding(end = 8.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (precision) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            Text(count, style = MaterialTheme.typography.bodySmall.numbers(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!wallet) HorizontalDivider()
    }
}

/** Fond du bandeau d'un groupe repliable : une bande grisée, un pavé en Portefeuille, un titre collé à ses lignes en Précision. */
@Composable
internal fun Modifier.sectionBand(expanded: Boolean): Modifier {
    val colors = MaterialTheme.colorScheme
    if (precision) return padding(start = edge, end = edge, top = 8.dp).fillMaxWidth().clip(bandShape(expanded)).background(colors.surfaceContainerHighest)
    return if (wallet) padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colors.surface)
    else fillMaxWidth().background(colors.surfaceContainer)
}

/** Vignette de la grille : photo (ou grande icône), nom, détail ; étoile pour une carte favorite. */
@Composable
private fun EntryTile(e: Entry, loadPhoto: PhotoLoader, modifier: Modifier) {
    val image by produceState<ImageBitmap?>(null, e.photo) { value = e.photo?.let { loadPhoto(it, ICON_DECODE_SIDE * 2) } }
    OutlinedCard(
        modifier = modifier.entryClick(e, CardDefaults.outlinedShape),
        border = BorderStroke(if (wallet && !precision) 0.dp else 1.dp, if (wallet && !precision) Color.Transparent else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box {
            Box(
                Modifier.fillMaxWidth().aspectRatio(if (e.wide) 1.586f else 1f).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = image
                if (bitmap != null) {
                    Image(bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    e.icon(if (e.wide) 44.dp else 52.dp)
                }
            }
            if (e.star) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).background(MaterialTheme.colorScheme.primary, dotShape),
                    contentAlignment = Alignment.Center,
                ) { Text("★", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelMedium) }
            }
        }
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(e.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                e.subtitle.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            e.progress?.let { ProgressBar(it, Modifier.padding(top = 4.dp, bottom = 2.dp)) }
            e.aside?.let { Aside(it) }
        }
    }
}
