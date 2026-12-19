package com.gregzero.markgo.media

/**
 * Taille des photos enregistrées, choisie sur chaque appareil (0.6.5). Les icônes restent à 256 px.
 * Même choix et mêmes valeurs sur la page web.
 */
enum class PhotoSize(val cardSide: Int, val productSide: Int, val quality: Int) {
    NORMAL(1280, 800, 80),
    REDUCED(1024, 600, 75),
    SMALL(800, 400, 70);

    /** Côté long visé pour la photo [path] (`<dir>/<id>.<slot>.jpg`). */
    fun sideFor(path: String): Int = when (path.removeSuffix(".jpg").substringAfterLast('.')) {
        "icon" -> PhotoProcessor.ICON_SIDE
        "photo" -> productSide
        "ticket" -> PhotoProcessor.TICKET_SIDE
        else -> cardSide
    }
}
