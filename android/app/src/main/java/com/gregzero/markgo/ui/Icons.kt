package com.gregzero.markgo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Icônes en contour (validées par Greg, 0.4.2), même dessin que la page web (web/js/app.js, ICON_SHAPES).
 * Coordonnées dans un repère de 80 de haut ; [width] en dépend.
 */
enum class IconShape(val width: Float, val letterY: Float) {
    /** Rectangle arrondi avec une bande en haut. */
    Card(100f, 49f),
    /** Boutique : toit trapézoïdal au-dessus d'un corps ouvert. */
    Store(100f, 51f),
    /** Page au coin corné, petite coche en haut, lettre plus bas. */
    List(82f, 54f),
}

private const val VIEW_HEIGHT = 80f
private const val STROKE = 4f

private fun IconShape.paths(): kotlin.collections.List<Path> = when (this) {
    IconShape.Card -> listOf(
        Path().apply { addRoundRect(RoundRect(0f, 0f, 100f, 80f, CornerRadius(12f))) },
        Path().apply { moveTo(0f, 18f); lineTo(100f, 18f) },
    )
    IconShape.Store -> listOf(
        Path().apply { moveTo(0f, 22f); lineTo(15f, 0f); lineTo(85f, 0f); lineTo(100f, 22f); close() },
        Path().apply { moveTo(7f, 22f); lineTo(7f, 80f); lineTo(93f, 80f); lineTo(93f, 22f) },
    )
    IconShape.List -> listOf(
        Path().apply { moveTo(0f, 0f); lineTo(62f, 0f); lineTo(82f, 20f); lineTo(82f, 80f); lineTo(0f, 80f); close() },
        Path().apply { moveTo(62f, 0f); lineTo(62f, 20f); lineTo(82f, 20f) },
        Path().apply { moveTo(10f, 16f); lineTo(15f, 21f); lineTo(25f, 11f) },
        Path().apply { moveTo(32f, 16f); lineTo(50f, 16f) },
    )
}

/**
 * Icône d'un élément : contour de la couleur [color], initiale de [name] centrée, de la couleur [textColor]
 * (par défaut celle du contour). [height] est commune à toutes les formes, pour qu'elles s'alignent.
 */
@Composable
fun OutlineIcon(shape: IconShape, name: String, color: String?, textColor: String? = null, height: Dp = 40.dp) {
    val stroke = parseColor(color) ?: MaterialTheme.colorScheme.onSurfaceVariant
    val letterColor = parseColor(textColor) ?: stroke
    val letter = name.trim().take(1).uppercase()
    val measurer = rememberTextMeasurer()
    val width = height * ((shape.width + STROKE) / (VIEW_HEIGHT + STROKE))
    Canvas(Modifier.size(width, height)) {
        val k = size.height / (VIEW_HEIGHT + STROKE)
        val style = Stroke(width = STROKE * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
        translate(STROKE / 2 * k, STROKE / 2 * k) {
            val matrix = androidx.compose.ui.graphics.Matrix().apply { scale(k, k) }
            shape.paths().forEach { p ->
                p.transform(matrix)
                drawPath(p, stroke, style = style)
            }
            if (letter.isNotEmpty()) {
                val layout = measurer.measure(
                    letter,
                    TextStyle(color = letterColor, fontWeight = FontWeight.Bold, fontSize = (34f * k).toSp()),
                )
                drawText(
                    layout,
                    topLeft = Offset(
                        shape.width / 2 * k - layout.size.width / 2f,
                        shape.letterY * k - layout.size.height / 2f,
                    ),
                )
            }
        }
    }
}
