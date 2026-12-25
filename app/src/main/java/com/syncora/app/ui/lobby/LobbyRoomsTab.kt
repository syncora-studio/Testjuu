package com.syncora.app.ui.lobby

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.syncora.app.R
import com.syncora.app.data.UiState
import com.syncora.app.data.WatchRoom
import com.syncora.app.data.parseRoomInvite
import com.syncora.app.ui.components.matteSurface
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.motion.staggeredEntrance

@Composable
internal fun LobbyRoomsTab(
    roomsState: UiState<List<WatchRoom>>,
    currentUserId: String,
    joinCode: String,
    busy: Boolean,
    errorBanner: String?,
    useSideRail: Boolean,
    isInlineHero: Boolean,
    isTightPhone: Boolean,
    columnCount: Int,
    onJoinCodeChange: (String) -> Unit,
    onJoinSubmit: () -> Unit,
    onDismissError: () -> Unit,
    onShowCreateDialog: () -> Unit,
    onOpenRoom: (String) -> Unit,
    onRemoveRoom: (WatchRoom) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = if (useSideRail) 20.dp else 10.dp,
            bottom = 104.dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            LobbyHeroJoinStrip(
                joinCode = joinCode,
                busy = busy,
                inlineLayout = isInlineHero,
                tightPhone = isTightPhone,
                onJoinCodeChange = { input ->
                    val normalized = if (input.startsWith("http", ignoreCase = true)) {
                        parseRoomInvite(input)
                    } else {
                        input.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(6)
                    }
                    onJoinCodeChange(normalized)
                },
                onJoinSubmit = onJoinSubmit,
                onCreateRoomClick = onShowCreateDialog
            )
        }

        if (errorBanner != null) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = errorBanner,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissError) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.cd_dismiss_error),
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        val featuredRoom = (roomsState as? UiState.Success)?.data?.let { rooms ->
            rooms.firstOrNull { it.playing } ?: rooms.firstOrNull()
        }
        if (featuredRoom != null) {
            item(key = "featured_${featuredRoom.roomCode}") {
                FeaturedRoomBanner(
                    room = featuredRoom,
                    onOpen = { onOpenRoom(featuredRoom.roomCode) },
                    modifier = Modifier.staggeredEntrance(0)
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.lobby_your_rooms),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val count = (roomsState as? UiState.Success)?.data?.size ?: 0
                    Text(
                        text = stringResource(R.string.lobby_active_count, count),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        when (roomsState) {
            is UiState.Loading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.dp
                        )
                    }
                }
            }

            is UiState.Error -> {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                    ) {
                        Text(
                            text = roomsState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            is UiState.Success -> {
                if (roomsState.data.isEmpty()) {
                    item {
                        Surface(
                            color = Color.Transparent,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .matteSurface(shape = MaterialTheme.shapes.medium, elevated = false)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 36.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.ic_syncora_mark),
                                    contentDescription = null,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = stringResource(R.string.lobby_no_rooms_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.lobby_no_rooms_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = onShowCreateDialog,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .tvFocusHalo(CircleShape)
                                        .testTag("empty_create_room_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.create_room),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                } else if (columnCount > 1) {
                    val rows = roomsState.data.chunked(columnCount)
                    itemsIndexed(rows, key = { _, row -> row.joinToString("_") { it.roomCode } }) { rowIdx, rowRooms ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            rowRooms.forEachIndexed { colIdx, room ->
                                Box(modifier = Modifier.weight(1f)) {
                                    RoomCard(
                                        room = room,
                                        isHost = room.hostUid == currentUserId,
                                        onOpen = { onOpenRoom(room.roomCode) },
                                        onRemove = { onRemoveRoom(room) },
                                        modifier = Modifier.staggeredEntrance(rowIdx * columnCount + colIdx + 1)
                                    )
                                }
                            }
                            repeat(columnCount - rowRooms.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    itemsIndexed(roomsState.data, key = { _, it -> it.roomCode }) { index, room ->
                        RoomCard(
                            room = room,
                            isHost = room.hostUid == currentUserId,
                            onOpen = { onOpenRoom(room.roomCode) },
                            onRemove = { onRemoveRoom(room) },
                            modifier = Modifier.staggeredEntrance(index + 1)
                        )
                    }
                }
            }
        }
    }
}
