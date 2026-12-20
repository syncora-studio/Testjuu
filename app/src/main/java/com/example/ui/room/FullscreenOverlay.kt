package com.example.ui.room

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.example.ui.components.PlayerCommand
import com.example.ui.components.StatusPill
import com.example.ui.components.StickerBubble
import com.example.ui.components.StickerPickerStrip
import com.example.ui.components.VoiceNoteBubble
import com.example.ui.components.VoiceRecordingBar
import com.example.ui.theme.MonoMicroLabel
import kotlinx.coroutines.delay

private const val LIVE_MESSAGE_TTL_MS = 10_000L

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
    onOpenLoadSheet: () -> Unit
) {
    val context = LocalContext.current
    var showHud by remember { mutableStateOf(true) }
    var lastInteractMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showFullHistory by remember { mutableStateOf(false) }
    var showQuickComposerDialog by remember { mutableStateOf(false) }
    var showStickerTray by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Track local arrival time so every message fades smoothly ~10s after appearing
    val seenTimes = remember { mutableMapOf<String, Long>() }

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

    // Track message arrivals & tick auto-fade clock every 1s
    LaunchedEffect(messages.size) {
        val t = System.currentTimeMillis()
        messages.forEach { msg ->
            val key = msg.id.ifBlank { msg.hashCode().toString() }
            if (key !in seenTimes) seenTimes[key] = t
        }
        nowMs = t
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            val t = System.currentTimeMillis()
            nowMs = t
            if (showHud && !showQuickComposerDialog && !showStickerTray && !isRecordingVoice && t - lastInteractMs > 4500L) {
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
        // FULL-BLEED VIDEO — ZERO imePadding() so typing NEVER shrinks or disturbs playback!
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
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    showHud = !showHud
                    lastInteractMs = System.currentTimeMillis()
                }
        )

        // Subtle auto-hiding top cinematic HUD
        AnimatedVisibility(
            visible = showHud || showFullHistory,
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
                            listOf(Color.Black.copy(alpha = 0.82f), Color.Transparent)
                        )
                    )
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                        else -> MaterialTheme.colorScheme.primary
                    },
                    containerColor = Color.Black.copy(alpha = 0.65f),
                    dotActive = syncStatus != SyncLockStatus.STANDBY
                )

                IconButton(onClick = { lastInteractMs = System.currentTimeMillis(); onSeekRelative(-10_000L) }) {
                    Icon(Icons.Outlined.Replay10, contentDescription = stringResource(R.string.cd_rewind_10), tint = Color.White)
                }
                IconButton(onClick = { lastInteractMs = System.currentTimeMillis(); onTogglePlayPause() }) {
                    Icon(
                        imageVector = if (telemetry.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = stringResource(R.string.cd_play_pause),
                        tint = Color.White
                    )
                }
                IconButton(onClick = { lastInteractMs = System.currentTimeMillis(); onSeekRelative(10_000L) }) {
                    Icon(Icons.Outlined.Forward10, contentDescription = stringResource(R.string.cd_forward_10), tint = Color.White)
                }
                IconButton(onClick = { lastInteractMs = System.currentTimeMillis(); onForceSync() }) {
                    Icon(Icons.Outlined.Sync, contentDescription = stringResource(R.string.cd_sync_now), tint = MaterialTheme.colorScheme.secondary)
                }
                IconButton(
                    onClick = {
                        lastInteractMs = System.currentTimeMillis()
                        showFullHistory = !showFullHistory
                    }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = "Toggle full chat history",
                        tint = if (showFullHistory) MaterialTheme.colorScheme.primary else Color.White
                    )
                }
                IconButton(
                    onClick = {
                        lastInteractMs = System.currentTimeMillis()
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

        // AUTO-FADING LIVE STREAM MESSAGES (like a live broadcast — disappears cleanly after ~10s)
        AnimatedVisibility(
            visible = showOverlayChat && visibleMessages.isNotEmpty(),
            enter = fadeIn() + slideInVertically { it / 3 },
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 14.dp, bottom = 64.dp, end = 14.dp)
                .width(if (showFullHistory) 330.dp else 300.dp)
                .heightIn(max = if (showFullHistory) 280.dp else 210.dp)
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = if (showFullHistory) {
                    Modifier
                        .background(Color(0xB80E1015), RoundedCornerShape(14.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp)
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
                .padding(end = 14.dp, bottom = 62.dp)
                .width(320.dp)
        ) {
            Surface(
                color = Color(0xD9101219),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
            ) {
                StickerPickerStrip(
                    onSelect = {
                        onSendSticker(it)
                        showStickerTray = false
                        lastInteractMs = System.currentTimeMillis()
                    }
                )
            }
        }

        // Compact floating bottom action pill — opens POPUP composer so video NEVER resizes!
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isRecordingVoice) {
                VoiceRecordingBar(
                    elapsedMs = recordElapsedMs,
                    onCancel = onCancelRecordVoice,
                    onSend = onStopSendVoice,
                    compact = true,
                    modifier = Modifier.width(280.dp)
                )
            } else {
                Surface(
                    color = Color(0x9912141C),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    modifier = Modifier
                        .clickable {
                            showQuickComposerDialog = true
                            lastInteractMs = System.currentTimeMillis()
                        }
                        .testTag("fullscreen_quick_reply_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = stringResource(R.string.cd_quick_reply),
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Quick reply...",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                }

                Surface(
                    color = Color(0x9912141C),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    modifier = Modifier.size(48.dp)
                ) {
                    IconButton(
                        onClick = {
                            showStickerTray = !showStickerTray
                            lastInteractMs = System.currentTimeMillis()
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
                    color = Color(0x9912141C),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    modifier = Modifier.size(48.dp)
                ) {
                    IconButton(
                        onClick = {
                            lastInteractMs = System.currentTimeMillis()
                            startVoiceWithPerm()
                        },
                        modifier = Modifier.testTag("fullscreen_voice_note_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Mic,
                            contentDescription = stringResource(R.string.cd_record_voice),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Translucent Floating Popup Composer Dialog (keeps movie playing full-bleed behind it!)
        if (showQuickComposerDialog) {
            PopupQuickComposerDialog(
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
    if (msg.kind == "SYSTEM") {
        Surface(
            color = Color(0x881E224A),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                text = msg.text,
                style = MonoMicroLabel.copy(fontSize = 9.sp),
                color = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        return
    }

    val authorColor = if (isSelf) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
    Surface(
        color = Color(0x9E0D0F14),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isSelf) "You" else msg.senderName,
                    style = MonoMicroLabel.copy(fontSize = 9.5.sp),
                    color = authorColor,
                    fontWeight = FontWeight.Bold
                )
            }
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
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun PopupQuickComposerDialog(
    onDismiss: () -> Unit,
    onSendText: (String) -> Unit,
    onSendSticker: (PhaseSyncSticker) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val quickPhrases = listOf("Whoa!", "Pause please", "Haha", "Wait up", "10/10 scene", "Let's go")

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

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
                .background(Color.Black.copy(alpha = 0.28f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                color = Color(0xEC16181F),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .clickable(enabled = false) {}
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LIVE CHAT REPLY",
                            style = MonoMicroLabel,
                            color = MaterialTheme.colorScheme.primary
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close reply", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }

                    // One-tap quick phrases & reactions so mobile users can reply without even typing!
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(PhaseSyncStickers.all.take(6)) { stk ->
                            Surface(
                                color = Color.White.copy(alpha = 0.08f),
                                shape = CircleShape,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onSendSticker(stk) }
                            ) {
                                Text(
                                    text = stk.glyph,
                                    fontSize = 19.sp,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                        items(quickPhrases) { phrase ->
                            Surface(
                                color = Color.White.copy(alpha = 0.08f),
                                shape = CircleShape,
                                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onSendText(phrase) }
                            ) {
                                Text(
                                    text = phrase,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it.take(500) },
                            placeholder = { Text("Type a message...", color = Color.White.copy(alpha = 0.55f)) },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (draft.isNotBlank()) onSendText(draft)
                                }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                                focusedContainerColor = Color(0xAA0C0D12),
                                unfocusedContainerColor = Color(0x880C0D12)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(focusRequester)
                                .testTag("fullscreen_popup_chat_input")
                        )
                        Surface(
                            color = if (draft.isNotBlank()) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.12f),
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
                }
            }
        }
    }
}
