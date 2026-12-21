package com.example.ui.room

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.ChatBubble
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.SentimentSatisfiedAlt
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.LocalPlayerTelemetry
import com.example.data.PhaseSyncSticker
import com.example.data.PhaseSyncStickers
import com.example.data.RoomMessage
import com.example.data.SyncLockStatus
import com.example.data.VoiceNotePlaybackState
import com.example.data.WatchRoom
import com.example.data.formatDriftMs
import com.example.data.formatTimecode
import com.example.ui.components.PlayerCommand
import com.example.ui.components.StatusPill
import com.example.ui.components.StickerBubble
import com.example.ui.components.StickerPickerStrip
import com.example.ui.components.VoiceNoteBubble
import com.example.ui.components.VoiceRecordingBar
import com.example.ui.theme.MonoMicroLabel
import kotlinx.coroutines.delay

private const val LIVE_MESSAGE_TTL_MS = 8_000L
private const val HUD_AUTO_HIDE_MS = 2_500L

@Composable
fun FullscreenStageWithLiveChat(
    room: WatchRoom?,
    telemetry: LocalPlayerTelemetry,
    command: PlayerCommand?,
    driftMs: Long,
    syncStatus: SyncLockStatus,
    messages: List<RoomMessage>,
    currentUserId: String,
    isRecordingVoice: Boolean,
    recordElapsedMs: Long,
    voicePlayback: VoiceNotePlaybackState,
    showOverlayChat: Boolean,
    hudAutoHideMs: Long = HUD_AUTO_HIDE_MS,
    defaultKbLangCode: String = "en",
    onToggleOverlayChat: () -> Unit,
    onExitFullscreen: () -> Unit,
    onTelemetry: (LocalPlayerTelemetry) -> Unit,
    onUserPlayStateChanged: (playing: Boolean, positionMs: Long, rate: Double) -> Unit,
    onUserSeeked: (positionMs: Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekRelative: (Long) -> Unit,
    onForceSync: () -> Unit,
    onSendMessage: (String, Boolean) -> Unit,
    onSendSticker: (PhaseSyncSticker) -> Unit,
    onStartRecordVoice: () -> Unit,
    onStopSendVoice: () -> Unit,
    onCancelRecordVoice: () -> Unit,
    onTogglePlayVoice: (RoomMessage) -> Unit,
    onOpenLoadSheet: () -> Unit,
    videoContent: (@Composable (Modifier) -> Unit)? = null
) {
    val context = LocalContext.current
    var showHud by remember { mutableStateOf(true) }
    var lastInteractMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showFullHistory by remember { mutableStateOf(false) }
    var showQuickComposerDialog by remember { mutableStateOf(false) }
    var showStickerTray by remember { mutableStateOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableStateOf(0f) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Track local arrival time so every message fades smoothly ~8s after appearing
    val seenTimes = remember { mutableMapOf<String, Long>() }

    BackHandler(enabled = showStickerTray || showFullHistory) {
        if (showStickerTray) showStickerTray = false
        else showFullHistory = false
    }

    val wakeHud = {
        showHud = true
        lastInteractMs = System.currentTimeMillis()
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartRecordVoice()
    }

    val startVoiceWithPerm = {
        val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (ok) onStartRecordVoice() else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    // Track message arrivals & tick auto-fade + true 2.5s HUD auto-hide clock
    LaunchedEffect(messages.lastOrNull()?.id, messages.size) {
        val t = System.currentTimeMillis()
        val activeKeys = HashSet<String>(messages.size)
        messages.forEach { msg ->
            val key = msg.id.ifBlank { msg.hashCode().toString() }
            activeKeys.add(key)
            if (key !in seenTimes) seenTimes[key] = t
        }
        seenTimes.keys.retainAll(activeKeys)
        nowMs = t
    }
    LaunchedEffect(hudAutoHideMs) {
        while (true) {
            delay(400L)
            val t = System.currentTimeMillis()
            nowMs = t
            val pinned = showQuickComposerDialog || showStickerTray || showFullHistory || isRecordingVoice || isScrubbing
            if (showHud && !pinned && t - lastInteractMs >= hudAutoHideMs) {
                showHud = false
            }
        }
    }

    val visibleMessages = remember(messages, nowMs, showFullHistory) {
        if (showFullHistory) {
            messages.takeLast(50)
        } else {
            messages.filter { msg ->
                val key = msg.id.ifBlank { msg.hashCode().toString() }
                val arrived = seenTimes[key] ?: nowMs
                (nowMs - arrived) < LIVE_MESSAGE_TTL_MS
            }.takeLast(6)
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(visibleMessages.size) {
        if (visibleMessages.isNotEmpty()) {
            listState.animateScrollToItem(visibleMessages.lastIndex)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // FULL-BLEED VIDEO — zero imePadding() so typing never shrinks or disturbs playback
        val stageModifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (showStickerTray) {
                    showStickerTray = false
                }
                showHud = !showHud
                lastInteractMs = System.currentTimeMillis()
            }
        if (videoContent != null) {
            videoContent(stageModifier)
        } else {
            VideoStage(
                room = room,
                command = command,
                telemetry = telemetry,
                onTelemetry = onTelemetry,
                onUserPlayStateChanged = onUserPlayStateChanged,
                onUserSeeked = onUserSeeked,
                onOpenLoadSheet = onOpenLoadSheet,
                onEnterFullscreen = onExitFullscreen,
                isFullscreen = true,
                modifier = stageModifier
            )
        }

        // Transparent edge wake strips so tapping top/bottom wakes controls even over YouTube WebView
        if (!showHud && !showFullHistory && !showQuickComposerDialog) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .align(Alignment.TopCenter)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = wakeHud
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .align(Alignment.BottomCenter)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = wakeHud
                    )
            )
        }

        // Auto-hiding top matte cinema HUD (vanishes completely after 2.5s idle)
        AnimatedVisibility(
            visible = showHud || showFullHistory || showQuickComposerDialog,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                        )
                    )
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = room?.mediaTitle?.ifBlank { room.title } ?: "PhaseSync",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                StatusPill(
                    label = "${syncStatus.label} ${formatDriftMs(driftMs)}",
                    color = when (syncStatus) {
                        SyncLockStatus.LOCKED -> MaterialTheme.colorScheme.secondary
                        SyncLockStatus.DRIFT -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onBackground
                    },
                    containerColor = Color(0xCC18181B),
                    dotActive = syncStatus != SyncLockStatus.STANDBY
                )

                IconButton(onClick = { wakeHud(); onForceSync() }) {
                    Icon(Icons.Outlined.Sync, contentDescription = stringResource(R.string.cd_sync_now), tint = MaterialTheme.colorScheme.secondary)
                }
                IconButton(
                    onClick = {
                        wakeHud()
                        showFullHistory = !showFullHistory
                    }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = stringResource(R.string.cd_history_toggle),
                        tint = if (showFullHistory) MaterialTheme.colorScheme.primary else Color.White
                    )
                }
                IconButton(
                    onClick = {
                        wakeHud()
                        onToggleOverlayChat()
                    },
                    modifier = Modifier.testTag("fullscreen_toggle_chat_button")
                ) {
                    Icon(
                        imageVector = if (showOverlayChat) Icons.Outlined.ChatBubble else Icons.Outlined.ChatBubbleOutline,
                        contentDescription = stringResource(R.string.cd_overlay_chat),
                        tint = if (showOverlayChat) MaterialTheme.colorScheme.primary else Color.White
                    )
                }
                IconButton(
                    onClick = onExitFullscreen,
                    modifier = Modifier.testTag("fullscreen_exit_button")
                ) {
                    Icon(Icons.Outlined.FullscreenExit, contentDescription = stringResource(R.string.cd_fullscreen), tint = Color.White)
                }
            }
        }

        // Pure shadowed floating live chat messages (auto-fade softly after ~8s)
        AnimatedVisibility(
            visible = showOverlayChat && visibleMessages.isNotEmpty(),
            enter = fadeIn() + slideInVertically { it / 3 },
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, bottom = if (showHud || isRecordingVoice) 108.dp else 22.dp, end = 16.dp)
                .widthIn(max = if (showFullHistory) 340.dp else 300.dp)
                .heightIn(max = if (showFullHistory) 260.dp else 200.dp)
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = if (showFullHistory) {
                    Modifier
                        .background(Color(0xD9111113), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                } else {
                    Modifier
                }
            ) {
                items(visibleMessages, key = { it.id.ifBlank { it.hashCode().toString() } }) { msg ->
                    LiveBroadcastBubble(
                        msg = msg,
                        isSelf = msg.senderUid == currentUserId,
                        voicePlayback = voicePlayback,
                        onTogglePlayVoice = { onTogglePlayVoice(msg) }
                    )
                }
            }
        }

        // Sticker popup tray over bottom-right without shrinking video
        AnimatedVisibility(
            visible = showStickerTray,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(horizontal = 14.dp)
                .padding(bottom = 70.dp)
                .widthIn(max = 320.dp)
        ) {
            Surface(
                color = Color(0xEB18181B),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
            ) {
                StickerPickerStrip(
                    onSelect = {
                        onSendSticker(it)
                        showStickerTray = false
                        wakeHud()
                    }
                )
            }
        }

        // Auto-hiding bottom timeline + reply dock — vanishes completely after 2.5s idle just like top HUD!
        AnimatedVisibility(
            visible = showHud || isRecordingVoice || showStickerTray,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                        )
                    )
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (telemetry.durationMs > 0L) {
                    val liveFraction = (telemetry.positionMs.toFloat() / telemetry.durationMs.toFloat()).coerceIn(0f, 1f)
                    val shownFraction = if (isScrubbing) scrubFraction else liveFraction
                    val shownMs = (shownFraction * telemetry.durationMs).toLong()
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
                                isScrubbing = true
                                scrubFraction = f
                                wakeHud()
                            },
                            onValueChangeFinished = {
                                val targetMs = (scrubFraction * telemetry.durationMs).toLong()
                                isScrubbing = false
                                onUserSeeked(targetMs)
                                wakeHud()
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
                                .widthIn(max = 340.dp)
                        )
                    } else {
                        IconButton(onClick = { wakeHud(); onSeekRelative(-10_000L) }) {
                            Icon(Icons.Outlined.Replay10, contentDescription = stringResource(R.string.cd_rewind_10), tint = Color.White)
                        }
                        Surface(
                            color = Color.White,
                            shape = CircleShape,
                            modifier = Modifier.size(48.dp)
                        ) {
                            IconButton(
                                onClick = { wakeHud(); onTogglePlayPause() },
                                modifier = Modifier.testTag("fullscreen_play_pause_button")
                            ) {
                                Icon(
                                    imageVector = if (telemetry.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_play_pause),
                                    tint = Color(0xFF09090B)
                                )
                            }
                        }
                        IconButton(onClick = { wakeHud(); onSeekRelative(10_000L) }) {
                            Icon(Icons.Outlined.Forward10, contentDescription = stringResource(R.string.cd_forward_10), tint = Color.White)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Surface(
                            color = Color(0xCC18181B),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable {
                                    showStickerTray = false
                                    showQuickComposerDialog = true
                                    wakeHud()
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
                                    tint = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.fs_reply),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White.copy(alpha = 0.92f),
                                    maxLines = 1
                                )
                            }
                        }

                        Surface(
                            color = Color(0xCC18181B),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            modifier = Modifier.size(48.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    showStickerTray = !showStickerTray
                                    wakeHud()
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
                            color = Color(0xCC18181B),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            modifier = Modifier.size(48.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    wakeHud()
                                    startVoiceWithPerm()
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

        // Translucent Floating Popup Composer with Built-In Custom EN / AR / 123 Keyboard
        if (showQuickComposerDialog) {
            PopupQuickComposerDialog(
                defaultKbLangCode = defaultKbLangCode,
                onDismiss = {
                    showQuickComposerDialog = false
                    lastInteractMs = System.currentTimeMillis()
                },
                onSendText = { text ->
                    onSendMessage(text, false)
                    showQuickComposerDialog = false
                    lastInteractMs = System.currentTimeMillis()
                },
                onSendSticker = { sticker ->
                    onSendSticker(sticker)
                    showQuickComposerDialog = false
                    lastInteractMs = System.currentTimeMillis()
                }
            )
        }
    }
}

@Composable
private fun LiveBroadcastBubble(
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
                .background(Color.Black.copy(alpha = 0.36f), RoundedCornerShape(4.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )
        return
    }

    val authorColor = if (isSelf) Color(0xFFF2F1ED) else MaterialTheme.colorScheme.secondary
    Column(
        modifier = Modifier
            .background(Color.Black.copy(alpha = 0.38f), RoundedCornerShape(6.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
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

private enum class CustomKbLang { EN, AR, NUM }

@Composable
private fun PopupQuickComposerDialog(
    defaultKbLangCode: String = "en",
    onDismiss: () -> Unit,
    onSendText: (String) -> Unit,
    onSendSticker: (PhaseSyncSticker) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    var showCustomKb by remember { mutableStateOf(true) }
    var kbLang by remember(defaultKbLangCode) {
        mutableStateOf(if (defaultKbLangCode == "ar") CustomKbLang.AR else CustomKbLang.EN)
    }
    var kbShift by remember { mutableStateOf(false) }
    val quickPhrases = listOf("Whoa", "Pause?", "Haha", "Wait up", "10/10")

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.25f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                color = Color(0xF018181B),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .clickable(enabled = false) {}
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Header row: quick reactions + custom keyboard toggle + close
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(PhaseSyncStickers.all.take(5)) { stk ->
                                Surface(
                                    color = Color.White.copy(alpha = 0.06f),
                                    shape = CircleShape,
                                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.12f)),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { onSendSticker(stk) }
                                ) {
                                    Text(
                                        text = stk.glyph,
                                        fontSize = 16.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            items(quickPhrases) { phrase ->
                                Surface(
                                    color = Color.White.copy(alpha = 0.06f),
                                    shape = CircleShape,
                                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.12f)),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { onSendText(phrase) }
                                ) {
                                    Text(
                                        text = phrase,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFF2F1ED),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { showCustomKb = !showCustomKb }) {
                                Icon(
                                    imageVector = Icons.Outlined.Keyboard,
                                    contentDescription = stringResource(R.string.cd_toggle_keyboard),
                                    tint = if (showCustomKb) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = onDismiss) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.cd_close_reply),
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it.take(500) },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.fs_write_placeholder),
                                    color = Color.White.copy(alpha = 0.45f)
                                )
                            },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color(0xFFF2F1ED)),
                            singleLine = true,
                            readOnly = showCustomKb,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = { if (draft.isNotBlank()) onSendText(draft) }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.White.copy(alpha = 0.35f),
                                unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                                focusedContainerColor = Color(0xFF111113),
                                unfocusedContainerColor = Color(0xFF111113)
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("fullscreen_popup_chat_input")
                        )
                        Surface(
                            color = if (draft.isNotBlank()) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.1f),
                            shape = CircleShape,
                            modifier = Modifier.size(48.dp)
                        ) {
                            IconButton(
                                onClick = { if (draft.isNotBlank()) onSendText(draft) },
                                enabled = draft.isNotBlank(),
                                modifier = Modifier.testTag("fullscreen_popup_chat_send")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Send,
                                    contentDescription = stringResource(R.string.cd_send_message),
                                    tint = Color.White
                                )
                            }
                        }
                    }

                    // Built-in Custom EN / AR / 123 Virtual Keyboard (never triggers OS resize!)
                    if (showCustomKb) {
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        CustomVirtualKeyboard(
                            lang = kbLang,
                            shift = kbShift,
                            onToggleShift = { kbShift = !kbShift },
                            onChangeLang = { kbLang = it },
                            onKey = { ch ->
                                if (draft.length < 500) draft += ch
                                if (kbLang == CustomKbLang.EN && kbShift) kbShift = false
                            },
                            onBackspace = {
                                if (draft.isNotEmpty()) draft = draft.dropLast(1)
                            },
                            onClear = { draft = "" },
                            onSend = { if (draft.isNotBlank()) onSendText(draft) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomVirtualKeyboard(
    lang: CustomKbLang,
    shift: Boolean,
    onToggleShift: () -> Unit,
    onChangeLang: (CustomKbLang) -> Unit,
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSend: () -> Unit
) {
    val rows = when (lang) {
        CustomKbLang.EN -> listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            listOf("z", "x", "c", "v", "b", "n", "m")
        )
        CustomKbLang.AR -> listOf(
            listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "د"),
            listOf("ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"),
            listOf("ئ", "ء", "ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ")
        )
        CustomKbLang.NUM -> listOf(
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
            listOf("-", "/", ":", ";", "(", ")", "$", "&", "@", "\""),
            listOf(".", ",", "?", "!", "'", "[", "]", "{", "}")
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        rows.forEachIndexed { idx, chars ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (lang == CustomKbLang.EN && idx == 2) {
                    KbKey(
                        label = "⇧",
                        modifier = Modifier.weight(1.4f),
                        active = shift,
                        isFunction = true,
                        onClick = onToggleShift
                    )
                }
                chars.forEach { ch ->
                    val out = if (lang == CustomKbLang.EN && shift) ch.uppercase() else ch
                    KbKey(
                        label = out,
                        modifier = Modifier.weight(1f),
                        onClick = { onKey(out) }
                    )
                }
                if (idx == 2) {
                    KbKey(
                        label = "⌫",
                        modifier = Modifier.weight(1.4f),
                        isFunction = true,
                        onClick = onBackspace
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            when (lang) {
                CustomKbLang.EN -> {
                    KbKey("AR", Modifier.weight(1.3f), isFunction = true) { onChangeLang(CustomKbLang.AR) }
                    KbKey("123", Modifier.weight(1.3f), isFunction = true) { onChangeLang(CustomKbLang.NUM) }
                }
                CustomKbLang.AR -> {
                    KbKey("EN", Modifier.weight(1.3f), isFunction = true) { onChangeLang(CustomKbLang.EN) }
                    KbKey("123", Modifier.weight(1.3f), isFunction = true) { onChangeLang(CustomKbLang.NUM) }
                }
                CustomKbLang.NUM -> {
                    KbKey("EN", Modifier.weight(1.3f), isFunction = true) { onChangeLang(CustomKbLang.EN) }
                    KbKey("AR", Modifier.weight(1.3f), isFunction = true) { onChangeLang(CustomKbLang.AR) }
                }
            }
            KbKey(
                label = stringResource(R.string.fs_space),
                modifier = Modifier.weight(4f),
                isFunction = true,
                onClick = { onKey(" ") }
            )
            KbKey(
                label = stringResource(R.string.fs_clear),
                modifier = Modifier.weight(1.5f),
                isFunction = true,
                onClick = onClear
            )
            KbKey(
                label = stringResource(R.string.fs_send),
                modifier = Modifier.weight(1.8f),
                isPrimary = true,
                onClick = onSend
            )
        }
    }
}

@Composable
private fun KbKey(
    label: String,
    modifier: Modifier = Modifier,
    isFunction: Boolean = false,
    active: Boolean = false,
    isPrimary: Boolean = false,
    onClick: () -> Unit
) {
    val bg = when {
        isPrimary -> MaterialTheme.colorScheme.primary
        active -> Color(0xFFF2F1ED)
        isFunction -> Color(0xFF151518)
        else -> Color(0xFF222226)
    }
    val fg = when {
        active -> Color(0xFF111113)
        isPrimary -> Color.White
        isFunction -> Color(0xFFB5B2AC)
        else -> Color(0xFFF2F1ED)
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(0.5.dp, Color.White.copy(alpha = if (isPrimary) 0.0f else 0.1f)),
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 1.dp)) {
            Text(
                text = label,
                style = if (isFunction || isPrimary) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                fontWeight = if (isPrimary) FontWeight.SemiBold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
        }
    }
}
