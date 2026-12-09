package com.gregzero.markgo.media

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.gregzero.markgo.core.Barcode

/** Dessin des codes-barres avec ZXing (noms de formats identiques, DATA_FORMAT.md § 3.2). */
object BarcodeRenderer {

    fun isTwoDimensional(format: String) = format in setOf("QR_CODE", "DATA_MATRIX", "AZTEC", "PDF_417")

    /**
     * Bitmap noir sur blanc du code, ou `null` si le format est inconnu ou la valeur invalide
     * (par exemple un EAN-13 dont le chiffre de contrôle est faux) : afficher alors la valeur en texte.
     * [width] : largeur cible en pixels ; la hauteur suit le type de code.
     */
    fun render(barcode: Barcode, width: Int): Bitmap? {
        val format = runCatching { BarcodeFormat.valueOf(barcode.format) }.getOrNull() ?: return null
        val square = format in setOf(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC)
        val height = when {
            square -> width
            format == BarcodeFormat.PDF_417 -> width / 3
            else -> width * 2 / 5
        }
        val hints = mutableMapOf<EncodeHintType, Any>(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to if (square) 2 else 10,
        )
        // QR compact : mélange des modes (lettres, puis chiffres), comme les cartes imprimées.
        // Sans lui, ZXing code tout en alphanumérique : « PRGF » + 80 chiffres donnent un QR
        // version 4 au lieu de 3. Réservé à l'ASCII : sur des caractères comme 漢字, le mode
        // compact de ZXing 3.5.4 produit un code mal relu.
        if (format == BarcodeFormat.QR_CODE && barcode.value.all { it.code < 128 }) {
            hints[EncodeHintType.QR_COMPACT] = "true"
        }
        val matrix = try {
            MultiFormatWriter().encode(barcode.value, format, width, height, hints)
        } catch (_: Exception) {
            return null
        }
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val offset = y * w
            for (x in 0 until w) pixels[offset + x] = if (matrix[x, y]) BLACK else WHITE
        }
        return createBitmap(w, h).apply { setPixels(pixels, 0, w, 0, 0, w, h) }
    }

    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
}
