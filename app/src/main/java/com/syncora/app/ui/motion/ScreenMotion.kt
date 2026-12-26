package com.syncora.app.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Short, single-pass entrance using the unified easing curve. Graphics-layer only. */
@Composable
fun Modifier.screenEntrance(): Modifier {
    val progress = remember { Animatable(0f) }
    val travel = with(LocalDensity.current) { 8.dp.toPx() }
    LaunchedEffect(progress) {
        progress.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * travel
    }
}

/** Staggered card entrance capped at 180ms so scrolling lists stay calm and responsive. */
fun Modifier.staggeredEntrance(index: Int): Modifier = composed {
    val progress = remember { Animatable(0f) }
    val travel = with(LocalDensity.current) { 10.dp.toPx() }
    val staggerMs = (index * 35L).coerceAtMost(180L)
    LaunchedEffect(Unit) {
        if (staggerMs > 0L) delay(staggerMs)
        progress.animateTo(1f, tween(durationMillis = 240, easing = FastOutSlowInEasing))
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * travel
    }
}

/** Calm tactile press feedback without bouncy overshoot. */
fun Modifier.cinemaPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.985f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
        label = "ds_press_scale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Clean, flat Syncora ribbon emblem drawn on Canvas.
 * Restrained one-shot stroke draw-in + solid vermilion fill (no infinite pulse ring, no glow halo).
 */
@Composable
fun SyncoraAnimatedEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    animateOnMount: Boolean = true,
    @Suppress("UNUSED_PARAMETER") showPulseRing: Boolean = false
) {
    val drawProgress = remember { Animatable(if (animateOnMount) 0f else 1f) }
    val fillAlpha = remember { Animatable(if (animateOnMount) 0f else 1f) }

    LaunchedEffect(animateOnMount) {
        if (animateOnMount) {
            drawProgress.animateTo(
                1f,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
            )
            fillAlpha.animateTo(
                1f,
                animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
            )
        }
    }

    val ribbonPath = remember {
        Path().apply {
            moveTo(49f, 11f)
            lineTo(28f, 11f)
            cubicTo(16.5f, 11f, 9.5f, 17.5f, 9.5f, 26.8f)
            cubicTo(9.5f, 35.3f, 16.3f, 39.8f, 27.7f, 39.8f)
            lineTo(35.8f, 39.8f)
            cubicTo(39.6f, 39.8f, 41.5f, 41.1f, 41.5f, 43.6f)
            cubicTo(41.5f, 46.3f, 38.7f, 48f, 33.2f, 48f)
            lineTo(13.5f, 48f)
            lineTo(18.9f, 54.5f)
            lineTo(34.1f, 54.5f)
            cubicTo(46.5f, 54.5f, 54.5f, 48.2f, 54.5f, 39f)
            cubicTo(54.5f, 30.4f, 47.7f, 25.8f, 35.5f, 25.8f)
            lineTo(28.5f, 25.8f)
            cubicTo(24.7f, 25.8f, 22.7f, 24.3f, 22.7f, 21.6f)
            cubicTo(22.7f, 19f, 25.4f, 17.2f, 30.5f, 17.2f)
            lineTo(44f, 17.2f)
            close()
        }
    }
    val playPath = remember {
        Path().apply {
            moveTo(29.2f, 28.4f)
            lineTo(36.2f, 32.5f)
            lineTo(29.2f, 36.6f)
            close()
        }
    }
    val pathMeasure = remember { PathMeasure().apply { setPath(ribbonPath, true) } }
    val segmentPath = remember { Path() }
    val brandSolid = Color(0xFFE85D3F)

    Canvas(modifier = modifier.size(size)) {
        val sx = this.size.width / 64f
        val sy = this.size.height / 64f

        scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero) {
            val fillA = fillAlpha.value
            if (fillA > 0f) {
                drawPath(path = ribbonPath, color = brandSolid, alpha = fillA)
                drawPath(path = playPath, color = Color(0xFF0B0C0E).copy(alpha = 0.72f * fillA))
            }

            if (drawProgress.value < 0.999f || fillA < 0.999f) {
                segmentPath.reset()
                pathMeasure.getSegment(
                    startDistance = 0f,
                    stopDistance = pathMeasure.length * drawProgress.value,
                    destination = segmentPath,
                    startWithMoveTo = true
                )
                drawPath(
                    path = segmentPath,
                    color = brandSolid,
                    style = Stroke(
                        width = 2.2f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}
