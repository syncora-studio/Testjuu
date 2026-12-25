package com.syncora.app.ui.lobby

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.syncora.app.R
import com.syncora.app.auth.findActivity
import com.syncora.app.auth.signOut
import com.syncora.app.data.AppSettings
import com.syncora.app.data.AppSettingsStore
import com.syncora.app.data.AppUpdateChecker
import com.syncora.app.data.AppUpdateInfo
import com.syncora.app.data.IncomingMediaIntent
import com.syncora.app.data.LibraryCategory
import com.syncora.app.data.NetworkMonitor
import com.syncora.app.data.PlayInAppUpdateManager
import com.syncora.app.data.PlayUpdateState
import com.syncora.app.data.QrScanTarget
import com.syncora.app.data.SharedMediaIntentParser
import com.syncora.app.data.UiState
import com.syncora.app.data.rememberIsOnline
import com.syncora.app.ui.browser.MediaBrowserScreen
import com.syncora.app.ui.components.AddLibraryItemSheet
import com.syncora.app.ui.components.AppUpdateBanner
import com.syncora.app.ui.components.FriendsPanel
import com.syncora.app.ui.components.HistoryPanel
import com.syncora.app.ui.components.IncomingMediaBanner
import com.syncora.app.ui.components.LibraryGridPanel
import com.syncora.app.ui.components.OfflineStatusBanner
import com.syncora.app.ui.components.PlayInAppUpdateBanner
import com.syncora.app.ui.components.ProfileSheet
import com.syncora.app.ui.components.RoomInvitesBanner
import com.syncora.app.ui.components.SettingsSheet
import com.syncora.app.ui.components.TvPairApproveDialog
import com.syncora.app.ui.components.TvQrPairingDialog
import com.syncora.app.ui.components.UserAvatar
import com.syncora.app.ui.components.launchZeroPermissionQrScanner
import com.syncora.app.ui.components.liquidGlass
import com.syncora.app.ui.components.rememberFoldAwareLayoutState
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.motion.screenEntrance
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
    val incomingFriendRequests by viewModel.incomingFriendRequests.collectAsStateWithLifecycle()
    val outgoingFriendRequests by viewModel.outgoingFriendRequests.collectAsStateWithLifecycle()
    val incomingRoomInvites by viewModel.incomingRoomInvites.collectAsStateWithLifecycle()
    val watchHistory by viewModel.watchHistory.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()
    val tvPairCode by viewModel.tvPairCode.collectAsStateWithLifecycle()
    val tvPairSession by viewModel.tvPairSession.collectAsStateWithLifecycle()
    val tvPairLoading by viewModel.tvPairLoading.collectAsStateWithLifecycle()
    val tvPairError by viewModel.tvPairError.collectAsStateWithLifecycle()

    var joinCode by remember { mutableStateOf("") }
    var activeTab by remember { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showAddLibrarySheet by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showTvQrDialog by remember { mutableStateOf(false) }
    var pendingApprovePairCode by remember { mutableStateOf<String?>(null) }
    var dismissedOnboarding by remember { mutableStateOf(false) }
    val needsProfileSetup = userProfile != null &&
        !userProfile!!.profileCompleted &&
        userProfile!!.username.isBlank() &&
        !dismissedOnboarding
    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var dismissedUpdateKey by remember { mutableStateOf<String?>(null) }
    var lastUpdateCheckMs by remember { mutableLongStateOf(0L) }
    val isOnline by rememberIsOnline()
    var retryTick by remember { mutableIntStateOf(0) }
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

    LaunchedEffect(incomingMedia) {
        val media = incomingMedia ?: return@LaunchedEffect
        when {
            media.tvPairCode.isNotBlank() -> {
                viewModel.clearTvPairError()
                pendingApprovePairCode = media.tvPairCode
                onConsumeIncomingMedia()
            }
            media.roomCode.length == 6 -> {
                onConsumeIncomingMedia()
                joinCode = media.roomCode
                viewModel.joinRoom(media.roomCode, onOpenRoom)
            }
        }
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
        val availHeight = maxHeight
        val foldState = rememberFoldAwareLayoutState(availWidth, availHeight)
        val useSideRail = availWidth >= 680.dp || foldState.isTv
        val expandRailLabels = availWidth >= 1020.dp || foldState.isTv
        val isInlineHero = availWidth >= 680.dp
        val columnCount = when {
            foldState.isTv -> 3
            availWidth >= 1060.dp -> 3
            availWidth >= 640.dp || foldState.isBook -> 2
            else -> 1
        }
        val isTightPhone = availWidth < 360.dp
        val myRoomsList = (roomsState as? UiState.Success)?.data.orEmpty()
        val scanQrAction: () -> Unit = {
            launchZeroPermissionQrScanner(
                context = context,
                onScanned = { raw ->
                    when (val target = SharedMediaIntentParser.parseQrPayload(raw)) {
                        is QrScanTarget.TvPair -> {
                            viewModel.clearTvPairError()
                            pendingApprovePairCode = target.pairCode
                        }
                        is QrScanTarget.RoomInvite -> {
                            joinCode = target.roomCode
                            viewModel.joinRoom(target.roomCode, onOpenRoom)
                        }
                        is QrScanTarget.FriendCode -> {
                            viewModel.sendFriendRequestByCode(target.friendCode) { res ->
                                res.onSuccess { req ->
                                    activeTab = 3
                                    viewModel.showError(
                                        context.getString(
                                            R.string.friends_request_sent_fmt,
                                            req.toName.ifBlank { req.toFriendCode }
                                        )
                                    )
                                }
                            }
                        }
                        is QrScanTarget.Unknown -> {
                            viewModel.showError(context.getString(R.string.qr_scan_unrecognized))
                        }
                    }
                },
                onError = { msg -> viewModel.showError(msg) }
            )
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useSideRail) {
                    PhoneLobbyNavigation(
                        activeTab = activeTab,
                        requestsBadgeCount = incomingFriendRequests.size,
                        onSelectTab = { activeTab = it }
                    )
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
                        requestsBadgeCount = incomingFriendRequests.size,
                        expanded = expandRailLabels,
                        isTv = foldState.isTv,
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
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (!isTv) {
                                        IconButton(
                                            onClick = scanQrAction,
                                            modifier = Modifier
                                                .tvFocusHalo(CircleShape)
                                                .testTag("lobby_scan_qr_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.QrCodeScanner,
                                                contentDescription = stringResource(R.string.cd_scan_qr),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            showTvQrDialog = true
                                            viewModel.startTvQrPairing { joinedRoom ->
                                                showTvQrDialog = false
                                                onOpenRoom(joinedRoom)
                                            }
                                        },
                                        modifier = Modifier
                                            .tvFocusHalo(CircleShape)
                                            .testTag("lobby_tv_qr_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Tv,
                                            contentDescription = stringResource(R.string.cd_tv_qr),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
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
                                            context.startActivity(Intent(Intent.ACTION_VIEW, info.downloadUrl.toUri()))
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

                        if (incomingMedia != null && incomingMedia.tvPairCode.isBlank() && incomingMedia.roomCode.isBlank()) {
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

                        if (incomingRoomInvites.isNotEmpty()) {
                            RoomInvitesBanner(
                                invites = incomingRoomInvites,
                                onAccept = { invite -> viewModel.acceptRoomInvite(invite, onOpenRoom) },
                                onDismiss = viewModel::dismissRoomInvite,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }

                        when (activeTab) {
                            1 -> MediaBrowserScreen(
                                adShieldEnabled = settings.adShieldEnabled,
                                busy = busy,
                                onToggleAdShield = { settingsStore?.setAdShieldEnabled(it) },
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
                                modifier = Modifier.weight(1f).fillMaxWidth()
                            )
                            2 -> Box(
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
                            3 -> {
                                val codes = remember(friends) { friends.map { it.friendCode }.distinct().sorted() }
                                val presenceFlow = remember(viewModel, codes) { viewModel.observeFriendPresence(codes) }
                                val friendPresence by presenceFlow.collectAsStateWithLifecycle(initialValue = emptyMap())
                                FriendsPanel(
                                    presence = friendPresence,
                                    myFriendCode = userProfile?.friendCode.orEmpty(),
                                    friends = friends,
                                    incomingRequests = incomingFriendRequests,
                                    outgoingRequests = outgoingFriendRequests,
                                    myRooms = myRoomsList,
                                    isWide = foldState.isWide,
                                    isTv = foldState.isTv,
                                    onSendFriendRequest = viewModel::sendFriendRequestByCode,
                                    onAcceptRequest = { req -> viewModel.acceptFriendRequest(req) },
                                    onDeclineOrCancelRequest = viewModel::declineOrCancelFriendRequest,
                                    onRemoveFriend = viewModel::removeFriend,
                                    onJoinRoomCode = { code -> viewModel.joinRoom(code, onOpenRoom) },
                                    onInviteFriendToRoom = viewModel::sendRoomInvite,
                                    onScanFriendQr = if (!foldState.isTv) scanQrAction else null,
                                    modifier = Modifier.weight(1f).fillMaxWidth()
                                )
                            }
                            4 -> HistoryPanel(
                                entries = watchHistory,
                                onWatchAgain = { entry -> viewModel.launchRoomFromHistory(entry, onOpenRoom) },
                                onDeleteEntry = viewModel::deleteHistoryEntry,
                                modifier = Modifier.weight(1f).fillMaxWidth()
                            )
                            else -> LobbyRoomsTab(
                                roomsState = roomsState,
                                currentUserId = viewModel.currentUserId,
                                joinCode = joinCode,
                                busy = busy,
                                errorBanner = errorBanner,
                                useSideRail = useSideRail,
                                isInlineHero = isInlineHero,
                                isTightPhone = isTightPhone,
                                columnCount = columnCount,
                                onJoinCodeChange = { joinCode = it },
                                onJoinSubmit = {
                                    if (joinCode.length == 6 && !busy) {
                                        viewModel.joinRoom(joinCode, onOpenRoom)
                                    }
                                },
                                onDismissError = { viewModel.clearError() },
                                onShowCreateDialog = { showCreateDialog = true },
                                onOpenRoom = onOpenRoom,
                                onRemoveRoom = viewModel::leaveOrDeleteRoom,
                                modifier = Modifier.weight(1f)
                            )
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
        val roomsCount = (roomsState as? UiState.Success)?.data?.size ?: 0
        ProfileSheet(
            profile = userProfile,
            fallbackName = userName,
            fallbackPhotoUrl = photoUrl,
            friendsCount = friends.size,
            roomsCount = roomsCount,
            historyCount = watchHistory.size,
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

    if (showTvQrDialog) {
        TvQrPairingDialog(
            pairCode = tvPairCode,
            session = tvPairSession,
            loading = tvPairLoading,
            errorMessage = tvPairError,
            onRetry = {
                viewModel.startTvQrPairing { joinedRoom ->
                    showTvQrDialog = false
                    onOpenRoom(joinedRoom)
                }
            },
            onDismiss = {
                showTvQrDialog = false
                viewModel.cancelTvQrPairing()
            }
        )
    }

    pendingApprovePairCode?.let { code ->
        val myRooms = (roomsState as? UiState.Success)?.data.orEmpty()
        TvPairApproveDialog(
            pairCode = code,
            rooms = myRooms,
            busy = busy,
            errorMessage = tvPairError,
            onApprove = { roomCode, mediaUrl, mediaTitle ->
                viewModel.approveTvPair(code, roomCode, mediaUrl, mediaTitle) { res ->
                    if (res.isSuccess) {
                        pendingApprovePairCode = null
                    }
                }
            },
            onDismiss = {
                pendingApprovePairCode = null
                viewModel.clearTvPairError()
            }
        )
    }
}
