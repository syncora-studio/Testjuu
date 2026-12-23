package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.Locale

class RoomRepository(private val db: FirebaseFirestore) {

    fun observeFriendPresence(codes: List<String>): Flow<Map<String, FriendPresence>> =
        PresenceStore(db).observe(codes)

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth
    private val random = SecureRandom()

    @Volatile
    var serverClockOffsetMs: Long = 0L
        private set

    @Volatile
    private var bestRttMs: Long = Long.MAX_VALUE

    @Volatile
    private var pendingWriteMidpointMs: Long = 0L

    @Volatile
    private var pendingWriteRttMs: Long = Long.MAX_VALUE

    /**
     * RTT-aware clock offset calibration: prefers lowest-latency server round-trips
     * so transient mobile spikes never pull playback out of lockstep.
     */
    fun recordServerAckForSelfWrite(serverTimestampMs: Long) {
        val mid = pendingWriteMidpointMs
        val rtt = pendingWriteRttMs
        if (mid <= 0L || serverTimestampMs <= 0L) return
        val sample = (serverTimestampMs - mid).coerceIn(-60_000L, 60_000L)
        if (serverClockOffsetMs == 0L || rtt <= bestRttMs + 80L) {
            bestRttMs = minOf(bestRttMs, rtt)
            serverClockOffsetMs = if (serverClockOffsetMs == 0L) {
                sample
            } else {
                ((serverClockOffsetMs * 0.55) + (sample * 0.45)).toLong()
            }
        }
        pendingWriteMidpointMs = 0L
        pendingWriteRttMs = Long.MAX_VALUE
    }

    private fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun currentDisplayName(): String =
        auth.currentUser?.displayName?.trim()?.takeIf { it.isNotEmpty() }?.take(60)
            ?: auth.currentUser?.email?.substringBefore('@')?.take(60)
            ?: "Observer"

    private fun currentPhotoUrl(): String =
        auth.currentUser?.photoUrl?.toString()?.take(500).orEmpty()

    private fun generateRoomCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(6) {
            repeat(6) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
    }

    fun normalizeRoomCode(raw: String): String =
        raw.trim().uppercase(Locale.ROOT).filter { it in 'A'..'Z' || it in '0'..'9' }.take(6)

    private fun generateFriendCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(7) {
            append("SYN")
            repeat(4) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
    }

    fun normalizeFriendCode(raw: String): String =
        raw.trim().uppercase(Locale.ROOT).filter { it in 'A'..'Z' || it in '0'..'9' }.take(8)

    private fun computeHistoryEntryId(parsed: ParsedMedia): String {
        if (parsed.type == MediaSourceType.YOUTUBE && parsed.youtubeId.isNotBlank()) {
            val clean = parsed.youtubeId.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' }.take(32)
            if (clean.isNotEmpty()) return "yt_$clean"
        }
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(parsed.normalizedUrl.toByteArray(Charsets.UTF_8))
        val hex = digest.take(10).joinToString("") { "%02x".format(it) }
        return "url_$hex"
    }

    // --- User Profile, Friend Codes, Friends & Watch History ---

    fun observeUserProfile(currentUserId: String): Flow<UserProfile?> = flow {
        require(currentUserId.isNotBlank()) { "Authenticated UID required." }
        val path = "users/$currentUserId"
        emitAll(
            db.collection("users").document(currentUserId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    logStreamErrorIfActive(error, currentUserId, OperationType.GET, path)
                    throw error
                }
        )
    }

    private suspend fun allocateUniqueFriendCode(): String {
        var code = generateFriendCode()
        repeat(5) {
            val snap = db.collection("friendCodes").document(code).get().await()
            if (!snap.exists()) return code
            code = generateFriendCode()
        }
        return code
    }

    private fun sanitizeAvatar(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.matches(Regex("^preset:[a-z]{3,16}$"))) return trimmed
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed.take(500)
        }
        if (trimmed.length <= 140_000 &&
            trimmed.matches(Regex("^data:image/(jpeg|jpg|png|webp);base64,[A-Za-z0-9+/=]+$"))
        ) {
            return trimmed
        }
        return ""
    }

    private fun sanitizeUsername(raw: String): String {
        val cleaned = raw.trim().lowercase().removePrefix("@")
            .filter { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' }
            .take(30)
        return if (cleaned.length >= 3) cleaned else ""
    }

    private suspend fun syncFriendCodeEntry(
        uid: String,
        code: String,
        displayName: String,
        photoUrl: String,
        bio: String,
        username: String = "",
        tiktok: String = "",
        youtube: String = "",
        instagram: String = ""
    ) {
        if (!code.matches(Regex("^[A-Z0-9]{6,8}$"))) return
        val safePhoto = sanitizeAvatar(photoUrl)
        val safeUsername = sanitizeUsername(username)
        val codeRef = db.collection("friendCodes").document(code)
        val snap = codeRef.get().await()
        if (snap.exists()) {
            if (snap.getString("userId") == uid) {
                codeRef.update(
                    mapOf(
                        "displayName" to displayName.take(60),
                        "photoUrl" to safePhoto,
                        "bio" to bio.take(160),
                        "username" to safeUsername,
                        "tiktok" to tiktok.trim().take(120),
                        "youtube" to youtube.trim().take(120),
                        "instagram" to instagram.trim().take(120),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } else {
            codeRef.set(
                mapOf(
                    "userId" to uid,
                    "code" to code,
                    "displayName" to displayName.take(60),
                    "photoUrl" to safePhoto,
                    "bio" to bio.take(160),
                    "username" to safeUsername,
                    "tiktok" to tiktok.trim().take(120),
                    "youtube" to youtube.trim().take(120),
                    "instagram" to instagram.trim().take(120),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    suspend fun upsertCurrentUserProfile(lastRoomCode: String? = null): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            path = ref.path
            val snap = ref.get().await()
            val authName = currentDisplayName()
            val authPhoto = currentPhotoUrl()
            val cleanRoomCode = lastRoomCode?.let(::normalizeRoomCode)?.takeIf { it.length == 6 }
            if (snap.exists()) {
                val existingName = snap.getString("displayName")?.trim()?.takeIf { it.isNotEmpty() }?.take(60) ?: authName
                val existingBio = snap.getString("bio")?.trim()?.take(160).orEmpty()
                val existingPhoto = sanitizeAvatar(snap.getString("photoUrl").orEmpty()).ifEmpty { sanitizeAvatar(authPhoto) }
                val existingUsername = sanitizeUsername(snap.getString("username").orEmpty())
                val existingTiktok = snap.getString("tiktok").orEmpty().trim().take(120)
                val existingYoutube = snap.getString("youtube").orEmpty().trim().take(120)
                val existingInstagram = snap.getString("instagram").orEmpty().trim().take(120)
                val existingCode = normalizeFriendCode(snap.getString("friendCode").orEmpty())
                val resolvedCode = if (existingCode.matches(Regex("^[A-Z0-9]{6,8}$"))) {
                    existingCode
                } else {
                    allocateUniqueFriendCode()
                }
                val updates = mutableMapOf<String, Any>(
                    "displayName" to existingName,
                    "photoUrl" to existingPhoto,
                    "friendCode" to resolvedCode,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanRoomCode != null) updates["lastRoomCode"] = cleanRoomCode
                ref.update(updates).await()
                runCatching {
                    syncFriendCodeEntry(
                        uid, resolvedCode, existingName, existingPhoto, existingBio,
                        existingUsername, existingTiktok, existingYoutube, existingInstagram
                    )
                }
            } else {
                val friendCode = allocateUniqueFriendCode()
                val safeAuthPhoto = sanitizeAvatar(authPhoto)
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to authName,
                    "photoUrl" to safeAuthPhoto,
                    "bio" to "",
                    "friendCode" to friendCode,
                    "username" to "",
                    "tiktok" to "",
                    "youtube" to "",
                    "instagram" to "",
                    "profileCompleted" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanRoomCode != null) payload["lastRoomCode"] = cleanRoomCode
                ref.set(payload).await()
                runCatching { syncFriendCodeEntry(uid, friendCode, authName, safeAuthPhoto, "") }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
        displayName: String,
        bio: String,
        username: String = "",
        photoUrl: String? = null,
        tiktok: String = "",
        youtube: String = "",
        instagram: String = "",
        profileCompleted: Boolean = true
    ): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val safeName = displayName.trim().take(60)
            if (safeName.isEmpty()) {
                return Result.failure(IllegalArgumentException("Display name cannot be empty."))
            }
            val safeBio = bio.trim().take(160)
            val safeUsername = sanitizeUsername(username)
            val safeTiktok = tiktok.trim().take(120)
            val safeYoutube = youtube.trim().take(120)
            val safeInstagram = instagram.trim().take(120)
            val ref = db.collection("users").document(uid)
            path = ref.path
            val snap = ref.get().await()
            val existingPhoto = sanitizeAvatar(snap.getString("photoUrl").orEmpty())
            val safePhoto = when {
                photoUrl != null -> sanitizeAvatar(photoUrl)
                existingPhoto.isNotEmpty() -> existingPhoto
                else -> sanitizeAvatar(currentPhotoUrl())
            }
            val existingCode = normalizeFriendCode(snap.getString("friendCode").orEmpty())
            val resolvedCode = if (existingCode.matches(Regex("^[A-Z0-9]{6,8}$"))) {
                existingCode
            } else {
                allocateUniqueFriendCode()
            }
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "displayName" to safeName,
                        "bio" to safeBio,
                        "photoUrl" to safePhoto,
                        "username" to safeUsername,
                        "tiktok" to safeTiktok,
                        "youtube" to safeYoutube,
                        "instagram" to safeInstagram,
                        "profileCompleted" to profileCompleted,
                        "friendCode" to resolvedCode,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "bio" to safeBio,
                        "photoUrl" to safePhoto,
                        "username" to safeUsername,
                        "tiktok" to safeTiktok,
                        "youtube" to safeYoutube,
                        "instagram" to safeInstagram,
                        "profileCompleted" to profileCompleted,
                        "friendCode" to resolvedCode,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            syncFriendCodeEntry(
                uid, resolvedCode, safeName, safePhoto, safeBio,
                safeUsername, safeTiktok, safeYoutube, safeInstagram
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeFriends(currentUserId: String): Flow<List<FriendRecord>> = flow {
        require(currentUserId.isNotBlank()) { "Authenticated UID required." }
        val path = "users/$currentUserId/friends"
        emitAll(
            db.collection("users").document(currentUserId).collection("friends")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(FriendRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun addFriendByCode(rawCode: String): Result<FriendRecord> {
        val code = normalizeFriendCode(rawCode)
        if (!code.matches(Regex("^[A-Z0-9]{6,8}$"))) {
            return Result.failure(IllegalArgumentException("Enter a valid 6-8 character friend code."))
        }
        var path = "friendCodes/$code"
        return try {
            val uid = requireUserId()
            val codeSnap = db.collection("friendCodes").document(code).get().await()
            if (!codeSnap.exists()) {
                return Result.failure(IllegalArgumentException("Friend code $code not found."))
            }
            val targetUid = codeSnap.getString("userId").orEmpty().trim()
            if (targetUid.isEmpty() || targetUid == uid) {
                return Result.failure(IllegalArgumentException("Cannot add yourself as a friend."))
            }
            val friendName = codeSnap.getString("displayName")?.trim()?.ifBlank { "Observer" }?.take(60) ?: "Observer"
            val friendPhoto = sanitizeAvatar(codeSnap.getString("photoUrl").orEmpty())
            val friendBio = codeSnap.getString("bio").orEmpty().take(160)
            val friendUsername = sanitizeUsername(codeSnap.getString("username").orEmpty())
            val friendTiktok = codeSnap.getString("tiktok").orEmpty().trim().take(120)
            val friendYoutube = codeSnap.getString("youtube").orEmpty().trim().take(120)
            val friendInstagram = codeSnap.getString("instagram").orEmpty().trim().take(120)

            val friendRef = db.collection("users").document(uid).collection("friends").document(targetUid)
            path = friendRef.path
            val existing = friendRef.get().await()
            if (existing.exists()) {
                friendRef.update(
                    mapOf(
                        "friendCode" to code,
                        "displayName" to friendName,
                        "photoUrl" to friendPhoto,
                        "bio" to friendBio,
                        "username" to friendUsername,
                        "tiktok" to friendTiktok,
                        "youtube" to friendYoutube,
                        "instagram" to friendInstagram,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                friendRef.set(
                    mapOf(
                        "friendUid" to targetUid,
                        "friendCode" to code,
                        "displayName" to friendName,
                        "photoUrl" to friendPhoto,
                        "bio" to friendBio,
                        "username" to friendUsername,
                        "tiktok" to friendTiktok,
                        "youtube" to friendYoutube,
                        "instagram" to friendInstagram,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(
                FriendRecord(
                    friendUid = targetUid,
                    friendCode = code,
                    displayName = friendName,
                    photoUrl = friendPhoto,
                    bio = friendBio,
                    username = friendUsername,
                    tiktok = friendTiktok,
                    youtube = friendYoutube,
                    instagram = friendInstagram
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun addFriendFromParticipant(peer: Participant): Result<Unit> {
        var path = "users/unknown/friends"
        return try {
            val uid = requireUserId()
            val targetUid = peer.userId.trim()
            if (targetUid.isEmpty() || targetUid == uid) {
                return Result.failure(IllegalArgumentException("Invalid friend user."))
            }
            val safeName = peer.displayName.trim().ifBlank { "Observer" }.take(60)
            val safePhoto = peer.photoUrl.trim().take(500)
            val friendRef = db.collection("users").document(uid).collection("friends").document(targetUid)
            path = friendRef.path
            val existing = friendRef.get().await()
            if (existing.exists()) {
                friendRef.update(
                    mapOf(
                        "displayName" to safeName,
                        "photoUrl" to safePhoto,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                friendRef.set(
                    mapOf(
                        "friendUid" to targetUid,
                        "friendCode" to "",
                        "displayName" to safeName,
                        "photoUrl" to safePhoto,
                        "bio" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeFriend(friendUid: String): Result<Unit> {
        var path = "users/unknown/friends/$friendUid"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("friends").document(friendUid)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeWatchHistory(currentUserId: String): Flow<List<WatchHistoryEntry>> = flow {
        require(currentUserId.isNotBlank()) { "Authenticated UID required." }
        val path = "users/$currentUserId/history"
        emitAll(
            db.collection("users").document(currentUserId).collection("history")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(40)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(WatchHistoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun recordWatchHistory(room: WatchRoom, positionMs: Long = 0L): Result<Unit> {
        val type = room.parsedMediaType
        if (type != MediaSourceType.YOUTUBE && type != MediaSourceType.DIRECT && type != MediaSourceType.HLS) {
            return Result.success(Unit)
        }
        val parsed = MediaUrlParser.parse(room.mediaUrl, room.mediaTitle).getOrElse {
            return Result.success(Unit)
        }
        val entryId = computeHistoryEntryId(parsed)
        var path = "users/unknown/history/$entryId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("history").document(entryId)
            path = ref.path
            val cleanTitle = room.mediaTitle.trim().ifBlank { parsed.suggestedTitle }.take(120)
            val cleanPoster = sanitizePosterUrl(room.resolvedPosterUrl, parsed)
            val cleanRoomCode = normalizeRoomCode(room.roomCode).takeIf { it.length == 6 }.orEmpty()
            val safePos = positionMs.coerceIn(0L, 86_400_000L)
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "title" to cleanTitle,
                        "mediaUrl" to parsed.normalizedUrl.take(2048),
                        "posterUrl" to cleanPoster,
                        "mediaType" to parsed.type.wire,
                        "youtubeId" to parsed.youtubeId.take(32),
                        "roomCode" to cleanRoomCode,
                        "positionMs" to safePos,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "ownerUid" to uid,
                        "title" to cleanTitle,
                        "mediaUrl" to parsed.normalizedUrl.take(2048),
                        "posterUrl" to cleanPoster,
                        "mediaType" to parsed.type.wire,
                        "youtubeId" to parsed.youtubeId.take(32),
                        "roomCode" to cleanRoomCode,
                        "positionMs" to safePos,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteWatchHistoryEntry(entryId: String): Result<Unit> {
        var path = "users/unknown/history/$entryId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("history").document(entryId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Personal Movie & Video Library ---

    fun observeLibrary(currentUserId: String): Flow<List<LibraryItem>> = flow {
        require(currentUserId.isNotBlank()) { "Authenticated UID required." }
        val path = "users/$currentUserId/library"
        emitAll(
            db.collection("users").document(currentUserId).collection("library")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(LibraryItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun addLibraryItem(
        title: String,
        rawUrl: String,
        posterUrl: String,
        category: LibraryCategory,
        note: String = ""
    ): Result<Unit> {
        var path = "users/unknown/library"
        return try {
            val uid = requireUserId()
            val parsed = MediaUrlParser.parse(rawUrl, title).getOrElse { return Result.failure(it) }
            val cleanTitle = title.trim().ifBlank { parsed.suggestedTitle }.take(120)
            val cleanPoster = sanitizePosterUrl(posterUrl, parsed)
            val ref = db.collection("users").document(uid).collection("library").document()
            path = ref.path
            ref.set(
                mapOf(
                    "ownerUid" to uid,
                    "title" to cleanTitle,
                    "mediaUrl" to parsed.normalizedUrl.take(2048),
                    "posterUrl" to cleanPoster,
                    "mediaType" to parsed.type.wire,
                    "youtubeId" to parsed.youtubeId.take(32),
                    "category" to category.wire,
                    "note" to note.trim().take(300),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteLibraryItem(itemId: String): Result<Unit> {
        var path = "users/unknown/library/$itemId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("library").document(itemId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun sanitizePosterUrl(rawPoster: String, parsed: ParsedMedia): String {
        val trimmed = rawPoster.trim()
        if (trimmed.isNotEmpty() && (trimmed.startsWith("https://") || trimmed.startsWith("http://"))) {
            return trimmed.take(1000)
        }
        return if (parsed.type == MediaSourceType.YOUTUBE && parsed.youtubeId.isNotBlank()) {
            MediaUrlParser.youtubeThumbnailUrl(parsed.youtubeId).orEmpty().take(1000)
        } else {
            ""
        }
    }

    // --- Rooms ---

    fun observeMyRooms(currentUserId: String): Flow<List<WatchRoom>> = flow {
        require(currentUserId.isNotBlank()) { "Authenticated UID required." }
        val path = "rooms"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", currentUserId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(WatchRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeRoom(roomCode: String, currentUserId: String): Flow<WatchRoom?> = flow {
        val code = normalizeRoomCode(roomCode)
        val path = "rooms/$code"
        emitAll(
            db.collection("rooms").document(code)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        val room = snap.toObject(WatchRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        if (room != null && !snap.metadata.hasPendingWrites() && room.stateUpdatedBy == currentUserId) {
                            room.stateUpdatedAt?.toDate()?.time?.let(::recordServerAckForSelfWrite)
                        }
                        room
                    } else null
                }
                .catch { error ->
                    logStreamErrorIfActive(error, currentUserId, OperationType.GET, path)
                    throw error
                }
        )
    }

    suspend fun createRoom(
        title: String,
        initialMediaUrl: String = "",
        initialPosterUrl: String = ""
    ): Result<String> {
        var path = "rooms"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().ifBlank { "Watch Lab Session" }.take(80)
            val parsed = if (initialMediaUrl.isNotBlank()) {
                MediaUrlParser.parse(initialMediaUrl).getOrElse { return Result.failure(it) }
            } else {
                null
            }
            val cleanPoster = if (parsed != null) sanitizePosterUrl(initialPosterUrl, parsed) else ""

            var roomCode = generateRoomCode()
            var attempts = 0
            while (attempts < 4) {
                val existing = db.collection("rooms").document(roomCode).get().await()
                if (!existing.exists()) break
                roomCode = generateRoomCode()
                attempts++
            }

            val ref = db.collection("rooms").document(roomCode)
            path = ref.path
            val payload = mapOf(
                "hostUid" to uid,
                "title" to cleanTitle,
                "memberUids" to listOf(uid),
                "mediaUrl" to (parsed?.normalizedUrl ?: ""),
                "mediaTitle" to (parsed?.suggestedTitle ?: ""),
                "mediaType" to (parsed?.type?.wire ?: MediaSourceType.NONE.wire),
                "youtubeId" to (parsed?.youtubeId ?: ""),
                "posterUrl" to cleanPoster,
                "playing" to false,
                "positionMs" to 0L,
                "playbackRate" to 1.0,
                "syncSeq" to 1L,
                "stateUpdatedBy" to uid,
                "stateUpdatedAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            upsertParticipant(roomCode, inVoice = false, micMuted = false, deafened = false, speaking = false)
            sendMessage(roomCode, "Created Watch Lab $roomCode", kind = "SYSTEM")
            if (parsed != null) {
                sendMessage(roomCode, "Loaded ${parsed.suggestedTitle}", kind = "SYSTEM")
            }
            upsertCurrentUserProfile(lastRoomCode = roomCode)
            Result.success(roomCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinRoom(rawCode: String): Result<String> {
        val code = normalizeRoomCode(rawCode)
        if (code.length != 6) {
            return Result.failure(IllegalArgumentException("Room code must be 6 letters or numbers."))
        }
        val path = "rooms/$code"
        return try {
            val uid = requireUserId()
            val ref = db.collection("rooms").document(code)
            val snap = ref.get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalArgumentException("Room $code not found."))
            }
            @Suppress("UNCHECKED_CAST")
            val currentMembers = (snap.get("memberUids") as? List<String>).orEmpty()
            if (uid !in currentMembers) {
                if (currentMembers.size >= 20) {
                    return Result.failure(IllegalStateException("Room $code is full (max 20 observers)."))
                }
                ref.update(
                    mapOf(
                        "memberUids" to (currentMembers + uid).distinct(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                sendMessage(code, "${currentDisplayName()} joined the room", kind = "SYSTEM")
            }
            upsertParticipant(code, inVoice = false, micMuted = false, deafened = false, speaking = false)
            upsertCurrentUserProfile(lastRoomCode = code)
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun leaveOrDeleteRoom(room: WatchRoom): Result<Unit> {
        val path = "rooms/${room.roomCode}"
        return try {
            val uid = requireUserId()
            val ref = db.collection("rooms").document(room.roomCode)
            if (room.hostUid == uid) {
                ref.delete().await()
            } else {
                val updated = room.memberUids.filter { it != uid }
                if (updated.isNotEmpty()) {
                    ref.collection("participants").document(uid).delete().await()
                    ref.update(
                        mapOf(
                            "memberUids" to updated,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun syncPlaybackState(
        roomCode: String,
        playing: Boolean,
        positionMs: Long,
        playbackRate: Double,
        nextSeq: Long
    ): Result<Unit> {
        val code = normalizeRoomCode(roomCode)
        val path = "rooms/$code"
        return try {
            val uid = requireUserId()
            val safePos = positionMs.coerceIn(0L, 86_400_000L)
            val safeRate = playbackRate.coerceIn(0.25, 4.0)
            val safeSeq = nextSeq.coerceIn(1L, 100_000_000L)
            val t0 = System.currentTimeMillis()
            db.collection("rooms").document(code).update(
                mapOf(
                    "playing" to playing,
                    "positionMs" to safePos,
                    "playbackRate" to safeRate,
                    "syncSeq" to safeSeq,
                    "stateUpdatedBy" to uid,
                    "stateUpdatedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val t1 = System.currentTimeMillis()
            pendingWriteMidpointMs = (t0 + t1) / 2L
            pendingWriteRttMs = (t1 - t0).coerceAtLeast(1L)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun loadMedia(
        roomCode: String,
        parsed: ParsedMedia,
        nextSeq: Long,
        autoPlay: Boolean = true,
        posterUrl: String = ""
    ): Result<Unit> {
        val code = normalizeRoomCode(roomCode)
        val path = "rooms/$code"
        return try {
            val uid = requireUserId()
            val cleanPoster = sanitizePosterUrl(posterUrl, parsed)
            val t0 = System.currentTimeMillis()
            db.collection("rooms").document(code).update(
                mapOf(
                    "mediaUrl" to parsed.normalizedUrl.take(2048),
                    "mediaTitle" to parsed.suggestedTitle.take(120),
                    "mediaType" to parsed.type.wire,
                    "youtubeId" to parsed.youtubeId.take(32),
                    "posterUrl" to cleanPoster,
                    "playing" to autoPlay,
                    "positionMs" to 0L,
                    "playbackRate" to 1.0,
                    "syncSeq" to nextSeq.coerceIn(1L, 100_000_000L),
                    "stateUpdatedBy" to uid,
                    "stateUpdatedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val t1 = System.currentTimeMillis()
            pendingWriteMidpointMs = (t0 + t1) / 2L
            pendingWriteRttMs = (t1 - t0).coerceAtLeast(1L)
            sendMessage(code, "Loaded ${parsed.suggestedTitle}", kind = "SYSTEM")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Participants & Voice Presence ---

    fun observeParticipants(roomCode: String, currentUserId: String): Flow<List<Participant>> = flow {
        val code = normalizeRoomCode(roomCode)
        val path = "rooms/$code/participants"
        emitAll(
            db.collection("rooms").document(code).collection("participants")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Participant::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareByDescending<Participant> { it.inVoice }.thenBy { it.displayName })
                }
                .catch { error ->
                    logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun upsertParticipant(
        roomCode: String,
        inVoice: Boolean,
        micMuted: Boolean,
        deafened: Boolean,
        speaking: Boolean
    ): Result<Unit> {
        val code = normalizeRoomCode(roomCode)
        var path = "rooms/$code/participants"
        return try {
            val uid = requireUserId()
            val ref = db.collection("rooms").document(code).collection("participants").document(uid)
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "displayName" to currentDisplayName(),
                "photoUrl" to currentPhotoUrl(),
                "inVoice" to inVoice,
                "micMuted" to micMuted,
                "deafened" to deafened,
                "speaking" to speaking,
                "lastSeenAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- Messages ---

    fun observeMessages(roomCode: String, currentUserId: String): Flow<List<RoomMessage>> = flow {
        val code = normalizeRoomCode(roomCode)
        val path = "rooms/$code/messages"
        emitAll(
            db.collection("rooms").document(code).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limitToLast(150)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(RoomMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun sendMessage(
        roomCode: String,
        text: String,
        kind: String = "CHAT",
        videoPositionMs: Long? = null,
        stickerId: String = "",
        audioData: String = "",
        audioDurationMs: Long = 0L
    ): Result<Unit> {
        val code = normalizeRoomCode(roomCode)
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return Result.failure(IllegalArgumentException("Message cannot be empty."))
        val path = "rooms/$code/messages"
        return try {
            val uid = requireUserId()
            val ref = db.collection("rooms").document(code).collection("messages").document()
            val hasTs = videoPositionMs != null && videoPositionMs >= 0L
            val safeKind = when {
                kind == "SYSTEM" -> "SYSTEM"
                kind == "STICKER" && stickerId.isNotBlank() -> "STICKER"
                kind == "VOICE" && audioData.isNotBlank() -> "VOICE"
                else -> "CHAT"
            }
            val payload = mutableMapOf<String, Any>(
                "senderUid" to uid,
                "senderName" to currentDisplayName(),
                "senderPhotoUrl" to currentPhotoUrl(),
                "text" to cleanText.take(500),
                "kind" to safeKind,
                "hasTimestamp" to hasTs,
                "videoPositionMs" to (videoPositionMs?.coerceIn(0L, 86_400_000L) ?: 0L),
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (safeKind == "STICKER") {
                payload["stickerId"] = stickerId.take(48)
            }
            if (safeKind == "VOICE") {
                payload["audioData"] = audioData.take(260_000)
                payload["audioDurationMs"] = audioDurationMs.coerceIn(0L, 60_000L)
            }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- Queue ---

    fun observeQueue(roomCode: String, currentUserId: String): Flow<List<QueueItem>> = flow {
        val code = normalizeRoomCode(roomCode)
        val path = "rooms/$code/queue"
        emitAll(
            db.collection("rooms").document(code).collection("queue")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(QueueItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun addToQueue(
        roomCode: String,
        parsed: ParsedMedia,
        posterUrl: String = ""
    ): Result<Unit> {
        val code = normalizeRoomCode(roomCode)
        if (parsed.type == MediaSourceType.NONE) {
            return Result.failure(IllegalArgumentException("Unsupported media link."))
        }
        val path = "rooms/$code/queue"
        return try {
            val uid = requireUserId()
            val cleanPoster = sanitizePosterUrl(posterUrl, parsed)
            val ref = db.collection("rooms").document(code).collection("queue").document()
            ref.set(
                mapOf(
                    "addedByUid" to uid,
                    "addedByName" to currentDisplayName(),
                    "mediaUrl" to parsed.normalizedUrl.take(2048),
                    "mediaTitle" to parsed.suggestedTitle.take(120),
                    "mediaType" to parsed.type.wire,
                    "youtubeId" to parsed.youtubeId.take(32),
                    "posterUrl" to cleanPoster,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun removeFromQueue(roomCode: String, itemId: String): Result<Unit> {
        val code = normalizeRoomCode(roomCode)
        val path = "rooms/$code/queue/$itemId"
        return try {
            requireUserId()
            db.collection("rooms").document(code).collection("queue").document(itemId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- WebRTC Signaling ---

    fun observeIncomingSignals(roomCode: String, currentUserId: String): Flow<List<VoiceSignal>> = flow {
        val code = normalizeRoomCode(roomCode)
        val path = "rooms/$code/signals"
        emitAll(
            db.collection("rooms").document(code).collection("signals")
                .whereEqualTo("toUid", currentUserId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(VoiceSignal::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun sendSignal(
        roomCode: String,
        toUid: String,
        signalType: String,
        sdp: String = "",
        candidate: String = "",
        candidateMid: String = "",
        candidateIndex: Int = -1
    ): Result<Unit> {
        val code = normalizeRoomCode(roomCode)
        val path = "rooms/$code/signals"
        return try {
            val uid = requireUserId()
            if (uid == toUid) return Result.success(Unit)
            val ref = db.collection("rooms").document(code).collection("signals").document()
            ref.set(
                mapOf(
                    "fromUid" to uid,
                    "toUid" to toUid,
                    "signalType" to signalType,
                    "sdp" to sdp.take(20_000),
                    "candidate" to candidate.take(4_000),
                    "candidateMid" to candidateMid.take(64),
                    "candidateIndex" to candidateIndex.coerceIn(-1, 100),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSignal(roomCode: String, signalId: String): Result<Unit> {
        val code = normalizeRoomCode(roomCode)
        val path = "rooms/$code/signals/$signalId"
        return try {
            requireUserId()
            db.collection("rooms").document(code).collection("signals").document(signalId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun logStreamErrorIfActive(
        error: Throwable,
        expectedUid: String,
        op: OperationType,
        path: String
    ) {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) return
        val ex = fsError ?: (error as? Exception) ?: return
        if (auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(ex, op, path)
        }
    }
}
