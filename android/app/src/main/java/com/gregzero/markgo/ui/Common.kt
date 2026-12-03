package com.gregzero.markgo.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Couleurs proposées pour une carte (`#RRGGBB`). */
val CARD_COLORS = listOf(
    "#D32F2F", "#C2185B", "#7B1FA2", "#303F9F", "#1976D2", "#0097A7",
    "#388E3C", "#AFB42B", "#F57C00", "#5D4037", "#455A64", "#212121",
)

fun parseColor(hex: String?): Color? {
    if (hex == null || !Regex("^#[0-9A-Fa-f]{6}$").matches(hex)) return null
    return Color(0xFF000000 or hex.substring(1).toLong(16))
}

@Composable
fun IconRes(@DrawableRes id: Int, contentDescription: String?, tint: Color = Color.Unspecified) {
    if (tint == Color.Unspecified) {
        Icon(painterResource(id), contentDescription)
    } else {
        Icon(painterResource(id), contentDescription, tint = tint)
    }
}

/** Pastille de couleur avec l'initiale du nom. */
@Composable
fun CardBadge(name: String, color: String?, size: Dp = 48.dp) {
    val bg = parseColor(color) ?: MaterialTheme.colorScheme.secondaryContainer
    val fg = if (parseColor(color) == null) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else if (bg.luminance() > 0.5f) Color.Black else Color.White
    Box(
        modifier = Modifier.size(size).background(bg, RoundedCornerShape(size / 5)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.trim().take(1).uppercase(),
            color = fg,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.45f).sp,
        )
    }
}

/** Version de l'application (versionName), affichée dans le menu. */
@Composable
fun appVersion(): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    return androidx.compose.runtime.remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
}
