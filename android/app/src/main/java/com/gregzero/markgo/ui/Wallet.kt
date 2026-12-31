package com.gregzero.markgo.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.gregzero.markgo.R
import com.gregzero.markgo.core.filledColors
import com.gregzero.markgo.core.iconLabel
import com.gregzero.markgo.ui.theme.LocalStyle
import com.gregzero.markgo.ui.theme.Style
import com.gregzero.markgo.ui.theme.PRECISION_BLUE
import com.gregzero.markgo.ui.theme.PlexMono
import com.gregzero.markgo.ui.theme.forDialog

/*
 * Styles Portefeuille (0.7.0) et Précision (0.7.1), visuels validés par Greg : pièces communes à tous les écrans. Précision
 * reprend la construction de Portefeuille ([wallet] vaut pour les deux) et n'en change que l'habillage ([precision]). Les composants qui portent le
 * nom d'un composant de Material (TextButton, Button, ListItem…) remplacent celui-ci dans tout le module : en Classique ils
 * l'appellent tel quel. Mêmes tailles et mêmes couleurs que css/wallet.css et css/precision.css sur la page web.
 */

/** Vrai dans les styles Portefeuille et Précision, bâtis sur les mêmes pavés. */
internal val wallet: Boolean
    @Composable get() = LocalStyle.current != Style.CLASSIC

/** Vrai dans le style Précision : bandeau bleu, angles nets, traits fins, chiffres alignés. */
internal val precision: Boolean
    @Composable get() = LocalStyle.current == Style.PRECISION

private val SQUARE = RoundedCornerShape(4.dp)
private val SQUARE_BIG = RoundedCornerShape(6.dp)

internal val panelShape: Shape
    @Composable get() = if (precision) SQUARE else RoundedCornerShape(20.dp)
internal val buttonShape: Shape
    @Composable get() = if (precision) SQUARE else RoundedCornerShape(14.dp)

/** Forme des petits ronds (cases, pastilles, « − » et « + ») : carrés en Précision. */
internal val dotShape: Shape
    @Composable get() = if (precision) SQUARE else CircleShape

/** Marge des écrans de chaque côté. */
internal val edge: Dp
    @Composable get() = if (precision) 12.dp else 16.dp

/** Graisse des noms dans les lignes, les champs et les fiches. */
internal val nameWeight: FontWeight
    @Composable get() = if (precision) FontWeight.Medium else FontWeight.SemiBold

/** Chiffres à largeur fixe en Précision, pour que montants et quantités s'alignent. */
@Composable
internal fun TextStyle.numbers(): TextStyle = if (precision) copy(fontFamily = PlexMono) else this

// --- Pavés et lignes ---

/** Pavé blanc aux coins arrondis, sur le fond gris de l'écran. */
@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(panelShape).background(MaterialTheme.colorScheme.surface).panelBorder().padding(if (precision) 1.dp else 0.dp), content = content)
}

/** Trait fin autour d'un pavé en Précision, rien en Portefeuille. */
@Composable
internal fun Modifier.panelBorder(): Modifier = if (precision) border(1.dp, MaterialTheme.colorScheme.outlineVariant, SQUARE) else this

/** Encadré des écrans d'outils (problèmes du dossier, performances) : en contour, ou pavé en Portefeuille. */
@Composable
internal fun ToolCard(content: @Composable ColumnScope.() -> Unit) {
    if (wallet) Panel(content = content) else androidx.compose.material3.OutlinedCard(Modifier.fillMaxWidth(), content = content)
}

/** Trait fin entre deux lignes d'un pavé, en retrait de [inset] (en pleine largeur en Précision). */
@Composable
internal fun PanelLine(inset: Dp) {
    Box(Modifier.padding(start = if (precision) 0.dp else inset).fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

/**
 * Ligne [index] sur [count] d'un pavé dans une LazyColumn : le pavé est découpé ligne par ligne, seules la première et la
 * dernière ont les coins arrondis. [margin] : marge de chaque côté, 0 dans un contenu déjà décalé. [headed] : sous un titre
 * de groupe, auquel le pavé est collé en Précision.
 */
@Composable
internal fun PanelRow(index: Int, count: Int, inset: Dp, margin: Dp = edge, headed: Boolean = true, content: @Composable () -> Unit) {
    if (precision) {
        val first = index == 0 && !headed
        val last = index == count - 1
        fun shape(r: Dp) = RoundedCornerShape(if (first) r else 0.dp, if (first) r else 0.dp, if (last) r else 0.dp, if (last) r else 0.dp)
        val colors = MaterialTheme.colorScheme
        // Le trait du tour est le fond de la boîte extérieure, laissé visible sur 1 dp.
        Box(Modifier.padding(horizontal = margin).fillMaxWidth().background(colors.outlineVariant, shape(4.dp)).padding(start = 1.dp, end = 1.dp, top = if (first) 1.dp else 0.dp, bottom = if (last) 1.dp else 0.dp)) {
            Box(Modifier.fillMaxWidth().clip(shape(3.dp)).background(colors.surface)) { content() }
            if (index > 0) PanelLine(0.dp)
        }
        return
    }
    val top = if (index == 0) 20.dp else 0.dp
    val bottom = if (index == count - 1) 20.dp else 0.dp
    Box(Modifier.padding(horizontal = margin).fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom)).background(MaterialTheme.colorScheme.surface)) {
        content()
        if (index > 0) PanelLine(inset)
    }
}

/** Lignes d'une fiche : dans un même pavé en Portefeuille, l'une sous l'autre avec [divider] en Classique. */
@Composable
internal fun <T> RowGroup(items: List<T>, inset: Dp, divider: @Composable () -> Unit = { HorizontalDivider() }, row: @Composable (T) -> Unit) {
    if (wallet) {
        Column { items.forEachIndexed { i, item -> PanelRow(i, items.size, inset, margin = 0.dp) { row(item) } } }
    } else {
        items.forEach { item ->
            row(item)
            divider()
        }
    }
}

@Composable
internal fun HorizontalDivider(modifier: Modifier = Modifier, thickness: Dp = 1.dp) =
    androidx.compose.material3.HorizontalDivider(modifier, thickness)

/** Ligne d'une liste. En Portefeuille : nom en demi-gras, détail en gris, 62 dp de haut au moins (53 en Précision). */
@Composable
internal fun ListItem(
    modifier: Modifier = Modifier,
    leadingContent: @Composable (() -> Unit)? = null,
    supportingContent: @Composable (() -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null,
    /** Portefeuille : [trailingContent] sous le texte au lieu d'être à droite (écran étroit). */
    trailingBelow: Boolean = false,
    headlineContent: @Composable () -> Unit,
) {
    if (!wallet) {
        androidx.compose.material3.ListItem(
            modifier = modifier, leadingContent = leadingContent, supportingContent = supportingContent, trailingContent = trailingContent,
            headlineContent = headlineContent,
        )
        return
    }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val (side, around) = if (precision) 12.dp to 6.dp else 14.dp to 9.dp
    Row(
        Modifier.background(colors.surface).then(modifier).fillMaxWidth().heightIn(min = if (precision) 53.dp else 62.dp).padding(horizontal = side, vertical = around),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        leadingContent?.invoke()
        Column(Modifier.weight(1f)) {
            ProvideTextStyle(type.bodyLarge.copy(fontWeight = nameWeight, lineHeight = 21.sp, color = colors.onSurface), headlineContent)
            if (supportingContent != null) {
                CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { ProvideTextStyle(type.bodySmall.copy(color = colors.onSurfaceVariant), supportingContent) }
            }
            if (trailingBelow && trailingContent != null) Box(Modifier.padding(top = 6.dp)) { trailingContent() }
        }
        if (!trailingBelow) trailingContent?.invoke()
    }
}

/** Titre d'un onglet, en grand, avec ses boutons à droite ; en Précision, seulement [count] (« 8 cartes »). */
@Composable
internal fun PageTitle(text: String, count: String, actions: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = edge, vertical = if (precision) 6.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (precision) Text(count, style = MaterialTheme.typography.bodyMedium.numbers(), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        else Text(text, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
        actions()
    }
}

/** Fond arrondi des boutons à côté du titre d'un onglet. */
@Composable
internal fun TitleButton(content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(if (precision) 42.dp else 44.dp).background(if (precision) colors.surface else colors.surfaceContainer, buttonShape).panelBorder().clip(buttonShape), contentAlignment = Alignment.Center) { content() }
}

/** Barre d'avancement verte d'une liste ([value] de 0 à 1). */
@Composable
internal fun ProgressBar(value: Float, modifier: Modifier = Modifier, height: Dp = 5.dp) {
    val shape = if (precision) RoundedCornerShape(1.dp) else RoundedCornerShape(50)
    Box(modifier.fillMaxWidth().height(height).background(MaterialTheme.colorScheme.outlineVariant, shape)) {
        if (value > 0f) Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).height(height).background(MaterialTheme.colorScheme.tertiary, shape))
    }
}

// --- Cartes pleines ---

/** Carte pleine : ses couleurs, sa lettre et sa photo d'icône éventuelle. */
internal class Plastic(val color: String?, val textColor: String?, val bgColor: String?, val name: String, val iconText: String?, val logo: String?, val badge: ShareBadge? = null)

/** Fond et encre d'une carte pleine ; gris neutre sans couleur choisie. */
@Composable
internal fun Plastic.colors(): Pair<Color, Color> {
    val filled = filledColors(color, textColor, bgColor)
    val scheme = MaterialTheme.colorScheme
    return (parseColor(filled.fill) ?: scheme.secondary) to (parseColor(filled.ink) ?: scheme.onSecondary)
}

/**
 * Carte pleine aux couleurs de l'enseigne : nom en haut à gauche, grande lettre estompée (ou photo de l'icône) en bas à
 * droite. [stacked] : favorite, en pleine largeur dans la pile ; [mini] : dans la fiche d'une enseigne.
 */
@Composable
internal fun PlasticCard(
    plastic: Plastic,
    title: String,
    subtitle: String?,
    star: Boolean,
    loadPhoto: PhotoLoader,
    modifier: Modifier,
    stacked: Boolean = false,
    mini: Boolean = false,
    /** Le bas de la carte est caché par la suivante de la pile. */
    covered: Boolean = false,
    click: @Composable Modifier.(Shape) -> Modifier,
) {
    val (fill, ink) = plastic.colors()
    val shape = RoundedCornerShape(if (stacked) 20.dp else 14.dp)
    val logo by produceState<ImageBitmap?>(null, plastic.logo) { value = plastic.logo?.let { loadPhoto(it, ICON_DECODE_SIDE) } }
    val type = MaterialTheme.typography
    // Lettre calée sur la carte, sans l'espace que la police réserve au-dessus et en dessous.
    fun letter(size: TextUnit) = TextStyle(fontSize = size, lineHeight = size, platformStyle = PlatformTextStyle(includeFontPadding = false))
    Box(
        modifier.then(if (stacked) Modifier.shadow(8.dp, shape) else Modifier).click(shape).clip(shape).background(fill)
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape),
    ) {
        val image = logo
        val end = if (mini) 50.dp else if (stacked) 20.dp else 14.dp
        if (image != null) {
            Image(
                image, null, contentScale = ContentScale.Fit,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = end, bottom = 14.dp).height(if (stacked) 58.dp else if (mini) 54.dp else 42.dp).clip(RoundedCornerShape(8.dp)),
            )
        } else {
            Text(
                iconLabel(plastic.name, plastic.iconText),
                style = type.displayLarge.merge(letter(if (stacked) 100.sp else if (mini) 72.sp else 64.sp)).copy(fontWeight = FontWeight.ExtraBold),
                color = ink, maxLines = 1, softWrap = false,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = end).offset(y = if (stacked) 6.dp else 0.dp).alpha(0.2f),
            )
        }
        Column(Modifier.padding(horizontal = if (stacked) 20.dp else if (mini) 18.dp else 14.dp, vertical = if (stacked) 18.dp else 14.dp).padding(end = if (star) 22.dp else 0.dp)) {
            Text(
                // Une seule ligne quand la pastille occupe le bas d'une petite carte qui a un détail.
                title, color = ink, maxLines = if (stacked || (plastic.badge != null && !subtitle.isNullOrEmpty())) 1 else 2, overflow = TextOverflow.Ellipsis,
                style = type.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = if (stacked) 21.sp else if (mini) 19.sp else 17.sp, lineHeight = if (stacked) 25.sp else 20.sp),
            )
            if (!subtitle.isNullOrEmpty()) {
                Text(subtitle, color = ink.copy(alpha = 0.85f), style = type.bodySmall.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            }
        }
        // En bas à gauche ; en haut, à gauche de l'étoile, quand le bas est caché.
        plastic.badge?.let {
            Avatars(
                it,
                if (covered) Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = if (star) 46.dp else 16.dp) else Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 10.dp),
                ring = Color.White.copy(alpha = 0.33f),
            )
        }
        if (star) {
            Icon(
                painterResource(R.drawable.ic_star), stringResource(R.string.cards_favorites), tint = ink,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = if (stacked) 18.dp else 14.dp, end = if (stacked) 18.dp else 12.dp).size(20.dp),
            )
        }
    }
}

// --- Boutons ---

/** Place d'un bouton dans une petite fenêtre : la validation est pleine, le reste est doux. */
internal enum class DialogRole { CONFIRM, DISMISS }

internal val LocalDialogRole = compositionLocalOf<DialogRole?> { null }

@Composable
internal fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val role = LocalDialogRole.current
    when {
        !wallet -> androidx.compose.material3.TextButton(onClick, modifier, enabled, content = content)
        role == null -> androidx.compose.material3.TextButton(
            onClick, modifier, enabled, shape = buttonShape, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface), content = content,
        )
        else -> WalletButton(onClick, modifier.fillMaxWidth(), enabled, primary = role == DialogRole.CONFIRM, content = content)
    }
}

@Composable
internal fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    if (wallet) WalletButton(onClick, modifier, enabled, primary = true, content = content)
    else androidx.compose.material3.Button(onClick, modifier, enabled, content = content)
}

@Composable
internal fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    if (wallet) WalletButton(onClick, modifier, primary = false, content = content)
    else androidx.compose.material3.OutlinedButton(onClick, modifier, content = content)
}

/** Bouton de 46 dp : plein à la couleur des boutons ([primary]), ou doux. */
@Composable
internal fun WalletButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, primary: Boolean, side: Dp = 14.dp, content: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    androidx.compose.material3.Button(
        onClick, modifier.heightIn(min = 46.dp), enabled, shape = buttonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (primary) colors.primary else colors.surfaceContainerHighest,
            contentColor = if (primary) colors.onPrimary else colors.onSurface,
            disabledContainerColor = colors.surfaceContainerHighest, disabledContentColor = colors.onSurfaceVariant.copy(alpha = 0.6f),
        ),
        border = if (precision && !primary) BorderStroke(1.dp, if (enabled) colors.primary else colors.outlineVariant) else null,
        contentPadding = PaddingValues(horizontal = side, vertical = 8.dp),
        content = content,
    )
}

/** Bouton-icône d'une barre du haut : zone d'appui ronde, ou carrée en Précision pour ne pas couper les fonds blancs. */
@Composable
internal fun BarIconButton(onClick: () -> Unit, content: @Composable () -> Unit) =
    if (precision) IconButton(onClick, shape = SQUARE, content = content) else IconButton(onClick, content = content)

/** Bouton d'une barre du haut qui reste enfoncé (recherche ouverte, En course) : icône en accent, ou carré blanc en Précision. */
@Composable
internal fun ToggleIcon(on: Boolean, icon: Int, label: String) {
    val colors = MaterialTheme.colorScheme
    if (on && precision) {
        Box(Modifier.size(38.dp).background(colors.primary, SQUARE), contentAlignment = Alignment.Center) { IconRes(icon, label, colors.onPrimary) }
    } else {
        IconRes(icon, label, if (on) colors.primary else Color.Unspecified)
    }
}

/** Bouton-icône d'une petite fenêtre ou d'un écran : icône à la couleur [tint], ou carré plein en Précision. */
@Composable
internal fun AccentIconButton(onClick: () -> Unit, icon: Int, label: String, tint: Color = Color.Unspecified) {
    if (precision) {
        val colors = MaterialTheme.colorScheme
        Box(
            Modifier.size(48.dp).clip(SQUARE).background(colors.primary).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center,
        ) { IconRes(icon, label, colors.onPrimary) }
    } else {
        IconButton(onClick = onClick) { IconRes(icon, label, tint) }
    }
}

/** Interrupteur : celui de Material, ou un curseur carré en Précision. [onCheckedChange] nul : la ligne entière est cliquable. */
@Composable
internal fun Switch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, enabled: Boolean = true) {
    if (!precision) {
        androidx.compose.material3.Switch(checked, onCheckedChange, enabled = enabled)
        return
    }
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.then(if (onCheckedChange != null) Modifier.toggleable(checked, enabled, Role.Switch, onValueChange = onCheckedChange) else Modifier)
            .size(46.dp, 27.dp).background(if (checked) colors.primary else colors.surfaceContainerHighest, SQUARE)
            .border(2.dp, if (checked) colors.primary else colors.outline, SQUARE).padding(5.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(17.dp).background(if (checked) colors.onPrimary else colors.outline, RoundedCornerShape(3.dp))) }
}

/** Bouton flottant ; en Portefeuille, à la couleur des boutons, coins de 20 dp (6 en Précision). */
@Composable
internal fun FloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = FloatingActionButtonDefaults.shape,
    containerColor: Color = if (wallet) MaterialTheme.colorScheme.primary else FloatingActionButtonDefaults.containerColor,
    contentColor: Color = if (wallet) MaterialTheme.colorScheme.onPrimary else contentColorFor(containerColor),
    content: @Composable () -> Unit,
) = androidx.compose.material3.FloatingActionButton(
    onClick, modifier, if (precision) SQUARE_BIG else if (wallet && shape != CircleShape) panelShape else shape, containerColor, contentColor, content = content,
)

/** Couleurs de l'écran autour d'un bandeau bleu, pour les menus et les fenêtres ouverts depuis ce bandeau. */
private val LocalPageColors = compositionLocalOf<ColorScheme?> { null }

/** Couleurs du bandeau du haut autour de [content] : en Précision, tout y est blanc sur le bleu. */
@Composable
internal fun BarColors(content: @Composable () -> Unit) {
    if (!precision) {
        content()
        return
    }
    val page = MaterialTheme.colorScheme
    val bar = page.copy(
        primary = Color.White, onPrimary = PRECISION_BLUE, onSurface = Color.White, onSurfaceVariant = Color(0xFFDBE4FF),
        secondary = Color.White, onSecondary = PRECISION_BLUE, error = page.error,
    )
    CompositionLocalProvider(LocalPageColors provides page, LocalContentColor provides Color.White) {
        MaterialTheme(colorScheme = bar, shapes = MaterialTheme.shapes, typography = MaterialTheme.typography, content = content)
    }
}

/** Barre du haut de la couleur des barres, jusque derrière l'heure et la caméra. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun BandTopBar(title: @Composable () -> Unit, navigationIcon: @Composable () -> Unit = {}, actions: @Composable RowScope.() -> Unit = {}) = BarColors {
    val colors = MaterialTheme.colorScheme
    androidx.compose.material3.TopAppBar(
        title = title, navigationIcon = navigationIcon, actions = actions,
        colors = if (precision) TopAppBarDefaults.topAppBarColors(containerColor = colors.surfaceContainer, actionIconContentColor = colors.onSurface)
        else TopAppBarDefaults.topAppBarColors(containerColor = colors.surfaceContainer),
    )
}

/** Barre du haut des écrans à titre ; en Portefeuille, de la couleur des barres jusque derrière la caméra. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun TopAppBar(title: @Composable () -> Unit, navigationIcon: @Composable () -> Unit = {}, actions: @Composable RowScope.() -> Unit = {}) {
    if (wallet) {
        BandTopBar({ ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp), title) }, navigationIcon, actions)
    } else {
        androidx.compose.material3.TopAppBar(title = title, navigationIcon = navigationIcon, actions = actions)
    }
}

/** Barre d'onglets : coins hauts arrondis, onglet ouvert dans un pavé à la couleur des boutons. */
@Composable
internal fun WalletTabBar(tab: Tab, names: Boolean, bigIcons: Boolean, onSelect: (Tab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    if (precision) {
        PrecisionTabBar(tab, names, bigIcons, onSelect)
        return
    }
    Row(
        Modifier.fillMaxWidth().background(colors.surfaceContainer, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 8.dp, vertical = 8.dp).selectableGroup(),
    ) {
        Tab.entries.forEach { t ->
            val selected = t == tab
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(15.dp)).selectable(selected, role = Role.Tab) { onSelect(t) }.padding(vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(62.dp, if (names) 34.dp else 42.dp).background(if (selected) colors.primary else Color.Transparent, RoundedCornerShape(if (names) 13.dp else 15.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(t.icon), if (names) null else stringResource(t.label), Modifier.size(if (bigIcons && !names) 32.dp else 24.dp),
                        tint = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                    )
                }
                if (names) {
                    Text(
                        stringResource(t.label), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (selected) colors.onSurface else colors.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
        }
    }
}

/** [WalletTabBar] en Précision : cinq cases séparées par un trait, celle de l'onglet ouvert pleine. */
@Composable
private fun PrecisionTabBar(tab: Tab, names: Boolean, bigIcons: Boolean, onSelect: (Tab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        PanelLine(0.dp)
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).height(if (names || bigIcons) 66.dp else 58.dp).selectableGroup()) {
            Tab.entries.forEachIndexed { i, t ->
                val selected = t == tab
                val ink = if (selected) colors.onPrimary else colors.onSurfaceVariant
                if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(colors.outlineVariant))
                Column(
                    Modifier.weight(1f).fillMaxHeight().background(if (selected) colors.primary else Color.Transparent).selectable(selected, role = Role.Tab) { onSelect(t) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Icon(painterResource(t.icon), if (names) null else stringResource(t.label), Modifier.size(if (bigIcons && !names) 32.dp else 24.dp), tint = ink)
                    if (names) Text(stringResource(t.label), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ink, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
    }
}

/** Case ronde (carrée en Précision) des articles en course : verte une fois l'article pris. */
@Composable
internal fun RoundCheck(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    // Zone d'appui de 48 dp autour du rond de 32.
    Box(
        Modifier.size(48.dp).clip(dotShape).toggleable(checked, enabled, Role.Checkbox, onValueChange = onChange),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(32.dp).then(if (checked) Modifier.background(colors.tertiary, dotShape) else Modifier.border(2.dp, colors.onSurfaceVariant, dotShape)),
            contentAlignment = Alignment.Center,
        ) { if (checked) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp), tint = colors.onTertiary) }
    }
}

/** Choix unique en segments, côte à côte dans un même cadre. */
@Composable
internal fun <T> Segments(options: List<Pair<T, String>>, selected: T, onPreview: ((T?) -> Unit)? = null, onSelect: (T) -> Unit) {
    val colors = MaterialTheme.colorScheme
    // Précision : cases collées, séparées par un trait, dans un cadre à la couleur des boutons.
    val joined = precision
    Row(
        Modifier.fillMaxWidth().clip(buttonShape).background(colors.surfaceContainerHighest)
            .then(if (joined) Modifier.height(IntrinsicSize.Min).border(1.dp, colors.primary, SQUARE) else Modifier.padding(4.dp)).selectableGroup(),
    ) {
        options.forEachIndexed { i, (value, label) ->
            val on = value == selected
            if (joined && i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(colors.primary))
            Box(
                Modifier.weight(1f).heightIn(min = 42.dp).then(if (joined) Modifier.fillMaxHeight() else Modifier.clip(RoundedCornerShape(11.dp))).background(if (on) colors.primary else Color.Transparent)
                    .pick(on, onPreview?.let { show -> { shown -> show(value.takeIf { shown }) } }) { onSelect(value) }.padding(horizontal = 4.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = if (on) colors.onPrimary else colors.onSurface, textAlign = TextAlign.Center, maxLines = 2)
            }
        }
    }
}

// --- Fenêtres ---

/** Couleurs des petites fenêtres et des menus autour de [content]. */
@Composable
internal fun DialogColors(content: @Composable () -> Unit) {
    val base: ColorScheme = LocalPageColors.current ?: MaterialTheme.colorScheme
    CompositionLocalProvider(LocalPageColors provides null) {
        MaterialTheme(colorScheme = base.forDialog(LocalStyle.current), shapes = MaterialTheme.shapes, typography = MaterialTheme.typography, content = content)
    }
}

/**
 * Petite fenêtre du style Portefeuille : titre centré, coins de 28 dp, boutons de même largeur (l'un sous l'autre quand
 * leur texte est trop long). En Précision, angles nets et titre dans un bandeau bleu.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun WalletDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier,
    dismissButton: @Composable (() -> Unit)?,
    icon: @Composable (() -> Unit)?,
    title: @Composable (() -> Unit)?,
    text: @Composable (() -> Unit)?,
    properties: DialogProperties,
) {
    DialogColors {
        val colors = MaterialTheme.colorScheme
        val dark = colors.background.luminance() < 0.5f
        val type = MaterialTheme.typography
        androidx.compose.material3.BasicAlertDialog(onDismissRequest, modifier, properties) {
            val banner = precision && title != null
            Surface(
                shape = if (precision) SQUARE_BIG else RoundedCornerShape(28.dp), color = colors.surfaceContainerHigh, contentColor = colors.onSurface,
                border = if (!dark) null else if (precision) BorderStroke(1.dp, colors.outlineVariant) else BorderStroke(1.dp, Color(0xFF474B55)),
            ) {
                Column {
                if (banner) BarColors {
                    Box(Modifier.fillMaxWidth().background(colors.surfaceContainer).padding(horizontal = 14.dp, vertical = 13.dp), contentAlignment = Alignment.Center) {
                        ProvideTextStyle(type.titleMedium.copy(fontSize = 17.5.sp, lineHeight = 22.sp, textAlign = TextAlign.Center, color = Color.White)) { title?.invoke() }
                    }
                }
                Column(if (precision) Modifier.padding(14.dp) else Modifier.padding(horizontal = 18.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (icon != null) Box(Modifier.padding(bottom = 12.dp)) { icon() }
                    if (title != null && !banner) {
                        Box(Modifier.padding(horizontal = 4.dp).padding(bottom = 14.dp)) {
                            ProvideTextStyle(type.titleLarge.copy(fontSize = 19.sp, lineHeight = 24.sp, textAlign = TextAlign.Center), title)
                        }
                    }
                    if (text != null) {
                        Box(Modifier.weight(1f, fill = false).fillMaxWidth()) { ProvideTextStyle(type.bodyMedium, text) }
                    }
                    ButtonsRow {
                        Box { if (dismissButton != null) CompositionLocalProvider(LocalDialogRole provides DialogRole.DISMISS, content = dismissButton) }
                        Box { CompositionLocalProvider(LocalDialogRole provides DialogRole.CONFIRM, content = confirmButton) }
                    }
                }
                }
            }
        }
    }
}

/** Annuler puis valider, à parts égales ; un emplacement vide ne prend pas de place ; empilés si un texte ne tient pas. */
@Composable
private fun ButtonsRow(content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxWidth().padding(top = 16.dp)) { measurables, constraints ->
        val gap = 10.dp.roundToPx()
        val widths = measurables.associateWith { it.maxIntrinsicWidth(Constraints.Infinity) }
        val shown = measurables.filter { widths.getValue(it) > 0 }
        val total = constraints.maxWidth
        val each = if (shown.isEmpty()) total else (total - gap * (shown.size - 1)) / shown.size
        val stacked = shown.any { widths.getValue(it) > each }
        val placeables = (if (stacked) shown.asReversed() else shown).map { it.measure(Constraints(maxWidth = if (stacked) total else each, minWidth = if (stacked) total else each)) }
        val height = if (stacked) placeables.sumOf { it.height } + gap * (placeables.size - 1) else placeables.maxOfOrNull { it.height } ?: 0
        layout(total, height) {
            var at = 0
            placeables.forEach { p ->
                if (stacked) p.placeRelative(0, at) else p.placeRelative(at, 0)
                at += (if (stacked) p.height else p.width) + gap
            }
        }
    }
}

/**
 * Écran ouvert par-dessus les autres (Parcourir, Réglages). En Portefeuille, il va jusqu'aux bords du téléphone : la
 * couleur de sa barre du haut passe derrière l'heure et la caméra.
 */
@Composable
internal fun FullScreenDialog(onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    val edgeToEdge = wallet
    Dialog(onDismissRequest, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = !edgeToEdge)) {
        if (edgeToEdge) {
            val view = LocalView.current
            val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
            val lightTop = light && !precision
            SideEffect {
                val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = lightTop
                    isAppearanceLightNavigationBars = light
                }
            }
        }
        content()
    }
}

// --- Fiches ---

/** Un champ de [FieldsPanel]. */
internal class Field(val label: Int, val value: String, val onClick: (() -> Unit)?)

/** Un champ de [FieldsPanel], ou null si [value] est vide. */
internal fun infoField(label: Int, value: String?, onClick: (() -> Unit)? = null): Field? = if (value.isNullOrBlank()) null else Field(label, value, onClick)

/**
 * Champs d'une fiche dans un pavé, séparés par un trait ; les champs vides sont déjà retirés par l'appelant. En Précision,
 * un tableau à deux colonnes, sauf [stacked] (pavé étroit) : le libellé au-dessus de la valeur.
 */
@Composable
internal fun FieldsPanel(fields: List<Field>, modifier: Modifier = Modifier, stacked: Boolean = false) {
    if (fields.isEmpty()) return
    if (precision) {
        Panel(modifier) {
            fields.forEachIndexed { i, f ->
                if (i > 0) PanelLine(0.dp)
                if (stacked) Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp)) { InfoField(stringResource(f.label), f.value, f.onClick) }
                else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text(stringResource(f.label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(100.dp).padding(end = 8.dp, top = 2.dp))
                    Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
                    Box(Modifier.weight(1f).padding(start = 12.dp)) { InfoValue(f.value, f.onClick) }
                }
            }
        }
        return
    }
    Panel(modifier) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
            fields.forEachIndexed { i, f ->
                if (i > 0) PanelLine(0.dp)
                Box(Modifier.fillMaxWidth().padding(vertical = 11.dp)) { InfoField(stringResource(f.label), f.value, f.onClick) }
            }
        }
    }
}

/** Haut de la fiche d'une carte : un ticket à ses couleurs, avec le code-barres sur fond blanc. */
@Composable
internal fun CardTicket(plastic: Plastic, favorite: Boolean, barcode: com.gregzero.markgo.core.Barcode?, onOpen: () -> Unit) {
    val (fill, ink) = plastic.colors()
    if (precision) {
        // Précision : la couleur de la carte en bandeau, le nom et le code-barres dans un pavé.
        Column(Modifier.fillMaxWidth().clip(panelShape).background(MaterialTheme.colorScheme.surface).panelBorder()) {
            Box(Modifier.fillMaxWidth().height(8.dp).background(fill))
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(plastic.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(end = if (favorite) 10.dp else 0.dp))
                if (favorite) Icon(painterResource(R.drawable.ic_star), stringResource(R.string.cards_favorites), Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
            }
            if (barcode != null) {
                PanelLine(0.dp)
                BarcodeImage(barcode, Modifier.fillMaxWidth().padding(1.dp).clickable(onClick = onOpen).semantics { role = Role.Button })
            }
        }
        return
    }
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth().shadow(6.dp, shape).clip(shape).background(fill)) {
        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = if (barcode != null) 30.dp else 22.dp)) {
            Text(plastic.name, style = MaterialTheme.typography.headlineSmall, color = ink, modifier = Modifier.weight(1f).padding(end = if (favorite) 10.dp else 0.dp))
            if (favorite) Icon(painterResource(R.drawable.ic_star), stringResource(R.string.cards_favorites), Modifier.size(24.dp), tint = ink)
        }
        if (barcode != null) {
            BarcodeImage(barcode, Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp).clip(RoundedCornerShape(15.dp)).clickable(onClick = onOpen).semantics { role = Role.Button })
        }
    }
}

/** Montant ou quantité à droite d'une ligne ou d'un titre. */
@Composable
internal fun Aside(text: String, strong: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Text(
        text, maxLines = 1, modifier = Modifier.widthIn(max = 160.dp),
        style = LocalTextStyle.current.merge(MaterialTheme.typography.bodyLarge)
            .copy(fontWeight = if (!strong) FontWeight.Medium else if (precision) FontWeight.SemiBold else FontWeight.Bold, fontSize = if (!strong) 14.5.sp else if (precision) 15.sp else 16.sp).numbers(),
        color = if (strong) colors.onSurface else colors.onSurfaceVariant,
    )
}
