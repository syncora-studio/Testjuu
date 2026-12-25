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
    private val tvPairingStore = TvPairingStore(support)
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
        profileCompleted: Boolean = true,
        statusMood: String = ""
    ): Result<Unit> = socialStore.updateProfile(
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

    fun observeFriends(currentUserId: String): Flow<List<FriendRecord>> =
        socialStore.observeFriends(currentUserId)

    suspend fun addFriendByCode(rawCode: String): Result<FriendRecord> =
        socialStore.addFriendByCode(rawCode)

    suspend fun addFriendFromParticipant(peer: Participant): Result<Unit> =
        socialStore.addFriendFromParticipant(peer)

    suspend fun removeFriend(friendUid: String): Result<Unit> =
        socialStore.removeFriend(friendUid)

    fun observeIncomingFriendRequests(currentUserId: String): Flow<List<FriendRequest>> =
        socialStore.observeIncomingFriendRequests(currentUserId)

    fun observeOutgoingFriendRequests(currentUserId: String): Flow<List<FriendRequest>> =
        socialStore.observeOutgoingFriendRequests(currentUserId)

    suspend fun sendFriendRequestByCode(rawCode: String, senderProfile: UserProfile?): Result<FriendRequest> =
        socialStore.sendFriendRequestByCode(rawCode, senderProfile)

    suspend fun sendFriendRequestFromParticipant(peer: Participant, senderProfile: UserProfile?): Result<Unit> =
        socialStore.sendFriendRequestFromParticipant(peer, senderProfile)

    suspend fun acceptFriendRequest(request: FriendRequest, myProfile: UserProfile?): Result<Unit> =
        socialStore.acceptFriendRequest(request, myProfile)

    suspend fun syncAcceptedOutgoingRequest(request: FriendRequest): Result<Unit> =
        socialStore.syncAcceptedOutgoingRequest(request)

    suspend fun deleteFriendRequest(requestId: String): Result<Unit> =
        socialStore.deleteFriendRequest(requestId)

    fun observeIncomingRoomInvites(currentUserId: String): Flow<List<RoomInvite>> =
        socialStore.observeIncomingRoomInvites(currentUserId)

    suspend fun sendRoomInvite(
        roomCode: String,
        roomTitle: String,
        toUid: String,
        senderProfile: UserProfile?
    ): Result<Unit> = socialStore.sendRoomInvite(roomCode, roomTitle, toUid, senderProfile)

    suspend fun respondRoomInvite(inviteId: String, accepted: Boolean): Result<Unit> =
        socialStore.respondRoomInvite(inviteId, accepted)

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
        audioDurationMs: Long = 0L,
        replyToId: String = "",
        replyToSender: String = "",
        replyToText: String = ""
    ): Result<Unit> = commsStore.sendMessage(
        roomCode, text, kind, videoPositionMs, stickerId, audioData, audioDurationMs,
        replyToId, replyToSender, replyToText
    )

    suspend fun deleteMessage(roomCode: String, messageId: String): Result<Unit> =
        commsStore.deleteMessage(roomCode, messageId)

    fun observeMessageReactions(roomCode: String, currentUserId: String): Flow<List<MessageReaction>> =
        commsStore.observeMessageReactions(roomCode, currentUserId)

    suspend fun toggleMessageReaction(roomCode: String, messageId: String, emoji: String): Result<Unit> =
        commsStore.toggleMessageReaction(roomCode, messageId, emoji)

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

    // --- Timeline Moments ---

    fun observeMoments(roomCode: String, currentUserId: String): Flow<List<RoomMoment>> =
        commsStore.observeMoments(roomCode, currentUserId)

    suspend fun addMoment(
        roomCode: String,
        emoji: String,
        label: String,
        mediaUrl: String,
        videoPositionMs: Long
    ): Result<Unit> = commsStore.addMoment(roomCode, emoji, label, mediaUrl, videoPositionMs)

    suspend fun deleteMoment(roomCode: String, momentId: String): Result<Unit> =
        commsStore.deleteMoment(roomCode, momentId)

    // --- TV QR Pairing ---

    fun normalizePairCode(raw: String): String = tvPairingStore.normalizePairCode(raw)

    suspend fun createTvPairingSession(): Result<String> =
        tvPairingStore.createSession()

    fun observeTvPairingSession(pairCode: String, currentUserId: String): Flow<TvPairing?> =
        tvPairingStore.observeSession(pairCode, currentUserId)

    suspend fun fetchTvPairingSession(pairCode: String): Result<TvPairing?> =
        tvPairingStore.fetchSession(pairCode)

    suspend fun approveTvPairingSession(
        pairCode: String,
        roomCode: String,
        mediaUrl: String = "",
        mediaTitle: String = ""
    ): Result<Unit> = tvPairingStore.approveSession(pairCode, roomCode, mediaUrl, mediaTitle)

    suspend fun deleteTvPairingSession(pairCode: String): Result<Unit> =
        tvPairingStore.deleteSession(pairCode)
}
