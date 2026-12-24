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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Headset
import androidx.compose.material.icons.outlined.HeadsetOff
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.PersonAddAlt1
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.syncora.app.R
import com.syncora.app.data.Participant
import com.syncora.app.data.VoiceUiState
import com.syncora.app.ui.components.StatusPill
import com.syncora.app.ui.components.VoiceLevelMeter
import com.syncora.app.ui.components.liquidGlass
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.theme.DiscordGreen
import com.syncora.app.ui.theme.DriftAmber
import com.syncora.app.ui.theme.MonoMicroLabel
import com.syncora.app.ui.theme.MonoReadoutSmall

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
                border = if (isSpeaking && inVoice) BorderStroke(1.5.dp, DiscordGreen) else null,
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
                                .border(if (isSpeaking && inVoice) 2.5.dp else 1.5.dp, ringColor, CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                                .border(if (isSpeaking && inVoice) 2.5.dp else 1.5.dp, ringColor, CircleShape),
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
