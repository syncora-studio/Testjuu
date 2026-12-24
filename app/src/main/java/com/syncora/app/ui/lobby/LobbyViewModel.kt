package com.syncora.app.ui.lobby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.syncora.app.data.FriendRecord
import com.syncora.app.data.LibraryCategory
import com.syncora.app.data.LibraryItem
import com.syncora.app.data.RoomRepository
import com.syncora.app.data.UiState
import com.syncora.app.data.UserProfile
import com.syncora.app.data.WatchHistoryEntry
import com.syncora.app.data.WatchRoom
import com.syncora.app.data.extractFirestoreMessage
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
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

    init {
        viewModelScope.launch {
            repository.upsertCurrentUserProfile()
        }
    }

    fun clearError() {
        _errorBanner.value = null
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
                profileCompleted = profileCompleted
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
            profileCompleted = true
        )
    }

    fun addFriendByCode(rawCode: String, onDone: (Result<FriendRecord>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.addFriendByCode(rawCode)
            res.onFailure { err ->
                _errorBanner.value = extractFirestoreMessage(err, "Unable to add friend.")
            }
            onDone(res)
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
}
