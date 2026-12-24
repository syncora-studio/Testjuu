package com.syncora.app.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syncora.app.R
import com.syncora.app.data.formatTimecode
import com.syncora.app.ui.theme.DiscordGreen
import com.syncora.app.ui.theme.MonoMicroLabel

private val WAVE_BAR_HEIGHTS = listOf(0.35f, 0.72f, 0.50f, 0.92f, 0.60f, 0.80f, 0.42f, 0.88f, 0.55f, 0.76f, 0.38f, 0.68f, 0.46f, 0.82f)

@Composable
fun VoiceNoteBubble(
    durationMs: Long,
    isPlaying: Boolean,
    progress: Float,
    compact: Boolean = false,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = DiscordGreen
    val bgColor = if (compact) Color(0x9E141418) else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f)
    val borderColor = when {
        isPlaying -> accent.copy(alpha = 0.75f)
        compact -> Color.White.copy(alpha = 0.18f)
        else -> MaterialTheme.colorScheme.outline
    }
    val unlitBarColor = if (compact) Color.White.copy(alpha = 0.34f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f)
    val timeTextColor = when {
        isPlaying -> accent
        compact -> Color.White.copy(alpha = 0.9f)
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .tvFocusHalo(shape = RoundedCornerShape(20.dp), focusColor = accent)
            .minimumInteractiveComponentSize()
            .clickable(onClick = onTogglePlay)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (compact) 8.dp else 11.dp, vertical = if (compact) 5.dp else 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 28.dp else 34.dp)
                    .clip(CircleShape)
                    .background(if (isPlaying) accent else MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = if (isPlaying) {
                        stringResource(R.string.cd_pause_voice_note)
                    } else {
                        stringResource(R.string.cd_play_voice_note)
                    },
                    tint = if (isPlaying) Color.White else MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(if (compact) 16.dp else 19.dp)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                modifier = Modifier.height(if (compact) 18.dp else 22.dp)
            ) {
                val count = if (compact) 10 else WAVE_BAR_HEIGHTS.size
                for (i in 0 until count) {
                    val lit = isPlaying && (i.toFloat() / count.toFloat()) <= progress
                    val h = (if (compact) 16f else 20f) * WAVE_BAR_HEIGHTS[i % WAVE_BAR_HEIGHTS.size]
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(h.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (lit) accent else unlitBarColor)
                    )
                }
            }

            Text(
                text = formatTimecode(if (isPlaying) (durationMs * progress).toLong() else durationMs),
                style = MonoMicroLabel.copy(fontSize = if (compact) 9.sp else 10.sp),
                color = timeTextColor
            )
        }
    }
}

@Composable
fun VoiceRecordingBar(
    elapsedMs: Long,
    onCancel: () -> Unit,
    onSend: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val pulse = rememberInfiniteTransition(label = "rec_pulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "rec_alpha"
    )

    Surface(
        color = Color(0xD92B1214),
        shape = CircleShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.72f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = if (compact) 2.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onCancel,
                modifier = Modifier.tvFocusHalo(CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_cancel_voice),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .alpha(dotAlpha)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Outlined.Mic,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.fs_rec_fmt, formatTimecode(elapsedMs)),
                style = MonoMicroLabel,
                color = Color.White,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onSend,
                modifier = Modifier.tvFocusHalo(CircleShape, DiscordGreen)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Send,
                    contentDescription = stringResource(R.string.cd_stop_voice),
                    tint = DiscordGreen,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
