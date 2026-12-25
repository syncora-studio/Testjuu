package com.syncora.app.ui.room

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.syncora.app.data.LocalPlayerTelemetry
import com.syncora.app.data.PhaseSyncSticker
import com.syncora.app.data.RoomMessage
import com.syncora.app.data.SyncLockStatus
import com.syncora.app.data.TimelineMomentCluster
import com.syncora.app.data.VoiceNotePlaybackState
import com.syncora.app.data.WatchRoom
import com.syncora.app.ui.components.PlayerCommand
import com.syncora.app.ui.components.StickerPickerStrip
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
    audioDucking: Boolean = false,
    isTv: Boolean = false,
    tvQuietChatActive: Boolean = false,
    isMuted: Boolean = false,
    tvMutedByPhone: Boolean = false,
    audioRoutedToPhone: Boolean = false,
    hudAutoHideMs: Long = HUD_AUTO_HIDE_MS,
    defaultKbLangCode: String = "en",
    onToggleOverlayChat: () -> Unit,
    onToggleMute: () -> Unit = {},
    onToggleAudioToPhone: () -> Unit = {},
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
    momentClusters: List<TimelineMomentCluster> = emptyList(),
    onSendMoment: (QuickMomentReaction) -> Unit = {},
    onSeekToMoment: (Long) -> Unit = {},
    videoContent: (@Composable (Modifier, () -> Unit) -> Unit)? = null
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
    val seenTimes = remember { mutableMapOf<String, Long>() }
    val remoteFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { remoteFocusRequester.requestFocus() }
    }

    BackHandler(enabled = showQuickComposerDialog || showStickerTray || showFullHistory) {
        when {
            showQuickComposerDialog -> showQuickComposerDialog = false
            showStickerTray -> showStickerTray = false
            else -> showFullHistory = false
        }
        lastInteractMs = System.currentTimeMillis()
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

    val chatBottomPadding by animateDpAsState(
        targetValue = when {
            showQuickComposerDialog -> 170.dp
            showHud || isRecordingVoice || showStickerTray -> 114.dp
            else -> 22.dp
        },
        animationSpec = tween(durationMillis = 200),
        label = "fs_chat_bottom_pad"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(remoteFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                        onTogglePlayPause(); wakeHud(); true
                    }
                    Key.MediaRewind -> { onSeekRelative(-10_000L); wakeHud(); true }
                    Key.MediaFastForward -> { onSeekRelative(10_000L); wakeHud(); true }
                    Key.DirectionUp, Key.DirectionDown -> {
                        if (!showHud && !showQuickComposerDialog && !showStickerTray) {
                            wakeHud(); true
                        } else {
                            lastInteractMs = System.currentTimeMillis(); false
                        }
                    }
                    Key.DirectionLeft -> {
                        if (!showHud && !showQuickComposerDialog && !showStickerTray && !showFullHistory) {
                            onSeekRelative(-10_000L); wakeHud(); true
                        } else false
                    }
                    Key.DirectionRight -> {
                        if (!showHud && !showQuickComposerDialog && !showStickerTray && !showFullHistory) {
                            onSeekRelative(10_000L); wakeHud(); true
                        } else false
                    }
                    Key.DirectionCenter, Key.Enter -> {
                        if (!showHud && !showQuickComposerDialog && !showStickerTray && !showFullHistory) {
                            onTogglePlayPause(); wakeHud(); true
                        } else false
                    }
                    else -> false
                }
            }
    ) {
        val onToggleHudFromStage = {
            if (showQuickComposerDialog) {
                showQuickComposerDialog = false
                lastInteractMs = System.currentTimeMillis()
            } else {
                if (showStickerTray) showStickerTray = false
                showHud = !showHud
                lastInteractMs = System.currentTimeMillis()
            }
        }
        val stageModifier = Modifier.fillMaxSize()
        if (videoContent != null) {
            videoContent(stageModifier, onToggleHudFromStage)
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
                onStageTap = onToggleHudFromStage,
                isFullscreen = true,
                modifier = stageModifier
            )
        }

        if (!showHud && !showFullHistory && !showQuickComposerDialog) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .align(Alignment.TopCenter)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = wakeHud)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .align(Alignment.BottomCenter)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = wakeHud)
            )
        }

        AnimatedVisibility(
            visible = (showHud || showFullHistory) && !showQuickComposerDialog,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
        ) {
            FullscreenTopHudBar(
                room = room,
                driftMs = driftMs,
                syncStatus = syncStatus,
                audioDucking = audioDucking,
                tvMutedByPhone = tvMutedByPhone,
                tvQuietChatActive = tvQuietChatActive,
                isMuted = isMuted,
                isTv = isTv,
                audioRoutedToPhone = audioRoutedToPhone,
                showFullHistory = showFullHistory,
                showOverlayChat = showOverlayChat,
                onWakeHud = wakeHud,
                onToggleMute = onToggleMute,
                onToggleAudioToPhone = onToggleAudioToPhone,
                onForceSync = onForceSync,
                onToggleHistory = { showFullHistory = !showFullHistory },
                onToggleOverlayChat = onToggleOverlayChat,
                onExitFullscreen = onExitFullscreen
            )
        }

        AnimatedVisibility(
            visible = showOverlayChat && visibleMessages.isNotEmpty() && !showQuickComposerDialog,
            enter = fadeIn() + slideInVertically { it / 3 },
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, bottom = chatBottomPadding, end = 16.dp)
                .widthIn(max = if (showFullHistory) 350.dp else 310.dp)
                .heightIn(max = if (showFullHistory) 260.dp else 200.dp)
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = if (showFullHistory) {
                    Modifier
                        .background(Color(0xCC101014), RoundedCornerShape(14.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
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

        AnimatedVisibility(
            visible = showStickerTray && !showQuickComposerDialog,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(horizontal = 14.dp)
                .padding(bottom = 76.dp)
                .widthIn(max = 320.dp)
        ) {
            Surface(
                color = Color(0xDC141418),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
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

        AnimatedVisibility(
            visible = (showHud || isRecordingVoice || showStickerTray) && !showQuickComposerDialog,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
        ) {
            FullscreenBottomTimelineDock(
                telemetry = telemetry,
                isScrubbing = isScrubbing,
                scrubFraction = scrubFraction,
                isRecordingVoice = isRecordingVoice,
                recordElapsedMs = recordElapsedMs,
                showStickerTray = showStickerTray,
                onWakeHud = wakeHud,
                onScrubChange = { f -> isScrubbing = true; scrubFraction = f },
                onScrubFinish = { targetMs -> isScrubbing = false; onUserSeeked(targetMs) },
                onSeekRelative = onSeekRelative,
                onTogglePlayPause = onTogglePlayPause,
                onCancelRecordVoice = onCancelRecordVoice,
                onStopSendVoice = onStopSendVoice,
                onOpenQuickReply = { showStickerTray = false; showQuickComposerDialog = true },
                onToggleStickers = { showStickerTray = !showStickerTray },
                onStartVoiceNote = startVoiceWithPerm,
                momentClusters = momentClusters,
                onSendMoment = onSendMoment,
                onSeekToMoment = onSeekToMoment
            )
        }

        AnimatedVisibility(
            visible = showQuickComposerDialog,
            enter = fadeIn() + slideInVertically { it / 4 },
            exit = fadeOut() + slideOutVertically { it / 4 },
            modifier = Modifier.fillMaxSize()
        ) {
            SplitFullscreenComposerOverlay(
                defaultKbLangCode = defaultKbLangCode,
                onDismiss = { showQuickComposerDialog = false; lastInteractMs = System.currentTimeMillis() },
                onSendText = { text -> onSendMessage(text, false); showQuickComposerDialog = false; lastInteractMs = System.currentTimeMillis() },
                onSendSticker = { sticker -> onSendSticker(sticker); showQuickComposerDialog = false; lastInteractMs = System.currentTimeMillis() }
            )
        }
    }
}
