package com.syncora.app.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.graphics.Brush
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

/** A short, single-pass entrance. Graphics-layer updates leave layout untouched. */
@Composable
fun Modifier.screenEntrance(): Modifier {
    val progress = remember { Animatable(0f) }
    val travel = with(LocalDensity.current) { 10.dp.toPx() }
    LaunchedEffect(progress) {
        progress.animateTo(1f, tween(durationMillis = 260, easing = FastOutSlowInEasing))
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * travel
    }
}

/** Staggered card entrance capped at 220ms so scrolling lists stay snappy. */
fun Modifier.staggeredEntrance(index: Int): Modifier = composed {
    val progress = remember { Animatable(0f) }
    val travel = with(LocalDensity.current) { 14.dp.toPx() }
    val staggerMs = (index * 45L).coerceAtMost(220L)
    LaunchedEffect(Unit) {
        if (staggerMs > 0L) delay(staggerMs)
        progress.animateTo(1f, tween(durationMillis = 280, easing = FastOutSlowInEasing))
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * travel
        val s = 0.985f + 0.015f * progress.value
        scaleX = s
        scaleY = s
    }
}

/** Tactile Cinema Pulse spring press feedback for primary buttons and cards. */
fun Modifier.cinemaPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "cp_press_scale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Cinema Pulse animated interlocking S-ribbon emblem drawn natively on Canvas.
 * Performs a one-shot stroke draw-in + fill reveal on mount with a gentle ambient pulse ring.
 */
@Composable
fun SyncoraAnimatedEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    animateOnMount: Boolean = true,
    showPulseRing: Boolean = true
) {
    val drawProgress = remember { Animatable(if (animateOnMount) 0f else 1f) }
    val fillAlpha = remember { Animatable(if (animateOnMount) 0f else 1f) }

    LaunchedEffect(animateOnMount) {
        if (animateOnMount) {
            drawProgress.animateTo(
                1f,
                animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing)
            )
            fillAlpha.animateTo(
                1f,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
            )
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "cp_emblem_pulse")
    val ringScale by pulseTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "cp_ring_scale"
    )
    val ringAlpha by pulseTransition.animateFloat(
        initialValue = 0.42f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "cp_ring_alpha"
    )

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

    Canvas(modifier = modifier.size(size)) {
        val sx = this.size.width / 64f
        val sy = this.size.height / 64f

        if (showPulseRing) {
            drawCircle(
                color = Color(0xFFFF5C3D).copy(alpha = ringAlpha),
                radius = (this.size.minDimension * 0.46f) * ringScale,
                style = Stroke(width = (1.5f * sx).coerceAtLeast(1.2f))
            )
        }

        // Soft warm core halo
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x47FF5C3D), Color(0x00FF5C3D)),
                center = center,
                radius = this.size.minDimension * 0.56f
            ),
            radius = this.size.minDimension * 0.56f
        )

        val gradient = Brush.linearGradient(
            colors = listOf(Color(0xFFFF5C3D), Color(0xFFFF934F), Color(0xFFFFD166)),
            start = Offset(10f * sx, 8f * sy),
            end = Offset(54f * sx, 56f * sy)
        )

        scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero) {
            val fillA = fillAlpha.value
            if (fillA > 0f) {
                drawPath(path = ribbonPath, brush = gradient, alpha = fillA)
                drawPath(path = playPath, color = Color(0x730E0F13), alpha = fillA)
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
                    brush = gradient,
                    style = Stroke(
                        width = 2.4f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}
