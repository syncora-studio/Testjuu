package com.syncora.app.ui.room

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SentimentSatisfiedAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.syncora.app.R
import com.syncora.app.data.MessageReaction
import com.syncora.app.data.PhaseSyncSticker
import com.syncora.app.data.PhaseSyncStickers
import com.syncora.app.data.RoomMessage
import com.syncora.app.data.VoiceNotePlaybackState
import com.syncora.app.data.formatTimecode
import com.syncora.app.ui.components.StickerBubble
import com.syncora.app.ui.components.StickerPickerStrip
import com.syncora.app.ui.components.VoiceNoteBubble
import com.syncora.app.ui.components.VoiceRecordingBar
import com.syncora.app.ui.components.copyTextToClipboard
import com.syncora.app.ui.components.liquidGlass
import com.syncora.app.ui.components.matteSurface
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.theme.LockEmerald
import com.syncora.app.ui.theme.MonoMicroLabel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

private val QUICK_REACTION_EMOJIS = listOf("❤️", "😂", "🔥", "👏", "😮", "👍")
private const val GROUP_WINDOW_MS = 180_000L

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatPanel(
    messages: List<RoomMessage>,
    currentUserId: String,
    currentVideoPositionMs: Long,
    messageReactions: Map<String, List<MessageReaction>> = emptyMap(),
    isHost: Boolean = false,
    isTv: Boolean = false,
    isRecordingVoice: Boolean = false,
    recordElapsedMs: Long = 0L,
    voicePlayback: VoiceNotePlaybackState = VoiceNotePlaybackState(),
    onSendMessage: (text: String, attachTimestamp: Boolean, replyTo: RoomMessage?) -> Unit,
    onSendSticker: (PhaseSyncSticker) -> Unit = {},
    onToggleReaction: (messageId: String, emoji: String) -> Unit = { _, _ -> },
    onDeleteMessage: (RoomMessage) -> Unit = {},
    onPinAsMoment: (RoomMessage) -> Unit = {},
    onStartRecordVoice: () -> Unit = {},
    onStopSendVoice: () -> Unit = {},
    onCancelRecordVoice: () -> Unit = {},
    onTogglePlayVoice: (RoomMessage) -> Unit = {},
    onJumpToPosition: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf("") }
    var attachTs by remember { mutableStateOf(false) }
    var showStickers by remember { mutableStateOf(false) }
    var replyTarget by remember { mutableStateOf<RoomMessage?>(null) }
    var actionMessage by remember { mutableStateOf<RoomMessage?>(null) }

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

    val isNearBottom by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            if (total == 0) true
            else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= total - 2
            }
        }
    }

    LaunchedEffect(messages.lastOrNull()?.id, messages.size) {
        if (messages.isNotEmpty() && isNearBottom) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.chat_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                itemsIndexed(
                    items = messages,
                    key = { index, msg -> msg.id.ifBlank { "${msg.senderUid}_$index" } }
                ) { index, msg ->
                    if (msg.kind == "SYSTEM") {
                        val cleanText = msg.text.removePrefix("SYS // ").trim()
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                                shape = CircleShape
                            ) {
                                Text(
                                    text = cleanText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }
                    } else {
                        val prev = messages.getOrNull(index - 1)
                        val next = messages.getOrNull(index + 1)
                        val prevTime = prev?.createdAt?.toDate()?.time ?: 0L
                        val curTime = msg.createdAt?.toDate()?.time ?: 0L
                        val nextTime = next?.createdAt?.toDate()?.time ?: 0L

                        val isFirstInGroup = prev == null ||
                            prev.kind == "SYSTEM" ||
                            prev.senderUid != msg.senderUid ||
                            (curTime > 0 && prevTime > 0 && (curTime - prevTime) > GROUP_WINDOW_MS)
                        val isLastInGroup = next == null ||
                            next.kind == "SYSTEM" ||
                            next.senderUid != msg.senderUid ||
                            (nextTime > 0 && curTime > 0 && (nextTime - curTime) > GROUP_WINDOW_MS)

                        val isSelf = msg.senderUid == currentUserId
                        val reactions = messageReactions[msg.id].orEmpty()
                        val groupedReactions = remember(reactions) {
                            reactions.groupBy { it.emoji }
                                .entries
                                .sortedByDescending { it.value.size }
                        }

                        val bubbleShape = RoundedCornerShape(
                            topStart = if (!isSelf && !isFirstInGroup) 6.dp else 18.dp,
                            topEnd = if (isSelf && !isFirstInGroup) 6.dp else 18.dp,
                            bottomStart = if (!isSelf && !isLastInGroup) 6.dp else 18.dp,
                            bottomEnd = if (isSelf && !isLastInGroup) 6.dp else 18.dp
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = if (isFirstInGroup) 7.dp else 1.dp),
                            horizontalAlignment = if (isSelf) Alignment.End else Alignment.Start
                        ) {
                            if (isFirstInGroup && !isSelf) {
                                Text(
                                    text = msg.senderName,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = LockEmerald,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 10.dp, bottom = 2.dp)
                                )
                            }

                            Surface(
                                color = if (isSelf) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                else Color.Transparent,
                                shape = bubbleShape,
                                modifier = Modifier
                                    .widthIn(max = if (isTv) 440.dp else 300.dp)
                                    .then(
                                        if (isSelf) Modifier
                                        else Modifier.matteSurface(bubbleShape, elevated = false)
                                    )
                                    .clip(bubbleShape)
                                    .then(
                                        if (!isTv && msg.id.isNotBlank()) {
                                            Modifier.combinedClickable(
                                                onClick = { },
                                                onLongClick = { actionMessage = msg }
                                            )
                                        } else Modifier
                                    )
                                    .testTag("chat_bubble_${msg.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(
                                        horizontal = if (isTv) 16.dp else 13.dp,
                                        vertical = if (isTv) 11.dp else 8.dp
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    // Quoted reply preview
                                    if (msg.replyToText.isNotBlank()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.65f))
                                                .padding(horizontal = 8.dp, vertical = 5.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(2.5.dp)
                                                    .height(24.dp)
                                                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                                            )
                                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                                if (msg.replyToSender.isNotBlank()) {
                                                    Text(
                                                        text = msg.replyToSender,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Text(
                                                    text = msg.replyToText,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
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
                                                style = if (isTv) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (msg.hasTimestamp) {
                                            Surface(
                                                color = LockEmerald.copy(alpha = 0.14f),
                                                shape = CircleShape,
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .clip(CircleShape)
                                                    .clickable { onJumpToPosition(msg.videoPositionMs) }
                                                    .testTag("chat_timestamp_chip_${msg.id}")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.Schedule,
                                                        contentDescription = null,
                                                        tint = LockEmerald,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                    Text(
                                                        text = stringResource(R.string.chat_jump, formatTimecode(msg.videoPositionMs)),
                                                        style = MonoMicroLabel,
                                                        color = LockEmerald
                                                    )
                                                }
                                            }
                                        }
                                        if (isLastInGroup) {
                                            msg.createdAt?.toDate()?.let { date ->
                                                Text(
                                                    text = timeFormatter.format(date),
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Emoji reactions strip
                            if (groupedReactions.isNotEmpty()) {
                                FlowRow(
                                    modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    groupedReactions.forEach { (emoji, list) ->
                                        val mine = list.any { it.userId == currentUserId }
                                        Surface(
                                            color = if (mine) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            shape = CircleShape,
                                            border = if (mine) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                                            else null,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(CircleShape)
                                                .clickable(enabled = !isTv && msg.id.isNotBlank()) {
                                                    onToggleReaction(msg.id, emoji)
                                                }
                                                .testTag("reaction_chip_${msg.id}_$emoji")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Text(text = emoji, fontSize = 13.sp)
                                                if (list.size > 1) {
                                                    Text(
                                                        text = list.size.toString(),
                                                        style = MonoMicroLabel,
                                                        color = if (mine) MaterialTheme.colorScheme.primary
                                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Scroll-to-latest pill
            androidx.compose.animation.AnimatedVisibility(
                visible = !isNearBottom && messages.isNotEmpty(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .clickable {
                            scope.launch {
                                listState.animateScrollToItem(messages.lastIndex)
                            }
                        }
                        .testTag("chat_scroll_latest_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.chat_scroll_latest),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        if (isTv) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.tv_chat_on_phone),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
            return@Column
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

        // Reply-to preview bar
        AnimatedVisibility(visible = replyTarget != null) {
            val target = replyTarget
            if (target != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(28.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.chat_replying_to, target.senderName),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                        Text(
                            text = target.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { replyTarget = null },
                        modifier = Modifier.testTag("chat_cancel_reply_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.action_cancel),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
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
                verticalAlignment = Alignment.Bottom,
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
                        tint = if (attachTs) LockEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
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
                    singleLine = false,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                        unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.6f),
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.42f)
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
                            onSendMessage(draft, attachTs, replyTarget)
                            draft = ""
                            attachTs = false
                            replyTarget = null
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

    // Long-press message action sheet
    actionMessage?.let { msg ->
        val canDelete = msg.senderUid == currentUserId || isHost
        ModalBottomSheet(
            onDismissRequest = { actionMessage = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Quick emoji reactions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    QUICK_REACTION_EMOJIS.forEach { emoji ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    onToggleReaction(msg.id, emoji)
                                    actionMessage = null
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(text = emoji, fontSize = 22.sp)
                            }
                        }
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 4.dp)
                )

                ChatSheetActionRow(
                    icon = Icons.AutoMirrored.Outlined.Reply,
                    label = stringResource(R.string.chat_action_reply),
                    onClick = {
                        replyTarget = msg
                        actionMessage = null
                    }
                )
                if (msg.text.isNotBlank() && msg.kind == "CHAT") {
                    ChatSheetActionRow(
                        icon = Icons.Outlined.ContentCopy,
                        label = stringResource(R.string.explorer_copy),
                        onClick = {
                            copyTextToClipboard(context, "Syncora Message", msg.text)
                            actionMessage = null
                        }
                    )
                    ChatSheetActionRow(
                        icon = Icons.Outlined.BookmarkAdd,
                        label = stringResource(R.string.chat_action_pin_moment),
                        onClick = {
                            onPinAsMoment(msg)
                            actionMessage = null
                        }
                    )
                }
                if (canDelete) {
                    ChatSheetActionRow(
                        icon = Icons.Outlined.DeleteOutline,
                        label = stringResource(R.string.chat_action_delete),
                        tint = MaterialTheme.colorScheme.error,
                        onClick = {
                            onDeleteMessage(msg)
                            actionMessage = null
                        }
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ChatSheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint
        )
    }
}
