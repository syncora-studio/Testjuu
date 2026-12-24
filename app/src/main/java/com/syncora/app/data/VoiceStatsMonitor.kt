package com.syncora.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.webrtc.PeerConnection
import java.util.concurrent.ConcurrentHashMap

internal class VoiceStatsMonitor(
    private val repository: RoomRepository,
    private val roomCode: String,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<VoiceUiState>,
    private val peerConnections: ConcurrentHashMap<String, PeerConnection>,
    private val remotePeerAudioTimestamps: ConcurrentHashMap<String, Long>
) {
    private var statsJob: Job? = null
    private var lastSyncedSpeaking = false

    fun start() {
        statsJob?.cancel()
        statsJob = scope.launch(Dispatchers.Default) {
            while (isActive && state.value.connected) {
                val entries = peerConnections.entries.toList()
                if (entries.isEmpty()) {
                    state.value = state.value.copy(
                        localLevel = 0f,
                        localSpeaking = false,
                        remoteSpeaking = false
                    )
                } else {
                    val primaryUid = entries.first().key
                    entries.forEach { (remoteUid, pc) ->
                        pc.getStats { report ->
                            var localLevel = 0f
                            var remoteLevel = 0f
                            for (stats in report.statsMap.values) {
                                if (stats.type == "media-source" && remoteUid == primaryUid && !state.value.micMuted) {
                                    val raw = stats.members["audioLevel"] as? Number
                                    if (raw != null) localLevel = raw.toFloat().coerceIn(0f, 1f)
                                } else if (stats.type == "inbound-rtp") {
                                    val mediaKind = (stats.members["kind"] ?: stats.members["mediaType"])?.toString()
                                    if (mediaKind == "audio") {
                                        val raw = stats.members["audioLevel"] as? Number
                                        if (raw != null) {
                                            remoteLevel = maxOf(remoteLevel, raw.toFloat().coerceIn(0f, 1f))
                                        }
                                    }
                                }
                            }
                            val now = System.currentTimeMillis()
                            if (!state.value.deafened && remoteLevel > 0.025f) {
                                remotePeerAudioTimestamps[remoteUid] = now
                            }
                            val anyRemoteActive = !state.value.deafened &&
                                remotePeerAudioTimestamps.entries.any { (uid, ts) ->
                                    peerConnections.containsKey(uid) && (now - ts) < 550L
                                }

                            if (remoteUid == primaryUid) {
                                val speaking = !state.value.micMuted && localLevel > 0.04f
                                state.value = state.value.copy(
                                    localLevel = if (state.value.micMuted) 0f else localLevel,
                                    localSpeaking = speaking,
                                    remoteSpeaking = anyRemoteActive
                                )
                                if (speaking != lastSyncedSpeaking) {
                                    lastSyncedSpeaking = speaking
                                    scope.launch {
                                        repository.upsertParticipant(
                                            roomCode = roomCode,
                                            inVoice = true,
                                            micMuted = state.value.micMuted,
                                            deafened = state.value.deafened,
                                            speaking = speaking
                                        )
                                    }
                                }
                            } else if (anyRemoteActive != state.value.remoteSpeaking) {
                                state.value = state.value.copy(remoteSpeaking = anyRemoteActive)
                            }
                        }
                    }
                    if (state.value.micMuted && state.value.localSpeaking) {
                        lastSyncedSpeaking = false
                        state.value = state.value.copy(localLevel = 0f, localSpeaking = false)
                    }
                }
                delay(200L)
            }
        }
    }

    fun stop() {
        statsJob?.cancel()
        statsJob = null
        lastSyncedSpeaking = false
    }
}
