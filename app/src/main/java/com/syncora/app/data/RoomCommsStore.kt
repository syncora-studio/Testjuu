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

internal class RoomCommsStore(private val support: RepositorySupport) {
    private val db get() = support.db

    fun observeParticipants(roomCode: String, currentUserId: String): Flow<List<Participant>> = flow {
        val code = support.normalizeRoomCode(roomCode)
        val path = "rooms/$code/participants"
        emitAll(
            db.collection("rooms").document(code).collection("participants")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Participant::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareByDescending<Participant> { it.inVoice }.thenBy { it.displayName })
                }
                .catch { error ->
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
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
        val code = support.normalizeRoomCode(roomCode)
        var path = "rooms/$code/participants"
        return try {
            val uid = support.requireUserId()
            val ref = db.collection("rooms").document(code).collection("participants").document(uid)
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "displayName" to support.currentDisplayName(),
                "photoUrl" to support.currentPhotoUrl(),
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

    fun observeMessages(roomCode: String, currentUserId: String): Flow<List<RoomMessage>> = flow {
        val code = support.normalizeRoomCode(roomCode)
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
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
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
        audioDurationMs: Long = 0L,
        replyToId: String = "",
        replyToSender: String = "",
        replyToText: String = ""
    ): Result<Unit> {
        val code = support.normalizeRoomCode(roomCode)
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return Result.failure(IllegalArgumentException("Message cannot be empty."))
        val path = "rooms/$code/messages"
        return try {
            val uid = support.requireUserId()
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
                "senderName" to support.currentDisplayName(),
                "senderPhotoUrl" to support.currentPhotoUrl(),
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
            if (replyToId.isNotBlank()) {
                payload["replyToId"] = replyToId.trim().take(128)
                payload["replyToSender"] = replyToSender.trim().take(60)
                payload["replyToText"] = replyToText.trim().take(140)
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

    suspend fun deleteMessage(roomCode: String, messageId: String): Result<Unit> {
        val code = support.normalizeRoomCode(roomCode)
        val path = "rooms/$code/messages/$messageId"
        return try {
            support.requireUserId()
            db.collection("rooms").document(code).collection("messages").document(messageId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeMessageReactions(roomCode: String, currentUserId: String): Flow<List<MessageReaction>> = flow {
        val code = support.normalizeRoomCode(roomCode)
        val path = "rooms/$code/messageReactions"
        emitAll(
            db.collection("rooms").document(code).collection("messageReactions")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(MessageReaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun toggleMessageReaction(roomCode: String, messageId: String, emoji: String): Result<Unit> {
        val code = support.normalizeRoomCode(roomCode)
        val cleanEmoji = emoji.trim().take(16)
        if (messageId.isBlank() || cleanEmoji.isEmpty()) return Result.success(Unit)
        var path = "rooms/$code/messageReactions"
        return try {
            val uid = support.requireUserId()
            val reactionId = "${messageId}_${uid}"
            val ref = db.collection("rooms").document(code).collection("messageReactions").document(reactionId)
            path = ref.path
            val snap = ref.get().await()
            if (snap.exists()) {
                val existingEmoji = snap.getString("emoji").orEmpty()
                if (existingEmoji == cleanEmoji) {
                    ref.delete().await()
                } else {
                    ref.update(
                        mapOf(
                            "emoji" to cleanEmoji,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } else {
                ref.set(
                    mapOf(
                        "messageId" to messageId,
                        "userId" to uid,
                        "emoji" to cleanEmoji,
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

    fun observeQueue(roomCode: String, currentUserId: String): Flow<List<QueueItem>> = flow {
        val code = support.normalizeRoomCode(roomCode)
        val path = "rooms/$code/queue"
        emitAll(
            db.collection("rooms").document(code).collection("queue")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(QueueItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun addToQueue(
        roomCode: String,
        parsed: ParsedMedia,
        posterUrl: String = ""
    ): Result<Unit> {
        val code = support.normalizeRoomCode(roomCode)
        if (parsed.type == MediaSourceType.NONE) {
            return Result.failure(IllegalArgumentException("Unsupported media link."))
        }
        val path = "rooms/$code/queue"
        return try {
            val uid = support.requireUserId()
            val cleanPoster = support.sanitizePosterUrl(posterUrl, parsed)
            val ref = db.collection("rooms").document(code).collection("queue").document()
            ref.set(
                mapOf(
                    "addedByUid" to uid,
                    "addedByName" to support.currentDisplayName(),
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
        val code = support.normalizeRoomCode(roomCode)
        val path = "rooms/$code/queue/$itemId"
        return try {
            support.requireUserId()
            db.collection("rooms").document(code).collection("queue").document(itemId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeIncomingSignals(roomCode: String, currentUserId: String): Flow<List<VoiceSignal>> = flow {
        val code = support.normalizeRoomCode(roomCode)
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
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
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
        val code = support.normalizeRoomCode(roomCode)
        val path = "rooms/$code/signals"
        return try {
            val uid = support.requireUserId()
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
        val code = support.normalizeRoomCode(roomCode)
        val path = "rooms/$code/signals/$signalId"
        return try {
            support.requireUserId()
            db.collection("rooms").document(code).collection("signals").document(signalId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Timeline Moments ---

    fun observeMoments(roomCode: String, currentUserId: String): Flow<List<RoomMoment>> = flow {
        val code = support.normalizeRoomCode(roomCode)
        val path = "rooms/$code/moments"
        emitAll(
            db.collection("rooms").document(code).collection("moments")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limitToLast(300)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(RoomMoment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun addMoment(
        roomCode: String,
        emoji: String,
        label: String,
        mediaUrl: String,
        videoPositionMs: Long
    ): Result<Unit> {
        val code = support.normalizeRoomCode(roomCode)
        val cleanEmoji = emoji.trim().take(16)
        if (cleanEmoji.isEmpty()) return Result.failure(IllegalArgumentException("Reaction emoji is required."))
        val safeUrl = mediaUrl.trim().take(2048).let { candidate ->
            if (candidate.startsWith("https://", ignoreCase = true) ||
                candidate.startsWith("http://", ignoreCase = true)
            ) {
                candidate
            } else {
                ""
            }
        }
        val path = "rooms/$code/moments"
        return try {
            val uid = support.requireUserId()
            val ref = db.collection("rooms").document(code).collection("moments").document()
            ref.set(
                mapOf(
                    "senderUid" to uid,
                    "senderName" to support.currentDisplayName().take(60),
                    "emoji" to cleanEmoji,
                    "label" to label.trim().take(80),
                    "mediaUrl" to safeUrl,
                    "videoPositionMs" to videoPositionMs.coerceIn(0L, 86_400_000L),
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

    suspend fun deleteMoment(roomCode: String, momentId: String): Result<Unit> {
        val code = support.normalizeRoomCode(roomCode)
        val path = "rooms/$code/moments/$momentId"
        return try {
            support.requireUserId()
            db.collection("rooms").document(code).collection("moments").document(momentId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
