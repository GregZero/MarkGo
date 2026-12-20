package com.gregzero.markgo.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gregzero.markgo.R

/**
 * Photo affichée en grand sur fond noir (0.6.4) : pincer pour zoomer, double toucher pour revenir à la taille d'origine,
 * un simple toucher sur la photo la ferme (0.6.16, demande de Greg).
 * [actions] ajoute des boutons en bas (retoucher, remplacer…) ; sans actions, la vue sert seulement à regarder.
 */
@Composable
fun PhotoViewer(
    hash: String,
    load: PhotoLoader,
    title: String?,
    onDismiss: () -> Unit,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val image by produceState<ImageBitmap?>(null, hash) { value = load(hash, FULL_DECODE_SIDE) }
    var scale by remember(hash) { mutableFloatStateOf(1f) }
    var offset by remember(hash) { mutableStateOf(Offset.Zero) }
    val zoom = rememberTransformableState { factor, pan, _ ->
        scale = (scale * factor).coerceIn(1f, 6f)
        offset = if (scale == 1f) Offset.Zero else offset + pan * scale
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(4.dp)) {
                // Même bouton retour rond que partout ailleurs (0.6.16, demande de Greg).
                BackButton(onDismiss)
                Text(
                    title.orEmpty(),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Box(
                Modifier.weight(1f).fillMaxWidth()
                    .pointerInput(hash) { detectTapGestures(onTap = { onDismiss() }, onDoubleTap = { scale = 1f; offset = Offset.Zero }) }
                    .transformable(zoom),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = image
                if (bitmap == null) {
                    CircularProgressIndicator(color = Color.White)
                } else {
                    Image(
                        bitmap,
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                    )
                }
            }
            if (actions != null) {
                // Sur plusieurs lignes si besoin : tous les boutons restent visibles (0.6.17, demande de Greg).
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) { actions() }
            }
        }
    }
}

/** Bouton de la barre d'actions de [PhotoViewer]. */
@Composable
fun ViewerAction(label: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick) { Text(label) }
}
