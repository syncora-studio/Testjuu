package com.syncora.app.ui.room

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AddReaction
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Speed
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
import androidx.compose.ui.unit.dp
import com.syncora.app.R
import com.syncora.app.data.LocalPlayerTelemetry
import com.syncora.app.data.SyncLockStatus
import com.syncora.app.data.TimelineMomentCluster
import com.syncora.app.data.WatchRoom
import com.syncora.app.data.formatDriftMs
import com.syncora.app.data.formatTimecode
import com.syncora.app.ui.components.StatusPill
import com.syncora.app.ui.components.matteSurface
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.theme.DriftAmber
import com.syncora.app.ui.theme.LockEmerald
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
    var showMomentsBar by remember { mutableStateOf(false) }
    val rateOptions = listOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0)

    val statusText = stringResource(
        when (syncStatus) {
            SyncLockStatus.LOCKED -> R.string.sync_state_synced
            SyncLockStatus.NUDGING -> R.string.sync_state_adjusting
            SyncLockStatus.DRIFT -> R.string.sync_state_drift
            SyncLockStatus.SYNCING -> R.string.sync_state_syncing
            SyncLockStatus.DECOUPLED -> R.string.sync_state_free
            SyncLockStatus.STANDBY -> R.string.sync_state_ready
        }
    )

    val (statusColor, statusBg) = when (syncStatus) {
        SyncLockStatus.LOCKED -> LockEmerald to LockEmerald.copy(alpha = 0.14f)
        SyncLockStatus.NUDGING, SyncLockStatus.SYNCING -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
        SyncLockStatus.DRIFT -> DriftAmber to DriftAmber.copy(alpha = 0.16f)
        SyncLockStatus.DECOUPLED, SyncLockStatus.STANDBY -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceContainerHigh
    }

    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .matteSurface(shape = RoundedCornerShape(18.dp), elevated = true)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isTight = maxWidth < 380.dp
            Column(modifier = Modifier.fillMaxWidth()) {
                // Row 1: Calm status + drift + essential quick actions (rate/lock, moments toggle, fullscreen)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .tvFocusHalo(CircleShape)
                            .clickable(onClick = onOpenDiagnostics)
                            .padding(vertical = 2.dp, horizontal = 2.dp)
                            .testTag("open_sync_diagnostics_button")
                    ) {
                        StatusPill(
                            label = statusText,
                            color = statusColor,
                            containerColor = statusBg,
                            dotActive = syncStatus != SyncLockStatus.STANDBY
                        )
                        if (syncStatus != SyncLockStatus.STANDBY && !isTight) {
                            Text(
                                text = formatDriftMs(driftMs),
                                style = MonoMicroLabel,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }

                    if (isDucking && !isTight) {
                        StatusPill(
                            label = stringResource(R.string.audio_ducking),
                            color = DriftAmber,
                            containerColor = DriftAmber.copy(alpha = 0.14f),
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
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            dotActive = false
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    IconButton(
                        onClick = onForceSync,
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("force_resync_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Sync,
                            contentDescription = stringResource(R.string.cd_sync_now),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { rateMenuExpanded = true },
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("playback_rate_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Speed,
                                contentDescription = "${room?.playbackRate ?: 1.0}x",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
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
                                        tint = if (syncLockEnabled) LockEmerald else MaterialTheme.colorScheme.onSurfaceVariant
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
                        onClick = { showMomentsBar = !showMomentsBar },
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("toggle_moments_bar_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AddReaction,
                            contentDescription = stringResource(R.string.moments_react_now),
                            tint = if (showMomentsBar) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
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
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                // Row 2: Main thumb-friendly transport bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 6.dp, top = 0.dp, bottom = 6.dp),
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
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(48.dp)
                                .tvFocusHalo(CircleShape)
                                .clip(CircleShape)
                                .clickable(onClick = onTogglePlayPause)
                                .testTag("transport_play_pause_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (telemetry.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_play_pause),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(24.dp)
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
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    Text(
                        text = "${formatTimecode(telemetry.positionMs)} / ${formatTimecode(telemetry.durationMs)}",
                        style = MonoReadoutSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onToggleMute,
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("mute_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (isMuted || tvMutedByPhone) Icons.AutoMirrored.Outlined.VolumeOff
                                else Icons.AutoMirrored.Outlined.VolumeUp,
                                contentDescription = stringResource(R.string.cd_mute_toggle),
                                tint = if (isMuted || tvMutedByPhone) DriftAmber
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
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
                                    tint = if (audioRoutedToPhone) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // Expandable Moments reactions strip (keeps Room clean and gives Chat more vertical room)
                AnimatedVisibility(visible = showMomentsBar || momentClusters.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        if (showMomentsBar) {
                            QuickMomentReactionsBar(
                                onReact = { reaction ->
                                    onSendMoment(reaction)
                                    showMomentsBar = false
                                },
                                onDarkSurface = false,
                                modifier = Modifier.fillMaxWidth()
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
}
