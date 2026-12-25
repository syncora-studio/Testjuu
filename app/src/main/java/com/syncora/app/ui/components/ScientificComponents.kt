package com.syncora.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.syncora.app.data.SyncLockStatus
import com.syncora.app.ui.theme.GlassDarkElevated
import com.syncora.app.ui.theme.GlassDarkSurface
import com.syncora.app.ui.theme.GlassLightElevated
import com.syncora.app.ui.theme.GlassLightSurface
import com.syncora.app.ui.theme.GlassSpecularBottom
import com.syncora.app.ui.theme.GlassSpecularTop
import com.syncora.app.ui.theme.MonoMicroLabel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Subtle laboratory coordinate grid drawn behind headers and instrument panels.
 */
@Composable
fun CoordinateGridOverlay(
    modifier: Modifier = Modifier,
    gridSpacing: Dp = 28.dp,
    lineColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
) {
    Canvas(modifier = modifier) {
        val step = gridSpacing.toPx().coerceAtLeast(16f)
        var x = 0f
        while (x <= size.width) {
            drawLine(
                color = lineColor,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1f
            )
            x += step
        }
        var y = 0f
        while (y <= size.height) {
            drawLine(
                color = lineColor,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1f
            )
            y += step
        }
    }
}

/**
 * Live dual-wave oscilloscope trace reflecting actual synchronization phase offset.
 * Waves overlap smoothly when drift is near 0ms and visibly shift apart as |driftMs| increases.
 */
@Composable
fun PhaseLockWaveCanvas(
    driftMs: Long,
    isPlaying: Boolean,
    status: SyncLockStatus,
    modifier: Modifier = Modifier
) {
    val animPhase = if (isPlaying && status != SyncLockStatus.STANDBY) {
        val transition = rememberInfiniteTransition(label = "phase_wave")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave_phase"
        )
        phase
    } else {
        0f
    }

    val refColor = MaterialTheme.colorScheme.primary
    val peerColor = when (status) {
        SyncLockStatus.LOCKED -> MaterialTheme.colorScheme.secondary
        SyncLockStatus.NUDGING -> MaterialTheme.colorScheme.primary
        SyncLockStatus.DRIFT -> MaterialTheme.colorScheme.tertiary
        SyncLockStatus.SYNCING -> MaterialTheme.colorScheme.primary
        SyncLockStatus.DECOUPLED -> MaterialTheme.colorScheme.onSurfaceVariant
        SyncLockStatus.STANDBY -> MaterialTheme.colorScheme.outline
    }
    val axisColor = MaterialTheme.colorScheme.outlineVariant

    Canvas(modifier = modifier) {
        val midY = size.height / 2f
        val amp = (size.height * 0.34f).coerceAtLeast(3f)
        val w = size.width.coerceAtLeast(1f)
        val freq = 2.6f * (2f * PI).toFloat()

        // Horizontal datum axis
        drawLine(
            color = axisColor,
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = 1f
        )

        // Vertical tick marks
        val ticks = 8
        for (i in 1 until ticks) {
            val tx = w * i / ticks
            drawLine(
                color = axisColor.copy(alpha = 0.7f),
                start = Offset(tx, midY - 3f),
                end = Offset(tx, midY + 3f),
                strokeWidth = 1f
            )
        }

        val phaseShift = ((driftMs.toFloat() / 2000f).coerceIn(-1f, 1f)) * (PI.toFloat() * 0.85f)
        val refPath = Path()
        val peerPath = Path()
        val steps = 48
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = t * w
            val env = sin(t * PI.toFloat())
            val yRef = midY - sin(t * freq - animPhase) * amp * env
            val yPeer = midY - sin(t * freq - animPhase + phaseShift) * amp * env
            if (i == 0) {
                refPath.moveTo(x, yRef)
                peerPath.moveTo(x, yPeer)
            } else {
                refPath.lineTo(x, yRef)
                peerPath.lineTo(x, yPeer)
            }
        }

        drawPath(
            path = refPath,
            color = refColor.copy(alpha = if (abs(driftMs) < 120L) 0.55f else 0.85f),
            style = Stroke(width = 2.dp.toPx() * 0.7f, cap = StrokeCap.Round)
        )
        drawPath(
            path = peerPath,
            color = peerColor,
            style = Stroke(width = 2.dp.toPx() * 0.85f, cap = StrokeCap.Round)
        )
    }
}

/**
 * Compact oscilloscope bar visualizer driven by real WebRTC audioLevel (0f..1f).
 */
@Composable
fun VoiceLevelMeter(
    level: Float,
    active: Boolean,
    muted: Boolean,
    modifier: Modifier = Modifier
) {
    val activeColor = MaterialTheme.colorScheme.secondary
    val peakColor = MaterialTheme.colorScheme.tertiary
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val idleColor = MaterialTheme.colorScheme.outline

    val bars = 12
    Canvas(modifier = modifier) {
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(2f)
        val maxH = size.height
        val scaled = if (active && !muted) level.coerceIn(0f, 1f) else 0f

        for (i in 0 until bars) {
            val threshold = (i + 1).toFloat() / bars
            val lit = active && !muted && (scaled >= threshold * 0.65f || (scaled > 0.02f && i == 0))
            val barH = maxH * (0.28f + 0.72f * threshold)
            val x = i * (barWidth + gap)
            val color = when {
                muted && i < 3 -> mutedColor.copy(alpha = 0.65f)
                lit && i >= 9 -> peakColor
                lit -> activeColor
                else -> idleColor.copy(alpha = 0.55f)
            }
            drawRect(
                color = color,
                topLeft = Offset(x, maxH - barH),
                size = androidx.compose.ui.geometry.Size(barWidth, barH)
            )
        }
    }
}

@Composable
fun StatusPill(
    label: String,
    color: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
    dotActive: Boolean = true
) {
    Row(
        modifier = modifier
            .background(containerColor, CircleShape)
            .border(1.dp, color.copy(alpha = 0.30f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (dotActive) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(color, CircleShape)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

/**
 * Smoked-gray Liquid Glass translucent surface with top specular hairline highlight.
 */
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(18.dp),
    elevated: Boolean = false
): Modifier = composed {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val fillBrush = remember(isDark, elevated) {
        if (isDark) {
            val base = if (elevated) GlassDarkElevated else GlassDarkSurface
            Brush.verticalGradient(
                listOf(base.copy(alpha = 0.88f), base.copy(alpha = 0.68f))
            )
        } else {
            val base = if (elevated) GlassLightElevated else GlassLightSurface
            Brush.verticalGradient(
                listOf(base.copy(alpha = 0.90f), base.copy(alpha = 0.78f))
            )
        }
    }
    val borderBrush = remember(isDark, elevated) {
        if (isDark) {
            Brush.verticalGradient(
                listOf(
                    if (elevated) GlassSpecularTop.copy(alpha = 0.36f) else GlassSpecularTop.copy(alpha = 0.26f),
                    GlassSpecularBottom
                )
            )
        } else {
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.55f),
                    Color(0x2E202530)
                )
            )
        }
    }
    this
        .clip(shape)
        .background(fillBrush, shape)
        .border(1.dp, borderBrush, shape)
}

/**
 * Clear high-contrast focus halo for Android TV / D-Pad & keyboard navigation.
 */
fun Modifier.tvFocusHalo(
    shape: Shape = RoundedCornerShape(14.dp),
    focusColor: Color? = null
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val ringColor = focusColor ?: MaterialTheme.colorScheme.primary
    this
        .onFocusChanged { focused = it.isFocused }
        .then(
            if (focused) {
                Modifier
                    .background(ringColor.copy(alpha = 0.14f), shape)
                    .border(2.5.dp, ringColor, shape)
            } else {
                Modifier
            }
        )
}

/**
 * Calm matte surface for content cards and grouped messages (Smoked Cinema Glass v2).
 * Reserves heavy frosted glass strictly for floating chrome, navigation rails, and modal sheets.
 */
fun Modifier.matteSurface(
    shape: Shape = RoundedCornerShape(16.dp),
    elevated: Boolean = false
): Modifier = composed {
    val container = if (elevated) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    this
        .clip(shape)
        .background(container, shape)
}
