package com.example.ui.room

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LibraryCategory
import com.example.data.LibraryItem
import com.example.data.LocalPlayerTelemetry
import com.example.data.MediaSourceType
import com.example.data.MediaUrlParser
import com.example.data.Participant
import com.example.data.PhaseSyncSticker
import com.example.data.QueueItem
import com.example.data.RoomMessage
import com.example.data.RoomRepository
import com.example.data.SyncLockStatus
import com.example.data.VoiceCallManager
import com.example.data.VoiceNoteManager
import com.example.data.VoiceNotePlaybackState
import com.example.data.VoiceUiState
import com.example.data.WatchRoom
import com.example.data.extractFirestoreMessage
import com.example.data.formatTimecode
import com.example.ui.components.PlayerCommand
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

    private val voiceManager = VoiceCallManager(
        context = appContext,
        repository = repository,
        roomCode = roomCode,
        selfUid = currentUserId,
        scope = viewModelScope
    )

    val voiceState: StateFlow<VoiceUiState> = voiceManager.state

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

    /**
     * Smoothly lowers video volume when voice-call participants speak or while recording/playing
     * voice messages so conversations and voice notes remain clearly audible.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val videoVolumeMultiplier: StateFlow<Float> = combine(
        voiceState,
        participants,
        isRecordingVoiceNote,
        voiceNotePlayback
    ) { vs, peers, rec, pb ->
        val voiceNoteBusy = rec || pb.isPlaying
        val remotePeerTalking = !vs.deafened && (
            vs.remoteSpeaking ||
                peers.any { it.userId != currentUserId && it.inVoice && it.speaking }
            )
        val selfTalkingInCall = vs.connected && !vs.micMuted && vs.localSpeaking
        when {
            voiceNoteBusy -> 0.15f
            remotePeerTalking -> 0.22f
            selfTalkingInCall -> 0.38f
            else -> 1.0f
        }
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

    val queue: StateFlow<List<QueueItem>> = repository.observeQueue(roomCode, currentUserId)
        .catch { err ->
            val fsErr = generateSequence(err) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && err is CancellationException) throw err
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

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
                        _roomError.value = "This watch lab no longer exists."
                        return@collect
                    }
                    _room.value = incomingRoom
                    _roomError.value = null
                    handleIncomingRoomState(incomingRoom)
                }
        }

        // Drive WebRTC peer mesh updates from participant presence
        viewModelScope.launch {
            participants.collect { list ->
                voiceManager.onParticipantsUpdated(list)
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

        val expected = currentRoom.expectedPositionMs(serverClockOffsetMs = repository.serverClockOffsetMs)
        val delta = telemetry.positionMs - expected
        _driftMs.value = delta

        val absDelta = abs(delta)
        val now = System.currentTimeMillis()
        val nominalRate = currentRoom.playbackRate.coerceIn(0.25, 4.0)

        val status = when {
            telemetry.buffering -> SyncLockStatus.SYNCING
            absDelta <= 350L -> {
                if (isNudgingRate) {
                    isNudgingRate = false
                    _playerCommand.value = PlayerCommand.SetRate(commandCounter.incrementAndGet(), nominalRate)
                }
                SyncLockStatus.LOCKED
            }
            absDelta <= 1800L && currentRoom.playing && telemetry.ready -> {
                val canSmoothNudge = currentRoom.parsedMediaType != MediaSourceType.YOUTUBE
                if (canSmoothNudge && now - lastAutoCorrectAtMs > 1200L) {
                    lastAutoCorrectAtMs = now
                    isNudgingRate = true
                    val factor = if (delta < 0L) 1.06 else 0.94
                    val nudgeRate = (nominalRate * factor).coerceIn(0.5, 2.0)
                    _playerCommand.value = PlayerCommand.SetRate(commandCounter.incrementAndGet(), nudgeRate)
                }
                SyncLockStatus.NUDGING
            }
            else -> SyncLockStatus.DRIFT
        }
        _syncStatus.value = status

        // Hard phase re-lock if drifted > 1.8s (or paused mismatch > 500ms)
        val pausedMismatch = !currentRoom.playing && absDelta > 500L
        if (telemetry.ready && (absDelta > 1800L || pausedMismatch) && now - lastAutoCorrectAtMs > 2400L) {
            lastAutoCorrectAtMs = now
            isNudgingRate = false
            _playerCommand.value = if (currentRoom.playing) {
                PlayerCommand.PlayAt(commandCounter.incrementAndGet(), expected, nominalRate)
            } else {
                PlayerCommand.PauseAt(commandCounter.incrementAndGet(), expected, nominalRate)
            }
        }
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
        val target = currentRoom.expectedPositionMs(serverClockOffsetMs = repository.serverClockOffsetMs)
        _syncStatus.value = SyncLockStatus.SYNCING
        lastAutoCorrectAtMs = System.currentTimeMillis()
        _playerCommand.value = if (currentRoom.playing) {
            PlayerCommand.PlayAt(commandCounter.incrementAndGet(), target, currentRoom.playbackRate)
        } else {
            PlayerCommand.PauseAt(commandCounter.incrementAndGet(), target, currentRoom.playbackRate)
        }
        _toastMessage.value = "Phase re-locked"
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

    fun sendChatMessage(text: String, attachTimestamp: Boolean) {
        if (isSendingChat || text.isBlank()) return
        isSendingChat = true
        val ts = if (attachTimestamp) _localTelemetry.value.positionMs else null
        viewModelScope.launch {
            try {
                repository.sendMessage(roomCode, text, kind = "CHAT", videoPositionMs = ts)
                    .onFailure { err ->
                        _toastMessage.value = extractFirestoreMessage(err, "Message failed to send.")
                    }
            } finally {
                isSendingChat = false
            }
        }
    }

    fun sendSticker(sticker: PhaseSyncSticker) {
        if (isSendingSticker) return
        isSendingSticker = true
        viewModelScope.launch {
            try {
                repository.sendMessage(
                    roomCode = roomCode,
                    text = "[Sticker: ${sticker.label}]",
                    kind = "STICKER",
                    videoPositionMs = null,
                    stickerId = sticker.id
                ).onFailure { err ->
                    _toastMessage.value = extractFirestoreMessage(err, "Sticker failed to send.")
                }
            } finally {
                isSendingSticker = false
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
            repository.addFriendFromParticipant(peer)
                .onSuccess { _toastMessage.value = "${peer.displayName} added to Friends" }
                .onFailure { err ->
                    _toastMessage.value = extractFirestoreMessage(err, "Unable to add friend.")
                }
        }
    }

    fun joinVoice() = voiceManager.joinVoice()
    fun leaveVoice() = voiceManager.leaveVoice()
    fun toggleMute() = voiceManager.toggleMute()
    fun toggleDeafen() = voiceManager.toggleDeafen()
    fun toggleSpeakerphone() = voiceManager.toggleSpeakerphone()
    fun reconnectVoice() = voiceManager.reconnectVoice()

    fun clearToast() {
        _toastMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.release()
        voiceNoteManager.release()
    }
}
