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
 * Style de l'interface (choix de Greg) : Portefeuille (0.7.0, cartes pleines aux couleurs des enseignes, tout le reste
 * neutre), Précision (0.7.1, bandeau bleu, angles nets, lignes denses) ou Classique (l'affichage d'avant). Même réglage sur
 * la page web (css/wallet.css et css/precision.css).
 */
enum class Style(@StringRes val label: Int) {
    WALLET(R.string.style_wallet),
    PRECISION(R.string.style_precision),
    CLASSIC(R.string.style_classic),
}

/** Style en cours, lu par les composants communs (Wallet.kt). */
val LocalStyle = staticCompositionLocalOf { Style.CLASSIC }

/** Couleur du logo sur le bandeau bleu de Précision : le ton clair de la couleur choisie (0.7.2) ; nul ailleurs. */
internal val LocalLogoColor = staticCompositionLocalOf<Color?> { null }

/** Bleu de MarkGo dans le style Précision : le bandeau du haut et la couleur des boutons par défaut. */
internal val PRECISION_BLUE = Color(0xFF1440B8)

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
        fun of(style: Style): List<Accent> = when (style) {
            Style.WALLET -> listOf(INK) + (entries - INK)
            Style.PRECISION -> listOf(BLUE, GREEN, INK, ORANGE, VIOLET)
            Style.CLASSIC -> entries - INK
        }

        /** Couleur des boutons tant qu'aucune n'est choisie. */
        fun default(style: Style): Accent = when (style) {
            Style.WALLET -> INK
            Style.PRECISION -> BLUE
            Style.CLASSIC -> GREEN
        }
    }

    /** Couleur des boutons dans [style] : Précision a son propre bleu et son propre noir. */
    fun fill(style: Style, dark: Boolean): Color = when {
        style == Style.PRECISION && this == BLUE -> if (dark) Color(0xFF8FB0FF) else PRECISION_BLUE
        style == Style.PRECISION && this == INK -> Color(if (dark) 0xFFEAF0FA else 0xFF0F1726)
        else -> Color(if (dark) this.dark else light)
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

private val Plex = FontFamily(
    Font(R.font.ibm_plex_sans_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans_bold, FontWeight.Bold),
)

/** Chiffres alignés du style Précision : quantités, montants, numéros. */
internal val PlexMono = FontFamily(Font(R.font.ibm_plex_mono_medium, FontWeight.Medium), Font(R.font.ibm_plex_mono_semibold, FontWeight.SemiBold))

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

/** Textes du style Précision : IBM Plex Sans, embarquée dans l'appli, titres plus petits et moins gras. */
private val precisionTypography = Typography().run {
    fun TextStyle.plex(weight: FontWeight, size: Float) = copy(fontFamily = Plex, fontWeight = weight, letterSpacing = 0.em, fontSize = size.sp)
    Typography(
        displayLarge = displayLarge.plex(FontWeight.Bold, 57f),
        displayMedium = displayMedium.plex(FontWeight.Bold, 45f),
        displaySmall = displaySmall.plex(FontWeight.Bold, 36f),
        headlineLarge = headlineLarge.plex(FontWeight.SemiBold, 26f),
        headlineMedium = headlineMedium.plex(FontWeight.SemiBold, 20f),
        headlineSmall = headlineSmall.plex(FontWeight.SemiBold, 19f),
        titleLarge = titleLarge.plex(FontWeight.SemiBold, 19f),
        titleMedium = titleMedium.plex(FontWeight.SemiBold, 17f),
        titleSmall = titleSmall.plex(FontWeight.SemiBold, 14.5f),
        bodyLarge = bodyLarge.plex(FontWeight.Medium, 16f),
        bodyMedium = bodyMedium.plex(FontWeight.Medium, 14.5f),
        bodySmall = bodySmall.plex(FontWeight.Normal, 13f),
        labelLarge = labelLarge.plex(FontWeight.SemiBold, 14.5f),
        labelMedium = labelMedium.plex(FontWeight.Normal, 13f),
        labelSmall = labelSmall.plex(FontWeight.Medium, 12f),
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

/**
 * Couleurs du style Précision, les mêmes que css/precision.css et avec les mêmes rôles que [walletScheme], sauf
 * `surfaceContainer` : ici le bandeau bleu du haut, qui ne suit pas la couleur des boutons.
 */
private fun precisionScheme(primary: Color, onPrimary: Color, dark: Boolean, black: Boolean): ColorScheme {
    val ink = Color(if (dark) 0xFFEAF0FA else 0xFF0F1726)
    val bg = Color(if (!dark) 0xFFE8ECF2 else if (black) 0xFF000000 else 0xFF0A0E16)
    val top = if (!dark) PRECISION_BLUE else Color(if (black) 0xFF101B3A else 0xFF17254D)
    val panel = Color(if (!dark) 0xFFFFFFFF else if (black) 0xFF0B101A else 0xFF121926)
    val muted = Color(if (dark) 0xFF9AA9C0 else 0xFF516074)
    val line = Color(if (dark) 0xFF263247 else 0xFFCFD7E2)
    val soft = Color(if (dark) 0xFF1F2D50 else 0xFFD9E2F8)
    val onState = Color(if (dark) 0xFF0A0E16 else 0xFFFFFFFF)
    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = primary, onPrimary = onPrimary, primaryContainer = soft, onPrimaryContainer = ink,
        secondary = Color(if (dark) 0xFF566783 else 0xFF4A5A72), onSecondary = Color.White,
        secondaryContainer = primary, onSecondaryContainer = onPrimary,
        tertiary = Color(if (dark) 0xFF79D3A0 else 0xFF0F7044), onTertiary = onState,
        error = Color(if (dark) 0xFFFF9D92 else 0xFFC02A20), onError = onState,
        background = bg, onBackground = ink, surface = panel, onSurface = ink, surfaceVariant = soft, onSurfaceVariant = muted,
        surfaceTint = panel, surfaceBright = panel, surfaceDim = bg, surfaceContainerLowest = panel, surfaceContainerLow = panel,
        surfaceContainer = top, surfaceContainerHigh = if (dark) Color(0xFF161F30) else bg, surfaceContainerHighest = soft,
        outline = muted, outlineVariant = line,
    )
}

/** Petites fenêtres et menus en sombre : un ton plus clair que l'écran, pour s'en détacher. */
internal fun ColorScheme.forDialog(style: Style): ColorScheme = when {
    style == Style.CLASSIC || background.luminance() > 0.5f -> this
    style == Style.PRECISION -> copy(
        background = Color(0xFF161F30), surface = Color(0xFF1F2A40), surfaceTint = Color(0xFF1F2A40),
        surfaceVariant = Color(0xFF2A3856), primaryContainer = Color(0xFF2A3856), surfaceContainerHighest = Color(0xFF2A3856),
        surfaceContainer = Color(0xFF22356B), outlineVariant = Color(0xFF3A4966),
    )
    else -> walletDialog()
}

private fun ColorScheme.walletDialog(): ColorScheme = copy(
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
    val dynamic = settings.dynamic && dynamicColorsAvailable
    val base = when {
        dynamic ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> accentScheme(settings.accent, dark)
    }
    val colors = when {
        // Portefeuille : l'accent (ou la couleur du fond d'écran) ne sert qu'aux boutons, le reste est neutre.
        settings.style == Style.WALLET -> walletScheme(base.primary, base.onPrimary, dark, settings.black)
        settings.style == Style.PRECISION -> {
            val primary = if (dynamic) base.primary else settings.accent.fill(Style.PRECISION, dark)
            val onPrimary = when {
                dynamic || !dark -> base.onPrimary
                settings.accent == Accent.BLUE -> Color(0xFF081433)
                settings.accent == Accent.INK -> Color(0xFF0F1726)
                else -> base.onPrimary
            }
            precisionScheme(primary, onPrimary, dark, settings.black)
        }
        dark && settings.black -> base.pureBlack()
        else -> base
    }
    // Icônes de la barre d'état lisibles quand le thème diffère de celui du téléphone.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                // Précision : l'heure et les pictogrammes sont sur le bandeau bleu, donc toujours clairs.
                isAppearanceLightStatusBars = !dark && settings.style != Style.PRECISION
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    // Champs de saisie et listes déroulantes plus arrondis (0.6.12, demande de Greg) : extraSmall sert aux champs et aux menus.
    val shapes = when (settings.style) {
        Style.WALLET -> Shapes(
            extraSmall = RoundedCornerShape(14.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
        )
        Style.PRECISION -> RoundedCornerShape(4.dp).let { Shapes(extraSmall = it, small = it, medium = it, large = it, extraLarge = RoundedCornerShape(6.dp)) }
        Style.CLASSIC -> Shapes(extraSmall = RoundedCornerShape(12.dp))
    }
    val typography = when (settings.style) {
        Style.WALLET -> walletTypography
        Style.PRECISION -> precisionTypography
        Style.CLASSIC -> MaterialTheme.typography
    }
    // Le bandeau est bleu aussi en clair : le ton sombre de l'accent s'y perdrait.
    val logo = when {
        settings.style != Style.PRECISION -> null
        dynamic -> if (dark) base.primary else dynamicDarkColorScheme(context).primary
        // Bleu sur bleu : un ton encore plus clair.
        settings.accent == Accent.BLUE -> Color(0xFFB5CBFF)
        else -> settings.accent.fill(Style.PRECISION, dark = true)
    }
    CompositionLocalProvider(LocalStyle provides settings.style, LocalLogoColor provides logo) {
        MaterialTheme(colorScheme = colors, shapes = shapes, typography = typography, content = content)
    }
}
