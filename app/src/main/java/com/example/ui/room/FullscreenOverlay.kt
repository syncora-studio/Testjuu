package com.example.ui.room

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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.ChatBubble
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.ui.components.tvFocusHalo
import com.example.ui.theme.DiscordGreen
import com.example.ui.theme.DriftAmber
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
    // Track local arrival time so every message fades smoothly ~8s after appearing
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

    // Track message arrivals & tick auto-fade + HUD auto-hide clock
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
                        onTogglePlayPause()
                        wakeHud()
                        true
                    }
                    Key.MediaRewind -> {
                        onSeekRelative(-10_000L)
                        wakeHud()
                        true
                    }
                    Key.MediaFastForward -> {
                        onSeekRelative(10_000L)
                        wakeHud()
                        true
                    }
                    Key.DirectionUp, Key.DirectionDown -> {
                        if (!showHud && !showQuickComposerDialog && !showStickerTray) {
                            wakeHud()
                            true
                        } else {
                            lastInteractMs = System.currentTimeMillis()
                            false
                        }
                    }
                    Key.DirectionLeft -> {
                        if (!showHud && !showQuickComposerDialog && !showStickerTray && !showFullHistory) {
                            onSeekRelative(-10_000L)
                            wakeHud()
                            true
                        } else false
                    }
                    Key.DirectionRight -> {
                        if (!showHud && !showQuickComposerDialog && !showStickerTray && !showFullHistory) {
                            onSeekRelative(10_000L)
                            wakeHud()
                            true
                        } else false
                    }
                    Key.DirectionCenter, Key.Enter -> {
                        if (!showHud && !showQuickComposerDialog && !showStickerTray && !showFullHistory) {
                            onTogglePlayPause()
                            wakeHud()
                            true
                        } else false
                    }
                    else -> false
                }
            }
    ) {
        // FULL-BLEED VIDEO — split/custom keyboard floats transparently without shrinking playback
        val onToggleHudFromStage = {
            if (showQuickComposerDialog) {
                showQuickComposerDialog = false
                lastInteractMs = System.currentTimeMillis()
            } else {
                if (showStickerTray) {
                    showStickerTray = false
                }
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

        // Auto-hiding top matte cinema HUD (vanishes cleanly after idle)
        AnimatedVisibility(
            visible = (showHud || showFullHistory) && !showQuickComposerDialog,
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
                    onClick = { wakeHud(); onToggleMute() },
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
                        onClick = { wakeHud(); onToggleAudioToPhone() },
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
                    onClick = { wakeHud(); onForceSync() },
                    modifier = Modifier.tvFocusHalo(CircleShape)
                ) {
                    Icon(Icons.Outlined.Sync, contentDescription = stringResource(R.string.cd_sync_now), tint = DiscordGreen)
                }
                IconButton(
                    onClick = {
                        wakeHud()
                        showFullHistory = !showFullHistory
                    },
                    modifier = Modifier.tvFocusHalo(CircleShape)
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

        // Frosted floating live chat messages (smoothly shift up when HUD or split keyboard opens)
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

        // Sticker popup tray over bottom-right without shrinking video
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

        // Auto-hiding bottom timeline + Liquid Glass reply dock
        AnimatedVisibility(
            visible = (showHud || isRecordingVoice || showStickerTray) && !showQuickComposerDialog,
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
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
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
                                .widthIn(max = 360.dp)
                        )
                    } else {
                        IconButton(
                            onClick = { wakeHud(); onSeekRelative(-10_000L) },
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
                        IconButton(
                            onClick = { wakeHud(); onSeekRelative(10_000L) },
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
                            color = Color(0xB8141418),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                            modifier = Modifier
                                .size(48.dp)
                                .tvFocusHalo(CircleShape)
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

        // Transparent Split Left/Right Liquid-Glass Keyboard + Floating Preview Composer directly above
        AnimatedVisibility(
            visible = showQuickComposerDialog,
            enter = fadeIn() + slideInVertically { it / 4 },
            exit = fadeOut() + slideOutVertically { it / 4 },
            modifier = Modifier.fillMaxSize()
        ) {
            SplitFullscreenComposerOverlay(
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

private enum class CustomKbLang { EN, AR, NUM }

@Composable
private fun SplitFullscreenComposerOverlay(
    defaultKbLangCode: String = "en",
    onDismiss: () -> Unit,
    onSendText: (String) -> Unit,
    onSendSticker: (PhaseSyncSticker) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    var showSplitKb by remember { mutableStateOf(true) }
    var kbLang by remember(defaultKbLangCode) {
        mutableStateOf(if (defaultKbLangCode == "ar") CustomKbLang.AR else CustomKbLang.EN)
    }
    var kbShift by remember { mutableStateOf(false) }
    val quickPhrases = listOf("Whoa", "Pause?", "Haha", "Wait", "10/10")
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(showSplitKb) {
        if (showSplitKb) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    val glassPanelFill = remember {
        Brush.verticalGradient(
            listOf(Color(0x9A14141A), Color(0x780A0A0E))
        )
    }
    val glassSpecularBorder = remember {
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.08f))
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.08f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .then(if (!showSplitKb) Modifier.imePadding() else Modifier),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. FLOATING TRANSPARENT PREVIEW & COMPOSER BAR DIRECTLY ABOVE SPLIT WINGS
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(glassPanelFill)
                    .border(1.dp, glassSpecularBorder, RoundedCornerShape(18.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                    color = Color.White.copy(alpha = 0.09f),
                                    shape = CircleShape,
                                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.18f)),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { onSendSticker(stk) }
                                ) {
                                    Text(
                                        text = stk.glyph,
                                        fontSize = 15.sp,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            items(quickPhrases) { phrase ->
                                Surface(
                                    color = Color.White.copy(alpha = 0.09f),
                                    shape = CircleShape,
                                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.18f)),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { onSendText(phrase) }
                                ) {
                                    Text(
                                        text = phrase,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFF5F4F0),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { showSplitKb = !showSplitKb },
                                modifier = Modifier
                                    .tvFocusHalo(CircleShape)
                                    .testTag("fs_os_keyboard_toggle")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Keyboard,
                                    contentDescription = stringResource(R.string.cd_os_keyboard),
                                    tint = if (showSplitKb) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.tvFocusHalo(CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.cd_close_reply),
                                    tint = Color.White.copy(alpha = 0.9f),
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
                        if (showSplitKb) {
                            // Non-focusable frosted preview prevents Android OEM IME from opening over split wings
                            Surface(
                                color = Color(0x52060609),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("fullscreen_popup_chat_input")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = if (draft.isEmpty()) {
                                            stringResource(R.string.fs_write_placeholder)
                                        } else {
                                            "$draft│"
                                        },
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = if (draft.isEmpty()) {
                                                Color.White.copy(alpha = 0.56f)
                                            } else {
                                                Color(0xFFF7F6F3)
                                            },
                                            fontWeight = FontWeight.Medium
                                        ),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = draft,
                                onValueChange = { draft = it.take(500) },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.fs_write_placeholder),
                                        color = Color.White.copy(alpha = 0.56f)
                                    )
                                },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = Color(0xFFF7F6F3),
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 2,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = { if (draft.isNotBlank()) onSendText(draft) }
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color.White.copy(alpha = 0.42f),
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                                    focusedContainerColor = Color(0x52060609),
                                    unfocusedContainerColor = Color(0x52060609)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("fullscreen_popup_chat_input")
                            )
                        }
                        Surface(
                            color = if (draft.isNotBlank()) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.14f),
                            shape = CircleShape,
                            modifier = Modifier
                                .size(48.dp)
                                .tvFocusHalo(CircleShape)
                        ) {
                            IconButton(
                                onClick = { if (draft.isNotBlank()) onSendText(draft) },
                                enabled = draft.isNotBlank(),
                                modifier = Modifier.testTag("fullscreen_popup_chat_send")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Send,
                                    contentDescription = stringResource(R.string.cd_send_message),
                                    tint = if (draft.isNotBlank()) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        Color.White.copy(alpha = 0.65f)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // 2. TRANSPARENT SPLIT LEFT / RIGHT LIQUID-GLASS KEYBOARD WINGS (center open!)
            if (showSplitKb) {
                SplitLiquidGlassKeyboard(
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

private data class SplitRowSpec(
    val left: List<String>,
    val right: List<String>
)

@Composable
private fun SplitLiquidGlassKeyboard(
    lang: CustomKbLang,
    shift: Boolean,
    onToggleShift: () -> Unit,
    onChangeLang: (CustomKbLang) -> Unit,
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSend: () -> Unit
) {
    val rows = remember(lang) {
        when (lang) {
            CustomKbLang.EN -> listOf(
                SplitRowSpec(listOf("q", "w", "e", "r", "t"), listOf("y", "u", "i", "o", "p")),
                SplitRowSpec(listOf("a", "s", "d", "f", "g"), listOf("h", "j", "k", "l")),
                SplitRowSpec(listOf("⇧", "z", "x", "c"), listOf("v", "b", "n", "m", "⌫"))
            )
            CustomKbLang.AR -> listOf(
                SplitRowSpec(listOf("ض", "ص", "ث", "ق", "ف", "غ"), listOf("ع", "ه", "خ", "ح", "ج", "د")),
                SplitRowSpec(listOf("ش", "س", "ي", "ب", "ل", "ا"), listOf("ت", "ن", "م", "ك", "ط")),
                SplitRowSpec(listOf("ئ", "ء", "ؤ", "ر", "لا"), listOf("ى", "ة", "و", "ز", "ظ", "⌫"))
            )
            CustomKbLang.NUM -> listOf(
                SplitRowSpec(listOf("1", "2", "3", "4", "5"), listOf("6", "7", "8", "9", "0")),
                SplitRowSpec(listOf("-", "/", ":", ";", "("), listOf(")", "$", "&", "@", "\"")),
                SplitRowSpec(listOf(".", ",", "?", "!", "'"), listOf("[", "]", "{", "}", "⌫"))
            )
        }
    }

    val wingFill = remember {
        Brush.verticalGradient(listOf(Color(0x6E121218), Color(0x4E0A0A0E)))
    }
    val wingBorder = remember {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.08f)))
    }

    val renderKey: @Composable (String, Modifier) -> Unit = { token, mod ->
        when (token) {
            "⇧" -> SplitKbKey(
                label = "⇧",
                modifier = mod,
                active = shift,
                isFunction = true,
                onClick = onToggleShift
            )
            "⌫" -> SplitKbKey(
                label = "⌫",
                modifier = mod,
                isFunction = true,
                onClick = onBackspace
            )
            else -> {
                val out = if (lang == CustomKbLang.EN && shift) token.uppercase() else token
                SplitKbKey(
                    label = out,
                    modifier = mod,
                    onClick = { onKey(out) }
                )
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val gapWidth = if (maxWidth >= 560.dp) (maxWidth * 0.16f).coerceIn(48.dp, 180.dp) else 14.dp
        val wingMaxWidth = if (maxWidth >= 560.dp) 320.dp else 260.dp

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            // LEFT WING
            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = wingMaxWidth)
                    .clip(RoundedCornerShape(16.dp))
                    .background(wingFill)
                    .border(1.dp, wingBorder, RoundedCornerShape(16.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                rows.forEach { rowSpec ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        rowSpec.left.forEach { token ->
                            val w = if (token == "⇧") 1.25f else 1f
                            renderKey(token, Modifier.weight(w))
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    when (lang) {
                        CustomKbLang.EN -> {
                            SplitKbKey("AR", Modifier.weight(1f), isFunction = true) { onChangeLang(CustomKbLang.AR) }
                            SplitKbKey("123", Modifier.weight(1f), isFunction = true) { onChangeLang(CustomKbLang.NUM) }
                        }
                        CustomKbLang.AR -> {
                            SplitKbKey("EN", Modifier.weight(1f), isFunction = true) { onChangeLang(CustomKbLang.EN) }
                            SplitKbKey("123", Modifier.weight(1f), isFunction = true) { onChangeLang(CustomKbLang.NUM) }
                        }
                        CustomKbLang.NUM -> {
                            SplitKbKey("EN", Modifier.weight(1f), isFunction = true) { onChangeLang(CustomKbLang.EN) }
                            SplitKbKey("AR", Modifier.weight(1f), isFunction = true) { onChangeLang(CustomKbLang.AR) }
                        }
                    }
                    SplitKbKey(
                        label = stringResource(R.string.fs_space),
                        modifier = Modifier.weight(2.2f),
                        isFunction = true,
                        onClick = { onKey(" ") }
                    )
                }
            }

            Spacer(modifier = Modifier.width(gapWidth))

            // RIGHT WING
            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = wingMaxWidth)
                    .clip(RoundedCornerShape(16.dp))
                    .background(wingFill)
                    .border(1.dp, wingBorder, RoundedCornerShape(16.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                rows.forEach { rowSpec ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        rowSpec.right.forEach { token ->
                            val w = if (token == "⌫") 1.25f else 1f
                            renderKey(token, Modifier.weight(w))
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SplitKbKey(
                        label = stringResource(R.string.fs_space),
                        modifier = Modifier.weight(1.8f),
                        isFunction = true,
                        onClick = { onKey(" ") }
                    )
                    SplitKbKey(
                        label = stringResource(R.string.fs_clear),
                        modifier = Modifier.weight(1.1f),
                        isFunction = true,
                        onClick = onClear
                    )
                    SplitKbKey(
                        label = stringResource(R.string.fs_send),
                        modifier = Modifier.weight(1.5f),
                        isPrimary = true,
                        onClick = onSend
                    )
                }
            }
        }
    }
}

@Composable
private fun SplitKbKey(
    label: String,
    modifier: Modifier = Modifier,
    isFunction: Boolean = false,
    active: Boolean = false,
    isPrimary: Boolean = false,
    onClick: () -> Unit
) {
    val bg = when {
        isPrimary -> MaterialTheme.colorScheme.primary.copy(alpha = 0.94f)
        active -> Color(0xDDF4F3EF)
        isFunction -> Color.White.copy(alpha = 0.08f)
        else -> Color.White.copy(alpha = 0.16f)
    }
    val fg = when {
        active -> Color(0xFF101014)
        isPrimary -> MaterialTheme.colorScheme.onPrimary
        isFunction -> Color(0xFFE0DFDA)
        else -> Color(0xFFFAF9F6)
    }
    val shadow = remember {
        Shadow(
            color = Color.Black.copy(alpha = 0.7f),
            offset = Offset(0f, 1f),
            blurRadius = 3f
        )
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(
            0.75.dp,
            if (isPrimary) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.16f)
        ),
        modifier = modifier
            .height(40.dp)
            .tvFocusHalo(RoundedCornerShape(9.dp))
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp)) {
            Text(
                text = label,
                style = (if (isFunction || isPrimary) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall).copy(
                    shadow = if (active || isPrimary) null else shadow
                ),
                fontWeight = if (isPrimary) FontWeight.Bold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
        }
    }
}
