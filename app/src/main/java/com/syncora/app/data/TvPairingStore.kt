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
import java.security.SecureRandom
import java.util.Locale

internal class TvPairingStore(private val support: RepositorySupport) {
    private val db get() = support.db
    private val random = SecureRandom()

    fun normalizePairCode(raw: String): String {
        val cleaned = raw.trim()
            .uppercase(Locale.ROOT)
            .filter { it in 'A'..'Z' || it in '0'..'9' }
        return cleaned.take(8)
    }

    fun generatePairCode(): String {
        val chars = CharArray(8) { PAIR_CODE_ALPHABET[random.nextInt(PAIR_CODE_ALPHABET.length)] }
        return String(chars)
    }

    suspend fun createSession(): Result<String> {
        return try {
            val uid = support.requireUserId()
            var lastError: Exception? = null
            repeat(5) {
                val pairCode = generatePairCode()
                val ref = db.collection(COLLECTION).document(pairCode)
                try {
                    val existing = ref.get().await()
                    if (!existing.exists()) {
                        val payload = mapOf(
                            "pairCode" to pairCode,
                            "tvUid" to uid,
                            "status" to STATUS_WAITING,
                            "roomCode" to "",
                            "pairedByUid" to "",
                            "mediaUrl" to "",
                            "mediaTitle" to "",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        ref.set(payload).await()
                        return Result.success(pairCode)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                }
            }
            Result.failure(lastError ?: IllegalStateException("Could not create TV pairing code."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, COLLECTION)
            Result.failure(e)
        }
    }

    fun observeSession(pairCode: String, currentUserId: String): Flow<TvPairing?> = flow {
        val code = normalizePairCode(pairCode)
        val path = "$COLLECTION/$code"
        if (!PAIR_CODE_REGEX.matches(code)) {
            emit(null)
            return@flow
        }
        emitAll(
            db.collection(COLLECTION).document(code)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(TvPairing::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.GET, path)
                    throw error
                }
        )
    }

    suspend fun fetchSession(pairCode: String): Result<TvPairing?> {
        val code = normalizePairCode(pairCode)
        val path = "$COLLECTION/$code"
        if (!PAIR_CODE_REGEX.matches(code)) {
            return Result.failure(IllegalArgumentException("Invalid TV pairing code."))
        }
        return try {
            support.requireUserId()
            val snapshot = db.collection(COLLECTION).document(code).get().await()
            val pairing = if (snapshot.exists()) {
                snapshot.toObject(TvPairing::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else {
                null
            }
            Result.success(pairing)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun approveSession(
        pairCode: String,
        roomCode: String,
        mediaUrl: String = "",
        mediaTitle: String = ""
    ): Result<Unit> {
        val code = normalizePairCode(pairCode)
        val normalizedRoom = support.normalizeRoomCode(roomCode)
        val path = "$COLLECTION/$code"
        if (!PAIR_CODE_REGEX.matches(code)) {
            return Result.failure(IllegalArgumentException("Invalid TV pairing code."))
        }
        if (normalizedRoom.length != 6) {
            return Result.failure(IllegalArgumentException("Enter a valid 6-character room code."))
        }
        val safeUrl = mediaUrl.trim().take(2048).let { candidate ->
            if (candidate.startsWith("https://", ignoreCase = true) ||
                candidate.startsWith("http://", ignoreCase = true)
            ) {
                candidate
            } else {
                ""
            }
        }
        return try {
            val uid = support.requireUserId()
            val updates = mapOf(
                "status" to STATUS_PAIRED,
                "roomCode" to normalizedRoom,
                "pairedByUid" to uid,
                "mediaUrl" to safeUrl,
                "mediaTitle" to mediaTitle.trim().take(120),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection(COLLECTION).document(code).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSession(pairCode: String): Result<Unit> {
        val code = normalizePairCode(pairCode)
        val path = "$COLLECTION/$code"
        if (!PAIR_CODE_REGEX.matches(code)) return Result.success(Unit)
        return try {
            support.requireUserId()
            db.collection(COLLECTION).document(code).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    companion object {
        const val COLLECTION = "tvPairings"
        const val STATUS_WAITING = "WAITING"
        const val STATUS_PAIRED = "PAIRED"
        const val WEB_BASE_URL = "https://syncora-studio.github.io/syncora/"
        private const val PAIR_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private val PAIR_CODE_REGEX = Regex("^[A-Z0-9]{8}$")

        fun pairingUrl(pairCode: String): String =
            "${WEB_BASE_URL}?tv_pair=${pairCode.trim().uppercase(Locale.ROOT)}"

        fun roomInviteUrl(roomCode: String): String =
            "${WEB_BASE_URL}?room=${roomCode.trim().uppercase(Locale.ROOT)}"
    }
}
