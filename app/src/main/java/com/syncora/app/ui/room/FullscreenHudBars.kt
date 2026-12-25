package com.syncora.app.ui.room

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.ChatBubble
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.SentimentSatisfiedAlt
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syncora.app.R
import com.syncora.app.data.LocalPlayerTelemetry
import com.syncora.app.data.PhaseSyncStickers
import com.syncora.app.data.RoomMessage
import com.syncora.app.data.SyncLockStatus
import com.syncora.app.data.TimelineMomentCluster
import com.syncora.app.data.VoiceNotePlaybackState
import com.syncora.app.data.WatchRoom
import com.syncora.app.data.formatDriftMs
import com.syncora.app.data.formatTimecode
import com.syncora.app.ui.components.StatusPill
import com.syncora.app.ui.components.StickerBubble
import com.syncora.app.ui.components.VoiceNoteBubble
import com.syncora.app.ui.components.VoiceRecordingBar
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.theme.DiscordGreen
import com.syncora.app.ui.theme.DriftAmber
import com.syncora.app.ui.theme.MonoMicroLabel

@Composable
internal fun FullscreenTopHudBar(
    room: WatchRoom?,
    driftMs: Long,
    syncStatus: SyncLockStatus,
    audioDucking: Boolean,
    tvMutedByPhone: Boolean,
    tvQuietChatActive: Boolean,
    isMuted: Boolean,
    isTv: Boolean,
    audioRoutedToPhone: Boolean,
    showFullHistory: Boolean,
    showOverlayChat: Boolean,
    onWakeHud: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleAudioToPhone: () -> Unit,
    onForceSync: () -> Unit,
    onToggleHistory: () -> Unit,
    onToggleOverlayChat: () -> Unit,
    onExitFullscreen: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.80f), Color.Transparent)
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = room?.mediaTitle?.ifBlank { room.title } ?: "Syncora",
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (audioDucking) {
            StatusPill(
                label = stringResource(R.string.audio_ducking),
                color = DriftAmber,
                containerColor = Color(0xCC18181B),
                dotActive = true
            )
        }

        if (tvMutedByPhone) {
            StatusPill(
                label = stringResource(R.string.audio_on_phone_badge),
                color = MaterialTheme.colorScheme.primary,
                containerColor = Color(0xCC18181B),
                dotActive = true
            )
        } else if (tvQuietChatActive) {
            StatusPill(
                label = stringResource(R.string.tv_chat_on_phone),
                color = MaterialTheme.colorScheme.onBackground,
                containerColor = Color(0xCC18181B),
                dotActive = false
            )
        }

        StatusPill(
            label = "${syncStatus.label} ${formatDriftMs(driftMs)}",
            color = when (syncStatus) {
                SyncLockStatus.LOCKED -> DiscordGreen
                SyncLockStatus.DRIFT -> DriftAmber
                else -> MaterialTheme.colorScheme.onBackground
            },
            containerColor = Color(0xCC18181B),
            dotActive = syncStatus != SyncLockStatus.STANDBY
        )

        IconButton(
            onClick = { onWakeHud(); onToggleMute() },
            modifier = Modifier
                .tvFocusHalo(CircleShape)
                .testTag("fullscreen_mute_button")
        ) {
            Icon(
                imageVector = if (isMuted || tvMutedByPhone) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                contentDescription = stringResource(R.string.cd_mute_toggle),
                tint = if (isMuted || tvMutedByPhone) DriftAmber else Color.White
            )
        }

        if (!isTv) {
            IconButton(
                onClick = { onWakeHud(); onToggleAudioToPhone() },
                modifier = Modifier
                    .tvFocusHalo(CircleShape)
                    .testTag("fullscreen_audio_to_phone_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Headphones,
                    contentDescription = stringResource(
                        if (audioRoutedToPhone) R.string.audio_on_tv else R.string.audio_on_phone
                    ),
                    tint = if (audioRoutedToPhone) MaterialTheme.colorScheme.primary else Color.White
                )
            }
        }

        IconButton(
            onClick = { onWakeHud(); onForceSync() },
            modifier = Modifier.tvFocusHalo(CircleShape)
        ) {
            Icon(Icons.Outlined.Sync, contentDescription = stringResource(R.string.cd_sync_now), tint = DiscordGreen)
        }
        IconButton(
            onClick = { onWakeHud(); onToggleHistory() },
            modifier = Modifier.tvFocusHalo(CircleShape)
        ) {
            Icon(
                imageVector = Icons.Outlined.History,
                contentDescription = stringResource(R.string.cd_history_toggle),
                tint = if (showFullHistory) MaterialTheme.colorScheme.primary else Color.White
            )
        }
        IconButton(
            onClick = { onWakeHud(); onToggleOverlayChat() },
            modifier = Modifier
                .tvFocusHalo(CircleShape)
                .testTag("fullscreen_toggle_chat_button")
        ) {
            Icon(
                imageVector = if (showOverlayChat) Icons.Outlined.ChatBubble else Icons.Outlined.ChatBubbleOutline,
                contentDescription = stringResource(R.string.cd_overlay_chat),
                tint = if (showOverlayChat) MaterialTheme.colorScheme.primary else Color.White
            )
        }
        IconButton(
            onClick = onExitFullscreen,
            modifier = Modifier
                .tvFocusHalo(CircleShape)
                .testTag("fullscreen_exit_button")
        ) {
            Icon(Icons.Outlined.FullscreenExit, contentDescription = stringResource(R.string.cd_fullscreen), tint = Color.White)
        }
    }
}

@Composable
internal fun FullscreenBottomTimelineDock(
    telemetry: LocalPlayerTelemetry,
    isScrubbing: Boolean,
    scrubFraction: Float,
    isRecordingVoice: Boolean,
    recordElapsedMs: Long,
    showStickerTray: Boolean,
    onWakeHud: () -> Unit,
    onScrubChange: (Float) -> Unit,
    onScrubFinish: (Long) -> Unit,
    onSeekRelative: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onCancelRecordVoice: () -> Unit,
    onStopSendVoice: () -> Unit,
    onOpenQuickReply: () -> Unit,
    onToggleStickers: () -> Unit,
    onStartVoiceNote: () -> Unit,
    momentClusters: List<TimelineMomentCluster> = emptyList(),
    onSendMoment: (QuickMomentReaction) -> Unit = {},
    onSeekToMoment: (Long) -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (momentClusters.isNotEmpty() && telemetry.durationMs <= 0L) {
            TimelineMomentsChipStrip(
                clusters = momentClusters,
                onSeekToMoment = { ms ->
                    onSeekToMoment(ms)
                    onWakeHud()
                },
                onDarkSurface = true,
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }
        if (telemetry.durationMs > 0L) {
            val liveFraction = (telemetry.positionMs.toFloat() / telemetry.durationMs.toFloat()).coerceIn(0f, 1f)
            val shownFraction = if (isScrubbing) scrubFraction else liveFraction
            val shownMs = (shownFraction * telemetry.durationMs).toLong()
            if (momentClusters.isNotEmpty()) {
                TimelineMomentsMarkerOverlay(
                    clusters = momentClusters,
                    durationMs = telemetry.durationMs,
                    onSeekToMoment = { ms ->
                        onSeekToMoment(ms)
                        onWakeHud()
                    },
                    modifier = Modifier.padding(horizontal = 42.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = formatTimecode(shownMs),
                    style = MonoMicroLabel,
                    color = Color.White.copy(alpha = 0.85f)
                )
                Slider(
                    value = shownFraction,
                    onValueChange = { f ->
                        onScrubChange(f)
                        onWakeHud()
                    },
                    onValueChangeFinished = {
                        val targetMs = (scrubFraction * telemetry.durationMs).toLong()
                        onScrubFinish(targetMs)
                        onWakeHud()
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("fullscreen_seek_slider")
                )
                Text(
                    text = formatTimecode(telemetry.durationMs),
                    style = MonoMicroLabel,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }
        }

        QuickMomentReactionsBar(
            onReact = { reaction ->
                onSendMoment(reaction)
                onWakeHud()
            },
            onDarkSurface = true,
            modifier = Modifier.padding(bottom = 2.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isRecordingVoice) {
                VoiceRecordingBar(
                    elapsedMs = recordElapsedMs,
                    onCancel = onCancelRecordVoice,
                    onSend = onStopSendVoice,
                    compact = true,
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 360.dp)
                )
            } else {
                IconButton(
                    onClick = { onWakeHud(); onSeekRelative(-10_000L) },
                    modifier = Modifier.tvFocusHalo(CircleShape)
                ) {
                    Icon(Icons.Outlined.Replay10, contentDescription = stringResource(R.string.cd_rewind_10), tint = Color.White)
                }
                Surface(
                    color = Color.White,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(48.dp)
                        .tvFocusHalo(CircleShape, MaterialTheme.colorScheme.primary)
                ) {
                    IconButton(
                        onClick = { onWakeHud(); onTogglePlayPause() },
                        modifier = Modifier.testTag("fullscreen_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (telemetry.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = stringResource(R.string.cd_play_pause),
                            tint = Color(0xFF09090B)
                        )
                    }
                }
                IconButton(
                    onClick = { onWakeHud(); onSeekRelative(10_000L) },
                    modifier = Modifier.tvFocusHalo(CircleShape)
                ) {
                    Icon(Icons.Outlined.Forward10, contentDescription = stringResource(R.string.cd_forward_10), tint = Color.White)
                }
                Spacer(modifier = Modifier.weight(1f))
                Surface(
                    color = Color(0xB8141418),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusHalo(CircleShape)
                        .clickable {
                            onOpenQuickReply()
                            onWakeHud()
                        }
                        .testTag("fullscreen_quick_reply_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Keyboard,
                            contentDescription = stringResource(R.string.cd_quick_reply),
                            tint = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.fs_reply),
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.95f),
                            maxLines = 1
                        )
                    }
                }

                Surface(
                    color = Color(0xB8141418),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    modifier = Modifier
                        .size(48.dp)
                        .tvFocusHalo(CircleShape)
                ) {
                    IconButton(
                        onClick = {
                            onToggleStickers()
                            onWakeHud()
                        },
                        modifier = Modifier.testTag("fullscreen_sticker_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SentimentSatisfiedAlt,
                            contentDescription = stringResource(R.string.cd_stickers),
                            tint = if (showStickerTray) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Surface(
                    color = Color(0xB8141418),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    modifier = Modifier
                        .size(48.dp)
                        .tvFocusHalo(CircleShape)
                ) {
                    IconButton(
                        onClick = {
                            onWakeHud()
                            onStartVoiceNote()
                        },
                        modifier = Modifier.testTag("fullscreen_voice_note_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Mic,
                            contentDescription = stringResource(R.string.cd_record_voice),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun LiveBroadcastBubble(
    msg: RoomMessage,
    isSelf: Boolean,
    voicePlayback: VoiceNotePlaybackState,
    onTogglePlayVoice: () -> Unit
) {
    val textShadow = remember {
        Shadow(
            color = Color.Black.copy(alpha = 0.92f),
            offset = Offset(0f, 1.5f),
            blurRadius = 6f
        )
    }

    if (msg.kind == "SYSTEM") {
        Text(
            text = msg.text,
            style = MaterialTheme.typography.labelSmall.copy(shadow = textShadow),
            color = Color(0xFFD4D2CC),
            modifier = Modifier
                .background(Color.Black.copy(alpha = 0.36f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )
        return
    }

    val authorColor = if (isSelf) Color(0xFFF2F1ED) else DiscordGreen
    Column(
        modifier = Modifier
            .background(Color(0x70101014), RoundedCornerShape(12.dp))
            .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = if (isSelf) stringResource(R.string.chat_you) else msg.senderName,
            style = MaterialTheme.typography.labelSmall.copy(shadow = textShadow),
            color = authorColor,
            fontWeight = FontWeight.Bold
        )
        val sticker = if (msg.kind == "STICKER") PhaseSyncStickers.find(msg.stickerId) else null
        when {
            sticker != null -> StickerBubble(sticker = sticker, compact = true)
            msg.kind == "VOICE" && msg.audioData.isNotBlank() -> {
                val isThisPlaying = voicePlayback.playingMessageId == msg.id && voicePlayback.isPlaying
                VoiceNoteBubble(
                    durationMs = msg.audioDurationMs,
                    isPlaying = isThisPlaying,
                    progress = if (isThisPlaying) voicePlayback.progress else 0f,
                    compact = true,
                    onTogglePlay = onTogglePlayVoice
                )
            }
            else -> Text(
                text = msg.text,
                style = MaterialTheme.typography.bodyMedium.copy(shadow = textShadow),
                color = Color(0xFFF6F5F2),
                lineHeight = 18.sp
            )
        }
    }
}
