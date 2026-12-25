package com.syncora.app.ui.room

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.syncora.app.data.AudioRouteControl
import com.syncora.app.data.LibraryCategory
import com.syncora.app.data.LibraryItem
import com.syncora.app.data.LocalPlayerTelemetry
import com.syncora.app.data.MediaSourceType
import com.syncora.app.data.MediaUrlParser
import com.syncora.app.data.MessageReaction
import com.syncora.app.data.Participant
import com.syncora.app.data.PhaseSyncSticker
import com.syncora.app.data.PlaybackSyncEngine
import com.syncora.app.data.QueueItem
import com.syncora.app.data.RoomMessage
import com.syncora.app.data.RoomMoment
import com.syncora.app.data.RoomRepository
import com.syncora.app.data.SyncDiagnosticsRecorder
import com.syncora.app.data.SyncDiagnosticsSnapshot
import com.syncora.app.data.SyncLockStatus
import com.syncora.app.data.VoiceNoteManager
import com.syncora.app.data.VoiceNotePlaybackState
import com.syncora.app.data.WatchRoom
import com.syncora.app.data.extractFirestoreMessage
import com.syncora.app.data.formatTimecode
import com.syncora.app.ui.components.PlayerCommand
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

class RoomViewModel(
    appContext: Context,
    private val repository: RoomRepository,
    val roomCode: String,
    val currentUserId: String
) : ViewModel() {

    private val voiceNoteManager = VoiceNoteManager(
        context = appContext,
        scope = viewModelScope
    )
    val isRecordingVoiceNote: StateFlow<Boolean> = voiceNoteManager.isRecording
    val voiceRecordElapsedMs: StateFlow<Long> = voiceNoteManager.recordElapsedMs
    val voiceNotePlayback: StateFlow<VoiceNotePlaybackState> = voiceNoteManager.playback

    private val _room = MutableStateFlow<WatchRoom?>(null)
    val room: StateFlow<WatchRoom?> = _room.asStateFlow()

    private val _roomError = MutableStateFlow<String?>(null)
    val roomError: StateFlow<String?> = _roomError.asStateFlow()

    val participants: StateFlow<List<Participant>> = repository.observeParticipants(roomCode, currentUserId)
        .catch { err ->
            val fsErr = generateSequence(err) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && err is CancellationException) throw err
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    /** Lower video volume while recording or playing a voice message. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val videoVolumeMultiplier: StateFlow<Float> = combine(
        isRecordingVoiceNote,
        voiceNotePlayback
    ) { recording, playback ->
        if (recording || playback.isPlaying) 0.15f else 1.0f
    }
        .transformLatest { target ->
            if (target < 1.0f) {
                emit(target)
            } else {
                delay(650L)
                emit(1.0f)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 1.0f)

    val messages: StateFlow<List<RoomMessage>> = repository.observeMessages(roomCode, currentUserId)
        .catch { err ->
            val fsErr = generateSequence(err) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && err is CancellationException) throw err
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val visibleMessages: StateFlow<List<RoomMessage>> = messages
        .map(AudioRouteControl::filterVisibleMessages)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val messageReactions: StateFlow<Map<String, List<MessageReaction>>> =
        repository.observeMessageReactions(roomCode, currentUserId)
            .map { list -> list.groupBy { it.messageId } }
            .catch { err ->
                val fsErr = generateSequence(err) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && err is CancellationException) throw err
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val audioRoutedToPhone: StateFlow<Boolean> = messages
        .map { list -> AudioRouteControl.isAudioRoutedToPhone(list, currentUserId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    private val _localMuted = MutableStateFlow(false)
    val localMuted: StateFlow<Boolean> = _localMuted.asStateFlow()

    val queue: StateFlow<List<QueueItem>> = repository.observeQueue(roomCode, currentUserId)
        .catch { err ->
            val fsErr = generateSequence(err) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && err is CancellationException) throw err
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val moments: StateFlow<List<RoomMoment>> = repository.observeMoments(roomCode, currentUserId)
        .catch { err ->
            val fsErr = generateSequence(err) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && err is CancellationException) throw err
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeMoments: StateFlow<List<RoomMoment>> = combine(moments, _room) { allMoments, currentRoom ->
        val activeUrl = currentRoom?.mediaUrl?.trim().orEmpty()
        if (activeUrl.isEmpty()) {
            allMoments
        } else {
            allMoments.filter { it.mediaUrl.isBlank() || it.mediaUrl.trim().equals(activeUrl, ignoreCase = true) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val libraryItems: StateFlow<List<LibraryItem>> = repository.observeLibrary(currentUserId)
        .catch { err ->
            val fsErr = generateSequence(err) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && err is CancellationException) throw err
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val friendUids: StateFlow<Set<String>> = repository.observeFriends(currentUserId)
        .map { list -> list.mapTo(mutableSetOf()) { it.friendUid } }
        .catch { err ->
            val fsErr = generateSequence(err) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && err is CancellationException) throw err
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptySet())

    private val _localTelemetry = MutableStateFlow(LocalPlayerTelemetry())
    val localTelemetry: StateFlow<LocalPlayerTelemetry> = _localTelemetry.asStateFlow()

    private val _syncLockEnabled = MutableStateFlow(true)
    val syncLockEnabled: StateFlow<Boolean> = _syncLockEnabled.asStateFlow()

    private val _driftMs = MutableStateFlow(0L)
    val driftMs: StateFlow<Long> = _driftMs.asStateFlow()

    private val _syncStatus = MutableStateFlow(SyncLockStatus.STANDBY)
    val syncStatus: StateFlow<SyncLockStatus> = _syncStatus.asStateFlow()

    private val diagnosticsRecorder = SyncDiagnosticsRecorder()
    private val _syncDiagnostics = MutableStateFlow(SyncDiagnosticsSnapshot())
    val syncDiagnostics: StateFlow<SyncDiagnosticsSnapshot> = _syncDiagnostics.asStateFlow()

    private val _playerCommand = MutableStateFlow<PlayerCommand?>(null)
    val playerCommand: StateFlow<PlayerCommand?> = _playerCommand.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val commandCounter = AtomicLong(1L)
    private var lastAppliedSeq = -1L
    private var lastRecordedHistoryKey = ""
    private var lastAutoCorrectAtMs = 0L
    private var lastSyncWriteAtMs = 0L
    private var lastSyncWritePlaying: Boolean? = null
    private var lastSyncWriteRate: Double = 1.0
    private var lastSyncWritePosMs: Long = -1L
    private var isNudgingRate = false
    private var isSendingChat = false
    private var isSendingSticker = false
    private var isSendingVoiceNote = false
    private var isTogglingAudioRoute = false

    init {
        viewModelScope.launch {
            repository.upsertParticipant(roomCode, inVoice = false, micMuted = false, deafened = false, speaking = false)
        }

        // Observe room state & trigger remote sync commands
        viewModelScope.launch {
            repository.observeRoom(roomCode, currentUserId)
                .catch { err ->
                    val fsErr = generateSequence(err) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && err is CancellationException) throw err
                    _roomError.value = extractFirestoreMessage(fsErr ?: err, "Unable to sync room state.")
                }
                .collect { incomingRoom ->
                    if (incomingRoom == null) {
                        _room.value = null
                        _roomError.value = "This watch room no longer exists."
                        return@collect
                    }
                    _room.value = incomingRoom
                    _roomError.value = null
                    handleIncomingRoomState(incomingRoom)
                }
        }


    }

    private fun handleIncomingRoomState(incoming: WatchRoom) {
        if (incoming.parsedMediaType == MediaSourceType.NONE) {
            _syncStatus.value = SyncLockStatus.STANDBY
            _driftMs.value = 0L
            return
        }
        val mediaKey = "${incoming.parsedMediaType.wire}|${incoming.youtubeId}|${incoming.mediaUrl}"
        if (mediaKey != lastRecordedHistoryKey && incoming.mediaUrl.isNotBlank()) {
            lastRecordedHistoryKey = mediaKey
            viewModelScope.launch {
                repository.recordWatchHistory(incoming, incoming.positionMs)
            }
        }
        if (!_syncLockEnabled.value) {
            _syncStatus.value = SyncLockStatus.DECOUPLED
            return
        }

        val isInitialJoin = lastAppliedSeq < 0L
        val isNewSeq = incoming.syncSeq > lastAppliedSeq
        val fromPeer = incoming.stateUpdatedBy != currentUserId

        if (isInitialJoin || (isNewSeq && fromPeer)) {
            lastAppliedSeq = incoming.syncSeq
            isNudgingRate = false
            val targetPos = incoming.expectedPositionMs(serverClockOffsetMs = repository.serverClockOffsetMs)
            _syncStatus.value = SyncLockStatus.SYNCING
            _playerCommand.value = if (incoming.playing) {
                PlayerCommand.PlayAt(commandCounter.incrementAndGet(), targetPos, incoming.playbackRate)
            } else {
                PlayerCommand.PauseAt(commandCounter.incrementAndGet(), targetPos, incoming.playbackRate)
            }
        } else if (incoming.syncSeq > lastAppliedSeq) {
            lastAppliedSeq = incoming.syncSeq
        }
    }

    fun onLocalTelemetry(telemetry: LocalPlayerTelemetry) {
        _localTelemetry.value = telemetry
        val currentRoom = _room.value ?: return
        if (currentRoom.parsedMediaType == MediaSourceType.NONE) {
            _syncStatus.value = SyncLockStatus.STANDBY
            _driftMs.value = 0L
            return
        }
        if (!_syncLockEnabled.value) {
            _syncStatus.value = SyncLockStatus.DECOUPLED
            return
        }

        val now = System.currentTimeMillis()
        val expected = currentRoom.expectedPositionMs(nowLocalMs = now, serverClockOffsetMs = repository.serverClockOffsetMs)
        val decision = PlaybackSyncEngine.evaluateTick(
            PlaybackSyncEngine.SyncTickInput(
                syncLockEnabled = _syncLockEnabled.value,
                mediaType = currentRoom.parsedMediaType,
                roomPlaying = currentRoom.playing,
                roomRate = currentRoom.playbackRate,
                expectedPositionMs = expected,
                localPositionMs = telemetry.positionMs,
                localPlaying = telemetry.playing,
                localReady = telemetry.ready,
                localBuffering = telemetry.buffering,
                currentlyNudging = isNudgingRate,
                nowMs = now,
                lastAutoCorrectAtMs = lastAutoCorrectAtMs
            )
        )

        _driftMs.value = decision.driftMs
        _syncStatus.value = decision.status
        isNudgingRate = decision.nextNudging
        lastAutoCorrectAtMs = decision.nextLastAutoCorrectAtMs

        diagnosticsRecorder.recordTelemetry(
            driftMs = decision.driftMs,
            buffering = telemetry.buffering,
            expectingPlayback = currentRoom.playing && _syncLockEnabled.value,
            nowMs = now
        )
        diagnosticsRecorder.recordAction(decision.action)

        when (decision.action) {
            PlaybackSyncEngine.CorrectionAction.SET_RATE -> {
                _playerCommand.value = PlayerCommand.SetRate(commandCounter.incrementAndGet(), decision.targetRate)
            }
            PlaybackSyncEngine.CorrectionAction.PLAY_AT -> {
                _playerCommand.value = PlayerCommand.PlayAt(
                    commandCounter.incrementAndGet(),
                    decision.targetPositionMs,
                    decision.targetRate
                )
            }
            PlaybackSyncEngine.CorrectionAction.PAUSE_AT -> {
                _playerCommand.value = PlayerCommand.PauseAt(
                    commandCounter.incrementAndGet(),
                    decision.targetPositionMs,
                    decision.targetRate
                )
            }
            PlaybackSyncEngine.CorrectionAction.NONE -> Unit
        }

        _syncDiagnostics.value = diagnosticsRecorder.snapshot(
            status = decision.status,
            driftMs = decision.driftMs,
            clockOffsetMs = repository.serverClockOffsetMs,
            effectiveRate = if (decision.action == PlaybackSyncEngine.CorrectionAction.SET_RATE) decision.targetRate else telemetry.playbackRate,
            mediaType = currentRoom.parsedMediaType,
            nowMs = now
        )
    }

    private fun shouldEmitSyncWrite(playing: Boolean, positionMs: Long, rate: Double): Boolean {
        val now = System.currentTimeMillis()
        val elapsed = now - lastSyncWriteAtMs
        val sameMode = lastSyncWritePlaying == playing && abs(lastSyncWriteRate - rate) < 0.01
        val expectedPrevPos = if (playing && lastSyncWritePosMs >= 0L) {
            lastSyncWritePosMs + (elapsed.coerceAtLeast(0L) * rate).toLong()
        } else {
            lastSyncWritePosMs
        }
        val posDelta = if (expectedPrevPos >= 0L) abs(positionMs - expectedPrevPos) else Long.MAX_VALUE
        if (sameMode && elapsed < 1200L && posDelta < 450L) {
            return false
        }
        lastSyncWriteAtMs = now
        lastSyncWritePlaying = playing
        lastSyncWriteRate = rate
        lastSyncWritePosMs = positionMs
        return true
    }

    fun onUserPlayStateChanged(playing: Boolean, positionMs: Long, rate: Double) {
        val currentRoom = _room.value ?: return
        if (!_syncLockEnabled.value || currentRoom.parsedMediaType == MediaSourceType.NONE) return
        if (!shouldEmitSyncWrite(playing, positionMs, rate)) return
        val prevSeq = lastAppliedSeq
        val nextSeq = currentRoom.syncSeq + 1L
        lastAppliedSeq = nextSeq
        viewModelScope.launch {
            repository.syncPlaybackState(roomCode, playing, positionMs, rate, nextSeq)
                .onFailure {
                    if (lastAppliedSeq == nextSeq) lastAppliedSeq = prevSeq
                }
        }
    }

    fun onUserSeeked(positionMs: Long) {
        val currentRoom = _room.value ?: return
        if (!_syncLockEnabled.value || currentRoom.parsedMediaType == MediaSourceType.NONE) return
        val playing = _localTelemetry.value.playing
        val rate = _localTelemetry.value.playbackRate
        if (!shouldEmitSyncWrite(playing, positionMs, rate)) return
        val prevSeq = lastAppliedSeq
        val nextSeq = currentRoom.syncSeq + 1L
        lastAppliedSeq = nextSeq
        viewModelScope.launch {
            repository.syncPlaybackState(
                roomCode = roomCode,
                playing = playing,
                positionMs = positionMs,
                playbackRate = rate,
                nextSeq = nextSeq
            ).onFailure {
                if (lastAppliedSeq == nextSeq) lastAppliedSeq = prevSeq
            }
        }
    }

    fun forceReSync() {
        val currentRoom = _room.value ?: return
        if (currentRoom.parsedMediaType == MediaSourceType.NONE) return
        _syncLockEnabled.value = true
        isNudgingRate = false
        val now = System.currentTimeMillis()
        val target = currentRoom.expectedPositionMs(nowLocalMs = now, serverClockOffsetMs = repository.serverClockOffsetMs)
        _syncStatus.value = SyncLockStatus.SYNCING
        lastAutoCorrectAtMs = now
        diagnosticsRecorder.recordManualJump()
        _playerCommand.value = if (currentRoom.playing) {
            PlayerCommand.PlayAt(commandCounter.incrementAndGet(), target, currentRoom.playbackRate)
        } else {
            PlayerCommand.PauseAt(commandCounter.incrementAndGet(), target, currentRoom.playbackRate)
        }
        _syncDiagnostics.value = diagnosticsRecorder.snapshot(
            status = SyncLockStatus.SYNCING,
            driftMs = _driftMs.value,
            clockOffsetMs = repository.serverClockOffsetMs,
            effectiveRate = currentRoom.playbackRate,
            mediaType = currentRoom.parsedMediaType,
            nowMs = now
        )
        _toastMessage.value = "Phase re-locked"
    }

    fun resetSyncDiagnostics() {
        val currentRoom = _room.value
        val now = System.currentTimeMillis()
        diagnosticsRecorder.reset()
        _syncDiagnostics.value = diagnosticsRecorder.snapshot(
            status = _syncStatus.value,
            driftMs = _driftMs.value,
            clockOffsetMs = repository.serverClockOffsetMs,
            effectiveRate = _localTelemetry.value.playbackRate,
            mediaType = currentRoom?.parsedMediaType ?: MediaSourceType.NONE,
            nowMs = now
        )
    }

    fun togglePlayPause() {
        val currentRoom = _room.value ?: return
        if (currentRoom.parsedMediaType == MediaSourceType.NONE) return
        val nextPlaying = !_localTelemetry.value.playing
        val pos = _localTelemetry.value.positionMs
        val rate = currentRoom.playbackRate
        isNudgingRate = false
        _localTelemetry.value = _localTelemetry.value.copy(playing = nextPlaying)
        _playerCommand.value = if (nextPlaying) {
            PlayerCommand.PlayAt(commandCounter.incrementAndGet(), pos, rate)
        } else {
            PlayerCommand.PauseAt(commandCounter.incrementAndGet(), pos, rate)
        }
        onUserPlayStateChanged(nextPlaying, pos, rate)
    }

    fun seekRelative(deltaMs: Long) {
        val target = (_localTelemetry.value.positionMs + deltaMs).coerceAtLeast(0L)
        jumpToPosition(target)
    }

    fun toggleSyncLock() {
        val next = !_syncLockEnabled.value
        _syncLockEnabled.value = next
        if (next) {
            forceReSync()
        } else {
            _syncStatus.value = SyncLockStatus.DECOUPLED
        }
    }

    fun setPlaybackRate(rate: Double) {
        val currentRoom = _room.value ?: return
        val clamped = rate.coerceIn(0.25, 4.0)
        _playerCommand.value = PlayerCommand.SetRate(commandCounter.incrementAndGet(), clamped)
        if (_syncLockEnabled.value && currentRoom.parsedMediaType != MediaSourceType.NONE) {
            val prevSeq = lastAppliedSeq
            val nextSeq = currentRoom.syncSeq + 1L
            lastAppliedSeq = nextSeq
            viewModelScope.launch {
                repository.syncPlaybackState(
                    roomCode = roomCode,
                    playing = _localTelemetry.value.playing,
                    positionMs = _localTelemetry.value.positionMs,
                    playbackRate = clamped,
                    nextSeq = nextSeq
                ).onFailure {
                    if (lastAppliedSeq == nextSeq) lastAppliedSeq = prevSeq
                }
            }
        }
    }

    fun jumpToPosition(positionMs: Long) {
        val currentRoom = _room.value ?: return
        _playerCommand.value = PlayerCommand.SeekTo(commandCounter.incrementAndGet(), positionMs)
        if (_syncLockEnabled.value && currentRoom.parsedMediaType != MediaSourceType.NONE) {
            val prevSeq = lastAppliedSeq
            val nextSeq = currentRoom.syncSeq + 1L
            lastAppliedSeq = nextSeq
            viewModelScope.launch {
                repository.syncPlaybackState(
                    roomCode = roomCode,
                    playing = _localTelemetry.value.playing,
                    positionMs = positionMs,
                    playbackRate = currentRoom.playbackRate,
                    nextSeq = nextSeq
                ).onFailure {
                    if (lastAppliedSeq == nextSeq) lastAppliedSeq = prevSeq
                }
            }
        }
    }

    fun loadMediaLink(
        rawUrl: String,
        customTitle: String = "",
        posterUrl: String = "",
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        val parsed = MediaUrlParser.parse(rawUrl, customTitle).getOrElse { err ->
            onResult(Result.failure(err))
            _toastMessage.value = err.message
            return
        }
        val prevSeq = lastAppliedSeq
        val nextSeq = (_room.value?.syncSeq ?: 0L) + 1L
        lastAppliedSeq = nextSeq
        isNudgingRate = false
        viewModelScope.launch {
            val res = repository.loadMedia(roomCode, parsed, nextSeq, autoPlay = true, posterUrl = posterUrl)
            onResult(res)
            res.onSuccess {
                _toastMessage.value = "Loaded ${parsed.suggestedTitle}"
                val snapshotRoom = WatchRoom(
                    roomCode = roomCode,
                    mediaUrl = parsed.normalizedUrl,
                    mediaTitle = parsed.suggestedTitle,
                    mediaType = parsed.type.wire,
                    youtubeId = parsed.youtubeId,
                    posterUrl = posterUrl
                )
                lastRecordedHistoryKey = "${parsed.type.wire}|${parsed.youtubeId}|${parsed.normalizedUrl}"
                repository.recordWatchHistory(snapshotRoom, 0L)
            }.onFailure { err ->
                if (lastAppliedSeq == nextSeq) lastAppliedSeq = prevSeq
                _toastMessage.value = extractFirestoreMessage(err, "Failed to load link.")
            }
        }
    }

    fun enqueueMediaLink(
        rawUrl: String,
        customTitle: String = "",
        posterUrl: String = "",
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        val parsed = MediaUrlParser.parse(rawUrl, customTitle).getOrElse { err ->
            onResult(Result.failure(err))
            _toastMessage.value = err.message
            return
        }
        viewModelScope.launch {
            val res = repository.addToQueue(roomCode, parsed, posterUrl)
            onResult(res)
            res.onSuccess {
                _toastMessage.value = "Queued ${parsed.suggestedTitle}"
            }.onFailure { err ->
                _toastMessage.value = extractFirestoreMessage(err, "Failed to queue link.")
            }
        }
    }

    fun loadFromLibrary(item: LibraryItem) {
        loadMediaLink(item.mediaUrl, item.title, item.resolvedPosterUrl)
    }

    fun enqueueFromLibrary(item: LibraryItem) {
        enqueueMediaLink(item.mediaUrl, item.title, item.resolvedPosterUrl)
    }

    fun addLibraryItem(
        title: String,
        url: String,
        posterUrl: String,
        category: LibraryCategory,
        note: String
    ) {
        viewModelScope.launch {
            repository.addLibraryItem(title, url, posterUrl, category, note)
                .onSuccess { _toastMessage.value = "Saved to Library" }
                .onFailure { err ->
                    _toastMessage.value = extractFirestoreMessage(err, "Failed to save to library.")
                }
        }
    }

    fun deleteLibraryItem(item: LibraryItem) {
        viewModelScope.launch {
            repository.deleteLibraryItem(item.id)
                .onFailure { err ->
                    _toastMessage.value = extractFirestoreMessage(err, "Failed to remove item.")
                }
        }
    }

    fun playFromQueue(item: QueueItem) {
        val canRemove = item.addedByUid == currentUserId || _room.value?.hostUid == currentUserId
        loadMediaLink(item.mediaUrl, item.mediaTitle, item.resolvedPosterUrl) { res ->
            if (res.isSuccess && canRemove) {
                viewModelScope.launch { repository.removeFromQueue(roomCode, item.id) }
            }
        }
    }

    fun removeFromQueue(item: QueueItem) {
        viewModelScope.launch {
            repository.removeFromQueue(roomCode, item.id)
                .onFailure { err ->
                    _toastMessage.value = extractFirestoreMessage(err, "Unable to remove queue item.")
                }
        }
    }

    fun sendChatMessage(
        text: String,
        attachTimestamp: Boolean,
        replyTo: RoomMessage? = null
    ) {
        if (isSendingChat || text.isBlank()) return
        isSendingChat = true
        val ts = if (attachTimestamp) _localTelemetry.value.positionMs else null
        viewModelScope.launch {
            try {
                repository.sendMessage(
                    roomCode = roomCode,
                    text = text,
                    kind = "CHAT",
                    videoPositionMs = ts,
                    replyToId = replyTo?.id.orEmpty(),
                    replyToSender = replyTo?.senderName.orEmpty(),
                    replyToText = replyTo?.text?.take(140).orEmpty()
                )
                    .onFailure { err ->
                        _toastMessage.value = extractFirestoreMessage(err, "Message failed to send.")
                    }
            } finally {
                isSendingChat = false
            }
        }
    }

    fun deleteChatMessage(message: RoomMessage) {
        if (message.id.isBlank()) return
        viewModelScope.launch {
            repository.deleteMessage(roomCode, message.id)
                .onFailure { err ->
                    _toastMessage.value = extractFirestoreMessage(err, "Could not delete message.")
                }
        }
    }

    fun toggleMessageReaction(messageId: String, emoji: String) {
        viewModelScope.launch {
            repository.toggleMessageReaction(roomCode, messageId, emoji)
                .onFailure { err ->
                    _toastMessage.value = extractFirestoreMessage(err, "Could not react.")
                }
        }
    }

    fun pinMessageAsMoment(message: RoomMessage) {
        val pos = if (message.hasTimestamp) message.videoPositionMs else _localTelemetry.value.positionMs
        sendMoment("📌", message.text.take(60), pos)
        _toastMessage.value = "Saved to moments"
    }

    fun sendSticker(sticker: PhaseSyncSticker) {
        if (isSendingSticker) return
        isSendingSticker = true
        val posMs = _localTelemetry.value.positionMs.coerceAtLeast(0L)
        val mediaUrl = _room.value?.mediaUrl.orEmpty()
        viewModelScope.launch {
            try {
                repository.sendMessage(
                    roomCode = roomCode,
                    text = "[Sticker: ${sticker.label}]",
                    kind = "STICKER",
                    videoPositionMs = posMs,
                    stickerId = sticker.id
                ).onSuccess {
                    if (mediaUrl.isNotBlank() || posMs > 0L) {
                        repository.addMoment(
                            roomCode = roomCode,
                            emoji = sticker.glyph,
                            label = sticker.label,
                            mediaUrl = mediaUrl,
                            videoPositionMs = posMs
                        )
                    }
                }.onFailure { err ->
                    _toastMessage.value = extractFirestoreMessage(err, "Sticker failed to send.")
                }
            } finally {
                isSendingSticker = false
            }
        }
    }

    fun sendMoment(emoji: String, label: String, positionMs: Long = _localTelemetry.value.positionMs) {
        val safePos = positionMs.coerceIn(0L, 86_400_000L)
        val mediaUrl = _room.value?.mediaUrl.orEmpty()
        viewModelScope.launch {
            repository.addMoment(
                roomCode = roomCode,
                emoji = emoji,
                label = label,
                mediaUrl = mediaUrl,
                videoPositionMs = safePos
            ).onFailure { err ->
                _toastMessage.value = extractFirestoreMessage(err, "Could not save reaction moment.")
            }
        }
    }

    fun startVoiceNoteRecording() {
        voiceNoteManager.startRecording(
            onMaxReached = { stopAndSendVoiceNote() }
        ).onFailure { err ->
            _toastMessage.value = err.localizedMessage ?: "Unable to start recording."
        }
    }

    fun cancelVoiceNoteRecording() {
        voiceNoteManager.cancelRecording()
    }

    fun stopAndSendVoiceNote() {
        if (isSendingVoiceNote) return
        val note = voiceNoteManager.stopAndBuildNote().getOrElse { err ->
            _toastMessage.value = err.localizedMessage ?: "Voice message cancelled."
            return
        }
        isSendingVoiceNote = true
        viewModelScope.launch {
            try {
                repository.sendMessage(
                    roomCode = roomCode,
                    text = "Voice note · ${formatTimecode(note.durationMs)}",
                    kind = "VOICE",
                    videoPositionMs = null,
                    audioData = note.dataUri,
                    audioDurationMs = note.durationMs
                ).onFailure { err ->
                    _toastMessage.value = extractFirestoreMessage(err, "Voice message failed to send.")
                }
            } finally {
                isSendingVoiceNote = false
            }
        }
    }

    fun toggleVoiceNotePlayback(message: RoomMessage) {
        voiceNoteManager.togglePlay(
            messageId = message.id,
            audioData = message.audioData,
            onError = { err -> _toastMessage.value = err }
        )
    }

    fun addParticipantAsFriend(peer: Participant) {
        if (peer.userId.isBlank() || peer.userId == currentUserId) return
        viewModelScope.launch {
            repository.sendFriendRequestFromParticipant(peer, senderProfile = null)
                .onSuccess { _toastMessage.value = "Friend request sent to ${peer.displayName}" }
                .onFailure { err ->
                    _toastMessage.value = extractFirestoreMessage(err, "Unable to send friend request.")
                }
        }
    }

    fun toggleLocalMute() {
        _localMuted.value = !_localMuted.value
    }

    fun togglePrivateAudioOnPhone() {
        if (isTogglingAudioRoute) return
        isTogglingAudioRoute = true
        val nextPhone = !audioRoutedToPhone.value
        val marker = if (nextPhone) AudioRouteControl.TARGET_PHONE else AudioRouteControl.TARGET_TV
        // Keep phone unmuted when taking audio from TV.
        if (nextPhone) _localMuted.value = false
        viewModelScope.launch {
            try {
                repository.sendMessage(roomCode, marker, kind = "SYSTEM")
                    .onFailure { err ->
                        _toastMessage.value = extractFirestoreMessage(err, "Unable to switch audio output.")
                    }
            } finally {
                isTogglingAudioRoute = false
            }
        }
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        voiceNoteManager.release()
    }
}
