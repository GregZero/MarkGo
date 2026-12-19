package com.gregzero.markgo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import com.gregzero.markgo.media.PhotoProcessor
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Recadrage d'une photo (0.5.1), même comportement que la page web : cadre déplaçable, redimensionnable par
 * ses coins, au rapport [CropRequest.aspect] ou libre ; bouton de rotation d'un quart de tour (0.5.4).
 * [onDone] reçoit l'image (éventuellement tournée) et le cadre en pixels de cette image, ou null.
 */
@Composable
fun CropScreen(request: CropRequest, onDone: (android.graphics.Bitmap, android.graphics.Rect?, Int) -> Unit) {
    var bitmap by remember(request) { mutableStateOf(request.bitmap) }
    // Résolution de cette photo (0.6.16, demande de Greg) : par défaut le réglage « Taille des photos ».
    var side by remember(request) { mutableIntStateOf(request.maxSide) }
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val iw = bitmap.width.toFloat()
    val ih = bitmap.height.toFloat()
    val aspect = request.aspect
    // Cadre en pixels de l'image ; au départ le plus grand possible au rapport voulu, centré (90 % si libre).
    var crop by remember(bitmap) {
        mutableStateOf(
            if (aspect != null) {
                val w = min(iw, ih * aspect)
                val h = w / aspect
                Rect(Offset((iw - w) / 2, (ih - h) / 2), Size(w, h))
            } else if (request.whole) {
                Rect(0f, 0f, iw, ih)
            } else {
                Rect(iw * 0.05f, ih * 0.05f, iw * 0.95f, ih * 0.95f)
            },
        )
    }
    BackHandler { onDone(bitmap, null, side) }

    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        Text(
            stringResource(R.string.crop_hint),
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            val density = LocalDensity.current
            val cw = with(density) { maxWidth.toPx() }
            val ch = with(density) { maxHeight.toPx() }
            val k = min(cw / iw, ch / ih)
            val ox = (cw - iw * k) / 2
            val oy = (ch - ih * k) / 2
            val grab = with(density) { 36.dp.toPx() }
            val minSide = with(density) { 32.dp.toPx() } / k

            Canvas(
                Modifier.fillMaxSize().pointerInput(bitmap, k) {
                    var corner: Int? = null // 0 haut-gauche, 1 haut-droite, 2 bas-gauche, 3 bas-droite
                    var moving = false
                    detectDragGestures(
                        onDragStart = { p ->
                            val pts = listOf(crop.topLeft, crop.topRight, crop.bottomLeft, crop.bottomRight)
                                .map { Offset(ox + it.x * k, oy + it.y * k) }
                            corner = pts.indices.minByOrNull { hypot(pts[it].x - p.x, pts[it].y - p.y) }
                                ?.takeIf { hypot(pts[it].x - p.x, pts[it].y - p.y) <= grab }
                            val inside = Rect(ox + crop.left * k, oy + crop.top * k, ox + crop.right * k, oy + crop.bottom * k).contains(p)
                            moving = corner == null && inside
                        },
                        onDrag = { change, drag ->
                            change.consume()
                            val dx = drag.x / k
                            val dy = drag.y / k
                            val c = corner
                            if (moving) {
                                val x = (crop.left + dx).coerceIn(0f, iw - crop.width)
                                val y = (crop.top + dy).coerceIn(0f, ih - crop.height)
                                crop = Rect(Offset(x, y), crop.size)
                            } else if (c != null) {
                                // Le coin opposé reste fixe.
                                val left = c == 0 || c == 2
                                val top = c == 0 || c == 1
                                val fx = if (left) crop.right else crop.left
                                val fy = if (top) crop.bottom else crop.top
                                val px = (if (left) crop.left else crop.right) + dx
                                val py = (if (top) crop.top else crop.bottom) + dy
                                var w = abs(fx - px).coerceAtLeast(minSide).coerceAtMost(if (left) fx else iw - fx)
                                var h = abs(fy - py).coerceAtLeast(minSide).coerceAtMost(if (top) fy else ih - fy)
                                if (aspect != null) {
                                    if (w / h > aspect) w = h * aspect else h = w / aspect
                                }
                                crop = Rect(
                                    if (left) fx - w else fx,
                                    if (top) fy - h else fy,
                                    if (left) fx else fx + w,
                                    if (top) fy else fy + h,
                                )
                            }
                        },
                    )
                },
            ) {
                drawImage(
                    image,
                    dstOffset = IntOffset(ox.roundToInt(), oy.roundToInt()),
                    dstSize = IntSize((iw * k).roundToInt(), (ih * k).roundToInt()),
                )
                val r = Rect(ox + crop.left * k, oy + crop.top * k, ox + crop.right * k, oy + crop.bottom * k)
                val shade = Color.Black.copy(alpha = 0.55f)
                val img = Rect(ox, oy, ox + iw * k, oy + ih * k)
                drawRect(shade, img.topLeft, Size(img.width, r.top - img.top))
                drawRect(shade, Offset(img.left, r.bottom), Size(img.width, img.bottom - r.bottom))
                drawRect(shade, Offset(img.left, r.top), Size(r.left - img.left, r.height))
                drawRect(shade, Offset(r.right, r.top), Size(img.right - r.right, r.height))
                drawRect(Color.White, r.topLeft, r.size, style = Stroke(width = 2.dp.toPx()))
                listOf(r.topLeft, r.topRight, r.bottomLeft, r.bottomRight).forEach {
                    drawCircle(Color.White, radius = 9.dp.toPx(), center = it)
                }
            }
        }
        if (request.sides.size > 1) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.crop_resolution), color = Color.White)
                request.sides.forEach { s ->
                    FilterChip(
                        selected = s == side,
                        onClick = { side = s },
                        label = { Text("$s px") },
                        colors = FilterChipDefaults.filterChipColors(labelColor = Color.White),
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { bitmap = PhotoProcessor.rotate(bitmap) }) {
                Text(stringResource(R.string.crop_rotate), color = Color.White)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { onDone(bitmap, null, side) }) { Text(stringResource(R.string.cancel), color = Color.White) }
            TextButton(onClick = { onDone(bitmap, android.graphics.Rect(0, 0, bitmap.width, bitmap.height), side) }) {
                Text(stringResource(R.string.crop_whole), color = Color.White)
            }
            Button(onClick = {
                onDone(
                    bitmap,
                    android.graphics.Rect(
                        crop.left.roundToInt(), crop.top.roundToInt(),
                        crop.right.roundToInt().coerceAtMost(bitmap.width), crop.bottom.roundToInt().coerceAtMost(bitmap.height),
                    ),
                    side,
                )
            }) { Text(stringResource(R.string.crop_ok)) }
        }
    }
}
