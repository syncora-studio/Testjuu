package com.example.ui.lobby

import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.auth.signOut
import com.example.data.AppSettings
import com.example.data.AppSettingsStore
import com.example.data.AppUpdateChecker
import com.example.data.AppUpdateInfo
import com.example.data.IncomingMediaIntent
import com.example.data.MediaSourceType
import com.example.data.MediaUrlParser
import com.example.data.NetworkMonitor
import com.example.data.UiState
import com.example.data.WatchRoom
import com.example.data.rememberIsOnline
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import com.example.ui.components.AddLibraryItemSheet
import com.example.ui.components.AppUpdateBanner
import com.example.ui.components.CoordinateGridOverlay
import com.example.ui.components.IncomingMediaBanner
import com.example.ui.components.LibraryGridPanel
import com.example.ui.components.OfflineStatusBanner
import com.example.ui.components.SettingsSheet
import com.example.ui.components.StatusPill
import com.example.ui.components.liquidGlass
import com.example.ui.components.tvFocusHalo
import com.example.ui.theme.DiscordGreen
import com.example.ui.theme.MonoMicroLabel
import com.example.ui.theme.MonoReadoutLarge
import com.example.ui.theme.MonoReadoutSmall
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LobbyScreen(
    viewModel: LobbyViewModel,
    settings: AppSettings = AppSettings(),
    settingsStore: AppSettingsStore? = null,
    incomingMedia: IncomingMediaIntent? = null,
    onConsumeIncomingMedia: () -> Unit = {},
    onOpenRoom: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val roomsState by viewModel.roomsState.collectAsStateWithLifecycle()
    val libraryItems by viewModel.libraryItems.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()

    var joinCode by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showAddLibrarySheet by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    val isOnline by rememberIsOnline()
    var retryTick by remember { mutableStateOf(0) }

    LaunchedEffect(isOnline, retryTick) {
        if (isOnline) {
            availableUpdate = AppUpdateChecker.checkForUpdate()
        }
    }

    val currentUser = Firebase.auth.currentUser
    val userName = currentUser?.displayName?.ifBlank { null }
        ?: currentUser?.email?.substringBefore('@')
        ?: "Observer"
    val photoUrl = currentUser?.photoUrl?.toString()
    val defaultRoomTitle = stringResource(R.string.room_default_title)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (activeTab == 0) showCreateDialog = true
                    else showAddLibrarySheet = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.testTag(if (activeTab == 0) "create_room_fab" else "add_library_fab")
            ) {
                Icon(
                    imageVector = if (activeTab == 0) Icons.Outlined.Add else Icons.Outlined.Movie,
                    contentDescription = if (activeTab == 0) {
                        stringResource(R.string.create_room)
                    } else {
                        stringResource(R.string.cd_add_library)
                    }
                )
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
        ) {
            val columnCount = when {
                maxWidth >= 960.dp -> 3
                maxWidth >= 600.dp -> 2
                else -> 1
            }
            val isNarrow = maxWidth < 360.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 1140.dp)
                    .align(Alignment.TopCenter)
            ) {
                // Header bar with profile + settings + sign out
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.lobby_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (!photoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = photoUrl,
                                contentDescription = userName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = userName.take(1).uppercase(),
                                    style = MonoReadoutSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (settingsStore != null) {
                            IconButton(
                                onClick = { showSettings = true },
                                modifier = Modifier.testTag("lobby_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Settings,
                                    contentDescription = stringResource(R.string.cd_settings),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = { signOut(credentialManager, scope) },
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ExitToApp,
                                contentDescription = stringResource(R.string.sign_out),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (!isOnline) {
                    OfflineStatusBanner(
                        onRetry = {
                            if (NetworkMonitor.isCurrentlyOnline(context)) {
                                retryTick += 1
                            }
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                availableUpdate?.let { updateInfo ->
                    AppUpdateBanner(
                        update = updateInfo,
                        onOpenDownload = { info ->
                            runCatching {
                                val viewIntent = Intent(Intent.ACTION_VIEW, info.downloadUrl.toUri())
                                context.startActivity(viewIntent)
                            }
                        },
                        onDismiss = { availableUpdate = null },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                if (incomingMedia != null) {
                    IncomingMediaBanner(
                        incoming = incomingMedia,
                        primaryLabel = stringResource(R.string.incoming_create_room),
                        onPrimaryAction = { media ->
                            viewModel.createRoom(
                                title = media.title.take(80).ifBlank { defaultRoomTitle },
                                initialMediaUrl = media.url,
                                onCreated = { code ->
                                    onConsumeIncomingMedia()
                                    onOpenRoom(code)
                                }
                            )
                        },
                        onDismiss = onConsumeIncomingMedia,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                // Segmented Rooms | Library Tab Bar
                SecondaryTabRow(
                    selectedTabIndex = activeTab,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(MaterialTheme.shapes.small)
                        .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small)
                ) {
                    Tab(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        text = {
                            Text(
                                text = stringResource(R.string.lobby_tab_rooms),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier.testTag("lobby_tab_rooms")
                    )
                    Tab(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        text = {
                            Text(
                                text = if (libraryItems.isEmpty()) {
                                    stringResource(R.string.lobby_tab_library)
                                } else {
                                    stringResource(R.string.lobby_tab_library_count, libraryItems.size)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier.testTag("lobby_tab_library")
                    )
                }

                if (activeTab == 1) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                    ) {
                        LibraryGridPanel(
                            items = libraryItems,
                            primaryActionLabel = stringResource(R.string.lobby_watch_action),
                            onAddClick = { showAddLibrarySheet = true },
                            onPrimaryAction = { item ->
                                viewModel.launchRoomFromLibrary(item, onOpenRoom)
                            },
                            onDelete = viewModel::deleteLibraryItem
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Clean Join By Code Card (Apple Liquid Glass)
                        item {
                            Surface(
                                color = Color.Transparent,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidGlass(shape = MaterialTheme.shapes.medium, elevated = true)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.lobby_join_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(R.string.lobby_join_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    val joinInput: @Composable (Modifier) -> Unit = { mod ->
                                        OutlinedTextField(
                                            value = joinCode,
                                            onValueChange = { input ->
                                                joinCode = input.uppercase().filter { it.isLetterOrDigit() }.take(6)
                                            },
                                            placeholder = {
                                                Text(
                                                    text = stringResource(R.string.room_code_hint),
                                                    style = MonoReadoutSmall,
                                                    maxLines = 1
                                                )
                                            },
                                            textStyle = MonoReadoutLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(
                                                capitalization = KeyboardCapitalization.Characters,
                                                imeAction = ImeAction.Go
                                            ),
                                            keyboardActions = KeyboardActions(
                                                onGo = {
                                                    if (joinCode.length == 6 && !busy) {
                                                        viewModel.joinRoom(joinCode, onOpenRoom)
                                                    }
                                                }
                                            ),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                                            ),
                                            shape = MaterialTheme.shapes.small,
                                            modifier = mod.testTag("join_room_code_input")
                                        )
                                    }
                                    val joinBtn: @Composable (Modifier) -> Unit = { mod ->
                                        Button(
                                            onClick = { viewModel.joinRoom(joinCode, onOpenRoom) },
                                            enabled = joinCode.length == 6 && !busy,
                                            shape = MaterialTheme.shapes.small,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            ),
                                            modifier = mod
                                                .height(54.dp)
                                                .testTag("join_room_button")
                                        ) {
                                            if (busy) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Text(
                                                    text = stringResource(R.string.join_room),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    maxLines = 1
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }

                                    if (isNarrow) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            joinInput(Modifier.fillMaxWidth())
                                            joinBtn(Modifier.fillMaxWidth())
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            joinInput(Modifier.weight(1f))
                                            joinBtn(Modifier)
                                        }
                                    }
                                }
                            }
                        }

                        // Error banner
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
                                            text = errorBanner ?: "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(onClick = { viewModel.clearError() }) {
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

                        // Section label
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.lobby_your_rooms),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val count = (roomsState as? UiState.Success)?.data?.size ?: 0
                                Text(
                                    text = stringResource(R.string.lobby_active_count, count),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        when (val state = roomsState) {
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
                                            text = state.message,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(16.dp)
                                        )
                                    }
                                }
                            }

                            is UiState.Success -> {
                                if (state.data.isEmpty()) {
                                    item {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = MaterialTheme.shapes.medium,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 24.dp, vertical = 36.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Science,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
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
                                                OutlinedButton(
                                                    onClick = { showCreateDialog = true },
                                                    shape = MaterialTheme.shapes.small,
                                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                                    modifier = Modifier
                                                        .height(48.dp)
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
                                                        style = MaterialTheme.typography.labelLarge
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else if (columnCount > 1) {
                                    val rows = state.data.chunked(columnCount)
                                    items(rows, key = { row -> row.joinToString("_") { it.roomCode } }) { rowRooms ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            rowRooms.forEach { room ->
                                                Box(modifier = Modifier.weight(1f)) {
                                                    RoomCard(
                                                        room = room,
                                                        isHost = room.hostUid == viewModel.currentUserId,
                                                        onOpen = { onOpenRoom(room.roomCode) },
                                                        onRemove = { viewModel.leaveOrDeleteRoom(room) }
                                                    )
                                                }
                                            }
                                            repeat(columnCount - rowRooms.size) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                } else {
                                    items(state.data, key = { it.roomCode }) { room ->
                                        RoomCard(
                                            room = room,
                                            isHost = room.hostUid == viewModel.currentUserId,
                                            onOpen = { onOpenRoom(room.roomCode) },
                                            onRemove = { viewModel.leaveOrDeleteRoom(room) }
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

    if (showCreateDialog) {
        CreateRoomDialog(
            busy = busy,
            onDismiss = { showCreateDialog = false },
            onCreate = { title, url ->
                viewModel.createRoom(title, url) { code ->
                    showCreateDialog = false
                    onOpenRoom(code)
                }
            }
        )
    }

    if (showAddLibrarySheet) {
        AddLibraryItemSheet(
            onDismiss = { showAddLibrarySheet = false },
            onSave = viewModel::addLibraryItem
        )
    }

    if (showSettings && settingsStore != null) {
        SettingsSheet(
            settings = settings,
            settingsStore = settingsStore,
            onDismiss = { showSettings = false },
            onSignOut = { signOut(credentialManager, scope) }
        )
    }
}

@Composable
private fun RoomCard(
    room: WatchRoom,
    isHost: Boolean,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    val thumbUrl = room.resolvedPosterUrl.ifBlank { null }

    Surface(
        color = Color.Transparent,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(shape = MaterialTheme.shapes.medium, elevated = false)
            .tvFocusHalo(shape = MaterialTheme.shapes.medium)
            .clickable(onClick = onOpen)
            .testTag("room_card_${room.roomCode}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Thumbnail / Type block
                Box(
                    modifier = Modifier
                        .size(width = 88.dp, height = 56.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest, MaterialTheme.shapes.small)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumbUrl != null) {
                        AsyncImage(
                            model = thumbUrl,
                            contentDescription = room.mediaTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(MaterialTheme.shapes.small)
                        )
                    } else {
                        Icon(
                            imageVector = if (room.parsedMediaType == MediaSourceType.NONE) {
                                Icons.Outlined.Link
                            } else {
                                Icons.Outlined.PlayCircleOutline
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(3.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f), MaterialTheme.shapes.extraSmall)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = if (room.parsedMediaType == MediaSourceType.NONE) "IDLE" else room.parsedMediaType.wire,
                            style = MonoMicroLabel,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = room.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    Text(
                        text = room.mediaTitle.ifBlank { stringResource(R.string.lobby_no_stream) },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill(
                            label = stringResource(if (room.playing) R.string.lobby_playing else R.string.lobby_paused),
                            color = if (room.playing) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            containerColor = if (room.playing) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            dotActive = room.playing
                        )
                        Text(
                            text = room.roomCode,
                            style = MonoReadoutSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.testTag("remove_room_${room.roomCode}")
                    ) {
                        Icon(
                            imageVector = if (isHost) Icons.Outlined.DeleteOutline else Icons.AutoMirrored.Outlined.ExitToApp,
                            contentDescription = stringResource(if (isHost) R.string.cd_delete_room else R.string.cd_leave_room),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Group,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (room.memberUids.size == 1) {
                            stringResource(R.string.lobby_viewers_one)
                        } else {
                            stringResource(R.string.lobby_viewers_many, room.memberUids.size)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = stringResource(if (isHost) R.string.lobby_host else R.string.lobby_guest),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isHost) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CreateRoomDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (title: String, mediaUrl: String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var mediaUrl by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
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
                            style = MonoReadoutSmall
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
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.testTag("confirm_create_room_button")
            ) {
                Text(
                    text = stringResource(if (busy) R.string.create_room_busy else R.string.create_room_submit),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}
