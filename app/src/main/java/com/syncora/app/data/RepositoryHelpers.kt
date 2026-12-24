package com.syncora.app.data

import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import java.security.SecureRandom
import java.util.Locale

internal class RepositorySupport(val db: FirebaseFirestore) {
    val auth = Firebase.auth
    private val random = SecureRandom()

    fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun currentDisplayName(): String =
        auth.currentUser?.displayName?.trim()?.takeIf { it.isNotEmpty() }?.take(60)
            ?: auth.currentUser?.email?.substringBefore('@')?.take(60)
            ?: "Observer"

    fun currentPhotoUrl(): String =
        auth.currentUser?.photoUrl?.toString()?.take(500).orEmpty()

    fun generateRoomCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(6) {
            repeat(6) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
    }

    fun normalizeRoomCode(raw: String): String =
        raw.trim().uppercase(Locale.ROOT).filter { it in 'A'..'Z' || it in '0'..'9' }.take(6)

    fun generateFriendCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(7) {
            append("SYN")
            repeat(4) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
    }

    fun normalizeFriendCode(raw: String): String =
        raw.trim().uppercase(Locale.ROOT).filter { it in 'A'..'Z' || it in '0'..'9' }.take(8)

    fun sanitizePosterUrl(rawPoster: String, parsed: ParsedMedia): String {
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

    fun logStreamErrorIfActive(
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
