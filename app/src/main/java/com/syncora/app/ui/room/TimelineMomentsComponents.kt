package com.syncora.app.ui.room

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syncora.app.R
import com.syncora.app.data.RoomMoment
import com.syncora.app.data.TimelineMomentCluster
import com.syncora.app.data.formatTimecode
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.theme.MonoMicroLabel
import kotlin.math.roundToInt

data class QuickMomentReaction(
    val id: String,
    val emoji: String,
    val label: String
)

val QUICK_MOMENT_REACTIONS = listOf(
    QuickMomentReaction("laugh", "😂", "LOL"),
    QuickMomentReaction("fire", "🔥", "HYPE"),
    QuickMomentReaction("mindblown", "🤯", "WHOA"),
    QuickMomentReaction("heart", "❤️", "LOVE"),
    QuickMomentReaction("clap", "👏", "GG")
)

fun clusterTimelineMoments(
    moments: List<RoomMoment>,
    durationMs: Long
): List<TimelineMomentCluster> {
    if (moments.isEmpty()) return emptyList()
    val bucketMs = when {
        durationMs <= 0L -> 5_000L
        durationMs <= 120_000L -> 2_500L
        else -> (durationMs / 48L).coerceIn(3_000L, 15_000L)
    }
    val sorted = moments.sortedBy { it.videoPositionMs }
    val groups = mutableListOf<MutableList<RoomMoment>>()
    for (moment in sorted) {
        val last = groups.lastOrNull()
        if (last != null && (moment.videoPositionMs - last.first().videoPositionMs) <= bucketMs) {
            last.add(moment)
        } else {
            groups.add(mutableListOf(moment))
        }
    }
    return groups.map { bucket ->
        val topEmoji = bucket
            .groupingBy { it.emoji }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
            ?: bucket.first().emoji
        val names = bucket.map { it.senderName.ifBlank { "?" } }.distinct().take(4)
        val anchor = bucket.first().videoPositionMs
        TimelineMomentCluster(
            id = "${anchor}_${bucket.size}_$topEmoji",
            emoji = topEmoji,
            count = bucket.size,
            anchorPositionMs = anchor,
            senderNames = names,
            latestLabel = bucket.lastOrNull()?.label.orEmpty()
        )
    }.take(40)
}

@Composable
internal fun QuickMomentReactionsBar(
    onReact: (QuickMomentReaction) -> Unit,
    onDarkSurface: Boolean = false,
    modifier: Modifier = Modifier
) {
    val containerColor = if (onDarkSurface) Color(0x9A101014) else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.78f)
    val borderColor = if (onDarkSurface) Color.White.copy(alpha = 0.16f) else MaterialTheme.colorScheme.outlineVariant

    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        QUICK_MOMENT_REACTIONS.forEach { reaction ->
            Surface(
                color = containerColor,
                shape = CircleShape,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .tvFocusHalo(CircleShape)
                    .clip(CircleShape)
                    .clickable { onReact(reaction) }
                    .testTag("quick_moment_${reaction.id}")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = reaction.emoji,
                        fontSize = 15.sp,
                        modifier = Modifier.semantics {
                            contentDescription = reaction.label
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun TimelineMomentsMarkerOverlay(
    clusters: List<TimelineMomentCluster>,
    durationMs: Long,
    onSeekToMoment: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    if (durationMs <= 0L || clusters.isEmpty()) return
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
    ) {
        val trackWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val markerHalfPx = 14f * (trackWidthPx / maxWidth.value.coerceAtLeast(1f))
        clusters.forEach { cluster ->
            val fraction = (cluster.anchorPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            val xPx = (fraction * (trackWidthPx - markerHalfPx * 2f)).roundToInt()
            val label = stringResource(
                R.string.moment_marker_cd,
                cluster.emoji,
                cluster.count,
                formatTimecode(cluster.anchorPositionMs)
            )
            Box(
                modifier = Modifier
                    .offset { IntOffset(xPx, 0) }
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable { onSeekToMoment(cluster.anchorPositionMs) }
                    .semantics { contentDescription = label }
                    .testTag("moment_marker_${cluster.anchorPositionMs}"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .background(Color(0xDD141418), RoundedCornerShape(99.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(text = cluster.emoji, fontSize = 11.sp)
                    if (cluster.count > 1) {
                        Text(
                            text = "${cluster.count}",
                            style = MonoMicroLabel.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun TimelineMomentsChipStrip(
    clusters: List<TimelineMomentCluster>,
    onSeekToMoment: (Long) -> Unit,
    onDarkSurface: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (clusters.isEmpty()) return
    val bgColor = if (onDarkSurface) Color(0x9E141418) else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f)
    val textColor = if (onDarkSurface) Color.White else MaterialTheme.colorScheme.onSurface
    val subColor = if (onDarkSurface) Color.White.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurfaceVariant
    val borderColor = if (onDarkSurface) Color.White.copy(alpha = 0.16f) else MaterialTheme.colorScheme.outlineVariant

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.moments_label).uppercase(),
            style = MonoMicroLabel,
            color = subColor,
            modifier = Modifier.padding(end = 2.dp)
        )
        clusters.forEach { cluster ->
            Surface(
                color = bgColor,
                shape = CircleShape,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .tvFocusHalo(CircleShape)
                    .clip(CircleShape)
                    .clickable { onSeekToMoment(cluster.anchorPositionMs) }
                    .testTag("moment_chip_${cluster.anchorPositionMs}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(text = cluster.emoji, fontSize = 13.sp)
                    if (cluster.count > 1) {
                        Text(
                            text = "×${cluster.count}",
                            style = MonoMicroLabel.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = formatTimecode(cluster.anchorPositionMs),
                        style = MonoMicroLabel,
                        color = textColor
                    )
                }
            }
        }
    }
}
