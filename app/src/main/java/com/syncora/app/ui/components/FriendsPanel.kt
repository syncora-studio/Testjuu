package com.syncora.app.ui.components

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Login
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.PersonAddAlt1
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.syncora.app.R
import com.syncora.app.data.FriendPresence
import com.syncora.app.data.FriendRecord
import com.syncora.app.data.FriendRequest
import com.syncora.app.data.RoomInvite
import com.syncora.app.data.WatchRoom
import com.syncora.app.ui.theme.LockEmerald
import com.syncora.app.ui.theme.MonoMicroLabel
import com.syncora.app.ui.theme.MonoReadoutLarge
import com.syncora.app.ui.theme.MonoReadoutSmall
import kotlinx.coroutines.delay

@Composable
fun RoomInvitesBanner(
    invites: List<RoomInvite>,
    onAccept: (RoomInvite) -> Unit,
    onDismiss: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val first = invites.firstOrNull() ?: return
    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .matteSurface(RoundedCornerShape(16.dp), elevated = true)
            .testTag("room_invite_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(LockEmerald.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.MailOutline,
                    contentDescription = null,
                    tint = LockEmerald,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.invite_banner_title, first.fromName),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = first.roomTitle.ifBlank { first.roomCode },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(
                onClick = { onAccept(first) },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LockEmerald,
                    contentColor = Color(0xFF0A1410)
                ),
                modifier = Modifier
                    .height(48.dp)
                    .tvFocusHalo(CircleShape)
                    .testTag("room_invite_join_button")
            ) {
                Text(stringResource(R.string.friends_join_room), fontWeight = FontWeight.SemiBold)
            }
            IconButton(
                onClick = { onDismiss(first.id) },
                modifier = Modifier
                    .tvFocusHalo(CircleShape)
                    .testTag("room_invite_dismiss_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.action_cancel),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun FriendsPanel(
    myFriendCode: String,
    friends: List<FriendRecord>,
    incomingRequests: List<FriendRequest> = emptyList(),
    outgoingRequests: List<FriendRequest> = emptyList(),
    myRooms: List<WatchRoom> = emptyList(),
    presence: Map<String, FriendPresence> = emptyMap(),
    isWide: Boolean = false,
    isTv: Boolean = false,
    onSendFriendRequest: (code: String, onDone: (Result<FriendRequest>) -> Unit) -> Unit,
    onAcceptRequest: (FriendRequest) -> Unit = {},
    onDeclineOrCancelRequest: (requestId: String) -> Unit = {},
    onRemoveFriend: (friendUid: String) -> Unit,
    onJoinRoomCode: (String) -> Unit = {},
    onInviteFriendToRoom: (WatchRoom, String, (Result<Unit>) -> Unit) -> Unit = { _, _, _ -> },
    onScanFriendQr: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var subTab by remember { mutableIntStateOf(0) } // 0 = Friends, 1 = Requests
    var codeInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var removingFriend by remember { mutableStateOf<FriendRecord?>(null) }
    var invitingFriend by remember { mutableStateOf<FriendRecord?>(null) }
    var selectedFriendUid by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(presence.isNotEmpty()) {
        if (presence.isNotEmpty()) {
            while (true) {
                delay(60_000)
                now = System.currentTimeMillis()
            }
        }
    }

    val visibleFriends = remember(friends, search) {
        val query = search.trim()
        friends.filter {
            query.isEmpty() || it.displayName.contains(query, ignoreCase = true) ||
                it.username.contains(query, ignoreCase = true) || it.friendCode.contains(query, ignoreCase = true)
        }
    }
    val pendingRequestCount = incomingRequests.size
    val selectedFriend = remember(friends, selectedFriendUid) {
        friends.firstOrNull { it.friendUid == selectedFriendUid } ?: friends.firstOrNull()
    }

    val sendAction: () -> Unit = {
        if (codeInput.length >= 6 && !busy) {
            busy = true
            onSendFriendRequest(codeInput) { res ->
                busy = false
                res.onSuccess { req ->
                    codeInput = ""
                    feedback = req.toName.ifBlank { req.toUid }
                }
            }
        }
    }

    val listContent: @Composable (Modifier) -> Unit = { listMod ->
        LazyColumn(
            modifier = listMod,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header & Add-by-code / Scan QR card
            item {
                Surface(
                    color = Color.Transparent,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .matteSurface(RoundedCornerShape(18.dp), elevated = true)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.friends_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.friends_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (myFriendCode.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 12.dp, end = 2.dp)
                                    ) {
                                        Text(
                                            text = myFriendCode,
                                            style = MonoReadoutSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        IconButton(
                                            onClick = { copyTextToClipboard(context, "Syncora Friend Code", myFriendCode) },
                                            modifier = Modifier
                                                .tvFocusHalo(CircleShape)
                                                .testTag("friends_copy_my_code_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.ContentCopy,
                                                contentDescription = stringResource(R.string.profile_copy_friend_code),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = codeInput,
                                onValueChange = {
                                    codeInput = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(8)
                                    feedback = null
                                },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.friends_code_hint),
                                        style = MonoReadoutSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                textStyle = MonoReadoutLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Characters,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = { sendAction() }),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                                ),
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("friend_code_input")
                            )

                            if (onScanFriendQr != null && !isTv) {
                                IconButton(
                                    onClick = onScanFriendQr,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                                        .tvFocusHalo(CircleShape)
                                        .testTag("friends_scan_qr_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.QrCodeScanner,
                                        contentDescription = stringResource(R.string.friends_scan_qr),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            Button(
                                onClick = sendAction,
                                enabled = codeInput.length >= 6 && !busy,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .height(52.dp)
                                    .tvFocusHalo(CircleShape)
                                    .testTag("add_friend_code_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PersonAddAlt1,
                                    contentDescription = stringResource(R.string.friends_send_request),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.friends_send_request),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }

                        if (feedback != null) {
                            Text(
                                text = stringResource(R.string.friends_request_sent_fmt, feedback ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = LockEmerald
                            )
                        }
                    }
                }
            }

            // Segmented Tabs: Friends | Requests
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest, CircleShape)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FriendsSegmentedPill(
                        label = stringResource(R.string.friends_tab_list, friends.size),
                        selected = subTab == 0,
                        badgeCount = 0,
                        onClick = { subTab = 0 },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("friends_subtab_list")
                    )
                    FriendsSegmentedPill(
                        label = stringResource(R.string.friends_tab_requests, incomingRequests.size + outgoingRequests.size),
                        selected = subTab == 1,
                        badgeCount = pendingRequestCount,
                        onClick = { subTab = 1 },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("friends_subtab_requests")
                    )
                }
            }

            if (subTab == 1) {
                if (incomingRequests.isEmpty() && outgoingRequests.isEmpty()) {
                    item {
                        Surface(
                            color = Color.Transparent,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .matteSurface(RoundedCornerShape(16.dp), elevated = false)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.friends_requests_empty_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.friends_requests_empty_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    if (incomingRequests.isNotEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.friends_incoming_header),
                                style = MonoMicroLabel,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                        items(incomingRequests, key = { it.id }) { req ->
                            IncomingRequestCard(
                                request = req,
                                onAccept = { onAcceptRequest(req) },
                                onDecline = { onDeclineOrCancelRequest(req.id) }
                            )
                        }
                    }
                    if (outgoingRequests.isNotEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.friends_outgoing_header),
                                style = MonoMicroLabel,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                            )
                        }
                        items(outgoingRequests, key = { it.id }) { req ->
                            OutgoingRequestCard(
                                request = req,
                                onCancel = { onDeclineOrCancelRequest(req.id) }
                            )
                        }
                    }
                }
            } else {
                if (friends.isNotEmpty()) {
                    item {
                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it.take(80) },
                            label = { Text(stringResource(R.string.friends_search_label)) },
                            singleLine = true,
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                if (friends.isEmpty()) {
                    item {
                        Surface(
                            color = Color.Transparent,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .matteSurface(RoundedCornerShape(16.dp), elevated = false)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Group,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = stringResource(R.string.friends_empty_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.friends_empty_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else if (visibleFriends.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.friends_no_matches),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                } else {
                    items(visibleFriends, key = { it.friendUid }) { friend ->
                        val p = presence[friend.friendCode]
                        val state = p?.effectiveState(now) ?: "unknown"
                        val activeRoom = p?.activeRoomCode?.takeIf { it.length == 6 && state == "online" }.orEmpty()
                        FriendRowCard(
                            friend = friend,
                            presenceState = state,
                            activeRoomCode = activeRoom,
                            selected = isWide && selectedFriend?.friendUid == friend.friendUid,
                            canInvite = myRooms.isNotEmpty(),
                            isTv = isTv,
                            onSelect = { selectedFriendUid = friend.friendUid },
                            onJoinRoom = { onJoinRoomCode(activeRoom) },
                            onInvite = { invitingFriend = friend },
                            onRemove = { removingFriend = friend }
                        )
                    }
                }
            }
        }
    }

    if (isWide) {
        Row(modifier = modifier.fillMaxSize()) {
            listContent(Modifier.weight(1.2f).fillMaxHeight())
            Column(
                modifier = Modifier
                    .weight(0.85f)
                    .fillMaxHeight()
                    .padding(top = 12.dp, end = 16.dp, bottom = 24.dp)
            ) {
                selectedFriend?.let { friend ->
                    val p = presence[friend.friendCode]
                    val state = p?.effectiveState(now) ?: "unknown"
                    val activeRoom = p?.activeRoomCode?.takeIf { it.length == 6 && state == "online" }.orEmpty()
                    FriendDetailPane(
                        friend = friend,
                        presenceState = state,
                        activeRoomCode = activeRoom,
                        canInvite = myRooms.isNotEmpty(),
                        onJoinRoom = { onJoinRoomCode(activeRoom) },
                        onInvite = { invitingFriend = friend },
                        onRemove = { removingFriend = friend }
                    )
                }
            }
        }
    } else {
        listContent(modifier.fillMaxSize())
    }

    removingFriend?.let { friend ->
        AlertDialog(
            onDismissRequest = { removingFriend = null },
            title = { Text(stringResource(R.string.friends_remove_cd)) },
            text = { Text(stringResource(R.string.friends_remove_confirm, friend.displayName)) },
            confirmButton = {
                TextButton(onClick = {
                    removingFriend = null
                    onRemoveFriend(friend.friendUid)
                }) { Text(stringResource(R.string.action_remove)) }
            },
            dismissButton = {
                TextButton(onClick = { removingFriend = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    invitingFriend?.let { friend ->
        AlertDialog(
            onDismissRequest = { invitingFriend = null },
            title = { Text(stringResource(R.string.friends_invite_title, friend.displayName)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    myRooms.take(6).forEach { room ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onInviteFriendToRoom(room, friend.friendUid) {
                                        invitingFriend = null
                                    }
                                }
                                .tvFocusHalo(RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = room.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = room.roomCode,
                                        style = MonoMicroLabel,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Outlined.Send,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { invitingFriend = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun FriendsSegmentedPill(
    label: String,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
        shape = CircleShape,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .tvFocusHalo(CircleShape)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (badgeCount > 0) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(LockEmerald)
                )
            }
        }
    }
}

@Composable
private fun IncomingRequestCard(
    request: FriendRequest,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .matteSurface(RoundedCornerShape(16.dp), elevated = true)
            .testTag("incoming_request_${request.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            UserAvatar(
                photoUrl = request.fromPhotoUrl,
                displayName = request.fromName,
                size = 42.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = request.fromName.ifBlank { request.fromFriendCode },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (request.fromUsername.isNotBlank()) "@${request.fromUsername}" else request.fromFriendCode,
                    style = MonoMicroLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            IconButton(
                onClick = onDecline,
                modifier = Modifier
                    .tvFocusHalo(CircleShape)
                    .testTag("decline_request_${request.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.friends_decline),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onAccept,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LockEmerald,
                    contentColor = Color(0xFF0A1410)
                ),
                modifier = Modifier
                    .height(48.dp)
                    .tvFocusHalo(CircleShape)
                    .testTag("accept_request_${request.id}")
            ) {
                Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.friends_accept), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun OutgoingRequestCard(
    request: FriendRequest,
    onCancel: () -> Unit
) {
    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .matteSurface(RoundedCornerShape(14.dp), elevated = false)
            .testTag("outgoing_request_${request.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            UserAvatar(
                photoUrl = request.toPhotoUrl,
                displayName = request.toName.ifBlank { request.toFriendCode },
                size = 38.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = request.toName.ifBlank { request.toFriendCode },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.friends_pending_label),
                    style = MonoMicroLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(
                onClick = onCancel,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .tvFocusHalo(CircleShape)
                    .testTag("cancel_request_${request.id}")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    }
}

@Composable
private fun FriendRowCard(
    friend: FriendRecord,
    presenceState: String,
    activeRoomCode: String,
    selected: Boolean,
    canInvite: Boolean,
    isTv: Boolean,
    onSelect: () -> Unit,
    onJoinRoom: () -> Unit,
    onInvite: () -> Unit,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(16.dp)
    Surface(
        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) Modifier
                else Modifier.matteSurface(shape, elevated = false)
            )
            .clip(shape)
            .clickable(onClick = onSelect)
            .tvCardFocus(shape = shape, isTv = isTv)
            .testTag("friend_card_${friend.friendUid}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            UserAvatar(
                photoUrl = friend.photoUrl,
                displayName = friend.displayName,
                size = 42.dp,
                presenceState = presenceState
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = friend.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val statusText = when {
                    activeRoomCode.isNotBlank() -> stringResource(R.string.friends_watching_room, activeRoomCode)
                    presenceState == "online" -> stringResource(R.string.presence_online)
                    presenceState == "afk" -> stringResource(R.string.presence_away)
                    presenceState == "offline" -> stringResource(R.string.presence_offline)
                    else -> stringResource(R.string.presence_unknown)
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (presenceState == "online") LockEmerald
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val socials = listOfNotNull(
                    buildSocialUrl("tiktok", friend.tiktok)?.let { "TikTok" to it },
                    buildSocialUrl("youtube", friend.youtube)?.let { "YouTube" to it },
                    buildSocialUrl("instagram", friend.instagram)?.let { "IG" to it }
                )
                if (socials.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        socials.forEach { (label, url) ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = CircleShape,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                                        }
                                    }
                            ) {
                                Text(
                                    text = label,
                                    style = MonoMicroLabel,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (activeRoomCode.isNotBlank()) {
                Button(
                    onClick = onJoinRoom,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LockEmerald,
                        contentColor = Color(0xFF0A1410)
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .tvFocusHalo(CircleShape)
                        .testTag("join_friend_room_${friend.friendUid}")
                ) {
                    Icon(Icons.Outlined.Login, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.friends_join_room), fontWeight = FontWeight.SemiBold)
                }
            } else if (canInvite) {
                IconButton(
                    onClick = onInvite,
                    modifier = Modifier
                        .tvFocusHalo(CircleShape)
                        .testTag("invite_friend_${friend.friendUid}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Send,
                        contentDescription = stringResource(R.string.friends_invite_cd),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .tvFocusHalo(CircleShape)
                    .testTag("remove_friend_${friend.friendUid}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(R.string.friends_remove_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun FriendDetailPane(
    friend: FriendRecord,
    presenceState: String,
    activeRoomCode: String,
    canInvite: Boolean,
    onJoinRoom: () -> Unit,
    onInvite: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .matteSurface(RoundedCornerShape(20.dp), elevated = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            UserAvatar(
                photoUrl = friend.photoUrl,
                displayName = friend.displayName,
                size = 76.dp,
                presenceState = presenceState
            )
            Text(
                text = friend.displayName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (friend.username.isNotBlank()) {
                Text(
                    text = "@${friend.username}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (friend.bio.isNotBlank()) {
                Text(
                    text = friend.bio,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (friend.friendCode.isNotBlank()) {
                Text(
                    text = friend.friendCode,
                    style = MonoReadoutSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            if (activeRoomCode.isNotBlank()) {
                Button(
                    onClick = onJoinRoom,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LockEmerald,
                        contentColor = Color(0xFF0A1410)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .tvFocusHalo(CircleShape)
                ) {
                    Text(stringResource(R.string.friends_watching_room, activeRoomCode))
                }
            }
            if (canInvite) {
                OutlinedButton(
                    onClick = onInvite,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .tvFocusHalo(CircleShape)
                ) {
                    Icon(Icons.Outlined.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.friends_invite_cd))
                }
            }
            TextButton(
                onClick = onRemove,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .tvFocusHalo(CircleShape)
            ) {
                Text(
                    text = stringResource(R.string.action_remove),
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
