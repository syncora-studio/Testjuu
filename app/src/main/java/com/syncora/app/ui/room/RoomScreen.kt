package com.syncora.app.ui.room

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.syncora.app.R
import com.syncora.app.data.AppSettings
import com.syncora.app.data.AppSettingsStore
import com.syncora.app.data.IncomingMediaIntent
import com.syncora.app.data.rememberIsOnline
import com.syncora.app.ui.components.AddLibraryItemSheet
import com.syncora.app.ui.components.IncomingMediaBanner
import com.syncora.app.ui.components.LibraryGridPanel
import com.syncora.app.ui.components.OfflineStatusBanner
import com.syncora.app.ui.components.RoomInviteQrDialog
import com.syncora.app.ui.components.SettingsSheet
import com.syncora.app.ui.components.liquidGlass
import com.syncora.app.ui.components.matteSurface
import com.syncora.app.ui.components.rememberFoldAwareLayoutState
import com.syncora.app.ui.components.tvFocusHalo

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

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
    val messageReactions by viewModel.messageReactions.collectAsStateWithLifecycle()
    val audioRoutedToPhone by viewModel.audioRoutedToPhone.collectAsStateWithLifecycle()
    val localMuted by viewModel.localMuted.collectAsStateWithLifecycle()
    val queue by viewModel.queue.collectAsStateWithLifecycle()
    val activeMoments by viewModel.activeMoments.collectAsStateWithLifecycle()
    val libraryItems by viewModel.libraryItems.collectAsStateWithLifecycle()
    val telemetry by viewModel.localTelemetry.collectAsStateWithLifecycle()
    val momentClusters = remember(activeMoments, telemetry.durationMs) {
        clusterTimelineMoments(activeMoments, telemetry.durationMs)
    }
    val syncLockEnabled by viewModel.syncLockEnabled.collectAsStateWithLifecycle()
    val driftMs by viewModel.driftMs.collectAsStateWithLifecycle()
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()
    val syncDiagnostics by viewModel.syncDiagnostics.collectAsStateWithLifecycle()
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
        if (tvMutedByPhone) viewModel.togglePrivateAudioOnPhone() else viewModel.toggleLocalMute()
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var showLoadSheet by remember { mutableStateOf(false) }
    var showAddLibrarySheet by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showRoomQrDialog by remember { mutableStateOf(false) }
    var showSyncDiagnostics by remember { mutableStateOf(false) }
    var overflowExpanded by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var showOverlayChat by remember(settings.fullscreenLiveChatDefault, settings.tvMuteChatOverlay, isTv) {
        mutableStateOf(if (isTv && settings.tvMuteChatOverlay) false else settings.fullscreenLiveChatDefault)
    }
    val tvQuietChatActive = isTv && settings.tvMuteChatOverlay && !showOverlayChat
    val isOnline by rememberIsOnline()
    var wasOffline by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!settings.autoSyncDefault && syncLockEnabled) viewModel.toggleSyncLock()
    }
    LaunchedEffect(isOnline) {
        if (!isOnline) {
            wasOffline = true
        } else if (wasOffline) {
            wasOffline = false
            viewModel.forceReSync()
        }
    }

    DisposableEffect(isFullscreen, activity, isCompactPhone) {
        val window = activity?.window
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (isFullscreen && window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            if (isCompactPhone) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        onDispose {
            if (isFullscreen && window != null) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
                if (isCompactPhone) activity.requestedOrientation = prevOrientation
            }
        }
    }

    BackHandler(enabled = isFullscreen) { isFullscreen = false }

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
            momentClusters = momentClusters,
            onSendMoment = { reaction ->
                viewModel.sendMoment(reaction.emoji, reaction.label, telemetry.positionMs)
            },
            onSeekToMoment = viewModel::jumpToPosition,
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
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val foldState = rememberFoldAwareLayoutState(maxWidth, maxHeight)
        val isCompactTopBar = maxWidth < 540.dp
        val isSideBySide = foldState.isWide || (maxWidth >= 600.dp && maxHeight < 560.dp)
        val portraitVideoMaxHeight = when {
            foldState.isTabletop -> (maxHeight * foldState.hingeTopRatio - 110.dp).coerceAtLeast(150.dp)
            !isSideBySide -> (maxHeight * 0.42f).coerceAtLeast(180.dp)
            else -> Dp.Unspecified
        }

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
                        Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> { viewModel.togglePlayPause(); true }
                        Key.MediaRewind -> { viewModel.seekRelative(-10_000L); true }
                        Key.MediaFastForward -> { viewModel.seekRelative(10_000L); true }
                        Key.F -> { isFullscreen = true; true }
                        else -> false
                    }
                },
            topBar = {
                RoomTopBar(
                    room = room,
                    roomCode = viewModel.roomCode,
                    participantCount = participants.size,
                    isCompactTopBar = isCompactTopBar,
                    hasSettings = settingsStore != null,
                    overflowExpanded = overflowExpanded,
                    onOverflowChange = { overflowExpanded = it },
                    clipboard = clipboard,
                    context = context,
                    shareSubject = shareSubject,
                    shareBody = shareBody,
                    onBack = onBack,
                    onEnterFullscreen = { isFullscreen = true },
                    onOpenLoadSheet = { showLoadSheet = true },
                    onOpenRoomQr = { showRoomQrDialog = true },
                    onOpenSettings = { showSettings = true }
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
                        onEnterFullscreen = { isFullscreen = true },
                        onOpenDiagnostics = { showSyncDiagnostics = true },
                        momentClusters = momentClusters,
                        onSendMoment = { reaction ->
                            viewModel.sendMoment(reaction.emoji, reaction.label, telemetry.positionMs)
                        },
                        onSeekToMoment = viewModel::jumpToPosition
                    )

                    if (!isOnline) {
                        OfflineStatusBanner(
                            onRetry = { viewModel.forceReSync() },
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
                Column(modifier = mod.matteSurface(shape = RoundedCornerShape(20.dp), elevated = false)) {
                    SecondaryTabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.primary,
                        divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            modifier = Modifier.tvFocusHalo(RoundedCornerShape(8.dp)).testTag("tab_chat")
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(stringResource(R.string.room_tab_chat), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            modifier = Modifier.tvFocusHalo(RoundedCornerShape(8.dp)).testTag("tab_queue")
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Outlined.PlaylistPlay, contentDescription = null, modifier = Modifier.size(17.dp))
                                Text(
                                    text = if (queue.isNotEmpty()) stringResource(R.string.room_tab_queue_count, queue.size) else stringResource(R.string.room_tab_queue),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Tab(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            modifier = Modifier.tvFocusHalo(RoundedCornerShape(8.dp)).testTag("tab_library")
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Outlined.Movie, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(stringResource(R.string.room_tab_library), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (selectedTab) {
                            0 -> ChatPanel(
                                messages = messages,
                                currentUserId = viewModel.currentUserId,
                                currentVideoPositionMs = telemetry.positionMs,
                                messageReactions = messageReactions,
                                isHost = room?.hostUid == viewModel.currentUserId,
                                isTv = foldState.isTv,
                                isRecordingVoice = isRecordingVoiceNote,
                                recordElapsedMs = voiceRecordElapsedMs,
                                voicePlayback = voiceNotePlayback,
                                onSendMessage = { text, attachTs, replyTo ->
                                    viewModel.sendChatMessage(text, attachTs, replyTo)
                                },
                                onSendSticker = viewModel::sendSticker,
                                onToggleReaction = viewModel::toggleMessageReaction,
                                onDeleteMessage = viewModel::deleteChatMessage,
                                onPinAsMoment = viewModel::pinMessageAsMoment,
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
                                canRemove = { item -> item.addedByUid == viewModel.currentUserId || room?.hostUid == viewModel.currentUserId }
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

            when {
                foldState.isTabletop -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        playerSection(
                            Modifier
                                .weight(foldState.hingeTopRatio)
                                .fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(foldState.hingeGapDp))
                        commsSection(
                            Modifier
                                .weight((1f - foldState.hingeTopRatio).coerceAtLeast(0.25f))
                                .fillMaxWidth()
                        )
                    }
                }
                foldState.isBook -> {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        playerSection(
                            Modifier
                                .weight(foldState.hingeStartRatio)
                                .fillMaxHeight()
                        )
                        Spacer(modifier = Modifier.width(foldState.hingeGapDp))
                        commsSection(
                            Modifier
                                .weight((1f - foldState.hingeStartRatio).coerceAtLeast(0.25f))
                                .fillMaxHeight()
                        )
                    }
                }
                isSideBySide -> {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        playerSection(Modifier.weight(1.52f).fillMaxHeight())
                        commsSection(Modifier.weight(1f).fillMaxHeight())
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        playerSection(Modifier.fillMaxWidth())
                        commsSection(Modifier.weight(1f).fillMaxWidth())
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
            SettingsSheet(settings = settings, settingsStore = settingsStore, onDismiss = { showSettings = false })
        }
        if (showRoomQrDialog) {
            RoomInviteQrDialog(
                roomCode = viewModel.roomCode,
                roomTitle = room?.title.orEmpty(),
                onDismiss = { showRoomQrDialog = false }
            )
        }
        if (showSyncDiagnostics) {
            RoomDiagnosticsDialog(
                diagnostics = syncDiagnostics,
                onForceSync = viewModel::forceReSync,
                onResetCounters = viewModel::resetSyncDiagnostics,
                onDismiss = { showSyncDiagnostics = false }
            )
        }
    }
}
