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
fun MarkGoLogo(height: androidx.compose.ui.unit.Dp = 40.dp, modifier: Modifier = Modifier) {
    // 0.6.13 (demande de Greg) : le dessin de l'icône en forme de carte, de la taille des icônes de cartes des listes.
    val colors = MaterialTheme.colorScheme
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val bg = colors.primary
    val ink = colors.onPrimary
    androidx.compose.foundation.Canvas(modifier.size(height * 1.25f, height)) {
        // Repère de 100 × 80, comme le SVG de la page web.
        val k = size.height / 80f
        drawRoundRect(bg, cornerRadius = androidx.compose.ui.geometry.CornerRadius(12f * k))
        drawRoundRect(
            ink,
            topLeft = androidx.compose.ui.geometry.Offset(8f * k, 7f * k),
            size = androidx.compose.ui.geometry.Size(84f * k, 17f * k),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * k),
        )
        val module = 0.75f
        val x0 = (100f - LOGO_BARS.length * module) / 2f
        LOGO_BARS.forEachIndexed { i, ch ->
            if (ch == '1') drawRect(bg, androidx.compose.ui.geometry.Offset((x0 + i * module) * k, 9.5f * k), androidx.compose.ui.geometry.Size(module * k + 0.01f, 12f * k))
        }
        val layout = measurer.measure(
            "MarkGo",
            androidx.compose.ui.text.TextStyle(color = ink, fontWeight = FontWeight.ExtraBold, fontSize = (19f * k).toSp()),
        )
        drawText(layout, topLeft = androidx.compose.ui.geometry.Offset((size.width - layout.size.width) / 2f, 56f * k - layout.size.height / 2f))
    }
}
