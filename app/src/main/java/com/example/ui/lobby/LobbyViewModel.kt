package com.example.ui.lobby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LibraryCategory
import com.example.data.LibraryItem
import com.example.data.RoomRepository
import com.example.data.UiState
import com.example.data.WatchRoom
import com.example.data.extractFirestoreMessage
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
            emit(UiState.Error(extractFirestoreMessage(root, "Failed to load watch labs.")))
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
                _errorBanner.value = extractFirestoreMessage(err, "Unable to create watch lab.")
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
