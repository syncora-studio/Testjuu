package com.example.ui.room

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Headset
import androidx.compose.material.icons.outlined.HeadsetOff
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.PersonAddAlt1
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.R
import com.example.data.MediaSourceType
import com.example.data.MediaUrlParser
import com.example.data.Participant
import com.example.data.QueueItem
import com.example.data.RoomMessage
import com.example.data.VoiceUiState
import com.example.data.formatTimecode
import androidx.compose.material.icons.outlined.SentimentSatisfiedAlt
import com.example.data.PhaseSyncSticker
import com.example.data.PhaseSyncStickers
import com.example.data.VoiceNotePlaybackState
import com.example.ui.components.StatusPill
import com.example.ui.components.StickerBubble
import com.example.ui.components.StickerPickerStrip
import com.example.ui.components.VoiceLevelMeter
import com.example.ui.components.VoiceNoteBubble
import com.example.ui.components.VoiceRecordingBar
import com.example.ui.components.liquidGlass
import com.example.ui.components.tvFocusHalo
import com.example.ui.theme.DiscordGreen
import com.example.ui.theme.DriftAmber
import com.example.ui.theme.MonoMicroLabel
import com.example.ui.theme.MonoReadoutSmall
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun VoiceStatusBar(
    voiceState: VoiceUiState,
    voiceCount: Int,
    isDucking: Boolean,
    onOpenVoiceTab: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleDeafen: () -> Unit,
    onLeaveVoice: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!voiceState.connected && voiceCount <= 0) return

    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .liquidGlass(shape = RoundedCornerShape(14.dp), elevated = true)
    ) {
        if (voiceState.connected) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .tvFocusHalo(RoundedCornerShape(10.dp), DiscordGreen)
                        .clickable(onClick = onOpenVoiceTab)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .background(DiscordGreen, CircleShape)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.voice_connected_bar),
                            style = MaterialTheme.typography.labelLarge,
                            color = DiscordGreen,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = voiceState.statusText,
                            style = MonoMicroLabel,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isDucking) {
                        StatusPill(
                            label = stringResource(R.string.audio_ducking),
                            color = DriftAmber,
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            dotActive = true
                        )
                    }
                }

                IconButton(
                    onClick = onToggleMute,
                    modifier = Modifier
                        .tvFocusHalo(CircleShape)
                        .testTag("dock_mute_button")
                ) {
                    Icon(
                        imageVector = if (voiceState.micMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                        contentDescription = stringResource(R.string.cd_toggle_mute),
                        tint = if (voiceState.micMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onToggleDeafen,
                    modifier = Modifier
                        .tvFocusHalo(CircleShape)
                        .testTag("dock_deafen_button")
                ) {
                    Icon(
                        imageVector = if (voiceState.deafened) Icons.Outlined.HeadsetOff else Icons.Outlined.Headset,
                        contentDescription = stringResource(R.string.cd_toggle_deafen),
                        tint = if (voiceState.deafened) DriftAmber else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onLeaveVoice,
                    modifier = Modifier
                        .tvFocusHalo(CircleShape, MaterialTheme.colorScheme.error)
                        .testTag("dock_leave_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CallEnd,
                        contentDescription = stringResource(R.string.cd_leave_voice),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .tvFocusHalo(RoundedCornerShape(14.dp), DiscordGreen)
                    .clickable(onClick = onOpenVoiceTab)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(DiscordGreen, CircleShape)
                )
                Text(
                    text = "${stringResource(R.string.voice_channel_active)} ($voiceCount)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = stringResource(R.string.room_tab_voice),
                    style = MonoMicroLabel,
                    color = DiscordGreen
                )
            }
        }
    }
}

@Composable
fun ChatPanel(
    messages: List<RoomMessage>,
    currentUserId: String,
    currentVideoPositionMs: Long,
    isRecordingVoice: Boolean = false,
    recordElapsedMs: Long = 0L,
    voicePlayback: VoiceNotePlaybackState = VoiceNotePlaybackState(),
    onSendMessage: (text: String, attachTimestamp: Boolean) -> Unit,
    onSendSticker: (PhaseSyncSticker) -> Unit = {},
    onStartRecordVoice: () -> Unit = {},
    onStopSendVoice: () -> Unit = {},
    onCancelRecordVoice: () -> Unit = {},
    onTogglePlayVoice: (RoomMessage) -> Unit = {},
    onJumpToPosition: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf("") }
    var attachTs by remember { mutableStateOf(false) }
    var showStickers by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.US) }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartRecordVoice()
    }
    val startVoiceWithPerm = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) onStartRecordVoice() else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    LaunchedEffect(messages.lastOrNull()?.id, messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.chat_empty),
                            style = MonoMicroLabel,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            items(messages, key = { it.id.ifBlank { it.hashCode().toString() } }) { msg ->
                if (msg.kind == "SYSTEM") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                MaterialTheme.shapes.extraSmall
                            )
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                                MaterialTheme.shapes.extraSmall
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SYS // ${msg.text}",
                            style = MonoMicroLabel,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        msg.createdAt?.toDate()?.let { date ->
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = timeFormatter.format(date),
                                style = MonoMicroLabel,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    val isSelf = msg.senderUid == currentUserId
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(
                                shape = RoundedCornerShape(16.dp),
                                elevated = isSelf
                            )
                            .padding(horizontal = 13.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .background(
                                            if (isSelf) MaterialTheme.colorScheme.primary else DiscordGreen,
                                            CircleShape
                                        )
                                )
                                Text(
                                    text = if (isSelf) {
                                        "${stringResource(R.string.chat_you)} · ${msg.senderName}"
                                    } else {
                                        msg.senderName
                                    },
                                    style = MonoMicroLabel,
                                    color = if (isSelf) MaterialTheme.colorScheme.primary else DiscordGreen,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            msg.createdAt?.toDate()?.let { date ->
                                Text(
                                    text = timeFormatter.format(date),
                                    style = MonoMicroLabel,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        val sticker = if (msg.kind == "STICKER") PhaseSyncStickers.find(msg.stickerId) else null
                        when {
                            sticker != null -> {
                                StickerBubble(sticker = sticker, modifier = Modifier.padding(vertical = 2.dp))
                            }
                            msg.kind == "VOICE" && msg.audioData.isNotBlank() -> {
                                val isThisPlaying = voicePlayback.playingMessageId == msg.id && voicePlayback.isPlaying
                                VoiceNoteBubble(
                                    durationMs = msg.audioDurationMs,
                                    isPlaying = isThisPlaying,
                                    progress = if (isThisPlaying) voicePlayback.progress else 0f,
                                    onTogglePlay = { onTogglePlayVoice(msg) },
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                            else -> {
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        if (msg.hasTimestamp) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = MaterialTheme.shapes.extraSmall,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable { onJumpToPosition(msg.videoPositionMs) }
                                    .padding(top = 2.dp)
                                    .testTag("chat_timestamp_chip_${msg.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Schedule,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.chat_jump, formatTimecode(msg.videoPositionMs)),
                                        style = MonoMicroLabel,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (showStickers) {
            StickerPickerStrip(
                onSelect = { sticker ->
                    onSendSticker(sticker)
                    showStickers = false
                }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        // Composer bar (or active voice recording bar) — Frosted Liquid Glass pill
        if (isRecordingVoice) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                VoiceRecordingBar(
                    elapsedMs = recordElapsedMs,
                    onCancel = onCancelRecordVoice,
                    onSend = onStopSendVoice
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .liquidGlass(shape = RoundedCornerShape(26.dp), elevated = true)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = { showStickers = !showStickers },
                    modifier = Modifier
                        .tvFocusHalo(CircleShape)
                        .testTag("sticker_picker_toggle")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SentimentSatisfiedAlt,
                        contentDescription = stringResource(R.string.cd_stickers),
                        tint = if (showStickers) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = { attachTs = !attachTs },
                    modifier = Modifier
                        .tvFocusHalo(CircleShape)
                        .testTag("attach_timestamp_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Schedule,
                        contentDescription = stringResource(R.string.cd_attach_timestamp),
                        tint = if (attachTs) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(500) },
                    placeholder = {
                        Text(
                            text = if (attachTs) {
                                stringResource(R.string.chat_placeholder_ts, formatTimecode(currentVideoPositionMs))
                            } else {
                                stringResource(R.string.chat_placeholder)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (draft.isNotBlank()) {
                                onSendMessage(draft, attachTs)
                                draft = ""
                                attachTs = false
                            }
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                        unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.55f),
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.40f)
                    ),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input")
                )

                if (draft.isBlank()) {
                    IconButton(
                        onClick = startVoiceWithPerm,
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("chat_voice_record_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Mic,
                            contentDescription = stringResource(R.string.cd_record_voice),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else {
                    IconButton(
                        onClick = {
                            onSendMessage(draft, attachTs)
                            draft = ""
                            attachTs = false
                        },
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("chat_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Send,
                            contentDescription = stringResource(R.string.cd_send_message),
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
fun VoiceIntercomPanel(
    voiceState: VoiceUiState,
    participants: List<Participant>,
    currentUserId: String,
    onJoinVoice: () -> Unit,
    onLeaveVoice: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleDeafen: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onReconnectVoice: (() -> Unit)? = null,
    friendUids: Set<String> = emptySet(),
    onAddFriend: ((Participant) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var micPermissionDenied by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        micPermissionDenied = !granted
        if (granted) onJoinVoice()
    }

    val startVoiceWithPermission = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            micPermissionDenied = false
            onJoinVoice()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Intercom control rack (Liquid Glass + Discord Voice Channel)
        item {
            Surface(
                color = Color.Transparent,
                shape = MaterialTheme.shapes.medium,
                border = if (voiceState.connected) {
                    BorderStroke(1.2.dp, DiscordGreen.copy(alpha = 0.65f))
                } else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(shape = MaterialTheme.shapes.medium, elevated = true)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.voice_header),
                                style = MonoMicroLabel,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            StatusPill(
                                label = voiceState.statusText,
                                color = if (voiceState.connected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                containerColor = if (voiceState.connected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                dotActive = voiceState.connected
                            )
                        }

                        VoiceLevelMeter(
                            level = voiceState.localLevel,
                            active = voiceState.connected,
                            muted = voiceState.micMuted,
                            modifier = Modifier
                                .width(76.dp)
                                .height(26.dp)
                        )
                    }

                    if (micPermissionDenied) {
                        Text(
                            text = stringResource(R.string.mic_permission_rationale),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    voiceState.errorMessage?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    if (!voiceState.connected) {
                        Button(
                            onClick = startVoiceWithPermission,
                            shape = MaterialTheme.shapes.small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("join_voice_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Call,
                                contentDescription = stringResource(R.string.cd_join_voice),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.voice_open_channel),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = onToggleMute,
                                shape = MaterialTheme.shapes.small,
                                contentPadding = PaddingValues(0.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (voiceState.micMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("toggle_mute_button")
                            ) {
                                Icon(
                                    imageVector = if (voiceState.micMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                                    contentDescription = stringResource(R.string.cd_toggle_mute),
                                    tint = if (voiceState.micMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            OutlinedButton(
                                onClick = onToggleDeafen,
                                shape = MaterialTheme.shapes.small,
                                contentPadding = PaddingValues(0.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (voiceState.deafened) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("toggle_deafen_button")
                            ) {
                                Icon(
                                    imageVector = if (voiceState.deafened) Icons.Outlined.HeadsetOff else Icons.Outlined.Headset,
                                    contentDescription = stringResource(R.string.cd_toggle_deafen),
                                    tint = if (voiceState.deafened) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            OutlinedButton(
                                onClick = onToggleSpeaker,
                                shape = MaterialTheme.shapes.small,
                                contentPadding = PaddingValues(0.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (voiceState.speakerOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("toggle_speaker_button")
                            ) {
                                Icon(
                                    imageVector = if (voiceState.speakerOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff,
                                    contentDescription = stringResource(R.string.cd_toggle_speaker),
                                    tint = if (voiceState.speakerOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Button(
                                onClick = onLeaveVoice,
                                shape = MaterialTheme.shapes.small,
                                contentPadding = PaddingValues(0.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("leave_voice_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CallEnd,
                                    contentDescription = stringResource(R.string.cd_leave_voice),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (onReconnectVoice != null && (voiceState.errorMessage != null || voiceState.connectedPeerUids.isEmpty())) {
                            OutlinedButton(
                                onClick = onReconnectVoice,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("reconnect_voice_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.voice_reconnect),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = stringResource(R.string.voice_participants, participants.size),
                style = MonoMicroLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        items(participants, key = { it.userId.ifBlank { it.id } }) { peer ->
            val isSelf = peer.userId == currentUserId
            val isSpeaking = if (isSelf) voiceState.localSpeaking else peer.speaking
            val inVoice = if (isSelf) voiceState.connected else peer.inVoice
            val muted = if (isSelf) voiceState.micMuted else peer.micMuted
            val deafened = if (isSelf) voiceState.deafened else peer.deafened

            Surface(
                color = Color.Transparent,
                shape = RoundedCornerShape(14.dp),
                border = if (isSpeaking && inVoice) {
                    BorderStroke(1.5.dp, DiscordGreen)
                } else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(shape = RoundedCornerShape(14.dp), elevated = false)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val ringColor = when {
                        isSpeaking && inVoice -> DiscordGreen
                        inVoice -> DiscordGreen.copy(alpha = 0.45f)
                        else -> MaterialTheme.colorScheme.outline
                    }
                    if (peer.photoUrl.isNotBlank()) {
                        AsyncImage(
                            model = peer.photoUrl,
                            contentDescription = peer.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .border(
                                    if (isSpeaking && inVoice) 2.5.dp else 1.5.dp,
                                    ringColor,
                                    CircleShape
                                )
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                                .border(
                                    if (isSpeaking && inVoice) 2.5.dp else 1.5.dp,
                                    ringColor,
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = peer.displayName.take(1).uppercase(),
                                style = MonoReadoutSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isSelf) "${peer.displayName} (${stringResource(R.string.chat_you)})" else peer.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(
                                when {
                                    !inVoice -> R.string.voice_text_only
                                    muted -> R.string.voice_muted
                                    isSpeaking -> R.string.voice_speaking
                                    else -> R.string.voice_open
                                }
                            ),
                            style = MonoMicroLabel,
                            color = when {
                                !inVoice -> MaterialTheme.colorScheme.onSurfaceVariant
                                muted -> MaterialTheme.colorScheme.error
                                isSpeaking -> DiscordGreen
                                else -> MaterialTheme.colorScheme.primary
                            }
                        )
                    }

                    if (inVoice) {
                        if (deafened) {
                            Icon(
                                imageVector = Icons.Outlined.HeadsetOff,
                                contentDescription = "Deafened",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Icon(
                            imageVector = if (muted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                            contentDescription = if (muted) "Muted" else "Unmuted",
                            tint = if (muted) MaterialTheme.colorScheme.error else DiscordGreen,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (!isSelf && onAddFriend != null && peer.userId.isNotBlank()) {
                        val isFriend = peer.userId in friendUids
                        IconButton(
                            onClick = { if (!isFriend) onAddFriend(peer) },
                            enabled = !isFriend,
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("add_friend_${peer.userId}")
                        ) {
                            Icon(
                                imageVector = if (isFriend) Icons.Outlined.Check else Icons.Outlined.PersonAddAlt1,
                                contentDescription = stringResource(
                                    if (isFriend) R.string.friends_already_added else R.string.friends_add_cta
                                ),
                                tint = if (isFriend) DiscordGreen else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QueuePanel(
    queue: List<QueueItem>,
    onOpenAddSheet: () -> Unit,
    onPlayNow: (QueueItem) -> Unit,
    onRemove: (QueueItem) -> Unit,
    canRemove: (QueueItem) -> Boolean = { true },
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OutlinedButton(
                onClick = onOpenAddSheet,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("queue_add_link_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlaylistAdd,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.queue_add_link),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (queue.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.queue_empty),
                        style = MonoMicroLabel,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(queue, key = { it.id }) { item ->
            val thumb = item.resolvedPosterUrl.ifBlank { null }
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 64.dp, height = 42.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest, MaterialTheme.shapes.extraSmall),
                        contentAlignment = Alignment.Center
                    ) {
                        if (thumb != null) {
                            AsyncImage(
                                model = thumb,
                                contentDescription = item.mediaTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(MaterialTheme.shapes.extraSmall)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Link,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.mediaTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${item.mediaType} · ${item.addedByName}",
                            style = MonoMicroLabel,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = { onPlayNow(item) },
                        modifier = Modifier.testTag("queue_play_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = stringResource(R.string.queue_play_cd),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (canRemove(item)) {
                        IconButton(
                            onClick = { onRemove(item) },
                            modifier = Modifier.testTag("queue_remove_${item.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.queue_remove_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoadMediaBottomSheet(
    onDismiss: () -> Unit,
    onLoadNow: (url: String, title: String) -> Unit,
    onAddToQueue: (url: String, title: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var urlInput by remember { mutableStateOf("") }
    var titleInput by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.load_sheet_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.load_sheet_sub),
                style = MonoMicroLabel,
                color = MaterialTheme.colorScheme.primary
            )

            OutlinedTextField(
                value = urlInput,
                onValueChange = {
                    urlInput = it.take(1000)
                    localError = null
                },
                label = { Text(stringResource(R.string.load_sheet_url_label)) },
                placeholder = { Text(stringResource(R.string.paste_link_hint), style = MonoReadoutSmall) },
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("media_url_input")
            )

            OutlinedTextField(
                value = titleInput,
                onValueChange = { titleInput = it.take(120) },
                label = { Text(stringResource(R.string.load_sheet_title_label)) },
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("media_title_input")
            )

            localError?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        MediaUrlParser.parse(urlInput, titleInput)
                            .onSuccess {
                                onAddToQueue(urlInput, titleInput)
                                onDismiss()
                            }
                            .onFailure { localError = it.message }
                    },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("media_queue_button")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.load_sheet_queue), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }

                Button(
                    onClick = {
                        MediaUrlParser.parse(urlInput, titleInput)
                            .onSuccess {
                                onLoadNow(urlInput, titleInput)
                                onDismiss()
                            }
                            .onFailure { localError = it.message }
                    },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("media_load_now_button")
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.load_sheet_load_now),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = stringResource(R.string.load_sheet_presets),
                style = MonoMicroLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MediaUrlParser.quickPresets.forEach { preset ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onLoadNow(preset.url, preset.title)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = preset.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = preset.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                label = preset.type.wire,
                                color = MaterialTheme.colorScheme.primary,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                dotActive = false
                            )
                        }
                    }
                }
            }
        }
    }
}
