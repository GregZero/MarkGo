package com.gregzero.markgo.media

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.max

/**
 * Prépare une photo avant enregistrement (DATA_FORMAT.md § 7) : orientation appliquée, recadrage éventuel,
 * côté long réduit à 1280 px, JPEG qualité 80. Le réencodage supprime toutes les métadonnées EXIF (GPS compris).
 */
object PhotoProcessor {
    private const val MAX_SIDE = 1280
    /** Photo d'article : petite vignette, 800 px suffisent (0.5.4). */
    const val PRODUCT_SIDE = 800
    const val ICON_SIDE = 256
    const val CARD_SIDE = MAX_SIDE
    private const val QUALITY = 80
    /** Taille de travail pour le recadrage : assez grande pour garder 1280 px après un recadrage modéré. */
    private const val WORK_SIDE = 2560

    /** Image de [uri], orientée, côté long réduit à [maxSide] au plus. */
    fun load(resolver: ContentResolver, uri: Uri, maxSide: Int = WORK_SIDE): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("image illisible")

        // Sous-échantillonnage grossier au décodage pour limiter la mémoire, puis mise à l'échelle exacte.
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IOException("image illisible")

        val rotation = resolver.openInputStream(uri)?.use { stream ->
            when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
        return transform(decoded, null, maxSide, rotation)
    }

    /** Image décodée depuis des octets (photo téléchargée), côté long réduit à [maxSide]. */
    fun load(bytes: ByteArray, maxSide: Int = WORK_SIDE): Bitmap {
        val bitmap = decode(bytes, maxSide) ?: throw IOException("image illisible")
        return transform(bitmap, null, maxSide, 0f)
    }

    /** JPEG de [bitmap], recadré sur [crop] (pixels de l'image, null : toute l'image), côté long réduit à [maxSide]. */
    fun encode(bitmap: Bitmap, crop: Rect?, maxSide: Int = MAX_SIDE, quality: Int = QUALITY): ByteArray {
        val result = transform(bitmap, crop, maxSide, 0f)
        return ByteArrayOutputStream().use { out ->
            result.compress(Bitmap.CompressFormat.JPEG, quality, out)
            out.toByteArray()
        }
    }

    /**
     * Réduit une photo déjà enregistrée à [maxSide] et [quality] (0.6.5). Renvoie le nouveau JPEG, ou null s'il ne
     * gagne pas au moins 10 % : inutile de dégrader une photo pour presque rien.
     */
    fun shrink(jpeg: ByteArray, maxSide: Int, quality: Int): ByteArray? {
        val bitmap = load(jpeg, maxSide)
        val out = encode(bitmap, null, maxSide, quality)
        return out.takeIf { it.size < jpeg.size * 0.9 }
    }

    /** [bitmap] tourné d'un quart de tour dans le sens des aiguilles d'une montre. */
    fun rotate(bitmap: Bitmap): Bitmap =
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(90f) }, true)

    /** Ancienne entrée, sans recadrage. */
    fun prepare(resolver: ContentResolver, uri: Uri, maxSide: Int = MAX_SIDE): ByteArray =
        encode(load(resolver, uri), null, maxSide)

    private fun transform(source: Bitmap, crop: Rect?, maxSide: Int, rotation: Float): Bitmap {
        val r = crop?.let {
            Rect(it.left.coerceIn(0, source.width - 1), it.top.coerceIn(0, source.height - 1), it.right.coerceIn(1, source.width), it.bottom.coerceIn(1, source.height))
        } ?: Rect(0, 0, source.width, source.height)
        val scale = minOf(1f, maxSide.toFloat() / max(r.width(), r.height()))
        if (scale >= 1f && rotation == 0f && r.width() == source.width && r.height() == source.height) return source
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(rotation)
        }
        return Bitmap.createBitmap(source, r.left, r.top, r.width().coerceAtLeast(1), r.height().coerceAtLeast(1), matrix, true)
    }

    /** Photo de ticket de caisse (0.6.15) : niveaux de gris, côté long 800 px, visée 30 Ko. */
    const val TICKET_SIDE = 800
    /** Résolutions proposées pour un ticket (0.6.16) : plus lisible, normal, plus léger. */
    val TICKET_SIDES = listOf(1200, 800, 600)
    private const val TICKET_TARGET_BYTES = 30_000

    /**
     * JPEG d'un ticket de caisse : recadré sur [crop], réduit à [TICKET_SIDE], en niveaux de gris, qualité baissée
     * pas à pas jusqu'à tenir dans environ 30 Ko (demande de Greg : photos très légères).
     */
    fun encodeTicket(bitmap: Bitmap, crop: Rect?, side: Int = TICKET_SIDE): ByteArray {
        val color = transform(bitmap, crop, side, 0f)
        val gray = Bitmap.createBitmap(color.width, color.height, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(gray).drawBitmap(
            color, 0f, 0f,
            android.graphics.Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) }) },
        )
        var quality = 70
        while (true) {
            val out = ByteArrayOutputStream().use { gray.compress(Bitmap.CompressFormat.JPEG, quality, it); it.toByteArray() }
            if (out.size <= TICKET_TARGET_BYTES || quality <= 30) return out
            quality -= 10
        }
    }

    /** Miniature pour l'affichage, à partir d'un JPEG du dossier. */
    fun decode(jpeg: ByteArray, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        return BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

}
