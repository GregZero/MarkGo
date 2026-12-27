package com.gregzero.markgo.ui.theme

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
 * Style de l'interface (0.7.0, choix de Greg) : Portefeuille (cartes pleines aux couleurs des enseignes, tout le reste
 * neutre) ou Classique (l'affichage d'avant). Même réglage sur la page web (css/wallet.css).
 */
enum class Style(@StringRes val label: Int) {
    WALLET(R.string.style_wallet),
    CLASSIC(R.string.style_classic),
}

/** Style en cours, lu par les composants communs (Wallet.kt). */
val LocalStyle = staticCompositionLocalOf { Style.CLASSIC }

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
    /** Noir (blanc en sombre), la couleur des boutons par défaut du style Portefeuille ; absente du style Classique. */
    INK(R.string.accent_ink, 0xFF17181B, 0xFFE4E2DF, 0xFF17181B, 0xFFF3F2EF, 0xFF30333A, 0xFF17181B);

    companion object {
        /** Accents proposés dans un style, dans l'ordre des Réglages. */
        fun of(style: Style): List<Accent> = if (style == Style.WALLET) listOf(INK) + (entries - INK) else entries - INK
    }
}

/** Thème choisi sur cet appareil (Réglages › Thème). [black] : fond noir pur en sombre (écrans OLED). */
data class ThemeSettings(
    val mode: ThemeMode = ThemeMode.AUTO,
    val black: Boolean = false,
    /** Couleurs du fond d'écran (Android 12 et plus) ; sinon [accent]. */
    val dynamic: Boolean = true,
    val accent: Accent = Accent.GREEN,
    val style: Style = Style.WALLET,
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

private val Hanken = FontFamily(
    Font(R.font.hanken_grotesk_regular, FontWeight.Normal),
    Font(R.font.hanken_grotesk_medium, FontWeight.Medium),
    Font(R.font.hanken_grotesk_semibold, FontWeight.SemiBold),
    Font(R.font.hanken_grotesk_bold, FontWeight.Bold),
    Font(R.font.hanken_grotesk_extrabold, FontWeight.ExtraBold),
)

/** Textes du style Portefeuille : Hanken Grotesk, embarquée dans l'appli, un peu plus serrée. */
private val walletTypography = Typography().run {
    fun TextStyle.hanken(weight: FontWeight, size: Float? = null, spacing: Float = -0.005f) = copy(
        fontFamily = Hanken, fontWeight = weight, letterSpacing = spacing.em, fontSize = size?.sp ?: fontSize,
    )
    Typography(
        displayLarge = displayLarge.hanken(FontWeight.Bold),
        displayMedium = displayMedium.hanken(FontWeight.Bold),
        displaySmall = displaySmall.hanken(FontWeight.Bold),
        headlineLarge = headlineLarge.hanken(FontWeight.Bold, 30f, -0.025f),
        headlineMedium = headlineMedium.hanken(FontWeight.Bold, 26f, -0.02f),
        headlineSmall = headlineSmall.hanken(FontWeight.Bold, 22f, -0.01f),
        titleLarge = titleLarge.hanken(FontWeight.Bold, 20f, -0.01f),
        titleMedium = titleMedium.hanken(FontWeight.Bold, 17f, -0.01f),
        titleSmall = titleSmall.hanken(FontWeight.SemiBold, 15f),
        bodyLarge = bodyLarge.hanken(FontWeight.Medium, 16f),
        bodyMedium = bodyMedium.hanken(FontWeight.Medium, 14.5f),
        bodySmall = bodySmall.hanken(FontWeight.Normal, 13.5f),
        labelLarge = labelLarge.hanken(FontWeight.SemiBold, 15f),
        labelMedium = labelMedium.hanken(FontWeight.Medium, 13f),
        labelSmall = labelSmall.hanken(FontWeight.Medium, 12f),
    )
}

/**
 * Couleurs du style Portefeuille, les mêmes que css/wallet.css. Rôles : `background` l'écran, `surface` les pavés,
 * `surfaceContainer` les barres, `surfaceVariant` et `surfaceContainerHighest` les boutons doux, `surfaceContainerHigh`
 * les petites fenêtres, `outlineVariant` les traits, `secondary` les icônes sans couleur, `tertiary` le vert, `error` le
 * rouge.
 */
private fun walletScheme(primary: Color, onPrimary: Color, dark: Boolean, black: Boolean): ColorScheme {
    val ink = Color(if (dark) 0xFFF3F2EF else 0xFF17181B)
    val bg = Color(if (!dark) 0xFFE9E8E6 else if (black) 0xFF000000 else 0xFF101114)
    val top = Color(if (!dark) 0xFFFBFBFA else if (black) 0xFF0E0F11 else 0xFF1B1C20)
    val panel = Color(if (!dark) 0xFFFFFFFF else if (black) 0xFF15161A else 0xFF1F2126)
    val muted = Color(if (dark) 0xFFA6A8AF else 0xFF5D5F66)
    val line = Color(if (dark) 0xFF33363D else 0xFFDCDAD6)
    val tone = Color(if (dark) 0xFF30333A else 0xFFE4E2DF)
    val onState = Color(if (dark) 0xFF101114 else 0xFFFFFFFF)
    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = primary, onPrimary = onPrimary, primaryContainer = tone, onPrimaryContainer = ink,
        secondary = Color(if (dark) 0xFF5B5F69 else 0xFF4A4D55), onSecondary = Color.White,
        secondaryContainer = primary, onSecondaryContainer = onPrimary,
        tertiary = Color(if (dark) 0xFF7FD6A0 else 0xFF17733F), onTertiary = onState,
        error = Color(if (dark) 0xFFFF9D92 else 0xFFB3261E), onError = onState,
        background = bg, onBackground = ink, surface = panel, onSurface = ink, surfaceVariant = tone, onSurfaceVariant = muted,
        surfaceTint = panel, surfaceBright = panel, surfaceDim = bg, surfaceContainerLowest = panel, surfaceContainerLow = panel,
        surfaceContainer = top, surfaceContainerHigh = if (dark) Color(0xFF25272D) else bg, surfaceContainerHighest = tone,
        outline = muted, outlineVariant = line,
    )
}

/** Petites fenêtres et menus en sombre : un ton plus clair que l'écran, pour s'en détacher. */
internal fun ColorScheme.walletDialog(): ColorScheme = if (background.luminance() > 0.5f) this else copy(
    background = Color(0xFF25272D), surface = Color(0xFF34373F), surfaceTint = Color(0xFF34373F),
    surfaceVariant = Color(0xFF41454E), primaryContainer = Color(0xFF41454E), surfaceContainerHighest = Color(0xFF41454E),
    outlineVariant = Color(0xFF4B4F59),
)

@Composable
fun MarkGoTheme(settings: ThemeSettings = ThemeSettings(), content: @Composable () -> Unit) {
    val dark = when (settings.mode) {
        ThemeMode.AUTO -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val wallet = settings.style == Style.WALLET
    val base = when {
        settings.dynamic && dynamicColorsAvailable ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> accentScheme(settings.accent, dark)
    }
    val colors = when {
        // Portefeuille : l'accent (ou la couleur du fond d'écran) ne sert qu'aux boutons, le reste est neutre.
        wallet -> walletScheme(base.primary, base.onPrimary, dark, settings.black)
        dark && settings.black -> base.pureBlack()
        else -> base
    }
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
    val shapes = if (wallet) {
        Shapes(
            extraSmall = RoundedCornerShape(14.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
        )
    } else {
        Shapes(extraSmall = RoundedCornerShape(12.dp))
    }
    CompositionLocalProvider(LocalStyle provides settings.style) {
        MaterialTheme(colorScheme = colors, shapes = shapes, typography = if (wallet) walletTypography else MaterialTheme.typography, content = content)
    }
}
