package com.example.ui.room

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.AppSettings
import com.example.data.AppSettingsStore
import com.example.data.IncomingMediaIntent
import com.example.data.LocalPlayerTelemetry
import com.example.data.MediaSourceType
import com.example.data.SyncLockStatus
import com.example.data.WatchRoom
import com.example.data.formatDriftMs
import com.example.data.formatTimecode
import com.example.data.rememberIsOnline
import com.example.ui.browser.BrowserDiagnosticLog
import com.example.ui.components.AddLibraryItemSheet
import com.example.ui.components.CoordinateGridOverlay
import com.example.ui.components.ExoSyncPlayer
import com.example.ui.components.IncomingMediaBanner
import com.example.ui.components.LibraryGridPanel
import com.example.ui.components.OfflineStatusBanner
import com.example.ui.components.PhaseLockWaveCanvas
import com.example.ui.components.PlayerCommand
import com.example.ui.components.SettingsSheet
import com.example.ui.components.StatusPill
import com.example.ui.components.YouTubeSyncPlayer
import com.example.ui.components.liquidGlass
import com.example.ui.components.tvFocusHalo
import com.example.ui.theme.DiscordGreen
import com.example.ui.theme.DriftAmber
import com.example.ui.theme.MonoMicroLabel
import com.example.ui.theme.MonoReadoutSmall
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomScreen(
    viewModel: RoomViewModel,
    settings: AppSettings = AppSettings(),
    settingsStore: AppSettingsStore? = null,
    incomingMedia: IncomingMediaIntent? = null,
    onConsumeIncomingMedia: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    val room by viewModel.room.collectAsStateWithLifecycle()
    val roomError by viewModel.roomError.collectAsStateWithLifecycle()
    val participants by viewModel.participants.collectAsStateWithLifecycle()
    val messages by viewModel.visibleMessages.collectAsStateWithLifecycle()
    val audioRoutedToPhone by viewModel.audioRoutedToPhone.collectAsStateWithLifecycle()
    val localMuted by viewModel.localMuted.collectAsStateWithLifecycle()
    val queue by viewModel.queue.collectAsStateWithLifecycle()
    val libraryItems by viewModel.libraryItems.collectAsStateWithLifecycle()
    val telemetry by viewModel.localTelemetry.collectAsStateWithLifecycle()
    val syncLockEnabled by viewModel.syncLockEnabled.collectAsStateWithLifecycle()
    val driftMs by viewModel.driftMs.collectAsStateWithLifecycle()
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()
    val playerCommand by viewModel.playerCommand.collectAsStateWithLifecycle()
    val isRecordingVoiceNote by viewModel.isRecordingVoiceNote.collectAsStateWithLifecycle()
    val voiceRecordElapsedMs by viewModel.voiceRecordElapsedMs.collectAsStateWithLifecycle()
    val voiceNotePlayback by viewModel.voiceNotePlayback.collectAsStateWithLifecycle()
    val baseVolumeMultiplier by viewModel.videoVolumeMultiplier.collectAsStateWithLifecycle()
    val isDucking = baseVolumeMultiplier < 0.99f
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    val configuration = LocalConfiguration.current
    val isTv = remember(context) {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    }
    val isCompactPhone = configuration.smallestScreenWidthDp < 600 && !isTv
    val tvMutedByPhone = isTv && audioRoutedToPhone
    val volumeMultiplier = if (localMuted || tvMutedByPhone) 0f else baseVolumeMultiplier
    val handleMuteToggle: () -> Unit = {
        if (tvMutedByPhone) {
            viewModel.togglePrivateAudioOnPhone()
        } else {
            viewModel.toggleLocalMute()
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var showLoadSheet by remember { mutableStateOf(false) }
    var showAddLibrarySheet by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var overflowExpanded by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var showOverlayChat by remember(settings.fullscreenLiveChatDefault, settings.tvMuteChatOverlay, isTv) {
        mutableStateOf(if (isTv && settings.tvMuteChatOverlay) false else settings.fullscreenLiveChatDefault)
    }
    val tvQuietChatActive = isTv && settings.tvMuteChatOverlay && !showOverlayChat
    val isOnline by rememberIsOnline()
    var wasOffline by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!settings.autoSyncDefault && syncLockEnabled) {
            viewModel.toggleSyncLock()
        }
    }

    LaunchedEffect(isOnline) {
        if (!isOnline) {
            wasOffline = true
        } else if (wasOffline) {
            wasOffline = false
            viewModel.forceReSync()
        }
    }

    // Manage immersive system bars & sensor landscape only on compact handheld phones (prevents tablet/foldable/TV flicker)
    DisposableEffect(isFullscreen, activity, isCompactPhone) {
        val window = activity?.window
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (isFullscreen && window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            if (isCompactPhone) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
        onDispose {
            if (isFullscreen && window != null) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
                if (isCompactPhone) {
                    activity.requestedOrientation = prevOrientation
                }
            }
        }
    }

    // Back button exits fullscreen before leaving the room
    BackHandler(enabled = isFullscreen) {
        isFullscreen = false
    }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

    val shareSubject = stringResource(R.string.share_invite_subject)
    val shareBody = stringResource(R.string.share_invite_body, viewModel.roomCode)

    val sharedVideoStage = remember(viewModel.roomCode) {
        movableContentOf<VideoStageSlotState> { slot ->
            VideoStage(
                room = slot.room,
                command = slot.command,
                telemetry = slot.telemetry,
                onTelemetry = viewModel::onLocalTelemetry,
                onUserPlayStateChanged = viewModel::onUserPlayStateChanged,
                onUserSeeked = viewModel::onUserSeeked,
                onOpenLoadSheet = { showLoadSheet = true },
                onEnterFullscreen = { isFullscreen = !slot.isFullscreen },
                isFullscreen = slot.isFullscreen,
                adShieldEnabled = slot.adShieldEnabled,
                preferredQuality = slot.preferredQuality,
                fitModeCover = slot.fitModeCover,
                volumeMultiplier = slot.volumeMultiplier,
                maxHeightDp = slot.maxHeightDp,
                onStageTap = slot.onStageTap,
                modifier = slot.modifier
            )
        }
    }

    // --- IMMERSIVE FULLSCREEN WITH AUTO-FADING LIVE CHAT & TRANSPARENT SPLIT KEYBOARD ---
    if (isFullscreen) {
        FullscreenStageWithLiveChat(
            room = room,
            telemetry = telemetry,
            command = playerCommand,
            driftMs = driftMs,
            syncStatus = syncStatus,
            messages = messages,
            currentUserId = viewModel.currentUserId,
            isRecordingVoice = isRecordingVoiceNote,
            recordElapsedMs = voiceRecordElapsedMs,
            voicePlayback = voiceNotePlayback,
            showOverlayChat = showOverlayChat,
            audioDucking = isDucking,
            isTv = isTv,
            tvQuietChatActive = tvQuietChatActive,
            isMuted = localMuted,
            tvMutedByPhone = tvMutedByPhone,
            audioRoutedToPhone = audioRoutedToPhone,
            hudAutoHideMs = settings.hudAutoHideMs,
            defaultKbLangCode = settings.defaultKbLang,
            onToggleOverlayChat = { showOverlayChat = !showOverlayChat },
            onToggleMute = handleMuteToggle,
            onToggleAudioToPhone = viewModel::togglePrivateAudioOnPhone,
            onExitFullscreen = { isFullscreen = false },
            onTelemetry = viewModel::onLocalTelemetry,
            onUserPlayStateChanged = viewModel::onUserPlayStateChanged,
            onUserSeeked = viewModel::onUserSeeked,
            onTogglePlayPause = viewModel::togglePlayPause,
            onSeekRelative = viewModel::seekRelative,
            onForceSync = viewModel::forceReSync,
            onSendMessage = viewModel::sendChatMessage,
            onSendSticker = viewModel::sendSticker,
            onStartRecordVoice = viewModel::startVoiceNoteRecording,
            onStopSendVoice = viewModel::stopAndSendVoiceNote,
            onCancelRecordVoice = viewModel::cancelVoiceNoteRecording,
            onTogglePlayVoice = viewModel::toggleVoiceNotePlayback,
            onOpenLoadSheet = { showLoadSheet = true },
            videoContent = { stageMod, onStageTap ->
                sharedVideoStage(
                    VideoStageSlotState(
                        isFullscreen = true,
                        room = room,
                        command = playerCommand,
                        telemetry = telemetry,
                        adShieldEnabled = settings.adShieldEnabled,
                        preferredQuality = settings.preferredQuality,
                        fitModeCover = settings.fitModeCover,
                        volumeMultiplier = volumeMultiplier,
                        onStageTap = onStageTap,
                        modifier = stageMod
                    )
                )
            }
        )
        if (showLoadSheet) {
            LoadMediaBottomSheet(
                onDismiss = { showLoadSheet = false },
                onLoadNow = { url, title -> viewModel.loadMediaLink(url, title) },
                onAddToQueue = { url, title -> viewModel.enqueueMediaLink(url, title) }
            )
        }
    } else {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isCompactTopBar = maxWidth < 540.dp
            val isSideBySide = maxWidth >= 840.dp || (maxWidth >= 600.dp && maxHeight < 560.dp) || isTv
            val portraitVideoMaxHeight = if (!isSideBySide) (maxHeight * 0.42f).coerceAtLeast(180.dp) else Dp.Unspecified

            Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                            MaterialTheme.colorScheme.background
                        ),
                        radius = 1500f
                    )
                )
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (keyEvent.key) {
                        Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                            viewModel.togglePlayPause()
                            true
                        }
                        Key.MediaRewind -> {
                            viewModel.seekRelative(-10_000L)
                            true
                        }
                        Key.MediaFastForward -> {
                            viewModel.seekRelative(10_000L)
                            true
                        }
                        Key.F -> {
                            isFullscreen = true
                            true
                        }
                        else -> false
                    }
                },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("room_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = room?.title ?: stringResource(R.string.room_default_title),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.room_subtitle_fmt, viewModel.roomCode, participants.size),
                            style = MonoMicroLabel,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { isFullscreen = true },
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("room_fullscreen_topbar_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Fullscreen,
                            contentDescription = stringResource(R.string.cd_fullscreen),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(
                        onClick = { showLoadSheet = true },
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("load_media_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Link,
                            contentDescription = stringResource(R.string.cd_load_media),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (!isCompactTopBar) {
                        IconButton(
                            onClick = { clipboard.setText(AnnotatedString(viewModel.roomCode)) },
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("copy_room_code_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = stringResource(R.string.cd_copy_code),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, shareSubject)
                                    putExtra(Intent.EXTRA_TEXT, shareBody)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, shareSubject))
                            },
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("share_room_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Share,
                                contentDescription = stringResource(R.string.cd_share_room),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        if (settingsStore != null) {
                            IconButton(
                                onClick = { showSettings = true },
                                modifier = Modifier
                                    .tvFocusHalo(CircleShape)
                                    .testTag("room_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Settings,
                                    contentDescription = stringResource(R.string.cd_settings),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    } else {
                        Box {
                            IconButton(
                                onClick = { overflowExpanded = true },
                                modifier = Modifier
                                    .tvFocusHalo(CircleShape)
                                    .testTag("room_more_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription = stringResource(R.string.cd_more_options)
                                )
                            }
                            DropdownMenu(
                                expanded = overflowExpanded,
                                onDismissRequest = { overflowExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_copy_code)) },
                                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        overflowExpanded = false
                                        clipboard.setText(AnnotatedString(viewModel.roomCode))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_share_invite)) },
                                    leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                                    onClick = {
                                        overflowExpanded = false
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, shareSubject)
                                            putExtra(Intent.EXTRA_TEXT, shareBody)
                                        }
                                        context.startActivity(Intent.createChooser(sendIntent, shareSubject))
                                    }
                                )
                                if (settingsStore != null) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.settings_title)) },
                                        leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showSettings = true
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (roomError != null && room == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = roomError ?: "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    Button(onClick = onBack, shape = MaterialTheme.shapes.small) {
                        Text(stringResource(R.string.room_back_to_lobby), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            return@Scaffold
        }

        val playerSection: @Composable (Modifier) -> Unit = { mod ->
            Column(modifier = mod) {
                sharedVideoStage(
                    VideoStageSlotState(
                        isFullscreen = false,
                        room = room,
                        command = playerCommand,
                        telemetry = telemetry,
                        adShieldEnabled = settings.adShieldEnabled,
                        preferredQuality = settings.preferredQuality,
                        fitModeCover = settings.fitModeCover,
                        volumeMultiplier = volumeMultiplier,
                        maxHeightDp = portraitVideoMaxHeight,
                        modifier = Modifier
                    )
                )

                TelemetryStrip(
                    room = room,
                    telemetry = telemetry,
                    driftMs = driftMs,
                    syncStatus = syncStatus,
                    syncLockEnabled = syncLockEnabled,
                    isDucking = isDucking,
                    isTv = isTv,
                    tvQuietChatActive = tvQuietChatActive,
                    isMuted = localMuted,
                    tvMutedByPhone = tvMutedByPhone,
                    audioRoutedToPhone = audioRoutedToPhone,
                    onForceSync = viewModel::forceReSync,
                    onToggleSyncLock = viewModel::toggleSyncLock,
                    onToggleMute = handleMuteToggle,
                    onToggleAudioToPhone = viewModel::togglePrivateAudioOnPhone,
                    onSelectRate = viewModel::setPlaybackRate,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onSeekRelative = viewModel::seekRelative,
                    onEnterFullscreen = { isFullscreen = true }
                )

                if (!isOnline) {
                    OfflineStatusBanner(
                        onRetry = {
                            viewModel.forceReSync()
                                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                if (incomingMedia != null) {
                    IncomingMediaBanner(
                        incoming = incomingMedia,
                        primaryLabel = stringResource(R.string.incoming_load_now),
                        secondaryLabel = stringResource(R.string.incoming_queue),
                        onPrimaryAction = { media ->
                            viewModel.loadMediaLink(media.url, media.title)
                            onConsumeIncomingMedia()
                        },
                        onSecondaryAction = { media ->
                            viewModel.enqueueMediaLink(media.url, media.title)
                            onConsumeIncomingMedia()
                        },
                        onDismiss = onConsumeIncomingMedia,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }

        val commsSection: @Composable (Modifier) -> Unit = { mod ->
            Column(modifier = mod.liquidGlass(shape = RoundedCornerShape(20.dp), elevated = false)) {
                    SecondaryTabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.primary,
                        divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            modifier = Modifier
                                .tvFocusHalo(RoundedCornerShape(8.dp))
                                .testTag("tab_chat")
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(14.dp))
                                Text(
                                    text = stringResource(R.string.room_tab_chat),
                                    style = MonoMicroLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            modifier = Modifier
                                .tvFocusHalo(RoundedCornerShape(8.dp))
                                .testTag("tab_queue")
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Outlined.PlaylistPlay, contentDescription = null, modifier = Modifier.size(15.dp))
                                Text(
                                    text = if (queue.isNotEmpty()) {
                                        stringResource(R.string.room_tab_queue_count, queue.size)
                                    } else {
                                        stringResource(R.string.room_tab_queue)
                                    },
                                    style = MonoMicroLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Tab(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            modifier = Modifier
                                .tvFocusHalo(RoundedCornerShape(8.dp))
                                .testTag("tab_library")
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Outlined.Movie, contentDescription = null, modifier = Modifier.size(14.dp))
                                Text(
                                    text = stringResource(R.string.room_tab_library),
                                    style = MonoMicroLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (selectedTab) {
                            0 -> ChatPanel(
                                messages = messages,
                                currentUserId = viewModel.currentUserId,
                                currentVideoPositionMs = telemetry.positionMs,
                                isRecordingVoice = isRecordingVoiceNote,
                                recordElapsedMs = voiceRecordElapsedMs,
                                voicePlayback = voiceNotePlayback,
                                onSendMessage = viewModel::sendChatMessage,
                                onSendSticker = viewModel::sendSticker,
                                onStartRecordVoice = viewModel::startVoiceNoteRecording,
                                onStopSendVoice = viewModel::stopAndSendVoiceNote,
                                onCancelRecordVoice = viewModel::cancelVoiceNoteRecording,
                                onTogglePlayVoice = viewModel::toggleVoiceNotePlayback,
                                onJumpToPosition = viewModel::jumpToPosition
                            )
                            1 -> QueuePanel(
                                queue = queue,
                                onOpenAddSheet = { showLoadSheet = true },
                                onPlayNow = viewModel::playFromQueue,
                                onRemove = viewModel::removeFromQueue,
                                canRemove = { item ->
                                    item.addedByUid == viewModel.currentUserId ||
                                        room?.hostUid == viewModel.currentUserId
                                }
                            )
                            2 -> LibraryGridPanel(
                                items = libraryItems,
                                primaryActionLabel = stringResource(R.string.room_play_action),
                                onAddClick = { showAddLibrarySheet = true },
                                onPrimaryAction = viewModel::loadFromLibrary,
                                onSecondaryQueue = viewModel::enqueueFromLibrary,
                                onDelete = viewModel::deleteLibraryItem
                            )
                        }
                    }
                }
            }

            if (isSideBySide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    playerSection(
                        Modifier
                            .weight(1.52f)
                            .fillMaxHeight()
                    )
                    commsSection(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    playerSection(Modifier.fillMaxWidth())
                    commsSection(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                }
            }
        }
        }

        if (showLoadSheet) {
            LoadMediaBottomSheet(
                onDismiss = { showLoadSheet = false },
                onLoadNow = { url, title -> viewModel.loadMediaLink(url, title) },
                onAddToQueue = { url, title -> viewModel.enqueueMediaLink(url, title) }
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
                onDismiss = { showSettings = false }
            )
        }
    }
}

private data class VideoStageSlotState(
    val isFullscreen: Boolean,
    val room: WatchRoom?,
    val command: PlayerCommand?,
    val telemetry: LocalPlayerTelemetry,
    val adShieldEnabled: Boolean,
    val preferredQuality: String,
    val fitModeCover: Boolean,
    val volumeMultiplier: Float = 1f,
    val maxHeightDp: Dp = Dp.Unspecified,
    val onStageTap: () -> Unit = {},
    val modifier: Modifier
)

@Composable
internal fun VideoStage(
    room: WatchRoom?,
    command: PlayerCommand?,
    telemetry: LocalPlayerTelemetry,
    onTelemetry: (LocalPlayerTelemetry) -> Unit,
    onUserPlayStateChanged: (playing: Boolean, positionMs: Long, rate: Double) -> Unit,
    onUserSeeked: (positionMs: Long) -> Unit,
    onOpenLoadSheet: () -> Unit,
    onEnterFullscreen: () -> Unit,
    isFullscreen: Boolean = false,
    adShieldEnabled: Boolean = true,
    preferredQuality: String = "default",
    fitModeCover: Boolean = false,
    volumeMultiplier: Float = 1f,
    maxHeightDp: Dp = Dp.Unspecified,
    onStageTap: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val type = room?.parsedMediaType ?: MediaSourceType.NONE

    val stageContent: @Composable (Modifier) -> Unit = { innerMod ->
        Box(
            modifier = innerMod,
            contentAlignment = Alignment.Center
        ) {
            when {
                type == MediaSourceType.YOUTUBE && !room?.youtubeId.isNullOrBlank() -> {
                    YouTubeSyncPlayer(
                        youtubeId = room?.youtubeId.orEmpty(),
                        command = command,
                        onTelemetry = onTelemetry,
                        onUserPlayStateChanged = onUserPlayStateChanged,
                        onUserSeeked = onUserSeeked,
                        adShieldEnabled = adShieldEnabled,
                        preferredQuality = preferredQuality,
                        volumeMultiplier = volumeMultiplier,
                        onStageTap = onStageTap,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                (type == MediaSourceType.DIRECT || type == MediaSourceType.HLS) && !room?.mediaUrl.isNullOrBlank() -> {
                    ExoSyncPlayer(
                        mediaUrl = room?.mediaUrl.orEmpty(),
                        command = command,
                        onTelemetry = onTelemetry,
                        onUserPlayStateChanged = onUserPlayStateChanged,
                        onUserSeeked = onUserSeeked,
                        isFullscreen = isFullscreen,
                        fitModeCover = fitModeCover,
                        preferredQuality = preferredQuality,
                        volumeMultiplier = volumeMultiplier,
                        onStageTap = onStageTap,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                else -> {
                    val emptyMod = if (isFullscreen) {
                        Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onStageTap
                            )
                    } else {
                        Modifier.fillMaxSize()
                    }
                    Box(modifier = emptyMod, contentAlignment = Alignment.Center) {
                        val poster = room?.resolvedPosterUrl.orEmpty()
                        if (poster.isNotBlank()) {
                            AsyncImage(
                                model = poster,
                                contentDescription = room?.mediaTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.65f))
                            )
                        } else {
                            CoordinateGridOverlay(modifier = Modifier.fillMaxSize())
                        }
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(20.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.room_no_signal),
                            style = MonoReadoutSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onOpenLoadSheet,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .tvFocusHalo(RoundedCornerShape(14.dp))
                                .testTag("empty_stage_load_button")
                        ) {
                            Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.room_load_link), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            if (!isFullscreen && type != MediaSourceType.NONE) {
                IconButton(
                    onClick = onEnterFullscreen,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .tvFocusHalo(CircleShape)
                        .testTag("video_stage_fullscreen_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .liquidGlass(shape = CircleShape, elevated = true),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Fullscreen,
                            contentDescription = stringResource(R.string.cd_fullscreen),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            telemetry.errorMessage?.let { err ->
                val errorContext = LocalContext.current
                val errorClipboard = LocalClipboardManager.current
                val copiedMsg = stringResource(R.string.browser_log_copied_toast)
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.94f))
                        .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            val report = BrowserDiagnosticLog.buildReport(
                                currentPageUrl = room?.mediaUrl.orEmpty()
                            )
                            errorClipboard.setText(AnnotatedString(report))
                            android.widget.Toast.makeText(errorContext, copiedMsg, android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.testTag("room_error_copy_log_button")
                    ) {
                        Text(
                            text = stringResource(R.string.browser_log_copy_short),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    if (isFullscreen) {
        stageContent(modifier.background(Color.Black))
    } else if (maxHeightDp != Dp.Unspecified) {
        // Theater pillarbox bounds height cleanly on square / unfolded foldable screens without clipping controls
        Box(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(max = maxHeightDp)
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            stageContent(
                Modifier
                    .aspectRatio(16f / 9f)
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            )
        }
    } else {
        stageContent(
            modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
        )
    }
}

@Composable
private fun TelemetryStrip(
    room: WatchRoom?,
    telemetry: LocalPlayerTelemetry,
    driftMs: Long,
    syncStatus: SyncLockStatus,
    syncLockEnabled: Boolean,
    isDucking: Boolean = false,
    isTv: Boolean = false,
    tvQuietChatActive: Boolean = false,
    isMuted: Boolean = false,
    tvMutedByPhone: Boolean = false,
    audioRoutedToPhone: Boolean = false,
    onForceSync: () -> Unit,
    onToggleSyncLock: () -> Unit,
    onToggleMute: () -> Unit = {},
    onToggleAudioToPhone: () -> Unit = {},
    onSelectRate: (Double) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekRelative: (Long) -> Unit,
    onEnterFullscreen: () -> Unit
) {
    var rateMenuExpanded by remember { mutableStateOf(false) }
    val rateOptions = listOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0)

    val (statusColor, statusBg) = when (syncStatus) {
        SyncLockStatus.LOCKED -> DiscordGreen to DiscordGreen.copy(alpha = 0.16f)
        SyncLockStatus.NUDGING -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
        SyncLockStatus.DRIFT -> DriftAmber to DriftAmber.copy(alpha = 0.18f)
        SyncLockStatus.SYNCING -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
        SyncLockStatus.DECOUPLED -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceVariant
        SyncLockStatus.STANDBY -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceVariant
    }

    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .liquidGlass(shape = RoundedCornerShape(18.dp), elevated = true)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isTight = maxWidth < 380.dp
            Column(modifier = Modifier.fillMaxWidth()) {
                // Row 1: Calm Sync Telemetry + Consolidated Rate/Lock Controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill(
                        label = syncStatus.label,
                        color = statusColor,
                        containerColor = statusBg,
                        dotActive = syncStatus != SyncLockStatus.STANDBY
                    )

                    Text(
                        text = formatDriftMs(driftMs),
                        style = MonoMicroLabel,
                        color = statusColor,
                        maxLines = 1
                    )

                    if (isDucking && !isTight) {
                        StatusPill(
                            label = stringResource(R.string.audio_ducking),
                            color = DriftAmber,
                            containerColor = DriftAmber.copy(alpha = 0.16f),
                            dotActive = true
                        )
                    } else if (tvMutedByPhone && !isTight) {
                        StatusPill(
                            label = stringResource(R.string.audio_on_phone_badge),
                            color = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            dotActive = true
                        )
                    } else if (tvQuietChatActive && !isTight) {
                        StatusPill(
                            label = stringResource(R.string.tv_chat_on_phone),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            dotActive = false
                        )
                    }

                    if (!isTight) {
                        PhaseLockWaveCanvas(
                            driftMs = driftMs,
                            isPlaying = telemetry.playing,
                            status = syncStatus,
                            modifier = Modifier
                                .weight(1f)
                                .height(20.dp)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    Box {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusHalo(CircleShape)
                                .clip(CircleShape)
                                .clickable { rateMenuExpanded = true }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("playback_rate_button")
                        ) {
                            Text(
                                text = "${room?.playbackRate ?: 1.0}x",
                                style = MonoMicroLabel,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                        DropdownMenu(
                            expanded = rateMenuExpanded,
                            onDismissRequest = { rateMenuExpanded = false }
                        ) {
                            rateOptions.forEach { rate ->
                                DropdownMenuItem(
                                    text = { Text("${rate}x", style = MonoReadoutSmall) },
                                    onClick = {
                                        rateMenuExpanded = false
                                        onSelectRate(rate)
                                    }
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (syncLockEnabled) R.string.cd_unlock_sync else R.string.cd_lock_sync
                                        ),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (syncLockEnabled) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                        contentDescription = null,
                                        tint = if (syncLockEnabled) DiscordGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    rateMenuExpanded = false
                                    onToggleSyncLock()
                                }
                            )
                        }
                    }

                    IconButton(
                        onClick = onForceSync,
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("force_resync_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Sync,
                            contentDescription = stringResource(R.string.cd_sync_now),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Row 2: Apple TV / Infuse Style Glass Transport Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { onSeekRelative(-10_000L) },
                            modifier = Modifier.tvFocusHalo(CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Replay10,
                                contentDescription = stringResource(R.string.cd_rewind_10),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(44.dp)
                                .tvFocusHalo(CircleShape)
                                .clip(CircleShape)
                                .clickable(onClick = onTogglePlayPause)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (telemetry.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_play_pause),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { onSeekRelative(10_000L) },
                            modifier = Modifier.tvFocusHalo(CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Forward10,
                                contentDescription = stringResource(R.string.cd_forward_10),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (!isTight) {
                        Text(
                            text = room?.mediaTitle?.ifBlank { stringResource(R.string.room_awaiting_source) }
                                ?: stringResource(R.string.room_connecting),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    Text(
                        text = "${formatTimecode(telemetry.positionMs, includeTenths = !isTight)} / ${formatTimecode(telemetry.durationMs)}",
                        style = MonoMicroLabel,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )

                    IconButton(
                        onClick = onToggleMute,
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("mute_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (isMuted || tvMutedByPhone) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                            contentDescription = stringResource(R.string.cd_mute_toggle),
                            tint = if (isMuted || tvMutedByPhone) DriftAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    if (!isTv) {
                        IconButton(
                            onClick = onToggleAudioToPhone,
                            modifier = Modifier
                                .tvFocusHalo(CircleShape)
                                .testTag("audio_to_phone_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Headphones,
                                contentDescription = stringResource(
                                    if (audioRoutedToPhone) R.string.audio_on_tv else R.string.audio_on_phone
                                ),
                                tint = if (audioRoutedToPhone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onEnterFullscreen,
                        modifier = Modifier
                            .tvFocusHalo(CircleShape)
                            .testTag("telemetry_fullscreen_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Fullscreen,
                            contentDescription = stringResource(R.string.cd_fullscreen),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
