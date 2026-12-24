package com.syncora.app.data

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.SessionDescription
import java.util.concurrent.ConcurrentHashMap

internal class VoiceSignalProcessor(
    private val repository: RoomRepository,
    private val roomCode: String,
    private val selfUid: String,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<VoiceUiState>,
    private val peerConnections: ConcurrentHashMap<String, PeerConnection>,
    private val pendingIce: ConcurrentHashMap<String, MutableList<IceCandidate>>,
    private val remoteDescSet: ConcurrentHashMap<String, Boolean>,
    private val getOrCreatePeer: (String) -> PeerConnection?,
    private val closePeer: (String) -> Unit
) {
    private val processedSignalIds = LinkedHashSet<String>()
    private val signalIdLock = Any()
    private var signalCollectorJob: Job? = null

    fun startListening() {
        signalCollectorJob?.cancel()
        signalCollectorJob = scope.launch {
            repository.observeIncomingSignals(roomCode, selfUid)
                .catch { e ->
                    Log.w(TAG, "Signal listener interrupted", e)
                }
                .collect { signals ->
                    signals.forEach { sig ->
                        val isNew = if (sig.id.isNotBlank()) {
                            synchronized(signalIdLock) {
                                val added = processedSignalIds.add(sig.id)
                                if (processedSignalIds.size > MAX_PROCESSED_SIGNALS) {
                                    val first = processedSignalIds.firstOrNull()
                                    if (first != null) processedSignalIds.remove(first)
                                }
                                added
                            }
                        } else {
                            false
                        }
                        if (isNew) {
                            handleSignal(sig)
                            scope.launch { repository.deleteSignal(roomCode, sig.id) }
                        }
                    }
                }
        }
    }

    fun stopAndClear() {
        signalCollectorJob?.cancel()
        signalCollectorJob = null
        synchronized(signalIdLock) {
            processedSignalIds.clear()
        }
    }

    fun createAndSendOffer(remoteUid: String, iceRestart: Boolean = false) {
        val pc = getOrCreatePeer(remoteUid) ?: return
        if (!iceRestart && pc.signalingState() != PeerConnection.SignalingState.STABLE) {
            return
        }
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
            if (iceRestart) {
                mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
            }
        }
        pc.createOffer(object : VoiceSdpHelper.SimpleSdpObserver("createOffer") {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null || peerConnections[remoteUid] !== pc || !state.value.connected) return
                val tuned = SessionDescription(sdp.type, VoiceSdpHelper.tuneOpusForLowBandwidth(sdp.description))
                pc.setLocalDescription(object : VoiceSdpHelper.SimpleSdpObserver("setLocalOffer") {
                    override fun onSetSuccess() {
                        if (peerConnections[remoteUid] !== pc || !state.value.connected) return
                        val localSdp = pc.localDescription?.description ?: tuned.description
                        scope.launch {
                            repository.sendSignal(
                                roomCode = roomCode,
                                toUid = remoteUid,
                                signalType = "offer",
                                sdp = localSdp
                            )
                        }
                    }
                }, tuned)
            }
        }, constraints)
    }

    private fun handleSignal(sig: VoiceSignal) {
        val remoteUid = sig.fromUid
        if (remoteUid.isBlank() || remoteUid == selfUid) return

        when (sig.signalType) {
            "offer" -> handleOffer(remoteUid, sig.sdp)
            "answer" -> handleAnswer(remoteUid, sig.sdp)
            "ice" -> {
                if (sig.candidate.isBlank()) return
                val ice = IceCandidate(sig.candidateMid, sig.candidateIndex, sig.candidate)
                val pc = peerConnections[remoteUid]
                if (pc != null && remoteDescSet[remoteUid] == true) {
                    pc.addIceCandidate(ice)
                } else {
                    val queue = pendingIce.getOrPut(remoteUid) { mutableListOf() }
                    if (queue.size < MAX_PENDING_ICE) {
                        queue.add(ice)
                    }
                }
            }
            "renegotiate" -> {
                if (state.value.connected && selfUid < remoteUid) {
                    createAndSendOffer(remoteUid, iceRestart = true)
                }
            }
            "bye" -> closePeer(remoteUid)
        }
    }

    private fun handleOffer(remoteUid: String, remoteSdp: String) {
        val pc = getOrCreatePeer(remoteUid) ?: return
        val collision = pc.signalingState() != PeerConnection.SignalingState.STABLE
        val polite = selfUid > remoteUid
        if (collision && !polite) return

        val applyRemoteOffer = {
            val desc = SessionDescription(SessionDescription.Type.OFFER, remoteSdp)
            pc.setRemoteDescription(object : VoiceSdpHelper.SimpleSdpObserver("setRemoteOffer") {
                override fun onSetSuccess() {
                    if (peerConnections[remoteUid] !== pc || !state.value.connected) return
                    remoteDescSet[remoteUid] = true
                    flushPendingIce(remoteUid, pc)
                    val constraints = MediaConstraints().apply {
                        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
                    }
                    pc.createAnswer(object : VoiceSdpHelper.SimpleSdpObserver("createAnswer") {
                        override fun onCreateSuccess(answerSdp: SessionDescription?) {
                            if (answerSdp == null || peerConnections[remoteUid] !== pc || !state.value.connected) return
                            val tuned = SessionDescription(
                                answerSdp.type,
                                VoiceSdpHelper.tuneOpusForLowBandwidth(answerSdp.description)
                            )
                            pc.setLocalDescription(object : VoiceSdpHelper.SimpleSdpObserver("setLocalAnswer") {
                                override fun onSetSuccess() {
                                    if (peerConnections[remoteUid] !== pc || !state.value.connected) return
                                    val localSdp = pc.localDescription?.description ?: tuned.description
                                    scope.launch {
                                        repository.sendSignal(
                                            roomCode = roomCode,
                                            toUid = remoteUid,
                                            signalType = "answer",
                                            sdp = localSdp
                                        )
                                    }
                                }
                            }, tuned)
                        }
                    }, constraints)
                }
            }, desc)
        }
        if (collision) {
            pc.setLocalDescription(object : VoiceSdpHelper.SimpleSdpObserver("rollbackOffer") {
                override fun onSetSuccess() {
                    if (peerConnections[remoteUid] !== pc || !state.value.connected) return
                    applyRemoteOffer()
                }
            }, SessionDescription(SessionDescription.Type.ROLLBACK, ""))
        } else {
            applyRemoteOffer()
        }
    }

    private fun handleAnswer(remoteUid: String, remoteSdp: String) {
        val pc = peerConnections[remoteUid] ?: return
        if (pc.signalingState() != PeerConnection.SignalingState.HAVE_LOCAL_OFFER) return
        val desc = SessionDescription(SessionDescription.Type.ANSWER, remoteSdp)
        pc.setRemoteDescription(object : VoiceSdpHelper.SimpleSdpObserver("setRemoteAnswer") {
            override fun onSetSuccess() {
                if (peerConnections[remoteUid] !== pc || !state.value.connected) return
                remoteDescSet[remoteUid] = true
                flushPendingIce(remoteUid, pc)
            }
        }, desc)
    }

    private fun flushPendingIce(remoteUid: String, pc: PeerConnection) {
        val queued = pendingIce.remove(remoteUid) ?: return
        queued.forEach { pc.addIceCandidate(it) }
    }

    private companion object {
        const val TAG = "VoiceSignalProcessor"
        const val MAX_PROCESSED_SIGNALS = 500
        const val MAX_PENDING_ICE = 64
    }
}
