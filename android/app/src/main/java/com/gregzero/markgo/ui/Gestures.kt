package com.gregzero.markgo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.gregzero.markgo.R
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/*
 * Gestes de la 0.6.23 (demandes de Greg) : appui long avec un remplissage coloré, glissement d'un article vers la droite.
 * Mêmes durées et même comportement sur la page web (gestures() dans app.js).
 */

/** En dessous, c'est un appui bref ; au-delà, la couleur commence à remplir la ligne. */
private const val HOLD_DELAY_MS = 250L
/** Durée du remplissage ; à la fin, l'action de l'appui long part sans attendre que le doigt se lève. */
private const val HOLD_FILL_MS = 500

/** Fin d'un appui : doigt levé ([up]) ou geste repris par le défilement ([up] nul). */
private class PressEnd(val up: PointerInputChange?)

/**
 * Appui bref, ou relâché avant la fin du remplissage (choix de Greg) : [onTap] (nul : rien). Appui long : une couleur remplit la ligne de gauche à droite, puis [onHold].
 * [shape] : forme de l'élément, pour que la couleur suive ses coins. [onRelease] : le doigt se lève après [onHold] (0.7.2).
 */
@Composable
internal fun Modifier.tapOrHold(onTap: (() -> Unit)?, onHold: () -> Unit, shape: Shape = RectangleShape, onRelease: () -> Unit = {}): Modifier {
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val release by rememberUpdatedState(onRelease)
    val fill = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    return this
        .clip(shape)
        .drawWithContent {
            drawContent()
            if (fill.value > 0f) drawRect(color, size = Size(size.width * fill.value, size.height))
        }
        .indication(source, LocalIndication.current)
        .semantics(mergeDescendants = true) {
            tap?.let { action -> onClick { action(); true } }
            onLongClick { hold(); true }
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                fun tapped(up: PointerInputChange) {
                    up.consume()
                    val action = tap ?: return
                    val press = PressInteraction.Press(down.position)
                    source.tryEmit(press)
                    source.tryEmit(PressInteraction.Release(press))
                    action()
                }
                val quick = withTimeoutOrNull(HOLD_DELAY_MS) { PressEnd(waitForUpOrCancellation()) }
                if (quick != null) {
                    quick.up?.let(::tapped)
                    return@awaitEachGesture
                }
                scope.launch { fill.animateTo(1f, tween(HOLD_FILL_MS, easing = LinearEasing)) }
                val early = withTimeoutOrNull(HOLD_FILL_MS.toLong()) { PressEnd(waitForUpOrCancellation()) }
                if (early != null) {
                    scope.launch { fill.animateTo(0f, tween(150)) }
                    early.up?.let(::tapped)
                    return@awaitEachGesture
                }
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                scope.launch { fill.snapTo(0f) }
                hold()
                // Le reste du geste est absorbé : lever le doigt n'appuie sur rien d'autre.
                try {
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                } finally {
                    release()
                }
            }
        }
}

/**
 * Glisser [content] vers la droite pour l'ajouter à une liste : fond coloré et picto liste pendant le geste, [onSwipe] si
 * l'on relâche assez loin (le fond passe alors à la couleur d'accent). [onSwipe] nul : pas de glissement.
 */
@Composable
internal fun SwipeToAdd(onSwipe: (() -> Unit)?, modifier: Modifier = Modifier, shape: Shape = RectangleShape, content: @Composable () -> Unit) {
    if (onSwipe == null) {
        Box(modifier) { content() }
        return
    }
    val swipe by rememberUpdatedState(onSwipe)
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    var width by remember { mutableIntStateOf(0) }
    var offset by remember { mutableFloatStateOf(0f) }
    // Une vignette de la grille est étroite : le seuil reste atteignable.
    fun threshold() = minOf(with(density) { 96.dp.toPx() }, width * 0.4f)
    val armed = width > 0 && offset >= threshold()
    val colors = MaterialTheme.colorScheme
    val state = rememberDraggableState { delta ->
        val before = offset
        offset = (offset + delta).coerceIn(0f, threshold() * 1.4f)
        if (before < threshold() && offset >= threshold()) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    Box(
        modifier
            .clip(shape)
            .onSizeChanged { width = it.width }
            .draggable(
                state = state,
                orientation = Orientation.Horizontal,
                onDragStopped = {
                    if (width > 0 && offset >= threshold()) swipe()
                    animate(offset, 0f, animationSpec = tween(180)) { value, _ -> offset = value }
                },
            ),
    ) {
        if (offset > 0f) {
            Box(Modifier.matchParentSize()) {
                Box(
                    Modifier.fillMaxHeight().width(with(density) { offset.toDp() }).clipToBounds()
                        .background(if (armed) colors.primary else colors.primaryContainer),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(Modifier.padding(start = 16.dp)) {
                        IconRes(R.drawable.ic_list_add, null, if (armed) colors.onPrimary else colors.onPrimaryContainer)
                    }
                }
            }
        }
        Box(Modifier.offset { IntOffset(offset.roundToInt(), 0) }) { content() }
    }
}
