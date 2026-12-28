package com.gregzero.markgo.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.gregzero.markgo.R

/**
 * Taille de l'interface, choisie sur chaque appareil (0.7.0) : agrandit ou réduit ensemble le texte, les boutons,
 * les icônes et les marges, en plus de la taille de police d'Android. Mêmes niveaux sur la page web.
 */
enum class UiScale(val factor: Float, @StringRes val label: Int) {
    SMALL(0.85f, R.string.ui_scale_small),
    NORMAL(1f, R.string.ui_scale_normal),
    LARGE(1.15f, R.string.ui_scale_large),
    XLARGE(1.3f, R.string.ui_scale_xlarge),
}

/** Applique [scale] à tout le contenu : les dp et les sp sont multipliés par le même facteur, à partir de [density]. */
@Composable
fun ScaledUi(scale: UiScale, density: Density = LocalDensity.current, content: @Composable () -> Unit) {
    if (scale == UiScale.NORMAL && density == LocalDensity.current) return content()
    CompositionLocalProvider(
        LocalDensity provides Density(density.density * scale.factor, density.fontScale),
        content = content,
    )
}
