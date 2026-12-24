package com.syncora.app.data

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

internal class RoomLifecycleStore(
    private val support: RepositorySupport,
    private val socialStore: UserSocialStore,
    private val commsStore: RoomCommsStore
) {
    private val db get() = support.db

    @Volatile
    var serverClockOffsetMs: Long = 0L
        private set

    @Volatile
    private var bestRttMs: Long = Long.MAX_VALUE

    @Volatile
    private var pendingWriteMidpointMs: Long = 0L

    @Volatile
    private var pendingWriteRttMs: Long = Long.MAX_VALUE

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
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeRoom(roomCode: String, currentUserId: String): Flow<WatchRoom?> = flow {
        val code = support.normalizeRoomCode(roomCode)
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
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.GET, path)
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
            val uid = support.requireUserId()
            val cleanTitle = title.trim().ifBlank { "Watch Room" }.take(80)
            val parsed = if (initialMediaUrl.isNotBlank()) {
                MediaUrlParser.parse(initialMediaUrl).getOrElse { return Result.failure(it) }
            } else {
                null
            }
            val cleanPoster = if (parsed != null) support.sanitizePosterUrl(initialPosterUrl, parsed) else ""

            var roomCode = support.generateRoomCode()
            var attempts = 0
            while (attempts < 4) {
                val existing = db.collection("rooms").document(roomCode).get().await()
                if (!existing.exists()) break
                roomCode = support.generateRoomCode()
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
            commsStore.upsertParticipant(roomCode, inVoice = false, micMuted = false, deafened = false, speaking = false)
            commsStore.sendMessage(roomCode, "Created Watch Room $roomCode", kind = "SYSTEM")
            if (parsed != null) {
                commsStore.sendMessage(roomCode, "Loaded ${parsed.suggestedTitle}", kind = "SYSTEM")
            }
            socialStore.upsertCurrentUserProfile(lastRoomCode = roomCode)
            Result.success(roomCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinRoom(rawCode: String): Result<String> {
        val code = support.normalizeRoomCode(rawCode)
        if (code.length != 6) {
            return Result.failure(IllegalArgumentException("Room code must be 6 letters or numbers."))
        }
        val path = "rooms/$code"
        return try {
            val uid = support.requireUserId()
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
                commsStore.sendMessage(code, "${support.currentDisplayName()} joined the room", kind = "SYSTEM")
            }
            commsStore.upsertParticipant(code, inVoice = false, micMuted = false, deafened = false, speaking = false)
            socialStore.upsertCurrentUserProfile(lastRoomCode = code)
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
            val uid = support.requireUserId()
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
        val code = support.normalizeRoomCode(roomCode)
        val path = "rooms/$code"
        return try {
            val uid = support.requireUserId()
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
        val code = support.normalizeRoomCode(roomCode)
        val path = "rooms/$code"
        return try {
            val uid = support.requireUserId()
            val cleanPoster = support.sanitizePosterUrl(posterUrl, parsed)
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
            commsStore.sendMessage(code, "Loaded ${parsed.suggestedTitle}", kind = "SYSTEM")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
