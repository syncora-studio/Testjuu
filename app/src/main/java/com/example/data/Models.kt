package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val lastRoomCode: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WatchRoom(
    @DocumentId val roomCode: String = "",
    val hostUid: String = "",
    val title: String = "",
    val memberUids: List<String> = emptyList(),
    val mediaUrl: String = "",
    val mediaTitle: String = "",
    val mediaType: String = MediaSourceType.NONE.wire,
    val youtubeId: String = "",
    val playing: Boolean = false,
    val positionMs: Long = 0L,
    val playbackRate: Double = 1.0,
    val syncSeq: Long = 0L,
    val stateUpdatedBy: String = "",
    @ServerTimestamp val stateUpdatedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedMediaType: MediaSourceType
        get() = MediaSourceType.fromWire(mediaType)

    /**
     * Computes expected playback position in ms at [nowMs] using authoritative wall-clock delta.
     */
    fun expectedPositionMs(nowMs: Long = System.currentTimeMillis()): Long {
        if (!playing) return positionMs.coerceAtLeast(0L)
        val anchorMs = stateUpdatedAt?.toDate()?.time ?: nowMs
        val elapsedMs = (nowMs - anchorMs).coerceAtLeast(0L)
        val scaled = (elapsedMs * playbackRate.coerceIn(0.25, 4.0)).toLong()
        return (positionMs + scaled).coerceIn(0L, 86_400_000L)
    }
}

@Keep
@IgnoreExtraProperties
data class Participant(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val inVoice: Boolean = false,
    val micMuted: Boolean = false,
    val deafened: Boolean = false,
    val speaking: Boolean = false,
    @ServerTimestamp val lastSeenAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoomMessage(
    @DocumentId val id: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val senderPhotoUrl: String = "",
    val text: String = "",
    val kind: String = "CHAT",
    val hasTimestamp: Boolean = false,
    val videoPositionMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class QueueItem(
    @DocumentId val id: String = "",
    val addedByUid: String = "",
    val addedByName: String = "",
    val mediaUrl: String = "",
    val mediaTitle: String = "",
    val mediaType: String = MediaSourceType.YOUTUBE.wire,
    val youtubeId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val parsedMediaType: MediaSourceType
        get() = MediaSourceType.fromWire(mediaType)
}

@Keep
@IgnoreExtraProperties
data class VoiceSignal(
    @DocumentId val id: String = "",
    val fromUid: String = "",
    val toUid: String = "",
    val signalType: String = "ice",
    val sdp: String = "",
    val candidate: String = "",
    val candidateMid: String = "",
    val candidateIndex: Int = -1,
    @ServerTimestamp val createdAt: Timestamp? = null
)

enum class SyncLockStatus(val label: String) {
    STANDBY("STANDBY"),
    LOCKED("LOCKED"),
    DRIFT("DRIFT"),
    SYNCING("SYNCING"),
    DECOUPLED("FREE")
}

data class LocalPlayerTelemetry(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val ready: Boolean = false,
    val playbackRate: Double = 1.0,
    val errorMessage: String? = null
)
