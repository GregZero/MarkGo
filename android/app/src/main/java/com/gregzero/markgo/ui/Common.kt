package com.gregzero.markgo.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.drawText
import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource

/** Couleurs proposées pour une carte (`#RRGGBB`). */
val CARD_COLORS = listOf(
    "#D32F2F", "#C2185B", "#7B1FA2", "#303F9F", "#1976D2", "#0097A7",
    "#388E3C", "#AFB42B", "#F57C00", "#5D4037", "#455A64", "#212121",
    // Blanc et gris (0.6.10, demande de Greg).
    "#FFFFFF", "#9E9E9E",
)

fun parseColor(hex: String?): Color? {
    if (hex == null || !Regex("^#[0-9A-Fa-f]{6}$").matches(hex)) return null
    return Color(0xFF000000 or hex.substring(1).toLong(16))
}

@Composable
fun IconRes(@DrawableRes id: Int, contentDescription: String?, tint: Color = Color.Unspecified) {
    if (tint == Color.Unspecified) {
        Icon(painterResource(id), contentDescription)
    } else {
        Icon(painterResource(id), contentDescription, tint = tint)
    }
}

/** Version de l'application (versionName), affichée dans le menu. */
@Composable
fun appVersion(): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    return androidx.compose.runtime.remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
}

/**
 * Champ de recherche compact (0.6.10, demande de Greg : plus petit que les champs de saisie), utilisé sur tous les
 * écrans qui filtrent : loupe, texte, croix pour effacer.
 */
@Composable
fun SearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyMedium
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = style.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Search),
        modifier = modifier,
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 40.dp)
                    .border(1.dp, colors.outline, RoundedCornerShape(20.dp))
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_search), null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Box(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 8.dp)) {
                    if (value.isEmpty()) Text(placeholder, style = style, color = colors.onSurfaceVariant, maxLines = 1)
                    inner()
                }
                if (value.isNotEmpty()) {
                    Text(
                        "✕",
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.clickable { onValueChange("") }.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        },
    )
}

/**
 * Liste déroulante d'un choix parmi [options] (valeur, libellé), dans un champ compact (0.6.10). [extra] : une
 * entrée en plus à la fin de la liste (« + Nouveau rayon… »), qui appelle [onExtra].
 */
@Composable
fun <T> Dropdown(
    label: String?,
    selected: T,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    extra: String? = null,
    onExtra: () -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    val text = options.firstOrNull { it.first == selected }?.second.orEmpty()
    val arrow = if (expanded) "▴" else "▾"
    Box(modifier) {
        if (compact) {
            val colors = MaterialTheme.colorScheme
            Row(
                Modifier.fillMaxWidth().heightIn(min = 40.dp)
                    .border(1.dp, colors.outline, RoundedCornerShape(20.dp))
                    .clickable { expanded = true }
                    .padding(start = 14.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1)
                Text(arrow, color = colors.onSurfaceVariant)
            }
        } else {
            OutlinedTextField(
                value = text,
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                label = label?.let { { Text(it) } },
                trailingIcon = { Text(arrow) },
                modifier = Modifier.fillMaxWidth(),
            )
            // Le champ en lecture seule garde les touches : une couche transparente ouvre la liste.
            Box(Modifier.matchParentSize().clickable { expanded = true })
        }
        FramedMenu(expanded = expanded, onDismiss = { expanded = false }) {
            options.forEach { (value, name) ->
                DropdownMenuItem(
                    text = { Text(name, fontWeight = if (value == selected) FontWeight.SemiBold else null) },
                    onClick = { expanded = false; onSelect(value) },
                )
            }
            if (extra != null) {
                DropdownMenuItem(
                    text = { Text(extra, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) },
                    onClick = { expanded = false; onExtra() },
                )
            }
        }
    }
}

/**
 * Menu déroulant encadré, sur un fond légèrement différent, pour qu'il ne se fonde pas dans l'écran (0.6.12, demande
 * de Greg).
 */
@Composable
fun FramedMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceContainerHighest,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline),
        content = content,
    )
}

/**
 * Bouton retour de chaque écran (0.6.11, demande de Greg) : rond plein à la couleur d'accent du thème, flèche de la
 * couleur du fond, dans la place habituelle d'une icône de la barre du haut.
 */
@Composable
fun BackButton(onBack: () -> Unit, alert: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    androidx.compose.material3.IconButton(onClick = onBack) {
        // Rouge tant que la fiche a des modifications non enregistrées (0.6.17, demande de Greg).
        Box(
            Modifier.size(34.dp).background(if (alert) Color(0xFFD32F2F) else colors.primary, androidx.compose.foundation.shape.CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_back),
                androidx.compose.ui.res.stringResource(R.string.action_back),
                tint = if (alert) Color.White else colors.background,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/**
 * Barre du haut d'une fiche, affichée ou en modification (0.6.24, demande de Greg) : l'icône et le nom de l'élément à
 * la place du logo MarkGo, sur la même bande légèrement grisée que les onglets. Le retour est en bas ([DetailButtons]).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DetailTopBar(name: String, icon: @Composable () -> Unit, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}) {
    val type = MaterialTheme.typography
    androidx.compose.material3.TopAppBar(
        colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                icon()
                // Un nom long passe sur plusieurs lignes, en plus petit, sans agrandir la barre.
                Text(
                    name,
                    style = if (name.length <= 14) type.titleLarge else if (name.length <= 36) type.titleMedium else type.titleSmall,
                    maxLines = if (name.length <= 36) 2 else 3,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                )
            }
        },
        actions = actions,
    )
}

/**
 * Boutons flottants d'une fiche (0.6.24, demande de Greg) : le retour rond en bas à gauche, [center] au milieu de l'écran,
 * [others] ou la disquette ronde ([onSave]) en bas à droite. À placer avec FabPosition.Center.
 * [alert] : modifications non enregistrées, retour rouge et disquette verte (grise tant qu'il n'y a rien à enregistrer). Pendant la saisie au clavier, le retour se cache pour ne pas
 * couvrir les champs, et la disquette, plus petite, passe au-dessus du clavier.
 */
@Composable
fun DetailButtons(
    onBack: () -> Unit,
    alert: Boolean = false,
    onSave: (() -> Unit)? = null,
    center: (@Composable () -> Unit)? = null,
    others: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val ime = androidx.compose.foundation.layout.WindowInsets.ime
    val typing = ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    val round = androidx.compose.foundation.shape.CircleShape
    // Le Scaffold tient déjà compte de la barre de navigation du système.
    val aboveKeyboard = if (onSave == null) Modifier else Modifier.windowInsetsPadding(ime.exclude(androidx.compose.foundation.layout.WindowInsets.navigationBars))
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).then(aboveKeyboard),
        verticalAlignment = Alignment.Bottom,
    ) {
        if (!typing) {
            androidx.compose.material3.FloatingActionButton(
                onClick = onBack,
                shape = round,
                containerColor = if (alert) Color(0xFFD32F2F) else colors.primary,
                contentColor = if (alert) Color.White else colors.background,
            ) {
                Icon(painterResource(R.drawable.ic_back), androidx.compose.ui.res.stringResource(R.string.action_back))
            }
        } else if (center != null) {
            androidx.compose.foundation.layout.Spacer(Modifier.size(56.dp)) // garde le bouton du milieu au centre
        }
        androidx.compose.foundation.layout.Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { center?.invoke() }
        others()
        if (onSave != null) {
            val icon = @Composable { Icon(painterResource(R.drawable.ic_save), androidx.compose.ui.res.stringResource(R.string.save)) }
            val saveColor = if (alert) Color(0xFF2E7D32) else colors.surfaceContainerHighest
            val saveIcon = if (alert) Color.White else colors.onSurfaceVariant
            if (typing) {
                androidx.compose.material3.SmallFloatingActionButton(onSave, shape = round, containerColor = saveColor, contentColor = saveIcon, content = icon)
            } else {
                androidx.compose.material3.FloatingActionButton(onSave, shape = round, containerColor = saveColor, contentColor = saveIcon, content = icon)
            }
        }
    }
}

/**
 * Modules du code-barres Code 128 (jeu B) qui encode « MarkGo » : 1 = barre, 0 = espace, 101 modules, zone de silence
 * à ajouter de chaque côté. Même motif sur la page web (LOGO_BARS) et dans l'icône de l'appli (0.6.11).
 */
const val LOGO_BARS = "11010010000101110110001001011000010010011110110000100101101000100010001111010110111000101100011101011"

/**
 * Logo MarkGo (0.6.11) : le mot en gras dans une carte de fidélité en contour, avec dans la bande du haut un vrai
 * code-barres lisible. Couleurs du thème : contour et texte à l'accent ; en sombre, la bande est pleine et les barres
 * sont de la couleur du fond, pour rester foncées sur clair (lisibles par un scanner).
 */
@Composable
fun MarkGoLogo(height: androidx.compose.ui.unit.Dp = 48.dp, modifier: Modifier = Modifier) {
    // 0.6.14 (aperçu validé par Greg) : carte en contour couleur d'accent sur fond transparent, vrai Code 128 « MarkGo »
    // dans la bande haute, mot en gras dessous ; un tiers plus large que les icônes de cartes, dans la hauteur de la barre.
    val accent = MaterialTheme.colorScheme.primary
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.Canvas(modifier.size(height * (150f / 88f), height)) {
        // Repère de 150 × 88, comme le SVG de la page web.
        val k = size.height / 88f
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f * k)
        drawRoundRect(
            accent,
            topLeft = androidx.compose.ui.geometry.Offset(2f * k, 2f * k),
            size = androidx.compose.ui.geometry.Size(146f * k, 84f * k),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(12f * k),
            style = stroke,
        )
        drawLine(accent, androidx.compose.ui.geometry.Offset(2f * k, 31f * k), androidx.compose.ui.geometry.Offset(148f * k, 31f * k), strokeWidth = 4f * k)
        val module = 1.1f
        val x0 = (150f - LOGO_BARS.length * module) / 2f
        LOGO_BARS.forEachIndexed { i, ch ->
            if (ch == '1') drawRect(accent, androidx.compose.ui.geometry.Offset((x0 + i * module) * k, 8f * k), androidx.compose.ui.geometry.Size(module * k + 0.01f, 17f * k))
        }
        val layout = measurer.measure(
            "MarkGo",
            androidx.compose.ui.text.TextStyle(color = accent, fontWeight = FontWeight.ExtraBold, fontSize = (31f * k).toSp()),
        )
        drawText(layout, topLeft = androidx.compose.ui.geometry.Offset((size.width - layout.size.width) / 2f, 59f * k - layout.size.height / 2f))
    }
}

/**
 * Avertissement en quittant une fiche modifiée sans l'enregistrer (0.6.16, demande de Greg) : flèche retour et geste
 * retour d'Android demandent « Enregistrer / Quitter sans enregistrer / Annuler » si [dirty]. Renvoie l'action de la
 * flèche retour.
 */
@Composable
fun leaveGuard(dirty: Boolean, onSave: () -> Unit, onLeave: () -> Unit): () -> Unit {
    var asking by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = dirty) { asking = true }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(androidx.compose.ui.res.stringResource(R.string.unsaved_title)) },
            text = { Text(androidx.compose.ui.res.stringResource(R.string.unsaved_text)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { asking = false; onSave() }) { Text(androidx.compose.ui.res.stringResource(R.string.save)) }
            },
            dismissButton = {
                Row {
                    androidx.compose.material3.TextButton(onClick = { asking = false; onLeave() }) { Text(androidx.compose.ui.res.stringResource(R.string.unsaved_leave)) }
                    androidx.compose.material3.TextButton(onClick = { asking = false }) { Text(androidx.compose.ui.res.stringResource(R.string.cancel)) }
                }
            },
        )
    }
    return { if (dirty) asking = true else onLeave() }
}

/**
 * Petite fenêtre de MarkGo : l'AlertDialog de Material (coins arrondis, fond légèrement grisé), entourée d'un contour
 * couleur d'accent (0.6.22, demande de Greg : « pour toutes les fenêtres comme ça »). Tout le module l'utilise à la place
 * de androidx.compose.material3.AlertDialog.
 */
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    properties: androidx.compose.ui.window.DialogProperties = androidx.compose.ui.window.DialogProperties(),
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.border(1.5.dp, androidx.compose.material3.MaterialTheme.colorScheme.primary, androidx.compose.material3.AlertDialogDefaults.shape),
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        properties = properties,
    )
}
