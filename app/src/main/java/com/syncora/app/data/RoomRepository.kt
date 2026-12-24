package com.syncora.app.data

import android.content.Context
import com.syncora.app.R
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.Flow

class RoomRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val support = RepositorySupport(db)
    private val socialStore = UserSocialStore(support)
    private val libraryStore = LibraryStore(support)
    private val commsStore = RoomCommsStore(support)
    private val roomLifecycleStore = RoomLifecycleStore(support, socialStore, commsStore)
    private val presenceStore = PresenceStore(db)

    val serverClockOffsetMs: Long
        get() = roomLifecycleStore.serverClockOffsetMs

    fun recordServerAckForSelfWrite(serverTimestampMs: Long) {
        roomLifecycleStore.recordServerAckForSelfWrite(serverTimestampMs)
    }

    fun normalizeRoomCode(raw: String): String = support.normalizeRoomCode(raw)

    fun normalizeFriendCode(raw: String): String = support.normalizeFriendCode(raw)

    fun observeFriendPresence(codes: List<String>): Flow<Map<String, FriendPresence>> =
        presenceStore.observe(codes)

    // --- User Profile, Friend Codes, Friends & Watch History ---

    fun observeUserProfile(currentUserId: String): Flow<UserProfile?> =
        socialStore.observeUserProfile(currentUserId)

    suspend fun upsertCurrentUserProfile(lastRoomCode: String? = null): Result<Unit> =
        socialStore.upsertCurrentUserProfile(lastRoomCode)

    suspend fun updateProfile(
        displayName: String,
        bio: String,
        username: String = "",
        photoUrl: String? = null,
        tiktok: String = "",
        youtube: String = "",
        instagram: String = "",
        profileCompleted: Boolean = true
    ): Result<Unit> = socialStore.updateProfile(
        displayName = displayName,
        bio = bio,
        username = username,
        photoUrl = photoUrl,
        tiktok = tiktok,
        youtube = youtube,
        instagram = instagram,
        profileCompleted = profileCompleted
    )

    fun observeFriends(currentUserId: String): Flow<List<FriendRecord>> =
        socialStore.observeFriends(currentUserId)

    suspend fun addFriendByCode(rawCode: String): Result<FriendRecord> =
        socialStore.addFriendByCode(rawCode)

    suspend fun addFriendFromParticipant(peer: Participant): Result<Unit> =
        socialStore.addFriendFromParticipant(peer)

    suspend fun removeFriend(friendUid: String): Result<Unit> =
        socialStore.removeFriend(friendUid)

    fun observeWatchHistory(currentUserId: String): Flow<List<WatchHistoryEntry>> =
        socialStore.observeWatchHistory(currentUserId)

    suspend fun recordWatchHistory(room: WatchRoom, positionMs: Long = 0L): Result<Unit> =
        socialStore.recordWatchHistory(room, positionMs)

    suspend fun deleteWatchHistoryEntry(entryId: String): Result<Unit> =
        socialStore.deleteWatchHistoryEntry(entryId)

    // --- Personal Movie & Video Library ---

    fun observeLibrary(currentUserId: String): Flow<List<LibraryItem>> =
        libraryStore.observeLibrary(currentUserId)

    suspend fun addLibraryItem(
        title: String,
        rawUrl: String,
        posterUrl: String,
        category: LibraryCategory,
        note: String = ""
    ): Result<Unit> = libraryStore.addLibraryItem(title, rawUrl, posterUrl, category, note)

    suspend fun deleteLibraryItem(itemId: String): Result<Unit> =
        libraryStore.deleteLibraryItem(itemId)

    // --- Rooms ---

    fun observeMyRooms(currentUserId: String): Flow<List<WatchRoom>> =
        roomLifecycleStore.observeMyRooms(currentUserId)

    fun observeRoom(roomCode: String, currentUserId: String): Flow<WatchRoom?> =
        roomLifecycleStore.observeRoom(roomCode, currentUserId)

    suspend fun createRoom(
        title: String,
        initialMediaUrl: String = "",
        initialPosterUrl: String = ""
    ): Result<String> = roomLifecycleStore.createRoom(title, initialMediaUrl, initialPosterUrl)

    suspend fun joinRoom(rawCode: String): Result<String> =
        roomLifecycleStore.joinRoom(rawCode)

    suspend fun leaveOrDeleteRoom(room: WatchRoom): Result<Unit> =
        roomLifecycleStore.leaveOrDeleteRoom(room)

    suspend fun syncPlaybackState(
        roomCode: String,
        playing: Boolean,
        positionMs: Long,
        playbackRate: Double,
        nextSeq: Long
    ): Result<Unit> = roomLifecycleStore.syncPlaybackState(roomCode, playing, positionMs, playbackRate, nextSeq)

    suspend fun loadMedia(
        roomCode: String,
        parsed: ParsedMedia,
        nextSeq: Long,
        autoPlay: Boolean = true,
        posterUrl: String = ""
    ): Result<Unit> = roomLifecycleStore.loadMedia(roomCode, parsed, nextSeq, autoPlay, posterUrl)

    // --- Participants & Voice Presence ---

    fun observeParticipants(roomCode: String, currentUserId: String): Flow<List<Participant>> =
        commsStore.observeParticipants(roomCode, currentUserId)

    suspend fun upsertParticipant(
        roomCode: String,
        inVoice: Boolean,
        micMuted: Boolean,
        deafened: Boolean,
        speaking: Boolean
    ): Result<Unit> = commsStore.upsertParticipant(roomCode, inVoice, micMuted, deafened, speaking)

    // --- Messages ---

    fun observeMessages(roomCode: String, currentUserId: String): Flow<List<RoomMessage>> =
        commsStore.observeMessages(roomCode, currentUserId)

    suspend fun sendMessage(
        roomCode: String,
        text: String,
        kind: String = "CHAT",
        videoPositionMs: Long? = null,
        stickerId: String = "",
        audioData: String = "",
        audioDurationMs: Long = 0L
    ): Result<Unit> = commsStore.sendMessage(roomCode, text, kind, videoPositionMs, stickerId, audioData, audioDurationMs)

    // --- Queue ---

    fun observeQueue(roomCode: String, currentUserId: String): Flow<List<QueueItem>> =
        commsStore.observeQueue(roomCode, currentUserId)

    suspend fun addToQueue(
        roomCode: String,
        parsed: ParsedMedia,
        posterUrl: String = ""
    ): Result<Unit> = commsStore.addToQueue(roomCode, parsed, posterUrl)

    suspend fun removeFromQueue(roomCode: String, itemId: String): Result<Unit> =
        commsStore.removeFromQueue(roomCode, itemId)

    // --- WebRTC Signaling ---

    fun observeIncomingSignals(roomCode: String, currentUserId: String): Flow<List<VoiceSignal>> =
        commsStore.observeIncomingSignals(roomCode, currentUserId)

    suspend fun sendSignal(
        roomCode: String,
        toUid: String,
        signalType: String,
        sdp: String = "",
        candidate: String = "",
        candidateMid: String = "",
        candidateIndex: Int = -1
    ): Result<Unit> = commsStore.sendSignal(roomCode, toUid, signalType, sdp, candidate, candidateMid, candidateIndex)

    suspend fun deleteSignal(roomCode: String, signalId: String): Result<Unit> =
        commsStore.deleteSignal(roomCode, signalId)
}
