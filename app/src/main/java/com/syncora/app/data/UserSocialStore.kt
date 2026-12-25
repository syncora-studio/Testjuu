package com.syncora.app.data

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

internal class UserSocialStore(private val support: RepositorySupport) {
    private val db get() = support.db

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
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.GET, path)
                    throw error
                }
        )
    }

    suspend fun upsertCurrentUserProfile(lastRoomCode: String? = null): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = support.requireUserId()
            val ref = db.collection("users").document(uid)
            path = ref.path
            val snap = ref.get().await()
            val authName = support.currentDisplayName()
            val authPhoto = support.currentPhotoUrl()
            val cleanRoomCode = lastRoomCode?.let(support::normalizeRoomCode)?.takeIf { it.length == 6 }
            if (snap.exists()) {
                val existingName = snap.getString("displayName")?.trim()?.takeIf { it.isNotEmpty() }?.take(60) ?: authName
                val existingBio = snap.getString("bio")?.trim()?.take(160).orEmpty()
                val existingPhoto = sanitizeAvatar(snap.getString("photoUrl").orEmpty()).ifEmpty { sanitizeAvatar(authPhoto) }
                val existingUsername = sanitizeUsername(snap.getString("username").orEmpty())
                val existingTiktok = snap.getString("tiktok").orEmpty().trim().take(120)
                val existingYoutube = snap.getString("youtube").orEmpty().trim().take(120)
                val existingInstagram = snap.getString("instagram").orEmpty().trim().take(120)
                val existingCode = support.normalizeFriendCode(snap.getString("friendCode").orEmpty())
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
        profileCompleted: Boolean = true,
        statusMood: String = ""
    ): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = support.requireUserId()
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
                else -> sanitizeAvatar(support.currentPhotoUrl())
            }
            val existingCode = support.normalizeFriendCode(snap.getString("friendCode").orEmpty())
            val resolvedCode = if (existingCode.matches(Regex("^[A-Z0-9]{6,8}$"))) {
                existingCode
            } else {
                allocateUniqueFriendCode()
            }
            val safeMood = statusMood.uppercase().trim().takeIf {
                it in setOf("", "AVAILABLE", "WATCHING", "BUSY")
            } ?: ""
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
                        "statusMood" to safeMood,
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
                        "statusMood" to safeMood,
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
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun addFriendByCode(rawCode: String): Result<FriendRecord> {
        val code = support.normalizeFriendCode(rawCode)
        if (!code.matches(Regex("^[A-Z0-9]{6,8}$"))) {
            return Result.failure(IllegalArgumentException("Enter a valid 6-8 character friend code."))
        }
        var path = "friendCodes/$code"
        return try {
            val uid = support.requireUserId()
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
            val uid = support.requireUserId()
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
            val uid = support.requireUserId()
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

    // --- Mutual Friend Requests ---

    fun observeIncomingFriendRequests(currentUserId: String): Flow<List<FriendRequest>> = flow {
        require(currentUserId.isNotBlank()) { "Authenticated UID required." }
        val path = "friendRequests"
        emitAll(
            db.collection("friendRequests")
                .whereEqualTo("toUid", currentUserId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(FriendRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.status == "PENDING" }
                        .sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeOutgoingFriendRequests(currentUserId: String): Flow<List<FriendRequest>> = flow {
        require(currentUserId.isNotBlank()) { "Authenticated UID required." }
        val path = "friendRequests"
        emitAll(
            db.collection("friendRequests")
                .whereEqualTo("fromUid", currentUserId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(FriendRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun sendFriendRequestByCode(rawCode: String, senderProfile: UserProfile?): Result<FriendRequest> {
        val code = support.normalizeFriendCode(rawCode)
        if (!code.matches(Regex("^[A-Z0-9]{6,8}$"))) {
            return Result.failure(IllegalArgumentException("Enter a valid 6-8 character friend code."))
        }
        var path = "friendCodes/$code"
        return try {
            val uid = support.requireUserId()
            val codeSnap = db.collection("friendCodes").document(code).get().await()
            if (!codeSnap.exists()) {
                return Result.failure(IllegalArgumentException("Friend code $code not found."))
            }
            val targetUid = codeSnap.getString("userId").orEmpty().trim()
            if (targetUid.isEmpty() || targetUid == uid) {
                return Result.failure(IllegalArgumentException("Cannot send a friend request to yourself."))
            }
            val targetName = codeSnap.getString("displayName")?.trim()?.ifBlank { "Observer" }?.take(60) ?: "Observer"
            val targetPhoto = sanitizeAvatar(codeSnap.getString("photoUrl").orEmpty())
            val targetUsername = sanitizeUsername(codeSnap.getString("username").orEmpty())
            val fromName = senderProfile?.displayName?.trim()?.ifBlank { null }?.take(60)
                ?: support.currentDisplayName().take(60)
            val fromPhoto = sanitizeAvatar(senderProfile?.photoUrl?.ifBlank { null } ?: support.currentPhotoUrl())
            val fromCode = support.normalizeFriendCode(senderProfile?.friendCode.orEmpty())
            val fromUsername = sanitizeUsername(senderProfile?.username.orEmpty())

            val reqId = "${uid}_${targetUid}"
            val reqRef = db.collection("friendRequests").document(reqId)
            path = reqRef.path
            val payload = mapOf(
                "fromUid" to uid,
                "toUid" to targetUid,
                "fromName" to fromName,
                "fromPhotoUrl" to fromPhoto,
                "fromFriendCode" to fromCode,
                "fromUsername" to fromUsername,
                "toName" to targetName,
                "toPhotoUrl" to targetPhoto,
                "toFriendCode" to code,
                "toUsername" to targetUsername,
                "status" to "PENDING",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            reqRef.set(payload).await()
            Result.success(
                FriendRequest(
                    id = reqId,
                    fromUid = uid,
                    toUid = targetUid,
                    fromName = fromName,
                    fromPhotoUrl = fromPhoto,
                    fromFriendCode = fromCode,
                    fromUsername = fromUsername,
                    toName = targetName,
                    toPhotoUrl = targetPhoto,
                    toFriendCode = code,
                    toUsername = targetUsername,
                    status = "PENDING"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun sendFriendRequestFromParticipant(peer: Participant, senderProfile: UserProfile?): Result<Unit> {
        var path = "friendRequests"
        return try {
            val uid = support.requireUserId()
            val targetUid = peer.userId.trim()
            if (targetUid.isEmpty() || targetUid == uid) {
                return Result.failure(IllegalArgumentException("Invalid friend user."))
            }
            val fromName = senderProfile?.displayName?.trim()?.ifBlank { null }?.take(60)
                ?: support.currentDisplayName().take(60)
            val fromPhoto = sanitizeAvatar(senderProfile?.photoUrl?.ifBlank { null } ?: support.currentPhotoUrl())
            val fromCode = support.normalizeFriendCode(senderProfile?.friendCode.orEmpty())
            val fromUsername = sanitizeUsername(senderProfile?.username.orEmpty())
            val reqId = "${uid}_${targetUid}"
            val reqRef = db.collection("friendRequests").document(reqId)
            path = reqRef.path
            reqRef.set(
                mapOf(
                    "fromUid" to uid,
                    "toUid" to targetUid,
                    "fromName" to fromName,
                    "fromPhotoUrl" to fromPhoto,
                    "fromFriendCode" to fromCode,
                    "fromUsername" to fromUsername,
                    "toName" to peer.displayName.trim().ifBlank { "Observer" }.take(60),
                    "toPhotoUrl" to sanitizeAvatar(peer.photoUrl),
                    "toFriendCode" to "",
                    "toUsername" to "",
                    "status" to "PENDING",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun acceptFriendRequest(request: FriendRequest, myProfile: UserProfile?): Result<Unit> {
        var path = "friendRequests/${request.id}"
        return try {
            val uid = support.requireUserId()
            if (request.toUid != uid) {
                return Result.failure(IllegalStateException("Only the recipient can accept this request."))
            }
            val myName = myProfile?.displayName?.trim()?.ifBlank { null }?.take(60) ?: support.currentDisplayName().take(60)
            val myPhoto = sanitizeAvatar(myProfile?.photoUrl?.ifBlank { null } ?: support.currentPhotoUrl())
            val myCode = support.normalizeFriendCode(myProfile?.friendCode.orEmpty())
            val myUsername = sanitizeUsername(myProfile?.username.orEmpty())

            db.collection("friendRequests").document(request.id).update(
                mapOf(
                    "status" to "ACCEPTED",
                    "toName" to myName,
                    "toPhotoUrl" to myPhoto,
                    "toFriendCode" to myCode,
                    "toUsername" to myUsername,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val friendRef = db.collection("users").document(uid).collection("friends").document(request.fromUid)
            path = friendRef.path
            saveFriendRecord(
                uid = uid,
                friendUid = request.fromUid,
                friendCode = request.fromFriendCode,
                displayName = request.fromName,
                photoUrl = request.fromPhotoUrl,
                username = request.fromUsername
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun syncAcceptedOutgoingRequest(request: FriendRequest): Result<Unit> {
        var path = "users/unknown/friends/${request.toUid}"
        return try {
            val uid = support.requireUserId()
            if (request.fromUid != uid || request.status != "ACCEPTED") return Result.success(Unit)
            path = "users/$uid/friends/${request.toUid}"
            saveFriendRecord(
                uid = uid,
                friendUid = request.toUid,
                friendCode = request.toFriendCode,
                displayName = request.toName,
                photoUrl = request.toPhotoUrl,
                username = request.toUsername
            )
            runCatching { db.collection("friendRequests").document(request.id).delete().await() }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteFriendRequest(requestId: String): Result<Unit> {
        val path = "friendRequests/$requestId"
        return try {
            support.requireUserId()
            db.collection("friendRequests").document(requestId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private suspend fun saveFriendRecord(
        uid: String,
        friendUid: String,
        friendCode: String,
        displayName: String,
        photoUrl: String,
        username: String
    ) {
        val ref = db.collection("users").document(uid).collection("friends").document(friendUid)
        val snap = ref.get().await()
        val safeCode = support.normalizeFriendCode(friendCode)
        val safeName = displayName.trim().ifBlank { "Observer" }.take(60)
        val safePhoto = sanitizeAvatar(photoUrl)
        val safeUsername = sanitizeUsername(username)
        if (snap.exists()) {
            ref.update(
                mapOf(
                    "friendCode" to safeCode,
                    "displayName" to safeName,
                    "photoUrl" to safePhoto,
                    "username" to safeUsername,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            ref.set(
                mapOf(
                    "friendUid" to friendUid,
                    "friendCode" to safeCode,
                    "displayName" to safeName,
                    "photoUrl" to safePhoto,
                    "bio" to "",
                    "username" to safeUsername,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    // --- In-App Room Invitations ---

    fun observeIncomingRoomInvites(currentUserId: String): Flow<List<RoomInvite>> = flow {
        require(currentUserId.isNotBlank()) { "Authenticated UID required." }
        val path = "roomInvites"
        emitAll(
            db.collection("roomInvites")
                .whereEqualTo("toUid", currentUserId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(RoomInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.status == "PENDING" }
                        .sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun sendRoomInvite(
        roomCode: String,
        roomTitle: String,
        toUid: String,
        senderProfile: UserProfile?
    ): Result<Unit> {
        val code = support.normalizeRoomCode(roomCode)
        if (code.length != 6 || toUid.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid room or friend."))
        }
        val inviteId = "${code}_${toUid}"
        val path = "roomInvites/$inviteId"
        return try {
            val uid = support.requireUserId()
            if (uid == toUid) return Result.failure(IllegalArgumentException("Cannot invite yourself."))
            val fromName = senderProfile?.displayName?.trim()?.ifBlank { null }?.take(60)
                ?: support.currentDisplayName().take(60)
            val fromPhoto = sanitizeAvatar(senderProfile?.photoUrl?.ifBlank { null } ?: support.currentPhotoUrl())
            db.collection("roomInvites").document(inviteId).set(
                mapOf(
                    "roomCode" to code,
                    "roomTitle" to roomTitle.trim().ifBlank { "Watch Room" }.take(80),
                    "fromUid" to uid,
                    "toUid" to toUid,
                    "fromName" to fromName,
                    "fromPhotoUrl" to fromPhoto,
                    "status" to "PENDING",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun respondRoomInvite(inviteId: String, accepted: Boolean): Result<Unit> {
        val path = "roomInvites/$inviteId"
        return try {
            support.requireUserId()
            if (accepted) {
                db.collection("roomInvites").document(inviteId).delete().await()
            } else {
                db.collection("roomInvites").document(inviteId).delete().await()
            }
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
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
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
            val uid = support.requireUserId()
            val ref = db.collection("users").document(uid).collection("history").document(entryId)
            path = ref.path
            val cleanTitle = room.mediaTitle.trim().ifBlank { parsed.suggestedTitle }.take(120)
            val cleanPoster = support.sanitizePosterUrl(room.resolvedPosterUrl, parsed)
            val cleanRoomCode = support.normalizeRoomCode(room.roomCode).takeIf { it.length == 6 }.orEmpty()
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
            val uid = support.requireUserId()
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

    private suspend fun allocateUniqueFriendCode(): String {
        var code = support.generateFriendCode()
        repeat(5) {
            val snap = db.collection("friendCodes").document(code).get().await()
            if (!snap.exists()) return code
            code = support.generateFriendCode()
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

    private fun computeHistoryEntryId(parsed: ParsedMedia): String {
        if (parsed.type == MediaSourceType.YOUTUBE && parsed.youtubeId.isNotBlank()) {
            val clean = parsed.youtubeId.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' }.take(32)
            if (clean.isNotEmpty()) return "yt_$clean"
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(parsed.normalizedUrl.toByteArray(Charsets.UTF_8))
        val hex = digest.take(10).joinToString("") { "%02x".format(it) }
        return "url_$hex"
    }
}
