package com.gregzero.markgo.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Couleur de fond et couleur de la lettre d'une carte pleine (`#RRGGBB`) ; [fill] null : aucune couleur choisie. */
data class FilledColors(val fill: String?, val ink: String?)

private val HEX = Regex("^#[0-9A-Fa-f]{6}$")

/** Rapport de contraste de deux couleurs `#RRGGBB` (WCAG), de 1 à 21. */
fun contrastRatio(a: String, b: String): Double {
    fun luminance(hex: String): Double {
        val c = hex.substring(1).toInt(16)
        val (r, g, bl) = listOf(16, 8, 0).map { s ->
            val v = ((c shr s) and 255) / 255.0
            if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * r + 0.7152 * g + 0.0722 * bl
    }
    val x = luminance(a)
    val y = luminance(b)
    return (max(x, y) + 0.05) / (min(x, y) + 0.05)
}

/**
 * Couleurs pleines d'une carte ou d'une icône (style Portefeuille, 0.7.0) : le fond choisi, sinon le contour ; la lettre
 * choisie (sinon le contour sur un fond choisi) si elle se lit, sinon blanc ou noir. Même règle que la page web.
 */
fun filledColors(color: String?, textColor: String?, bgColor: String?): FilledColors {
    fun valid(c: String?) = c?.takeIf { HEX.matches(it) }
    val bg = valid(bgColor)
    val fill = bg ?: valid(color) ?: return FilledColors(null, null)
    val wanted = valid(textColor) ?: valid(color).takeIf { bg != null }
    if (wanted != null && contrastRatio(wanted, fill) >= 3) return FilledColors(fill, wanted)
    return FilledColors(fill, if (contrastRatio("#FFFFFF", fill) >= 3) "#FFFFFF" else "#212121")
}
