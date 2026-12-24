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

internal class LibraryStore(private val support: RepositorySupport) {
    private val db get() = support.db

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
                    support.logStreamErrorIfActive(error, currentUserId, OperationType.LIST, path)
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
            val uid = support.requireUserId()
            val parsed = MediaUrlParser.parse(rawUrl, title).getOrElse { return Result.failure(it) }
            val cleanTitle = title.trim().ifBlank { parsed.suggestedTitle }.take(120)
            val cleanPoster = support.sanitizePosterUrl(posterUrl, parsed)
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
            val uid = support.requireUserId()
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
}
