package com.syncora.app.ui.room

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.syncora.app.R
import com.syncora.app.data.LocalPlayerTelemetry
import com.syncora.app.data.SyncLockStatus
import com.syncora.app.data.TimelineMomentCluster
import com.syncora.app.data.WatchRoom
import com.syncora.app.data.formatDriftMs
import com.syncora.app.data.formatTimecode
import com.syncora.app.ui.components.PhaseLockWaveCanvas
import com.syncora.app.ui.components.StatusPill
import com.syncora.app.ui.components.liquidGlass
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.theme.DiscordGreen
import com.syncora.app.ui.theme.DriftAmber
import com.syncora.app.ui.theme.MonoMicroLabel
import com.syncora.app.ui.theme.MonoReadoutSmall

@Composable
internal fun TelemetryStrip(
    room: WatchRoom?,
    telemetry: LocalPlayerTelemetry,
    driftMs: Long,
    syncStatus: SyncLockStatus,
    syncLockEnabled: Boolean,
    isDucking: Boolean = false,
    isTv: Boolean = false,
    tvQuietChatActive: Boolean = false,
    isMuted: Boolean = false,
    tvMutedByPhone: Boolean = false,
    audioRoutedToPhone: Boolean = false,
    onForceSync: () -> Unit,
    onToggleSyncLock: () -> Unit,
    onToggleMute: () -> Unit = {},
    onToggleAudioToPhone: () -> Unit = {},
    onSelectRate: (Double) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekRelative: (Long) -> Unit,
    onEnterFullscreen: () -> Unit,
    onOpenDiagnostics: () -> Unit = {},
    momentClusters: List<TimelineMomentCluster> = emptyList(),
    onSendMoment: (QuickMomentReaction) -> Unit = {},
    onSeekToMoment: (Long) -> Unit = {}
) {
    var rateMenuExpanded by remember { mutableStateOf(false) }
    val rateOptions = listOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0)

    val (statusColor, statusBg) = when (syncStatus) {
        SyncLockStatus.LOCKED -> DiscordGreen to DiscordGreen.copy(alpha = 0.16f)
        SyncLockStatus.NUDGING -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
        SyncLockStatus.DRIFT -> DriftAmber to DriftAmber.copy(alpha = 0.18f)
        SyncLockStatus.SYNCING -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
        SyncLockStatus.DECOUPLED -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceVariant
        SyncLockStatus.STANDBY -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceVariant
    }

    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .liquidGlass(shape = RoundedCornerShape(18.dp), elevated = true)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isTight = maxWidth < 380.dp
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .tvFocusHalo(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenDiagnostics)
                            .padding(vertical = 4.dp, horizontal = 2.dp)
                            .testTag("open_sync_diagnostics_button")
                    ) {
                        StatusPill(
                            label = syncStatus.label,
                            color = statusColor,
                            containerColor = statusBg,
                            dotActive = syncStatus != SyncLockStatus.STANDBY
                        )

                        Text(
                            text = formatDriftMs(driftMs),
                            style = MonoMicroLabel,
                            color = statusColor,
                            maxLines = 1
                        )
                    }

                    if (isDucking && !isTight) {
                        StatusPill(
                            label = stringResource(R.string.audio_ducking),
                            color = DriftAmber,
                            containerColor = DriftAmber.copy(alpha = 0.16f),
                            dotActive = true
                        )
                    } else if (tvMutedByPhone && !isTight) {
                        StatusPill(
                            label = stringResource(R.string.audio_on_phone_badge),
                            color = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            dotActive = true
                        )
                    } else if (tvQuietChatActive && !isTight) {
                        StatusPill(
                            label = stringResource(R.string.tv_chat_on_phone),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            dotActive = false
                        )
                    }

                    if (!isTight) {
                        PhaseLockWaveCanvas(
                            driftMs = driftMs,
                            isPlaying = telemetry.playing,
                            status = syncStatus,
                            modifier = Modifier
                                .weight(1f)
                                .height(20.dp)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    Box {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusHalo(CircleShape)
                                .clip(CircleShape)
                                .clickable { rateMenuExpanded = true }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("playback_rate_button")
                        ) {
                            Text(
                                text = "${room?.playbackRate ?: 1.0}x",
                                style = MonoMicroLabel,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                        DropdownMenu(
                            expanded = rateMenuExpanded,
                            onDismissRequest = { rateMenuExpanded = false }
                        ) {
                            rateOptions.forEach { rate ->
                                DropdownMenuItem(
                                    text = { Text("${rate}x", style = MonoReadoutSmall) },
                                    onClick = {
                                        rateMenuExpanded = false
                                        onSelectRate(rate)
                                    }
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (syncLockEnabled) R.string.cd_unlock_sync else R.string.cd_lock_sync
                                        ),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (syncLockEnabled) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                        contentDescription = null,
                                        tint = if (syncLockEnabled) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    rateMenuExpanded = false
                                    onToggleSyncLock()
                                }
                            )
                        }
                    }

                    IconButton(
                        onClick = onForceSync,
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("force_resync_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Sync,
                            contentDescription = stringResource(R.string.cd_sync_now),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { onSeekRelative(-10_000L) },
                            modifier = Modifier.tvFocusHalo(CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Replay10,
                                contentDescription = stringResource(R.string.cd_rewind_10),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(44.dp)
                                .tvFocusHalo(CircleShape)
                                .clip(CircleShape)
                                .clickable(onClick = onTogglePlayPause)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (telemetry.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_play_pause),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { onSeekRelative(10_000L) },
                            modifier = Modifier.tvFocusHalo(CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Forward10,
                                contentDescription = stringResource(R.string.cd_forward_10),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (!isTight) {
                        Text(
                            text = room?.mediaTitle?.ifBlank { stringResource(R.string.room_awaiting_source) }
                                ?: stringResource(R.string.room_connecting),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    Text(
                        text = "${formatTimecode(telemetry.positionMs, includeTenths = !isTight)} / ${formatTimecode(telemetry.durationMs)}",
                        style = MonoMicroLabel,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )

                    IconButton(
                        onClick = onToggleMute,
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("mute_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (isMuted || tvMutedByPhone) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                            contentDescription = stringResource(R.string.cd_mute_toggle),
                            tint = if (isMuted || tvMutedByPhone) DriftAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    if (!isTv) {
                        IconButton(
                            onClick = onToggleAudioToPhone,
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("audio_to_phone_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Headphones,
                                contentDescription = stringResource(
                                    if (audioRoutedToPhone) R.string.audio_on_tv else R.string.audio_on_phone
                                ),
                                tint = if (audioRoutedToPhone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onEnterFullscreen,
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("telemetry_fullscreen_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Fullscreen,
                            contentDescription = stringResource(R.string.cd_fullscreen),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.moments_react_now).uppercase(),
                            style = MonoMicroLabel,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        QuickMomentReactionsBar(
                            onReact = onSendMoment,
                            onDarkSurface = false,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (momentClusters.isNotEmpty()) {
                        TimelineMomentsMarkerOverlay(
                            clusters = momentClusters,
                            durationMs = telemetry.durationMs,
                            onSeekToMoment = onSeekToMoment
                        )
                        TimelineMomentsChipStrip(
                            clusters = momentClusters,
                            onSeekToMoment = onSeekToMoment,
                            onDarkSurface = false
                        )
                    }
                }
            }
        }
    }
}
