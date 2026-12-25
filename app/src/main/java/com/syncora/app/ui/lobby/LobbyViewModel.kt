package com.syncora.app.ui.lobby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.syncora.app.data.FriendRecord
import com.syncora.app.data.FriendRequest
import com.syncora.app.data.LibraryCategory
import com.syncora.app.data.LibraryItem
import com.syncora.app.data.RoomInvite
import com.syncora.app.data.RoomRepository
import com.syncora.app.data.TvPairing
import com.syncora.app.data.TvPairingStore
import com.syncora.app.data.UiState
import com.syncora.app.data.UserProfile
import com.syncora.app.data.WatchHistoryEntry
import com.syncora.app.data.WatchRoom
import com.syncora.app.data.extractFirestoreMessage
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LobbyViewModel(
    private val repository: RoomRepository,
    val currentUserId: String
) : ViewModel() {

    val roomsState: StateFlow<UiState<List<WatchRoom>>> = repository.observeMyRooms(currentUserId)
        .map<List<WatchRoom>, UiState<List<WatchRoom>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            emit(UiState.Error(extractFirestoreMessage(root, "Failed to load watch rooms.")))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val libraryItems: StateFlow<List<LibraryItem>> = repository.observeLibrary(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    val userProfile: StateFlow<UserProfile?> = repository.observeUserProfile(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null
        )

    val friends: StateFlow<List<FriendRecord>> = repository.observeFriends(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    val incomingFriendRequests: StateFlow<List<FriendRequest>> =
        repository.observeIncomingFriendRequests(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = emptyList()
            )

    val outgoingFriendRequests: StateFlow<List<FriendRequest>> =
        repository.observeOutgoingFriendRequests(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = emptyList()
            )

    val incomingRoomInvites: StateFlow<List<RoomInvite>> =
        repository.observeIncomingRoomInvites(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = emptyList()
            )

    val watchHistory: StateFlow<List<WatchHistoryEntry>> = repository.observeWatchHistory(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    fun observeFriendPresence(codes: List<String>) = repository.observeFriendPresence(codes)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _errorBanner = MutableStateFlow<String?>(null)
    val errorBanner: StateFlow<String?> = _errorBanner.asStateFlow()

    private val _tvPairCode = MutableStateFlow("")
    val tvPairCode: StateFlow<String> = _tvPairCode.asStateFlow()

    private val _tvPairSession = MutableStateFlow<TvPairing?>(null)
    val tvPairSession: StateFlow<TvPairing?> = _tvPairSession.asStateFlow()

    private val _tvPairLoading = MutableStateFlow(false)
    val tvPairLoading: StateFlow<Boolean> = _tvPairLoading.asStateFlow()

    private val _tvPairError = MutableStateFlow<String?>(null)
    val tvPairError: StateFlow<String?> = _tvPairError.asStateFlow()

    private var tvPairObserveJob: Job? = null
    private var tvPairHandledRoom = ""

    init {
        viewModelScope.launch {
            repository.upsertCurrentUserProfile()
        }
        // Auto-sync any outgoing friend requests that the recipient has already accepted.
        viewModelScope.launch {
            outgoingFriendRequests.collect { list ->
                list.filter { it.status == "ACCEPTED" }.forEach { accepted ->
                    repository.syncAcceptedOutgoingRequest(accepted)
                }
            }
        }
    }

    fun clearError() {
        _errorBanner.value = null
    }

    fun showError(message: String) {
        _errorBanner.value = message
    }

    fun saveProfile(
        displayName: String,
        bio: String,
        username: String = "",
        photoUrl: String? = null,
        tiktok: String = "",
        youtube: String = "",
        instagram: String = "",
        profileCompleted: Boolean = true,
        statusMood: String = "",
        onDone: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.updateProfile(
                displayName = displayName,
                bio = bio,
                username = username,
                photoUrl = photoUrl,
                tiktok = tiktok,
                youtube = youtube,
                instagram = instagram,
                profileCompleted = profileCompleted,
                statusMood = statusMood
            )
            res.onFailure { err ->
                _errorBanner.value = extractFirestoreMessage(err, "Unable to save profile.")
            }
            onDone(res)
        }
    }

    fun markProfileOnboardingSkipped() {
        val current = userProfile.value ?: return
        val name = current.displayName.ifBlank { "Observer" }
        saveProfile(
            displayName = name,
            bio = current.bio,
            username = current.username,
            photoUrl = current.photoUrl.ifBlank { null },
            tiktok = current.tiktok,
            youtube = current.youtube,
            instagram = current.instagram,
            profileCompleted = true,
            statusMood = current.statusMood
        )
    }

    fun sendFriendRequestByCode(rawCode: String, onDone: (Result<FriendRequest>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.sendFriendRequestByCode(rawCode, userProfile.value)
            res.onFailure { err ->
                _errorBanner.value = extractFirestoreMessage(err, "Unable to send friend request.")
            }
            onDone(res)
        }
    }

    fun acceptFriendRequest(request: FriendRequest, onDone: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.acceptFriendRequest(request, userProfile.value)
            res.onFailure { err ->
                _errorBanner.value = extractFirestoreMessage(err, "Unable to accept request.")
            }
            onDone(res)
        }
    }

    fun declineOrCancelFriendRequest(requestId: String) {
        viewModelScope.launch {
            repository.deleteFriendRequest(requestId).onFailure { err ->
                _errorBanner.value = extractFirestoreMessage(err, "Unable to update request.")
            }
        }
    }

    fun sendRoomInvite(room: WatchRoom, friendUid: String, onDone: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.sendRoomInvite(room.roomCode, room.title, friendUid, userProfile.value)
            res.onFailure { err ->
                _errorBanner.value = extractFirestoreMessage(err, "Unable to send invite.")
            }
            onDone(res)
        }
    }

    fun acceptRoomInvite(invite: RoomInvite, onJoined: (String) -> Unit) {
        viewModelScope.launch {
            repository.respondRoomInvite(invite.id, accepted = true)
            joinRoom(invite.roomCode, onJoined)
        }
    }

    fun dismissRoomInvite(inviteId: String) {
        viewModelScope.launch {
            repository.respondRoomInvite(inviteId, accepted = false)
        }
    }

    fun removeFriend(friendUid: String) {
        viewModelScope.launch {
            repository.removeFriend(friendUid).onFailure { err ->
                _errorBanner.value = extractFirestoreMessage(err, "Unable to remove friend.")
            }
        }
    }

    fun deleteHistoryEntry(entryId: String) {
        viewModelScope.launch {
            repository.deleteWatchHistoryEntry(entryId).onFailure { err ->
                _errorBanner.value = extractFirestoreMessage(err, "Unable to remove history entry.")
            }
        }
    }

    fun launchRoomFromHistory(entry: WatchHistoryEntry, onCreated: (String) -> Unit) {
        createRoom(
            title = entry.title.take(80),
            initialMediaUrl = entry.mediaUrl,
            initialPosterUrl = entry.resolvedPosterUrl,
            onCreated = onCreated
        )
    }

    fun createRoom(
        title: String,
        initialMediaUrl: String,
        initialPosterUrl: String = "",
        onCreated: (String) -> Unit
    ) {
        if (_busy.value) return
        _busy.value = true
        _errorBanner.value = null
        viewModelScope.launch {
            val result = repository.createRoom(title, initialMediaUrl, initialPosterUrl)
            _busy.value = false
            result.onSuccess { code ->
                onCreated(code)
            }.onFailure { err ->
                _errorBanner.value = extractFirestoreMessage(err, "Unable to create watch room.")
            }
        }
    }

    fun launchRoomFromLibrary(item: LibraryItem, onCreated: (String) -> Unit) {
        createRoom(
            title = item.title.take(80),
            initialMediaUrl = item.mediaUrl,
            initialPosterUrl = item.resolvedPosterUrl,
            onCreated = onCreated
        )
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
                .onFailure { err ->
                    _errorBanner.value = extractFirestoreMessage(err, "Unable to save to library.")
                }
        }
    }

    fun deleteLibraryItem(item: LibraryItem) {
        viewModelScope.launch {
            repository.deleteLibraryItem(item.id)
                .onFailure { err ->
                    _errorBanner.value = extractFirestoreMessage(err, "Unable to delete library item.")
                }
        }
    }

    fun joinRoom(rawCode: String, onJoined: (String) -> Unit) {
        if (_busy.value) return
        val normalized = repository.normalizeRoomCode(rawCode)
        if (normalized.length != 6) {
            _errorBanner.value = "Enter a valid 6-character room code."
            return
        }
        _busy.value = true
        _errorBanner.value = null
        viewModelScope.launch {
            val result = repository.joinRoom(normalized)
            _busy.value = false
            result.onSuccess { code ->
                onJoined(code)
            }.onFailure { err ->
                _errorBanner.value = extractFirestoreMessage(err, "Unable to join room $normalized.")
            }
        }
    }

    fun leaveOrDeleteRoom(room: WatchRoom) {
        viewModelScope.launch {
            repository.leaveOrDeleteRoom(room).onFailure { err ->
                _errorBanner.value = extractFirestoreMessage(err, "Action failed.")
            }
        }
    }

    // --- TV QR Pairing ---

    fun startTvQrPairing(onPairedRoom: (String) -> Unit) {
        tvPairObserveJob?.cancel()
        tvPairHandledRoom = ""
        _tvPairSession.value = null
        _tvPairError.value = null
        _tvPairCode.value = ""
        _tvPairLoading.value = true
        viewModelScope.launch {
            val result = repository.createTvPairingSession()
            _tvPairLoading.value = false
            result.onSuccess { code ->
                _tvPairCode.value = code
                tvPairObserveJob = viewModelScope.launch {
                    repository.observeTvPairingSession(code, currentUserId)
                        .catch { err ->
                            val fsErr = generateSequence(err) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (fsErr == null && err is CancellationException) throw err
                            _tvPairError.value = extractFirestoreMessage(fsErr ?: err, "Unable to watch TV pairing status.")
                        }
                        .collect { session ->
                            _tvPairSession.value = session
                            if (session != null &&
                                session.status == TvPairingStore.STATUS_PAIRED &&
                                session.roomCode.length == 6 &&
                                tvPairHandledRoom != session.roomCode
                            ) {
                                val targetRoom = session.roomCode
                                tvPairHandledRoom = targetRoom
                                repository.joinRoom(targetRoom).onSuccess { joinedCode ->
                                    repository.deleteTvPairingSession(code)
                                    _tvPairCode.value = ""
                                    _tvPairSession.value = null
                                    onPairedRoom(joinedCode)
                                }.onFailure { err ->
                                    tvPairHandledRoom = ""
                                    _tvPairError.value = extractFirestoreMessage(err, "Could not join paired room.")
                                }
                            }
                        }
                }
            }.onFailure { err ->
                _tvPairError.value = extractFirestoreMessage(err, "Could not create TV QR code.")
            }
        }
    }

    fun cancelTvQrPairing() {
        tvPairObserveJob?.cancel()
        tvPairObserveJob = null
        val code = _tvPairCode.value
        _tvPairCode.value = ""
        _tvPairSession.value = null
        _tvPairError.value = null
        _tvPairLoading.value = false
        tvPairHandledRoom = ""
        if (code.isNotBlank()) {
            viewModelScope.launch {
                repository.deleteTvPairingSession(code)
            }
        }
    }

    fun approveTvPair(
        pairCode: String,
        roomCode: String,
        mediaUrl: String = "",
        mediaTitle: String = "",
        onDone: (Result<Unit>) -> Unit = {}
    ) {
        if (_busy.value) return
        _busy.value = true
        _tvPairError.value = null
        viewModelScope.launch {
            val normalizedRoom = repository.normalizeRoomCode(roomCode)
            val joinRes = repository.joinRoom(normalizedRoom)
            if (joinRes.isFailure) {
                _busy.value = false
                val err = joinRes.exceptionOrNull() ?: IllegalStateException("Could not join room.")
                _tvPairError.value = extractFirestoreMessage(err, "Could not join room $normalizedRoom.")
                onDone(Result.failure(err))
                return@launch
            }
            val approveRes = repository.approveTvPairingSession(
                pairCode = pairCode,
                roomCode = normalizedRoom,
                mediaUrl = mediaUrl,
                mediaTitle = mediaTitle
            )
            _busy.value = false
            approveRes.onFailure { err ->
                _tvPairError.value = extractFirestoreMessage(err, "Could not pair TV. Make sure the QR code is still open.")
            }
            onDone(approveRes)
        }
    }

    fun clearTvPairError() {
        _tvPairError.value = null
    }

    override fun onCleared() {
        super.onCleared()
        tvPairObserveJob?.cancel()
    }
}
