package com.syncora.app.data

import android.content.Context
import android.os.SystemClock
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class FriendPresence(val state: String = "unknown", val updatedAtMs: Long = 0L) {
    fun effectiveState(nowMs: Long = System.currentTimeMillis()): String = when {
        updatedAtMs <= 0L -> "unknown"
        nowMs - updatedAtMs > 12 * 60 * 1000L -> "offline"
        state in setOf("online", "afk", "offline") -> state
        else -> "unknown"
    }
}

class PresenceStore(private val db: FirebaseFirestore) {
    fun observe(codes: List<String>): Flow<Map<String, FriendPresence>> {
        val valid = codes.filter { it.matches(Regex("[A-Z0-9]{6,8}")) }.distinct()
        if (valid.isEmpty()) return flowOf(emptyMap())
        return callbackFlow {
            val values = mutableMapOf<String, FriendPresence>()
            val listeners = valid.map { code ->
                db.collection("friendCodes").document(code).addSnapshotListener { snap, error ->
                    if (error != null || snap == null || !snap.exists()) {
                        values.remove(code)
                    } else {
                        values[code] = FriendPresence(
                            snap.getString("presenceState") ?: "unknown",
                            snap.getTimestamp("presenceUpdatedAt")?.toDate()?.time ?: 0L
                        )
                    }
                    trySend(values.toMap())
                }
            }
            awaitClose { listeners.forEach { it.remove() } }
        }
    }
}

/** Publishes a lightweight foreground status while this activity is visible. */
class AppPresence(
    context: Context,
    private val db: FirebaseFirestore,
    private val scope: CoroutineScope
) {
    private val appContext = context.applicationContext
    private val auth = FirebaseAuth.getInstance()
    private var job: Job? = null
    private var code = ""
    private var lastActivity = SystemClock.elapsedRealtime()
    private var lastSent = 0L
    private var lastState = ""
    private var active = false
    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        job?.cancel()
        code = ""
        lastState = ""
        lastSent = 0L
        val uid = firebaseAuth.currentUser?.uid
        if (active && uid != null) {
            job = scope.launch {
                while (active && auth.currentUser?.uid == uid) {
                    if (code.isEmpty()) {
                        code = runCatching {
                            db.collection("users").document(uid).get().await()
                                .getString("friendCode").orEmpty()
                        }.getOrDefault("").uppercase()
                    }
                    val now = SystemClock.elapsedRealtime()
                    val state = if (now - lastActivity >= 5 * 60 * 1000L) "afk" else "online"
                    if (code.matches(Regex("[A-Z0-9]{6,8}")) &&
                        NetworkMonitor.isCurrentlyOnline(appContext) &&
                        (state != lastState || now - lastSent >= 4 * 60 * 1000L)
                    ) {
                        val sent = runCatching {
                            db.collection("friendCodes").document(code).update(
                                mapOf("presenceState" to state, "presenceUpdatedAt" to FieldValue.serverTimestamp())
                            ).await()
                        }.isSuccess
                        if (sent) {
                            lastState = state
                            lastSent = now
                        }
                    }
                    delay(60_000)
                }
            }
        }
    }

    fun start() {
        if (active) return
        active = true
        lastActivity = SystemClock.elapsedRealtime()
        auth.addAuthStateListener(authListener)
    }

    fun interaction() {
        lastActivity = SystemClock.elapsedRealtime()
    }

    fun stop() {
        if (!active) return
        active = false
        auth.removeAuthStateListener(authListener)
        job?.cancel()
        val previousCode = code
        if (previousCode.matches(Regex("[A-Z0-9]{6,8}")) && NetworkMonitor.isCurrentlyOnline(appContext)) {
            scope.launch {
                runCatching {
                    db.collection("friendCodes").document(previousCode).update(
                        mapOf("presenceState" to "afk", "presenceUpdatedAt" to FieldValue.serverTimestamp())
                    ).await()
                }
            }
        }
    }
}
