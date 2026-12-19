package com.gregzero.markgo.ui.theme

import androidx.compose.ui.unit.dp
import android.app.Activity
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.gregzero.markgo.R

/** Clair, sombre ou comme le téléphone (0.6.10). */
enum class ThemeMode(@StringRes val label: Int) {
    AUTO(R.string.theme_auto),
    LIGHT(R.string.theme_light),
    DARK(R.string.theme_dark),
}

/**
 * Couleur d'accent quand les couleurs du fond d'écran ne sont pas utilisées (0.6.10) : tons clairs puis sombres
 * (principal, conteneur, texte sur le conteneur). Mêmes valeurs sur la page web (style.css, [data-accent]).
 */
enum class Accent(
    @StringRes val label: Int,
    val light: Long, val lightContainer: Long, val lightOnContainer: Long,
    val dark: Long, val darkContainer: Long, val darkOnContainer: Long,
) {
    GREEN(R.string.accent_green, 0xFF2E7D32, 0xFFC8E6C9, 0xFF0B2E0D, 0xFF81C784, 0xFF1E4D22, 0xFFC8E6C9),
    BLUE(R.string.accent_blue, 0xFF1565C0, 0xFFD3E3FD, 0xFF041E49, 0xFFA8C7FA, 0xFF0B3F82, 0xFFD3E3FD),
    ORANGE(R.string.accent_orange, 0xFF9A4A00, 0xFFFFDCC2, 0xFF311300, 0xFFFFB77C, 0xFF6E3500, 0xFFFFDCC2),
    VIOLET(R.string.accent_violet, 0xFF6750A4, 0xFFEADDFF, 0xFF21005D, 0xFFD0BCFF, 0xFF4F378B, 0xFFEADDFF),
}

/** Thème choisi sur cet appareil (Réglages › Thème). [black] : fond noir pur en sombre (écrans OLED). */
data class ThemeSettings(
    val mode: ThemeMode = ThemeMode.AUTO,
    val black: Boolean = false,
    /** Couleurs du fond d'écran (Android 12 et plus) ; sinon [accent]. */
    val dynamic: Boolean = true,
    val accent: Accent = Accent.GREEN,
)

/** Les couleurs du fond d'écran n'existent qu'à partir d'Android 12. */
val dynamicColorsAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

private fun accentScheme(accent: Accent, dark: Boolean): ColorScheme = if (dark) {
    darkColorScheme(
        primary = Color(accent.dark),
        onPrimary = Color(accent.lightOnContainer),
        primaryContainer = Color(accent.darkContainer),
        onPrimaryContainer = Color(accent.darkOnContainer),
        secondaryContainer = Color(accent.darkContainer),
        onSecondaryContainer = Color(accent.darkOnContainer),
    )
} else {
    lightColorScheme(
        primary = Color(accent.light),
        onPrimary = Color.White,
        primaryContainer = Color(accent.lightContainer),
        onPrimaryContainer = Color(accent.lightOnContainer),
        secondaryContainer = Color(accent.lightContainer),
        onSecondaryContainer = Color(accent.lightOnContainer),
    )
}

/** Fond noir pur : seuls les fonds changent, les cartes et barres restent à peine plus claires. */
private fun ColorScheme.pureBlack() = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0B0B0B),
    surfaceContainer = Color(0xFF121212),
    surfaceContainerHigh = Color(0xFF1A1A1A),
    surfaceContainerHighest = Color(0xFF222222),
)

@Composable
fun MarkGoTheme(settings: ThemeSettings = ThemeSettings(), content: @Composable () -> Unit) {
    val dark = when (settings.mode) {
        ThemeMode.AUTO -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val base = when {
        settings.dynamic && dynamicColorsAvailable ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> accentScheme(settings.accent, dark)
    }
    val colors = if (dark && settings.black) base.pureBlack() else base
    // Icônes de la barre d'état lisibles quand le thème diffère de celui du téléphone.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    // Champs de saisie et listes déroulantes plus arrondis (0.6.12, demande de Greg) : extraSmall sert aux champs et aux menus.
    MaterialTheme(
        colorScheme = colors,
        shapes = androidx.compose.material3.Shapes(extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)),
        content = content,
    )
}
