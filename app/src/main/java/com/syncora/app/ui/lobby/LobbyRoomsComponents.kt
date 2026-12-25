package com.syncora.app.ui.lobby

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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.syncora.app.R
import com.syncora.app.data.MediaSourceType
import com.syncora.app.data.WatchRoom
import com.syncora.app.ui.components.StatusPill
import com.syncora.app.ui.components.matteSurface
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.motion.cinemaPressScale
import com.syncora.app.ui.theme.DriftAmber
import com.syncora.app.ui.theme.LockEmerald
import com.syncora.app.ui.theme.MonoReadoutLarge
import com.syncora.app.ui.theme.MonoReadoutSmall
import kotlin.math.abs

@Composable
internal fun LobbyHeroJoinStrip(
    joinCode: String,
    busy: Boolean,
    inlineLayout: Boolean,
    tightPhone: Boolean,
    onJoinCodeChange: (String) -> Unit,
    onJoinSubmit: () -> Unit,
    onCreateRoomClick: () -> Unit = {}
) {
    val createPrimaryBtn: @Composable (Modifier) -> Unit = { mod ->
        Button(
            onClick = onCreateRoomClick,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 0.dp),
            modifier = mod
                .height(50.dp)
                .tvFocusHalo(CircleShape)
                .testTag("hero_create_room_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.create_room),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )
        }
    }

    val joinInput: @Composable (Modifier) -> Unit = { mod ->
        OutlinedTextField(
            value = joinCode,
            onValueChange = onJoinCodeChange,
            placeholder = {
                Text(
                    text = stringResource(R.string.room_code_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            textStyle = MonoReadoutLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                imeAction = ImeAction.Go
            ),
            keyboardActions = KeyboardActions(onGo = { onJoinSubmit() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
            ),
            shape = CircleShape,
            modifier = mod.testTag("join_room_code_input")
        )
    }

    val joinBtn: @Composable (Modifier) -> Unit = { mod ->
        val ready = joinCode.length == 6 && !busy
        Button(
            onClick = onJoinSubmit,
            enabled = ready,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            border = BorderStroke(
                1.dp,
                if (ready) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                else MaterialTheme.colorScheme.outlineVariant
            ),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
            modifier = mod
                .height(50.dp)
                .tvFocusHalo(CircleShape)
                .testTag("join_room_button")
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    text = stringResource(R.string.join_room),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }
        }
    }

    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .matteSurface(RoundedCornerShape(22.dp), elevated = true)
    ) {
        if (inlineLayout) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.lobby_hero_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.lobby_join_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    createPrimaryBtn(Modifier)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    joinInput(Modifier.width(184.dp))
                    joinBtn(Modifier)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.lobby_hero_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.lobby_join_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                createPrimaryBtn(Modifier.fillMaxWidth())
                if (tightPhone) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        joinInput(Modifier.fillMaxWidth())
                        joinBtn(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        joinInput(Modifier.weight(1f))
                        joinBtn(Modifier)
                    }
                }
            }
        }
    }
}

private fun cinemaFallbackBrush(seed: String): Brush {
    val palettes = listOf(
        listOf(Color(0xFF281619), Color(0xFF141824)),
        listOf(Color(0xFF1F162B), Color(0xFF121822)),
        listOf(Color(0xFF261A13), Color(0xFF11151E)),
        listOf(Color(0xFF142124), Color(0xFF181421))
    )
    val idx = abs(seed.hashCode()) % palettes.size
    return Brush.linearGradient(palettes[idx])
}

@Composable
internal fun FeaturedRoomBanner(
    room: WatchRoom,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbUrl = room.resolvedPosterUrl.ifBlank { null }
    val interaction = remember { MutableInteractionSource() }
    val ctaInteraction = remember { MutableInteractionSource() }
    val statusText = stringResource(if (room.playing) R.string.lobby_playing else R.string.lobby_paused)
    val statusColor = if (room.playing) LockEmerald else MaterialTheme.colorScheme.onSurfaceVariant
    val viewersLabel = if (room.memberUids.size == 1) {
        stringResource(R.string.lobby_viewers_one)
    } else {
        stringResource(R.string.lobby_viewers_many, room.memberUids.size)
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        modifier = modifier
            .fillMaxWidth()
            .height(212.dp)
            .cinemaPressScale(interaction, pressedScale = 0.985f)
            .tvFocusHalo(RoundedCornerShape(24.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
            .testTag("featured_room_banner")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (thumbUrl != null) {
                AsyncImage(
                    model = thumbUrl,
                    contentDescription = room.mediaTitle.ifBlank { room.title },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(cinemaFallbackBrush(room.roomCode))
                )
            }

            // Theatrical scrim for crisp title contrast
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x400E0F13),
                                Color(0xB80E0F13),
                                Color(0xF00E0F13)
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0x38FF5C3D),
                                Color.Transparent
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        label = statusText,
                        color = statusColor,
                        containerColor = Color(0xD90E0F13),
                        dotActive = room.playing
                    )
                    Surface(
                        color = Color(0xCC1F222C),
                        shape = CircleShape
                    ) {
                        Text(
                            text = room.roomCode,
                            style = MonoReadoutSmall,
                            color = DriftAmber,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = room.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFF5F2EC),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = onOpen,
                        interactionSource = ctaInteraction,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .cinemaPressScale(ctaInteraction)
                            .tvFocusHalo(CircleShape)
                            .testTag("featured_watch_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.lobby_watch_action),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = viewersLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xCCF5F2EC),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun RoomCard(
    room: WatchRoom,
    isHost: Boolean,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val thumbUrl = room.resolvedPosterUrl.ifBlank { null }
    val statusColor = if (room.playing) LockEmerald else MaterialTheme.colorScheme.onSurfaceVariant
    val statusText = stringResource(if (room.playing) R.string.lobby_playing else R.string.lobby_paused)
    val formatLabel = if (room.parsedMediaType == MediaSourceType.NONE) "" else room.parsedMediaType.wire

    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .cinemaPressScale(interaction, pressedScale = 0.98f)
            .matteSurface(shape = RoundedCornerShape(20.dp), elevated = false)
            .tvFocusHalo(shape = RoundedCornerShape(20.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
            .testTag("room_card_${room.roomCode}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(cinemaFallbackBrush(room.roomCode))
            ) {
                if (thumbUrl != null) {
                    AsyncImage(
                        model = thumbUrl,
                        contentDescription = room.mediaTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        if (room.mediaTitle.isNotBlank()) {
                            Text(
                                text = room.mediaTitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xCCF5F2EC),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f))
                            )
                        )
                )
                StatusPill(
                    label = statusText,
                    color = statusColor,
                    containerColor = Color(0xD90E0F13),
                    dotActive = room.playing,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = room.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("room_menu_${room.roomCode}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = stringResource(R.string.cd_more_options),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(if (isHost) R.string.cd_delete_room else R.string.cd_leave_room),
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isHost) Icons.Outlined.DeleteOutline else Icons.AutoMirrored.Outlined.ExitToApp,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRemove()
                                },
                                modifier = Modifier.testTag("remove_room_${room.roomCode}")
                            )
                        }
                    }
                }

                Text(
                    text = room.mediaTitle.ifBlank { stringResource(R.string.lobby_no_stream) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 10.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 12.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val viewersLabel = if (room.memberUids.size == 1) {
                        stringResource(R.string.lobby_viewers_one)
                    } else {
                        stringResource(R.string.lobby_viewers_many, room.memberUids.size)
                    }
                    val roleLabel = stringResource(if (isHost) R.string.lobby_host else R.string.lobby_guest)
                    Text(
                        text = "$viewersLabel · $roleLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        color = DriftAmber.copy(alpha = 0.14f),
                        shape = CircleShape
                    ) {
                        Text(
                            text = if (formatLabel.isNotBlank()) "${room.roomCode} · $formatLabel" else room.roomCode,
                            style = MonoReadoutSmall,
                            color = DriftAmber,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CreateRoomDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (title: String, mediaUrl: String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var mediaUrl by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        title = {
            Text(
                text = stringResource(R.string.create_room_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(80) },
                    label = { Text(stringResource(R.string.create_room_name_label)) },
                    placeholder = { Text(stringResource(R.string.create_room_name_hint)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_room_title_input")
                )
                OutlinedTextField(
                    value = mediaUrl,
                    onValueChange = { mediaUrl = it.take(1000) },
                    label = { Text(stringResource(R.string.create_room_url_label)) },
                    placeholder = {
                        Text(
                            stringResource(R.string.paste_link_hint),
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_room_url_input")
                )
                Text(
                    text = stringResource(R.string.create_room_helper),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(title, mediaUrl) },
                enabled = !busy,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .height(48.dp)
                    .tvFocusHalo(CircleShape)
                    .testTag("confirm_create_room_button")
            ) {
                Text(
                    text = stringResource(if (busy) R.string.create_room_busy else R.string.create_room_submit),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.height(48.dp)
            ) {
                Text(stringResource(R.string.action_cancel), style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}
