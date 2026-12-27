package com.gregzero.markgo.ui

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Barcode
import com.gregzero.markgo.core.Card
import com.gregzero.markgo.media.BarcodeRenderer

/** Chargeur de photo du dossier, fourni par le ViewModel : chemin ou clé provisoire, côté long voulu en pixels. */
typealias PhotoLoader = suspend (key: String, maxSide: Int) -> ImageBitmap?

/** Côté long d'une photo décodée pour une icône (listes) et pour une photo affichée en grand. */
const val ICON_DECODE_SIDE = 256
const val FULL_DECODE_SIDE = 1280

/** Origine d'une photo à recadrer : image prise ou choisie, ou photo actuelle de la fiche à retoucher (0.5.4). */
sealed interface PhotoSource {
    data class Picked(val uri: android.net.Uri) : PhotoSource
    /** Chemin dans le dossier ou clé provisoire. */
    data class Existing(val key: String) : PhotoSource
}

/** Prépare une photo (recadrage) puis rend sa clé provisoire au rappel. */
typealias PhotoInput = (PhotoSource, (String) -> Unit) -> Unit

/** Code-barres dessiné noir sur fond blanc (lisible en caisse même en thème sombre), ou sa valeur en texte. */
@Composable
fun BarcodeImage(barcode: Barcode, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.background(Color.White, RoundedCornerShape(if (precision) 3.dp else 12.dp)).padding(12.dp)) {
        val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }.coerceIn(200, 1200)
        val bitmap = remember(barcode, widthPx) { BarcodeRenderer.render(barcode, widthPx)?.asImageBitmap() }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = stringResource(R.string.card_barcode),
                    filterQuality = FilterQuality.None,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height),
                )
            } else {
                Text(
                    stringResource(R.string.card_barcode_not_drawable, barcode.format),
                    color = Color.DarkGray,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                barcode.value,
                color = Color.Black,
                fontFamily = if (precision) com.gregzero.markgo.ui.theme.PlexMono else if (wallet) MaterialTheme.typography.bodyLarge.fontFamily else FontFamily.Monospace,
                fontWeight = if (wallet) FontWeight.SemiBold else null,
                fontSize = if (bitmap == null) 26.sp else 16.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** Affichage pour la caisse : fond blanc, luminosité au maximum, écran maintenu allumé. Toucher pour fermer. */
@Composable
fun BarcodeFullscreen(card: Card, onClose: () -> Unit) {
    val barcode = card.barcode ?: return
    val activity = LocalContext.current as? Activity
    DisposableEffect(activity) {
        val window = activity?.window
        val before = window?.attributes?.screenBrightness
        window?.let {
            it.attributes = it.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL }
            it.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.let {
                it.attributes = it.attributes.apply {
                    screenBrightness = before ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
                it.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
    BackHandler(onBack = onClose)
    Box(
        Modifier.fillMaxSize().background(Color.White).clickable(onClick = onClose).safeDrawingPadding().padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(card.name, color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 22.sp, textAlign = TextAlign.Center)
            BarcodeImage(barcode, Modifier.fillMaxWidth())
            card.cardNumber?.let { Text(it, color = Color.Black, fontSize = 18.sp) }
            Text(stringResource(R.string.fullscreen_close_hint), color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Photo du dossier (empreinte SHA-256) ; emplacement vide si elle est absente (§ 7). */
@Composable
fun PhotoThumb(
    hash: String,
    load: PhotoLoader,
    modifier: Modifier = Modifier,
    aspect: Float = 1.586f,
    /** Photo entière dans le cadre (Fit) plutôt que rognée pour le remplir. */
    whole: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val image by produceState<ImageBitmap?>(null, hash) { value = load(hash, FULL_DECODE_SIDE) }
    Surface(
        modifier = modifier.aspectRatio(aspect).clip(RoundedCornerShape(if (precision) 4.dp else if (wallet) 14.dp else 10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        image?.let {
            Image(it, contentDescription = null, contentScale = if (whole) ContentScale.Fit else ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}
