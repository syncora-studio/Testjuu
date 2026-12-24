package com.example.ui.lobby

import com.example.ui.motion.screenEntrance
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.core.net.toUri
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.auth.findActivity
import com.example.auth.signOut
import com.example.data.AppSettings
import com.example.data.AppSettingsStore
import com.example.data.AppUpdateChecker
import com.example.data.AppUpdateInfo
import com.example.data.IncomingMediaIntent
import com.example.data.LibraryCategory
import com.example.data.MediaSourceType
import com.example.data.NetworkMonitor
import com.example.data.PlayInAppUpdateManager
import com.example.data.PlayUpdateState
import com.example.data.parseRoomInvite
import com.example.data.UiState
import com.example.data.WatchRoom
import com.example.data.rememberIsOnline
import com.example.ui.browser.MediaBrowserScreen
import com.example.ui.components.AddLibraryItemSheet
import com.example.ui.components.AppUpdateBanner
import com.example.ui.components.PlayInAppUpdateBanner
import com.example.ui.components.FriendsPanel
import com.example.ui.components.HistoryPanel
import com.example.ui.components.IncomingMediaBanner
import com.example.ui.components.LibraryGridPanel
import com.example.ui.components.OfflineStatusBanner
import com.example.ui.components.ProfileDialog
import com.example.ui.components.UserAvatar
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
    val credentialManager = remember(context) { CredentialManager.create(context.findActivity() ?: context) }

    val roomsState by viewModel.roomsState.collectAsStateWithLifecycle()
    val libraryItems by viewModel.libraryItems.collectAsStateWithLifecycle()
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val friends by viewModel.friends.collectAsStateWithLifecycle()
    val watchHistory by viewModel.watchHistory.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()

    var joinCode by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showAddLibrarySheet by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var dismissedOnboarding by remember { mutableStateOf(false) }
    val needsProfileSetup = userProfile != null &&
        !userProfile!!.profileCompleted &&
        userProfile!!.username.isBlank() &&
        !dismissedOnboarding
    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var dismissedUpdateKey by remember { mutableStateOf<String?>(null) }
    var lastUpdateCheckMs by remember { mutableLongStateOf(0L) }
    val isOnline by rememberIsOnline()
    var retryTick by remember { mutableStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val playUpdateManager = remember(context) { PlayInAppUpdateManager(context) }
    val playUpdateState by playUpdateManager.state.collectAsStateWithLifecycle()
    val playUpdateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { _ ->
        playUpdateManager.checkOnResume()
    }

    DisposableEffect(playUpdateManager) {
        playUpdateManager.registerListener()
        playUpdateManager.checkForUpdate()
        onDispose { playUpdateManager.unregisterListener() }
    }

    DisposableEffect(lifecycleOwner, isOnline) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && isOnline) {
                playUpdateManager.checkOnResume()
                val now = System.currentTimeMillis()
                if (now - lastUpdateCheckMs > AppUpdateChecker.AUTO_CHECK_INTERVAL_MS) {
                    retryTick += 1
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isOnline, retryTick) {
        if (!isOnline) return@LaunchedEffect
        val persistedDismissed = AppUpdateChecker.getDismissedKey(context)
        if (dismissedUpdateKey.isNullOrBlank() && persistedDismissed.isNotBlank()) {
            dismissedUpdateKey = persistedDismissed
        }
        lastUpdateCheckMs = System.currentTimeMillis()
        val found = AppUpdateChecker.checkForUpdate(context = context)
        val foundKey = found?.let { AppUpdateChecker.updateKey(it) }
        if (foundKey != null && foundKey != dismissedUpdateKey && foundKey != persistedDismissed) {
            availableUpdate = found
        }
    }

    val currentUser = Firebase.auth.currentUser
    val userName = userProfile?.displayName?.ifBlank { null }
        ?: currentUser?.displayName?.ifBlank { null }
        ?: currentUser?.email?.substringBefore('@')
        ?: "Observer"
    val photoUrl = userProfile?.photoUrl?.ifBlank { null } ?: currentUser?.photoUrl?.toString()
    val defaultRoomTitle = stringResource(R.string.room_default_title)

    val isTv = remember(context) {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                        MaterialTheme.colorScheme.background
                    ),
                    radius = 1400f
                )
            )
    ) {
        val availWidth = maxWidth
        val useSideRail = availWidth >= 680.dp || isTv
        val expandRailLabels = availWidth >= 1020.dp || isTv
        val isInlineHero = availWidth >= 680.dp
        val columnCount = when {
            availWidth >= 1060.dp -> 3
            availWidth >= 640.dp -> 2
            else -> 1
        }
        val isTightPhone = availWidth < 360.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useSideRail) {
                    PhoneLobbyNavigation(activeTab = activeTab, onSelectTab = { activeTab = it })
                }
            },
            floatingActionButton = {
                if (!useSideRail && (activeTab == 0 || activeTab == 2)) {
                    FloatingActionButton(
                        onClick = {
                            if (activeTab == 0) showCreateDialog = true
                            else showAddLibrarySheet = true
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = CircleShape,
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag(if (activeTab == 0) "create_room_fab" else "add_library_fab")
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
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .screenEntrance()
            ) {
                if (useSideRail) {
                    AdaptiveGlassSideRail(
                        activeTab = activeTab,
                        libraryCount = libraryItems.size,
                        friendsCount = friends.size,
                        expanded = expandRailLabels,
                        onSelectTab = { activeTab = it },
                        onPrimaryAction = {
                            if (activeTab == 2) showAddLibrarySheet = true
                            else showCreateDialog = true
                        },
                        primaryActionIsLibrary = activeTab == 2
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    // Calm smoked-glass top bar (decluttered: sign-out lives safely inside Settings)
                    Surface(
                        color = Color.Transparent,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 1220.dp)
                                    .align(Alignment.CenterHorizontally)
                                    .padding(
                                        horizontal = 16.dp,
                                        vertical = if (activeTab == 1 && !useSideRail) 4.dp else 10.dp
                                    ),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                    if (!useSideRail) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                                        ) {
                                            Image(
                                                painter = painterResource(R.drawable.ic_syncora_mark),
                                                contentDescription = stringResource(R.string.cd_app_logo),
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .liquidGlass(shape = RoundedCornerShape(9.dp), elevated = true)
                                                    .padding(4.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.app_name),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onBackground,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    } else {
                                        val activeSectionTitle = when (activeTab) {
                                            1 -> stringResource(R.string.lobby_tab_browse)
                                            2 -> stringResource(R.string.lobby_tab_library)
                                            3 -> stringResource(R.string.lobby_tab_friends)
                                            4 -> stringResource(R.string.lobby_tab_history)
                                            else -> stringResource(R.string.lobby_tab_rooms)
                                        }
                                        Text(
                                            text = activeSectionTitle,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (settingsStore != null) {
                                        IconButton(
                                            onClick = { showSettings = true },
                                            modifier = Modifier
                                                .tvFocusHalo(CircleShape)
                                                .testTag("lobby_settings_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Settings,
                                                contentDescription = stringResource(R.string.cd_settings),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { showProfileDialog = true },
                                        modifier = Modifier
                                            .tvFocusHalo(CircleShape)
                                            .testTag("lobby_profile_button")
                                    ) {
                                        UserAvatar(
                                            photoUrl = photoUrl,
                                            displayName = userName,
                                            size = 34.dp
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 1180.dp)
                        .align(Alignment.CenterHorizontally)
                ) {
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

                    if (playUpdateState !is PlayUpdateState.Idle) {
                        PlayInAppUpdateBanner(
                            state = playUpdateState,
                            onStartUpdate = { playUpdateManager.startFlexibleUpdate(playUpdateLauncher) },
                            onRestartToInstall = { playUpdateManager.completeUpdate() },
                            onDismiss = { playUpdateManager.dismiss() },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    } else {
                        availableUpdate?.let { updateInfo ->
                            AppUpdateBanner(
                                update = updateInfo,
                                onOpenDownload = { info ->
                                    runCatching {
                                        val viewIntent = Intent(Intent.ACTION_VIEW, info.downloadUrl.toUri())
                                        context.startActivity(viewIntent)
                                    }
                                },
                                onDismiss = {
                                    val key = AppUpdateChecker.updateKey(updateInfo)
                                    dismissedUpdateKey = key
                                    AppUpdateChecker.setDismissedKey(context, key)
                                    availableUpdate = null
                                },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }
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

                    if (activeTab == 1) {
                        MediaBrowserScreen(
                            adShieldEnabled = settings.adShieldEnabled,
                            busy = busy,
                            onToggleAdShield = { enabled ->
                                settingsStore?.setAdShieldEnabled(enabled)
                            },
                            onWatchWithFriends = { title, url, posterUrl ->
                                viewModel.createRoom(
                                    title = title.ifBlank { defaultRoomTitle },
                                    initialMediaUrl = url,
                                    initialPosterUrl = posterUrl,
                                    onCreated = onOpenRoom
                                )
                            },
                            onSaveToLibrary = { title, url, posterUrl ->
                                viewModel.addLibraryItem(
                                    title = title.ifBlank { defaultRoomTitle },
                                    url = url,
                                    posterUrl = posterUrl,
                                    category = LibraryCategory.VIDEO,
                                    note = ""
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    } else if (activeTab == 2) {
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
                    } else if (activeTab == 3) {
                        val codes = remember(friends) { friends.map { it.friendCode }.distinct().sorted() }
                        val presenceFlow = remember(viewModel, codes) { viewModel.observeFriendPresence(codes) }
                        val friendPresence by presenceFlow.collectAsStateWithLifecycle(initialValue = emptyMap())
                        FriendsPanel(
                            presence = friendPresence,
                            myFriendCode = userProfile?.friendCode.orEmpty(),
                            friends = friends,
                            onAddFriendByCode = viewModel::addFriendByCode,
                            onRemoveFriend = viewModel::removeFriend,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    } else if (activeTab == 4) {
                        HistoryPanel(
                            entries = watchHistory,
                            onWatchAgain = { entry ->
                                viewModel.launchRoomFromHistory(entry, onOpenRoom)
                            },
                            onDeleteEntry = viewModel::deleteHistoryEntry,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = if (useSideRail) 20.dp else 10.dp,
                                bottom = 104.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            // Calm Web-style Hero Strip ("Your rooms" + inline pill code input)
                            item {
                                LobbyHeroJoinStrip(
                                    joinCode = joinCode,
                                    busy = busy,
                                    inlineLayout = isInlineHero,
                                    tightPhone = isTightPhone,
                                    onJoinCodeChange = { input ->
                                        joinCode = if (input.startsWith("http", ignoreCase = true)) {
                                            parseRoomInvite(input)
                                        } else {
                                            input.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(6)
                                        }
                                    },
                                    onJoinSubmit = {
                                        if (joinCode.length == 6 && !busy) {
                                            viewModel.joinRoom(joinCode, onOpenRoom)
                                        }
                                    }
                                )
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

                            // Minimal ACTIVE / Count hairline metadata strip (mirrors Web Lobby)
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.lobby_your_rooms).uppercase(),
                                            style = MonoMicroLabel,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val count = (roomsState as? UiState.Success)?.data?.size ?: 0
                                        Text(
                                            text = stringResource(R.string.lobby_active_count, count),
                                            style = MonoMicroLabel,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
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
                                                color = Color.Transparent,
                                                shape = MaterialTheme.shapes.medium,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .liquidGlass(shape = MaterialTheme.shapes.medium, elevated = false)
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
                                                        onClick = { showCreateDialog = true },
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

    if (showProfileDialog || needsProfileSetup) {
        val isOnboarding = !showProfileDialog && needsProfileSetup
        ProfileDialog(
            profile = userProfile,
            fallbackName = userName,
            fallbackPhotoUrl = photoUrl,
            isOnboardingMode = isOnboarding,
            onDismiss = {
                if (isOnboarding) {
                    dismissedOnboarding = true
                    viewModel.markProfileOnboardingSkipped()
                }
                showProfileDialog = false
            },
            onSave = viewModel::saveProfile
        )
    }
}

@Composable
private fun PhoneLobbyNavigation(activeTab: Int, onSelectTab: (Int) -> Unit) {
    val labels = listOf(
        stringResource(R.string.lobby_tab_rooms),
        stringResource(R.string.lobby_tab_browse),
        stringResource(R.string.lobby_tab_library),
        stringResource(R.string.lobby_tab_friends),
        stringResource(R.string.lobby_tab_history)
    )
    val icons = listOf(
        Icons.Outlined.Movie,
        Icons.Outlined.Language,
        Icons.Outlined.VideoLibrary,
        Icons.Outlined.People,
        Icons.Outlined.History
    )
    val tags = listOf("rooms", "browse", "library", "friends", "history")
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = Color.Transparent,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .liquidGlass(shape = CircleShape, elevated = true)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                labels.forEachIndexed { index, label ->
                    val selected = activeTab == index
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 50.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                else Color.Transparent,
                                CircleShape
                            )
                            .tvFocusHalo(CircleShape)
                            .clickable { onSelectTab(index) }
                            .padding(vertical = 6.dp, horizontal = 2.dp)
                            .testTag("lobby_tab_${tags[index]}")
                    ) {
                        Icon(
                            imageVector = icons[index],
                            contentDescription = label,
                            tint = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdaptiveGlassSideRail(
    activeTab: Int,
    libraryCount: Int,
    friendsCount: Int,
    expanded: Boolean,
    onSelectTab: (Int) -> Unit,
    onPrimaryAction: () -> Unit,
    primaryActionIsLibrary: Boolean
) {
    val labels = listOf(
        stringResource(R.string.lobby_tab_rooms),
        stringResource(R.string.lobby_tab_browse),
        if (libraryCount == 0) stringResource(R.string.lobby_tab_library)
        else stringResource(R.string.lobby_tab_library_count, libraryCount),
        if (friendsCount == 0) stringResource(R.string.lobby_tab_friends)
        else stringResource(R.string.lobby_tab_friends_count, friendsCount),
        stringResource(R.string.lobby_tab_history)
    )
    val icons = listOf(
        Icons.Outlined.Movie,
        Icons.Outlined.Language,
        Icons.Outlined.VideoLibrary,
        Icons.Outlined.People,
        Icons.Outlined.History
    )
    val tags = listOf("rooms", "browse", "library", "friends", "history")
    val railWidth = if (expanded) 224.dp else 76.dp

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(railWidth)
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp)
            .liquidGlass(shape = RoundedCornerShape(24.dp), elevated = true)
            .padding(horizontal = if (expanded) 12.dp else 8.dp, vertical = 14.dp),
        horizontalAlignment = if (expanded) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = if (expanded) 6.dp else 0.dp, vertical = 4.dp)
        ) {
            Image(
                painter = painterResource(R.drawable.ic_syncora_mark),
                contentDescription = stringResource(R.string.cd_app_logo),
                modifier = Modifier
                    .size(32.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(9.dp))
                    .padding(4.dp)
            )
            if (expanded) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Button(
            onClick = onPrimaryAction,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            contentPadding = if (expanded) PaddingValues(horizontal = 16.dp, vertical = 0.dp) else PaddingValues(0.dp),
            modifier = Modifier
                .then(if (expanded) Modifier.fillMaxWidth() else Modifier.size(48.dp))
                .height(48.dp)
                .tvFocusHalo(CircleShape)
                .testTag(if (primaryActionIsLibrary) "add_library_fab" else "create_room_fab")
        ) {
            Icon(
                imageVector = if (primaryActionIsLibrary) Icons.Outlined.Movie else Icons.Outlined.Add,
                contentDescription = if (primaryActionIsLibrary) {
                    stringResource(R.string.library_add)
                } else {
                    stringResource(R.string.create_room)
                },
                modifier = Modifier.size(18.dp)
            )
            if (expanded) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (primaryActionIsLibrary) {
                        stringResource(R.string.library_add)
                    } else {
                        stringResource(R.string.create_room)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        labels.forEachIndexed { index, label ->
            val selected = activeTab == index
            val itemShape = RoundedCornerShape(14.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (expanded) Arrangement.spacedBy(12.dp) else Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .clip(itemShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        else Color.Transparent,
                        itemShape
                    )
                    .border(
                        width = if (selected) 1.dp else 0.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                        else Color.Transparent,
                        shape = itemShape
                    )
                    .tvFocusHalo(itemShape)
                    .clickable { onSelectTab(index) }
                    .padding(horizontal = if (expanded) 12.dp else 0.dp, vertical = 10.dp)
                    .testTag("lobby_tab_${tags[index]}")
            ) {
                Icon(
                    imageVector = icons[index],
                    contentDescription = label,
                    tint = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                if (expanded) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun LobbySegmentedNav(
    activeTab: Int,
    libraryCount: Int,
    friendsCount: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = CircleShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SegmentedNavPill(
                label = stringResource(R.string.lobby_tab_rooms),
                selected = activeTab == 0,
                onClick = { onSelectTab(0) },
                modifier = Modifier.testTag("lobby_tab_rooms")
            )
            SegmentedNavPill(
                label = stringResource(R.string.lobby_tab_browse),
                selected = activeTab == 1,
                onClick = { onSelectTab(1) },
                modifier = Modifier.testTag("lobby_tab_browse")
            )
            SegmentedNavPill(
                label = if (libraryCount == 0) {
                    stringResource(R.string.lobby_tab_library)
                } else {
                    stringResource(R.string.lobby_tab_library_count, libraryCount)
                },
                selected = activeTab == 2,
                onClick = { onSelectTab(2) },
                modifier = Modifier.testTag("lobby_tab_library")
            )
            SegmentedNavPill(
                label = if (friendsCount == 0) {
                    stringResource(R.string.lobby_tab_friends)
                } else {
                    stringResource(R.string.lobby_tab_friends_count, friendsCount)
                },
                selected = activeTab == 3,
                onClick = { onSelectTab(3) },
                modifier = Modifier.testTag("lobby_tab_friends")
            )
            SegmentedNavPill(
                label = stringResource(R.string.lobby_tab_history),
                selected = activeTab == 4,
                onClick = { onSelectTab(4) },
                modifier = Modifier.testTag("lobby_tab_history")
            )
        }
    }
}

@Composable
private fun SegmentedNavPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
        shape = CircleShape,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 42.dp)
            .tvFocusHalo(CircleShape)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LobbyHeroJoinStrip(
    joinCode: String,
    busy: Boolean,
    inlineLayout: Boolean,
    tightPhone: Boolean,
    onJoinCodeChange: (String) -> Unit,
    onJoinSubmit: () -> Unit
) {
    val joinInput: @Composable (Modifier) -> Unit = { mod ->
        OutlinedTextField(
            value = joinCode,
            onValueChange = onJoinCodeChange,
            placeholder = {
                Text(
                    text = stringResource(R.string.room_code_hint),
                    style = MonoReadoutSmall,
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
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            border = if (ready) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 0.dp),
            modifier = mod
                .height(52.dp)
                .tvFocusHalo(CircleShape)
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
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }

    if (inlineLayout) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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
                    text = stringResource(R.string.lobby_your_rooms),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.lobby_join_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                joinInput(Modifier.width(176.dp))
                joinBtn(Modifier)
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.lobby_your_rooms),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (tightPhone) {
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

@Composable
private fun RoomCard(
    room: WatchRoom,
    isHost: Boolean,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    val thumbUrl = room.resolvedPosterUrl.ifBlank { null }
    val statusColor = if (room.playing) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant
    val statusText = stringResource(if (room.playing) R.string.lobby_playing else R.string.lobby_paused)
    val formatLabel = if (room.parsedMediaType == MediaSourceType.NONE) "Empty" else room.parsedMediaType.wire

    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(shape = RoundedCornerShape(16.dp), elevated = false)
            .tvFocusHalo(shape = RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
            .testTag("room_card_${room.roomCode}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Widescreen 16:9 poster banner when media thumbnail exists (matches calm Web cards)
            if (thumbUrl != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                ) {
                    AsyncImage(
                        model = thumbUrl,
                        contentDescription = room.mediaTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                                )
                            )
                    )
                    StatusPill(
                        label = statusText,
                        color = if (room.playing) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.78f),
                        dotActive = true,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 10.dp),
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (thumbUrl == null) {
                            StatusPill(
                                label = statusText,
                                color = statusColor,
                                containerColor = if (room.playing) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
                                },
                                dotActive = true
                            )
                        }
                        IconButton(
                            onClick = onRemove,
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("remove_room_${room.roomCode}")
                        ) {
                            Icon(
                                imageVector = if (isHost) Icons.Outlined.DeleteOutline else Icons.AutoMirrored.Outlined.ExitToApp,
                                contentDescription = stringResource(if (isHost) R.string.cd_delete_room else R.string.cd_leave_room),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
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
                        .padding(end = 10.dp, top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = room.roomCode,
                        style = MonoReadoutSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f)
                    )
                    Text(
                        text = formatLabel,
                        style = MonoMicroLabel,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (room.memberUids.size == 1) {
                        stringResource(R.string.lobby_viewers_one).uppercase()
                    } else {
                        stringResource(R.string.lobby_viewers_many, room.memberUids.size).uppercase()
                    },
                    style = MonoMicroLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(if (isHost) R.string.lobby_host else R.string.lobby_guest).uppercase(),
                    style = MonoMicroLabel,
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
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .tvFocusHalo(CircleShape)
                    .testTag("confirm_create_room_button")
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
