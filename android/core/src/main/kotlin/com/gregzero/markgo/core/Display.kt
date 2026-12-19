package com.gregzero.markgo.core

import java.time.Duration
import java.time.Instant

/** Petits calculs d'affichage partagés avec la page web (mêmes règles dans web/js/core.js). */
object Display {
    /** « à l'instant », « il y a 5 min », « il y a 3 h », « hier », « il y a 4 jours », « il y a 2 semaines », « il y a 3 mois ». */
    fun ago(at: Instant, now: Instant = Instant.now()): String {
        val minutes = Duration.between(at, now).toMinutes().coerceAtLeast(0)
        val days = minutes / 1440
        return when {
            minutes < 1 -> "à l'instant"
            minutes < 60 -> "il y a $minutes min"
            minutes < 1440 -> "il y a ${minutes / 60} h"
            days < 2 -> "hier"
            days < 14 -> "il y a $days jours"
            days < 60 -> "il y a ${days / 7} semaines"
            days < 730 -> "il y a ${days / 30} mois"
            else -> "il y a ${days / 365} ans"
        }
    }

    /** Numéro raccourci d'une carte : les 6 derniers caractères, précédés de « … » s'il est plus long. */
    fun shortNumber(value: String?): String? {
        val v = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return if (v.length <= 8) v else "…" + v.takeLast(6)
    }
}

/**
 * Couleurs d'une photo (0.6.11) : chaque pixel est rapproché de la couleur la plus proche de [palette], puis les
 * couleurs sont classées par nombre de pixels. Le fond prend la plus fréquente, le contour la suivante, la lettre la
 * troisième (ou, à défaut, une couleur lisible sur le fond).
 */
object PhotoColors {
    data class Result(val outline: String, val letter: String, val background: String, val dominant: List<String>)

    /** [pixels] en ARGB (Android Bitmap.getPixels) ; les pixels transparents sont ignorés. */
    fun extract(pixels: IntArray, palette: List<String>): Result? {
        val colors = palette.map { hex -> hex.substring(1).toInt(16) }
        val counts = IntArray(colors.size)
        for (p in pixels) {
            if ((p ushr 24) < 128) continue
            counts[nearest(p and 0xFFFFFF, colors)]++
        }
        val ranked = counts.indices.filter { counts[it] > 0 }.sortedByDescending { counts[it] }.map { palette[it] }
        if (ranked.isEmpty()) return null
        val background = ranked[0]
        val outline = ranked.getOrNull(1) ?: contrast(background)
        val letter = ranked.drop(2).firstOrNull { distance(rgb(it), rgb(background)) > 20000 } ?: contrast(background)
        return Result(outline, letter, background, ranked.take(4))
    }

    /** Blanc ou noir, selon ce qui se lit le mieux sur [hex]. */
    fun contrast(hex: String): String {
        val c = rgb(hex)
        val lum = 0.299 * (c shr 16 and 255) + 0.587 * (c shr 8 and 255) + 0.114 * (c and 255)
        return if (lum > 150) "#212121" else "#FFFFFF"
    }

    private fun rgb(hex: String) = hex.substring(1).toInt(16)

    private fun nearest(c: Int, colors: List<Int>): Int {
        var best = 0
        var bestD = Int.MAX_VALUE
        colors.forEachIndexed { i, p ->
            val d = distance(c, p)
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    /** Distance « redmean », plus proche de la perception qu'une distance RVB simple. */
    private fun distance(a: Int, b: Int): Int {
        val r1 = a shr 16 and 255; val g1 = a shr 8 and 255; val b1 = a and 255
        val r2 = b shr 16 and 255; val g2 = b shr 8 and 255; val b2 = b and 255
        val rm = (r1 + r2) / 2
        val dr = r1 - r2; val dg = g1 - g2; val db = b1 - b2
        return ((512 + rm) * dr * dr shr 8) + 4 * dg * dg + ((767 - rm) * db * db shr 8)
    }
}
