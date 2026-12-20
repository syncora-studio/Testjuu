package com.example.ui.room

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LocalPlayerTelemetry
import com.example.data.MediaSourceType
import com.example.data.MediaUrlParser
import com.example.data.Participant
import com.example.data.QueueItem
import com.example.data.RoomMessage
import com.example.data.RoomRepository
import com.example.data.SyncLockStatus
import com.example.data.VoiceCallManager
import com.example.data.VoiceUiState
import com.example.data.WatchRoom
import com.example.data.extractFirestoreMessage
import com.example.ui.components.PlayerCommand
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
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
    private var lastAutoCorrectAtMs = 0L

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
        if (!_syncLockEnabled.value) {
            _syncStatus.value = SyncLockStatus.DECOUPLED
            return
        }

        val isInitialJoin = lastAppliedSeq < 0L
        val isNewSeq = incoming.syncSeq > lastAppliedSeq
        val fromPeer = incoming.stateUpdatedBy != currentUserId

        if (isInitialJoin || (isNewSeq && fromPeer)) {
            lastAppliedSeq = incoming.syncSeq
            val targetPos = incoming.expectedPositionMs()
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

        val expected = currentRoom.expectedPositionMs()
        val delta = telemetry.positionMs - expected
        _driftMs.value = delta

        val absDelta = abs(delta)
        val status = when {
            telemetry.buffering -> SyncLockStatus.SYNCING
            absDelta <= 1200L -> SyncLockStatus.LOCKED
            else -> SyncLockStatus.DRIFT
        }
        _syncStatus.value = status

        // Gentle automatic phase-lock correction when drifted > 2.2s and player is ready
        val now = System.currentTimeMillis()
        if (telemetry.ready && absDelta > 2200L && now - lastAutoCorrectAtMs > 3500L) {
            lastAutoCorrectAtMs = now
            _playerCommand.value = if (currentRoom.playing) {
                PlayerCommand.PlayAt(commandCounter.incrementAndGet(), expected, currentRoom.playbackRate)
            } else {
                PlayerCommand.PauseAt(commandCounter.incrementAndGet(), expected, currentRoom.playbackRate)
            }
        }
    }

    fun onUserPlayStateChanged(playing: Boolean, positionMs: Long, rate: Double) {
        val currentRoom = _room.value ?: return
        if (!_syncLockEnabled.value || currentRoom.parsedMediaType == MediaSourceType.NONE) return
        val nextSeq = currentRoom.syncSeq + 1L
        lastAppliedSeq = nextSeq
        viewModelScope.launch {
            repository.syncPlaybackState(roomCode, playing, positionMs, rate, nextSeq)
        }
    }

    fun onUserSeeked(positionMs: Long) {
        val currentRoom = _room.value ?: return
        if (!_syncLockEnabled.value || currentRoom.parsedMediaType == MediaSourceType.NONE) return
        val nextSeq = currentRoom.syncSeq + 1L
        lastAppliedSeq = nextSeq
        viewModelScope.launch {
            repository.syncPlaybackState(
                roomCode = roomCode,
                playing = _localTelemetry.value.playing,
                positionMs = positionMs,
                playbackRate = _localTelemetry.value.playbackRate,
                nextSeq = nextSeq
            )
        }
    }

    fun forceReSync() {
        val currentRoom = _room.value ?: return
        if (currentRoom.parsedMediaType == MediaSourceType.NONE) return
        _syncLockEnabled.value = true
        val target = currentRoom.expectedPositionMs()
        _syncStatus.value = SyncLockStatus.SYNCING
        lastAutoCorrectAtMs = System.currentTimeMillis()
        _playerCommand.value = if (currentRoom.playing) {
            PlayerCommand.PlayAt(commandCounter.incrementAndGet(), target, currentRoom.playbackRate)
        } else {
            PlayerCommand.PauseAt(commandCounter.incrementAndGet(), target, currentRoom.playbackRate)
        }
        _toastMessage.value = "Phase re-locked"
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
            val nextSeq = currentRoom.syncSeq + 1L
            lastAppliedSeq = nextSeq
            viewModelScope.launch {
                repository.syncPlaybackState(
                    roomCode = roomCode,
                    playing = _localTelemetry.value.playing,
                    positionMs = _localTelemetry.value.positionMs,
                    playbackRate = clamped,
                    nextSeq = nextSeq
                )
            }
        }
    }

    fun jumpToPosition(positionMs: Long) {
        val currentRoom = _room.value ?: return
        _playerCommand.value = PlayerCommand.SeekTo(commandCounter.incrementAndGet(), positionMs)
        if (_syncLockEnabled.value && currentRoom.parsedMediaType != MediaSourceType.NONE) {
            val nextSeq = currentRoom.syncSeq + 1L
            lastAppliedSeq = nextSeq
            viewModelScope.launch {
                repository.syncPlaybackState(
                    roomCode = roomCode,
                    playing = _localTelemetry.value.playing,
                    positionMs = positionMs,
                    playbackRate = currentRoom.playbackRate,
                    nextSeq = nextSeq
                )
            }
        }
    }

    fun loadMediaLink(rawUrl: String, customTitle: String = "", onResult: (Result<Unit>) -> Unit = {}) {
        val parsed = MediaUrlParser.parse(rawUrl, customTitle).getOrElse { err ->
            onResult(Result.failure(err))
            _toastMessage.value = err.message
            return
        }
        val nextSeq = (_room.value?.syncSeq ?: 0L) + 1L
        lastAppliedSeq = nextSeq
        viewModelScope.launch {
            val res = repository.loadMedia(roomCode, parsed, nextSeq, autoPlay = true)
            onResult(res)
            res.onSuccess {
                _toastMessage.value = "Loaded ${parsed.suggestedTitle}"
            }.onFailure { err ->
                _toastMessage.value = extractFirestoreMessage(err, "Failed to load link.")
            }
        }
    }

    fun enqueueMediaLink(rawUrl: String, customTitle: String = "", onResult: (Result<Unit>) -> Unit = {}) {
        val parsed = MediaUrlParser.parse(rawUrl, customTitle).getOrElse { err ->
            onResult(Result.failure(err))
            _toastMessage.value = err.message
            return
        }
        viewModelScope.launch {
            val res = repository.addToQueue(roomCode, parsed)
            onResult(res)
            res.onSuccess {
                _toastMessage.value = "Queued ${parsed.suggestedTitle}"
            }.onFailure { err ->
                _toastMessage.value = extractFirestoreMessage(err, "Failed to queue link.")
            }
        }
    }

    fun playFromQueue(item: QueueItem) {
        val canRemove = item.addedByUid == currentUserId || _room.value?.hostUid == currentUserId
        loadMediaLink(item.mediaUrl, item.mediaTitle) { res ->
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
        val ts = if (attachTimestamp) _localTelemetry.value.positionMs else null
        viewModelScope.launch {
            repository.sendMessage(roomCode, text, kind = "CHAT", videoPositionMs = ts)
                .onFailure { err ->
                    _toastMessage.value = extractFirestoreMessage(err, "Message failed to send.")
                }
        }
    }

    fun joinVoice() = voiceManager.joinVoice()
    fun leaveVoice() = voiceManager.leaveVoice()
    fun toggleMute() = voiceManager.toggleMute()
    fun toggleDeafen() = voiceManager.toggleDeafen()
    fun toggleSpeakerphone() = voiceManager.toggleSpeakerphone()

    fun clearToast() {
        _toastMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.release()
    }
}
