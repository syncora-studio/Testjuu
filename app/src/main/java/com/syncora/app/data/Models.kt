package com.syncora.app.data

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

enum class LibraryCategory(val wire: String, val label: String) {
    MOVIE("MOVIE", "Movie"),
    SERIES("SERIES", "Series"),
    VIDEO("VIDEO", "Video"),
    STREAM("STREAM", "Stream");

    companion object {
        fun fromWire(value: String?): LibraryCategory =
            entries.firstOrNull { it.wire.equals(value, ignoreCase = true) } ?: MOVIE
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val lastRoomCode: String = "",
    val bio: String = "",
    val friendCode: String = "",
    val username: String = "",
    val tiktok: String = "",
    val youtube: String = "",
    val instagram: String = "",
    val profileCompleted: Boolean = false,
    val statusMood: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FriendCodeEntry(
    @DocumentId val code: String = "",
    val userId: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val bio: String = "",
    val username: String = "",
    val tiktok: String = "",
    val youtube: String = "",
    val instagram: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FriendRecord(
    @DocumentId val friendUid: String = "",
    val friendCode: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val bio: String = "",
    val username: String = "",
    val tiktok: String = "",
    val youtube: String = "",
    val instagram: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WatchHistoryEntry(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val title: String = "",
    val mediaUrl: String = "",
    val posterUrl: String = "",
    val mediaType: String = MediaSourceType.YOUTUBE.wire,
    val youtubeId: String = "",
    val roomCode: String = "",
    val positionMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedMediaType: MediaSourceType
        get() = MediaSourceType.fromWire(mediaType)

    val resolvedPosterUrl: String
        get() = posterUrl.ifBlank {
            if (parsedMediaType == MediaSourceType.YOUTUBE && youtubeId.isNotBlank()) {
                MediaUrlParser.youtubeThumbnailUrl(youtubeId).orEmpty()
            } else {
                ""
            }
        }
}

@Keep
@IgnoreExtraProperties
data class LibraryItem(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val title: String = "",
    val mediaUrl: String = "",
    val posterUrl: String = "",
    val mediaType: String = MediaSourceType.YOUTUBE.wire,
    val youtubeId: String = "",
    val category: String = LibraryCategory.MOVIE.wire,
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedMediaType: MediaSourceType
        get() = MediaSourceType.fromWire(mediaType)

    val parsedCategory: LibraryCategory
        get() = LibraryCategory.fromWire(category)

    val resolvedPosterUrl: String
        get() = posterUrl.ifBlank {
            if (parsedMediaType == MediaSourceType.YOUTUBE && youtubeId.isNotBlank()) {
                MediaUrlParser.youtubeThumbnailUrl(youtubeId).orEmpty()
            } else {
                ""
            }
        }
}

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
    val posterUrl: String = "",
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

    val resolvedPosterUrl: String
        get() = posterUrl.ifBlank {
            if (parsedMediaType == MediaSourceType.YOUTUBE && youtubeId.isNotBlank()) {
                MediaUrlParser.youtubeThumbnailUrl(youtubeId).orEmpty()
            } else {
                ""
            }
        }

    /**
     * Computes expected playback position in ms using server-clock-offset compensation.
     */
    fun expectedPositionMs(
        nowLocalMs: Long = System.currentTimeMillis(),
        serverClockOffsetMs: Long = 0L
    ): Long = PlaybackSyncEngine.computeExpectedPositionMs(
        playing = playing,
        positionMs = positionMs,
        playbackRate = playbackRate,
        anchorServerMs = stateUpdatedAt?.toDate()?.time ?: 0L,
        nowLocalMs = nowLocalMs,
        serverClockOffsetMs = serverClockOffsetMs
    )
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
    val stickerId: String = "",
    val audioData: String = "",
    val audioDurationMs: Long = 0L,
    val replyToId: String = "",
    val replyToSender: String = "",
    val replyToText: String = "",
    val hasTimestamp: Boolean = false,
    val videoPositionMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FriendRequest(
    @DocumentId val id: String = "",
    val fromUid: String = "",
    val toUid: String = "",
    val fromName: String = "",
    val fromPhotoUrl: String = "",
    val fromFriendCode: String = "",
    val fromUsername: String = "",
    val toName: String = "",
    val toPhotoUrl: String = "",
    val toFriendCode: String = "",
    val toUsername: String = "",
    val status: String = "PENDING",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoomInvite(
    @DocumentId val id: String = "",
    val roomCode: String = "",
    val roomTitle: String = "",
    val fromUid: String = "",
    val toUid: String = "",
    val fromName: String = "",
    val fromPhotoUrl: String = "",
    val status: String = "PENDING",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MessageReaction(
    @DocumentId val id: String = "",
    val messageId: String = "",
    val userId: String = "",
    val emoji: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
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
    val posterUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val parsedMediaType: MediaSourceType
        get() = MediaSourceType.fromWire(mediaType)

    val resolvedPosterUrl: String
        get() = posterUrl.ifBlank {
            if (parsedMediaType == MediaSourceType.YOUTUBE && youtubeId.isNotBlank()) {
                MediaUrlParser.youtubeThumbnailUrl(youtubeId).orEmpty()
            } else {
                ""
            }
        }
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

@Keep
@IgnoreExtraProperties
data class RoomMoment(
    @DocumentId val id: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val emoji: String = "",
    val label: String = "",
    val mediaUrl: String = "",
    val videoPositionMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TvPairing(
    @DocumentId val id: String = "",
    val pairCode: String = "",
    val tvUid: String = "",
    val status: String = "WAITING",
    val roomCode: String = "",
    val pairedByUid: String = "",
    val mediaUrl: String = "",
    val mediaTitle: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class TimelineMomentCluster(
    val id: String,
    val emoji: String,
    val count: Int,
    val anchorPositionMs: Long,
    val senderNames: List<String>,
    val latestLabel: String
)

enum class SyncLockStatus(val label: String) {
    STANDBY("STANDBY"),
    LOCKED("LOCKED"),
    NUDGING("NUDGE"),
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
