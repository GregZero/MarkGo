package com.gregzero.markgo.ui

import com.gregzero.markgo.core.contrastRatio
import com.gregzero.markgo.core.filledColors
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.core.ShoppingList
import com.gregzero.markgo.core.graphemes
import com.gregzero.markgo.core.iconLabel
import kotlin.math.roundToInt

/** Zone intérieure d'une icône : emplacement de la photo, largeur utile du texte. */
class Inner(val x: Float, val y: Float, val w: Float, val h: Float)

/**
 * Icônes en contour (validées par Greg, 0.4.2), même dessin que la page web (web/js/app.js, ICON_SHAPES et ICON_INNER).
 * Coordonnées dans un repère de 80 de haut ; [width] en dépend.
 */
enum class IconShape(val width: Float, val letterY: Float, val inner: Inner, val letterX: Float = width / 2, val letterSize: Float = 34f, val letterWidth: Float = inner.w) {
    /** Rectangle arrondi avec une bande en haut. */
    Card(100f, 49f, Inner(8f, 25f, 84f, 48f)),
    /** Boutique : toit trapézoïdal au-dessus d'un corps ouvert. */
    Store(100f, 51f, Inner(14f, 28f, 72f, 46f)),
    /** Page au coin corné : lettre à gauche, coches et lignes à droite (0.6.24, demande de Greg). */
    List(100f, 42f, Inner(8f, 27f, 84f, 46f), letterX = 27f, letterSize = 38f, letterWidth = 42f),
    /** Simple rectangle arrondi, pour un article du catalogue (0.5.1) ; même largeur que les cartes depuis 0.6.13. */
    Product(100f, 40f, Inner(8f, 8f, 84f, 64f)),
}

private fun productRect() = Path().apply { addRoundRect(RoundRect(0f, 0f, 100f, 80f, CornerRadius(8f))) }

/** Enseigne : toit et corps aux coins arrondis (0.6.24, demande de Greg). */
private fun storeRoof() = Path().apply {
    moveTo(6f, 22f); quadraticTo(0f, 22f, 3.4f, 17f)
    lineTo(11.1f, 5.8f); quadraticTo(15f, 0f, 22f, 0f)
    lineTo(78f, 0f); quadraticTo(85f, 0f, 88.9f, 5.8f)
    lineTo(96.6f, 17f); quadraticTo(100f, 22f, 94f, 22f)
    close()
}

private fun storeBody() = Path().apply {
    moveTo(7f, 22f); lineTo(7f, 70f); quadraticTo(7f, 80f, 17f, 80f)
    lineTo(83f, 80f); quadraticTo(93f, 80f, 93f, 70f); lineTo(93f, 22f)
}

private const val VIEW_HEIGHT = 80f
private const val STROKE = 4f

private fun IconShape.paths(): kotlin.collections.List<Path> = when (this) {
    IconShape.Card -> listOf(
        Path().apply { addRoundRect(RoundRect(0f, 0f, 100f, 80f, CornerRadius(12f))) },
        Path().apply { moveTo(0f, 18f); lineTo(100f, 18f) },
    )
    IconShape.Store -> listOf(
        storeRoof(),
        storeBody(),
    )
    IconShape.List -> listOf(
        Path().apply { moveTo(0f, 0f); lineTo(80f, 0f); lineTo(100f, 20f); lineTo(100f, 80f); lineTo(0f, 80f); close() },
        Path().apply { moveTo(80f, 0f); lineTo(80f, 20f); lineTo(100f, 20f) },
        Path().apply { moveTo(52f, 30f); lineTo(56f, 34f); lineTo(63f, 26f) },
        Path().apply { moveTo(72f, 31f); lineTo(88f, 31f) },
        Path().apply { moveTo(52f, 52f); lineTo(56f, 56f); lineTo(63f, 48f) },
        Path().apply { moveTo(72f, 53f); lineTo(88f, 53f) },
    )
    IconShape.Product -> listOf(productRect())
}

/** Traits posés sur une icône pleine (style Portefeuille) : la bande, le bas du toit, le coin plié et les coches. */
private fun IconShape.lines(): kotlin.collections.List<Path> = when (this) {
    IconShape.Card -> listOf(Path().apply { moveTo(2f, 18f); lineTo(98f, 18f) })
    IconShape.Store -> listOf(Path().apply { moveTo(8f, 22f); lineTo(92f, 22f) })
    IconShape.List -> paths().drop(1)
    IconShape.Product -> emptyList()
}

/** Surfaces à remplir avec la couleur de fond. */
private fun IconShape.fills(): kotlin.collections.List<Path> = when (this) {
    IconShape.Card -> listOf(Path().apply { addRoundRect(RoundRect(0f, 0f, 100f, 80f, CornerRadius(12f))) })
    IconShape.Store -> listOf(
        storeRoof(),
        storeBody().apply { close() },
    )
    IconShape.List -> listOf(
        Path().apply { moveTo(0f, 0f); lineTo(80f, 0f); lineTo(100f, 20f); lineTo(100f, 80f); lineTo(0f, 80f); close() },
    )
    IconShape.Product -> listOf(productRect())
}

/** Taille du texte dans le repère, pour qu'il tienne dans la largeur utile (même formule que le web). */
private fun fontSize(label: String, shape: IconShape): Float =
    minOf(shape.letterSize, (0.9f * shape.letterWidth / (graphemes(label).size.coerceAtLeast(1) * 0.62f)).toInt().toFloat())

/**
 * Icône d'un élément : contour de la couleur [color] ; dedans, la petite [photo] si elle existe, sinon
 * [iconText] ou l'initiale de [name], de la couleur [textColor] (par défaut celle du contour). Fond [bgColor] facultatif.
 * [height] est commune à toutes les formes, pour qu'elles s'alignent.
 */
@Composable
fun OutlineIcon(
    shape: IconShape,
    name: String,
    color: String?,
    textColor: String? = null,
    iconText: String? = null,
    photo: ImageBitmap? = null,
    height: Dp = 40.dp,
    bgColor: String? = null,
) {
    // Portefeuille (0.7.0) : icône pleine, lettre et traits par-dessus ; gris neutre sans couleur choisie.
    val solid = if (wallet) filledColors(color, textColor, bgColor) else null
    val scheme = MaterialTheme.colorScheme
    val fill = if (solid != null) parseColor(solid.fill) ?: scheme.secondary else parseColor(bgColor)
    val stroke = if (solid != null) parseColor(solid.ink) ?: scheme.onSecondary else parseColor(color) ?: scheme.onSurfaceVariant
    val letterColor = if (solid != null) stroke else parseColor(textColor) ?: stroke
    // Un liseré pour une icône presque blanche ou presque noire, qui se perdrait sur le fond.
    val edge = solid?.fill?.let { contrastRatio(it, "#FFFFFF") < 1.3 || contrastRatio(it, "#000000") < 1.5 } == true
    val font = MaterialTheme.typography.bodyLarge.fontFamily.takeIf { solid != null }
    val label = iconLabel(name, iconText)
    val measurer = rememberTextMeasurer()
    val width = height * ((shape.width + STROKE) / (VIEW_HEIGHT + STROKE))
    Canvas(Modifier.size(width, height)) {
        val k = size.height / (VIEW_HEIGHT + STROKE)
        val style = Stroke(width = STROKE * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
        translate(STROKE / 2 * k, STROKE / 2 * k) {
            val matrix = Matrix().apply { scale(k, k) }
            // La photo d'un article remplit toute l'icône pleine.
            val full = solid != null && photo != null && shape == IconShape.Product
            if (fill != null && !full) {
                shape.fills().forEach { p ->
                    p.transform(matrix)
                    drawPath(p, fill)
                    if (edge) drawPath(p, scheme.onSurfaceVariant.copy(alpha = 0.6f), style = Stroke(2f * k))
                }
            }
            (if (solid != null) shape.lines() else shape.paths()).forEach { p ->
                p.transform(matrix)
                drawPath(p, stroke, alpha = if (solid != null) 0.75f else 1f, style = style)
            }
            val inner = if (full) Inner(0f, 0f, 100f, 80f) else shape.inner
            if (photo != null) {
                // Remplit la zone intérieure en recadrant l'image au centre.
                val clip = Path().apply {
                    addRoundRect(RoundRect(inner.x * k, inner.y * k, (inner.x + inner.w) * k, (inner.y + inner.h) * k, CornerRadius((if (full) 14f else 6f) * k)))
                }
                val target = inner.w / inner.h
                val srcW: Int
                val srcH: Int
                if (photo.width.toFloat() / photo.height > target) {
                    srcH = photo.height
                    srcW = (photo.height * target).roundToInt()
                } else {
                    srcW = photo.width
                    srcH = (photo.width / target).roundToInt()
                }
                clipPath(clip) {
                    drawImage(
                        photo,
                        srcOffset = IntOffset((photo.width - srcW) / 2, (photo.height - srcH) / 2),
                        srcSize = IntSize(srcW, srcH),
                        dstOffset = IntOffset((inner.x * k).roundToInt(), (inner.y * k).roundToInt()),
                        dstSize = IntSize((inner.w * k).roundToInt(), (inner.h * k).roundToInt()),
                    )
                }
            } else {
                val layout = measurer.measure(
                    label,
                    TextStyle(color = letterColor, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = (fontSize(label, shape) * k).toSp()),
                )
                drawText(
                    layout,
                    topLeft = Offset(
                        shape.letterX * k - layout.size.width / 2f,
                        shape.letterY * k - layout.size.height / 2f,
                    ),
                )
            }
        }
    }
}

/** Icône d'une liste, avec ses couleurs et son texte (0.7.3, demande de Greg). */
@Composable
fun ListIcon(list: ShoppingList, height: Dp = 40.dp) =
    OutlineIcon(IconShape.List, list.name, list.color, list.textColor, list.iconText, height = height, bgColor = list.bgColor)

/** [OutlineIcon] avec la photo d'icône [iconPhoto] chargée depuis le dossier. */
@Composable
fun EntityIcon(
    shape: IconShape,
    name: String,
    color: String?,
    textColor: String?,
    iconText: String?,
    iconPhoto: String?,
    loadPhoto: PhotoLoader,
    height: Dp = 40.dp,
    bgColor: String? = null,
) {
    val photo by produceState<ImageBitmap?>(null, iconPhoto) { value = iconPhoto?.let { loadPhoto(it, ICON_DECODE_SIDE) } }
    OutlineIcon(shape, name, color, textColor, iconText, photo, height, bgColor)
}
