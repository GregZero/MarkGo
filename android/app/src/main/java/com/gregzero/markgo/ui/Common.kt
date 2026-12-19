package com.gregzero.markgo.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
fun BackButton(onBack: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    androidx.compose.material3.IconButton(onClick = onBack) {
        Box(
            Modifier.size(34.dp).background(colors.primary, androidx.compose.foundation.shape.CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_back),
                androidx.compose.ui.res.stringResource(R.string.action_back),
                tint = colors.background,
                modifier = Modifier.size(22.dp),
            )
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
fun MarkGoLogo(height: androidx.compose.ui.unit.Dp = 36.dp, modifier: Modifier = Modifier) {
    // 0.6.12 (demande de Greg) : le dessin de l'icône de l'appli (ic_launcher), en petit carré, aux couleurs du thème.
    val colors = MaterialTheme.colorScheme
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val bg = colors.primary
    val ink = colors.onPrimary
    androidx.compose.foundation.Canvas(modifier.size(height, height)) {
        // Repère de 240 × 240, comme web/img/icon.svg ; la carte est dans un repère 240 × 160 réduit à 0,9.
        val k = size.height / 240f
        drawRoundRect(bg, cornerRadius = androidx.compose.ui.geometry.CornerRadius(40f * k))
        val c = 0.9f * k
        fun x(v: Float) = (12f + 0.9f * v) * k
        fun y(v: Float) = (52f + 0.9f * v) * k
        val band = androidx.compose.ui.graphics.Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    x(4f), y(4f), x(236f), y(50f),
                    topLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(16f * c),
                    topRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(16f * c),
                ),
            )
        }
        drawPath(band, ink)
        drawRoundRect(
            ink,
            topLeft = androidx.compose.ui.geometry.Offset(x(4f), y(4f)),
            size = androidx.compose.ui.geometry.Size(232f * c, 152f * c),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(16f * c),
            style = androidx.compose.ui.graphics.drawscope.Stroke(8f * c),
        )
        val module = 1.8f
        val x0 = (240f - LOGO_BARS.length * module) / 2f
        LOGO_BARS.forEachIndexed { i, ch ->
            if (ch == '1') drawRect(bg, androidx.compose.ui.geometry.Offset(x(x0 + i * module), y(13f)), androidx.compose.ui.geometry.Size(module * c + 0.01f, 30f * c))
        }
        val layout = measurer.measure(
            "MarkGo",
            androidx.compose.ui.text.TextStyle(color = ink, fontWeight = FontWeight.ExtraBold, fontSize = (50f * c).toSp()),
        )
        drawText(layout, topLeft = androidx.compose.ui.geometry.Offset((size.width - layout.size.width) / 2f, y(103f) - layout.size.height / 2f))
    }
}
