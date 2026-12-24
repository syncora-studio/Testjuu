package com.syncora.app.ui.room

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
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SentimentSatisfiedAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.syncora.app.R
import com.syncora.app.data.PhaseSyncSticker
import com.syncora.app.data.PhaseSyncStickers
import com.syncora.app.data.RoomMessage
import com.syncora.app.data.VoiceNotePlaybackState
import com.syncora.app.data.formatTimecode
import com.syncora.app.ui.components.StickerBubble
import com.syncora.app.ui.components.StickerPickerStrip
import com.syncora.app.ui.components.VoiceNoteBubble
import com.syncora.app.ui.components.VoiceRecordingBar
import com.syncora.app.ui.components.liquidGlass
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.theme.DiscordGreen
import com.syncora.app.ui.theme.MonoMicroLabel
import java.text.SimpleDateFormat
import java.util.Locale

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
                            .liquidGlass(shape = RoundedCornerShape(16.dp), elevated = isSelf)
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
