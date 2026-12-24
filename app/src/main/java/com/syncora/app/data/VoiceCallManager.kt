package com.syncora.app.data

import android.content.Context
import android.media.AudioAttributes
import android.util.Log
import com.syncora.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.CandidatePairChangeEvent
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.ConcurrentHashMap

data class VoiceUiState(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val micMuted: Boolean = false,
    val deafened: Boolean = false,
    val speakerOn: Boolean = true,
    val localSpeaking: Boolean = false,
    val localLevel: Float = 0f,
    val remoteSpeaking: Boolean = false,
    val connectedPeerUids: Set<String> = emptySet(),
    val statusText: String = "STANDBY",
    val errorMessage: String? = null
)

/**
 * Audio-only WebRTC mesh intercom signaling over Firestore `/rooms/{roomCode}/signals`.
 */
class VoiceCallManager(
    context: Context,
    private val repository: RoomRepository,
    private val roomCode: String,
    private val selfUid: String,
    private val scope: CoroutineScope,
    extraIceServers: List<PeerConnection.IceServer> = emptyList()
) {
    private val appContext = context.applicationContext
    private val audioController = VoiceAudioController(appContext)
    private val extraIceServersInput: List<PeerConnection.IceServer> = extraIceServers

    private val _state = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private var factory: PeerConnectionFactory? = null
    private var localAudioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var audioDeviceModule: JavaAudioDeviceModule? = null

    private val peerConnections = ConcurrentHashMap<String, PeerConnection>()
    private val remoteAudioTracks = ConcurrentHashMap<String, AudioTrack>()
    private val pendingIce = ConcurrentHashMap<String, MutableList<IceCandidate>>()
    private val remoteDescSet = ConcurrentHashMap<String, Boolean>()
    private val iceRestartInFlight = ConcurrentHashMap<String, Boolean>()
    private val iceRestartCounts = ConcurrentHashMap<String, Int>()
    private val natErrorTimers = ConcurrentHashMap<String, Job>()
    private val remotePeerAudioTimestamps = ConcurrentHashMap<String, Long>()
    private val silentPeerJobs = ConcurrentHashMap<String, Job>()

    private val statsMonitor = VoiceStatsMonitor(
        repository = repository,
        roomCode = roomCode,
        scope = scope,
        state = _state,
        peerConnections = peerConnections,
        remotePeerAudioTimestamps = remotePeerAudioTimestamps
    )

    private val signalProcessor = VoiceSignalProcessor(
        repository = repository,
        roomCode = roomCode,
        selfUid = selfUid,
        scope = scope,
        state = _state,
        peerConnections = peerConnections,
        pendingIce = pendingIce,
        remoteDescSet = remoteDescSet,
        getOrCreatePeer = ::getOrCreatePeerConnection,
        closePeer = ::closePeer
    )

    fun joinVoice() {
        if (_state.value.connected || _state.value.connecting) return
        _state.value = _state.value.copy(
            connecting = true,
            statusText = "INITIALIZING AUDIO",
            errorMessage = null
        )

        try {
            ensureFactoryInitialized()
            audioController.configureForVoice(speakerOn = _state.value.speakerOn)

            val audioConstraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            }
            val source = factory?.createAudioSource(audioConstraints)
            val track = factory?.createAudioTrack("phasesync_audio_$selfUid", source)
            track?.setEnabled(!_state.value.micMuted)
            localAudioSource = source
            localAudioTrack = track

            _state.value = _state.value.copy(
                connected = true,
                connecting = false,
                statusText = "CHANNEL OPEN · AWAITING PEERS"
            )

            scope.launch {
                repository.upsertParticipant(
                    roomCode = roomCode,
                    inVoice = true,
                    micMuted = _state.value.micMuted,
                    deafened = _state.value.deafened,
                    speaking = false
                )
            }

            signalProcessor.startListening()
            statsMonitor.start()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize WebRTC voice intercom", e)
            teardownConnections()
            audioController.restore()
            _state.value = _state.value.copy(
                connected = false,
                connecting = false,
                statusText = "AUDIO ERROR",
                errorMessage = e.localizedMessage ?: "Failed to initialize voice intercom."
            )
        }
    }

    fun leaveVoice() {
        val currentPeers = peerConnections.keys.toList()
        val prevMuted = _state.value.micMuted
        val prevDeafened = _state.value.deafened
        localAudioTrack?.setEnabled(false)
        teardownConnections()
        audioController.restore()
        _state.value = VoiceUiState(
            speakerOn = _state.value.speakerOn,
            micMuted = false,
            deafened = false,
            statusText = "STANDBY"
        )
        scope.launch {
            currentPeers.forEach { peerUid ->
                repository.sendSignal(roomCode, peerUid, signalType = "bye")
            }
            repository.upsertParticipant(
                roomCode = roomCode,
                inVoice = false,
                micMuted = prevMuted,
                deafened = prevDeafened,
                speaking = false
            )
        }
    }

    fun toggleMute() {
        val nextMuted = !_state.value.micMuted
        localAudioTrack?.setEnabled(!nextMuted)
        _state.value = _state.value.copy(
            micMuted = nextMuted,
            localSpeaking = if (nextMuted) false else _state.value.localSpeaking,
            localLevel = if (nextMuted) 0f else _state.value.localLevel
        )
        if (_state.value.connected) {
            scope.launch {
                repository.upsertParticipant(
                    roomCode = roomCode,
                    inVoice = true,
                    micMuted = nextMuted,
                    deafened = _state.value.deafened,
                    speaking = false
                )
            }
        }
    }

    fun toggleDeafen() {
        val nextDeafened = !_state.value.deafened
        remoteAudioTracks.values.forEach { it.setEnabled(!nextDeafened) }
        _state.value = _state.value.copy(deafened = nextDeafened)
        if (_state.value.connected) {
            scope.launch {
                repository.upsertParticipant(
                    roomCode = roomCode,
                    inVoice = true,
                    micMuted = _state.value.micMuted,
                    deafened = nextDeafened,
                    speaking = _state.value.localSpeaking
                )
            }
        }
    }

    fun toggleSpeakerphone() {
        val nextSpeaker = !_state.value.speakerOn
        audioController.applySpeakerphone(nextSpeaker)
        _state.value = _state.value.copy(speakerOn = nextSpeaker)
    }

    fun reconnectVoice() {
        if (!_state.value.connected) return
        natErrorTimers.values.forEach { it.cancel() }
        natErrorTimers.clear()
        iceRestartCounts.clear()
        _state.value = _state.value.copy(
            statusText = "RECONNECTING...",
            errorMessage = null
        )
        peerConnections.keys.toList().forEach { remoteUid ->
            requestIceRecovery(remoteUid, immediate = true)
        }
    }

    fun onParticipantsUpdated(participants: List<Participant>) {
        if (!_state.value.connected) return

        val remoteVoiceUids = participants
            .filter { it.inVoice && it.userId != selfUid && it.userId.isNotBlank() }
            .map { it.userId }
            .toSet()

        peerConnections.keys.filter { it !in remoteVoiceUids }.forEach { closePeer(it) }

        remoteVoiceUids.forEach { remoteUid ->
            if (!peerConnections.containsKey(remoteUid)) {
                if (selfUid < remoteUid) {
                    silentPeerJobs.remove(remoteUid)?.cancel()
                    signalProcessor.createAndSendOffer(remoteUid)
                } else if (silentPeerJobs[remoteUid]?.isActive != true) {
                    silentPeerJobs[remoteUid] = scope.launch {
                        delay(3800L)
                        if (_state.value.connected && !peerConnections.containsKey(remoteUid)) {
                            repository.sendSignal(roomCode, remoteUid, signalType = "renegotiate")
                        }
                    }
                }
            } else {
                silentPeerJobs.remove(remoteUid)?.cancel()
            }
        }
        silentPeerJobs.keys.filter { it !in remoteVoiceUids }.forEach {
            silentPeerJobs.remove(it)?.cancel()
        }

        val connectedCount = _state.value.connectedPeerUids.size
        val status = when {
            connectedCount > 0 -> "LINKED · $connectedCount PEER${if (connectedCount == 1) "" else "S"}"
            remoteVoiceUids.isNotEmpty() -> "NEGOTIATING ICE..."
            else -> "CHANNEL OPEN · AWAITING PEERS"
        }
        _state.value = _state.value.copy(statusText = status)
    }

    fun release() {
        teardownConnections()
        audioController.restore()
        factory?.dispose()
        factory = null
        audioDeviceModule?.release()
        audioDeviceModule = null
    }

    private fun ensureFactoryInitialized() {
        if (factory != null) return
        val initOptions = PeerConnectionFactory.InitializationOptions.builder(appContext)
            .setEnableInternalTracer(false)
            .createInitializationOptions()
        PeerConnectionFactory.initialize(initOptions)
        val adm = runCatching {
            JavaAudioDeviceModule.builder(appContext)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setUseHardwareAcousticEchoCanceler(JavaAudioDeviceModule.isBuiltInAcousticEchoCancelerSupported())
                .setUseHardwareNoiseSuppressor(JavaAudioDeviceModule.isBuiltInNoiseSuppressorSupported())
                .createAudioDeviceModule()
        }.getOrNull()
        audioDeviceModule = adm
        factory = PeerConnectionFactory.builder().apply {
            if (adm != null) setAudioDeviceModule(adm)
        }.createPeerConnectionFactory()
    }

    private fun getOrCreatePeerConnection(remoteUid: String): PeerConnection? {
        peerConnections[remoteUid]?.let { return it }
        val rtcConfig = PeerConnection.RTCConfiguration(
            VoiceSdpHelper.buildActiveIceServers(appContext, extraIceServersInput)
        ).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            iceTransportsType = PeerConnection.IceTransportsType.ALL
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.ENABLED
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            iceCandidatePoolSize = 4
        }

        var factoryPcRef: PeerConnection? = null
        val pc = factory?.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate == null) return
                scope.launch {
                    repository.sendSignal(
                        roomCode = roomCode,
                        toUid = remoteUid,
                        signalType = "ice",
                        candidate = candidate.sdp,
                        candidateMid = candidate.sdpMid ?: "",
                        candidateIndex = candidate.sdpMLineIndex
                    )
                }
            }

            override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
                val selfPc = factoryPcRef
                if (selfPc != null && peerConnections[remoteUid] !== selfPc) return
                val updated = _state.value.connectedPeerUids.toMutableSet()
                var nextError = _state.value.errorMessage
                when (newState) {
                    PeerConnection.PeerConnectionState.CONNECTED -> {
                        updated.add(remoteUid)
                        iceRestartInFlight.remove(remoteUid)
                        iceRestartCounts.remove(remoteUid)
                        natErrorTimers.remove(remoteUid)?.cancel()
                        nextError = null
                    }
                    PeerConnection.PeerConnectionState.FAILED -> {
                        updated.remove(remoteUid)
                        requestIceRecovery(remoteUid, immediate = true)
                        scheduleNatFailureBanner(remoteUid)
                    }
                    PeerConnection.PeerConnectionState.DISCONNECTED -> {
                        updated.remove(remoteUid)
                        requestIceRecovery(remoteUid, immediate = false, delayMs = 2500L)
                    }
                    PeerConnection.PeerConnectionState.CLOSED -> {
                        updated.remove(remoteUid)
                        natErrorTimers.remove(remoteUid)?.cancel()
                        iceRestartCounts.remove(remoteUid)
                    }
                    else -> {}
                }
                val label = when {
                    updated.isNotEmpty() -> "LINKED · ${updated.size} PEER${if (updated.size == 1) "" else "S"}"
                    newState == PeerConnection.PeerConnectionState.CONNECTING -> "RECONNECTING..."
                    else -> "CHANNEL OPEN · AWAITING PEERS"
                }
                _state.value = _state.value.copy(
                    connectedPeerUids = updated,
                    statusText = label,
                    errorMessage = nextError
                )
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track()
                if (track is AudioTrack) {
                    track.setEnabled(!_state.value.deafened)
                    runCatching { track.setVolume(REMOTE_AUDIO_VOLUME) }
                    remoteAudioTracks[remoteUid] = track
                }
            }

            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val track = receiver?.track()
                if (track is AudioTrack) {
                    track.setEnabled(!_state.value.deafened)
                    runCatching { track.setVolume(REMOTE_AUDIO_VOLUME) }
                    remoteAudioTracks[remoteUid] = track
                }
            }

            override fun onSignalingChange(state: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                val selfPc = factoryPcRef
                if (selfPc != null && peerConnections[remoteUid] !== selfPc) return
                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> {
                        natErrorTimers.remove(remoteUid)?.cancel()
                        iceRestartCounts.remove(remoteUid)
                        if (_state.value.errorMessage != null) {
                            _state.value = _state.value.copy(errorMessage = null)
                        }
                    }
                    PeerConnection.IceConnectionState.DISCONNECTED -> {
                        requestIceRecovery(remoteUid, immediate = false, delayMs = 2500L)
                    }
                    PeerConnection.IceConnectionState.FAILED -> {
                        requestIceRecovery(remoteUid, immediate = false, delayMs = 900L)
                        scheduleNatFailureBanner(remoteUid)
                    }
                    else -> {}
                }
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {}
            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(channel: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
            override fun onSelectedCandidatePairChanged(event: CandidatePairChangeEvent?) {}
        }) ?: return null
        factoryPcRef = pc
        localAudioTrack?.let { pc.addTrack(it, listOf("phasesync_audio_stream")) }
        peerConnections[remoteUid] = pc
        remoteDescSet[remoteUid] = false
        return pc
    }

    private fun scheduleNatFailureBanner(remoteUid: String) {
        if (natErrorTimers[remoteUid]?.isActive == true) return
        natErrorTimers[remoteUid] = scope.launch {
            delay(3000L)
            val pcFirst = peerConnections[remoteUid]
            val firstConnected = pcFirst?.connectionState() == PeerConnection.PeerConnectionState.CONNECTED ||
                pcFirst?.iceConnectionState() == PeerConnection.IceConnectionState.CONNECTED ||
                pcFirst?.iceConnectionState() == PeerConnection.IceConnectionState.COMPLETED
            if (!_state.value.connected || pcFirst == null || firstConnected) return@launch

            if ((iceRestartCounts[remoteUid] ?: 0) < 2) {
                requestIceRecovery(remoteUid, immediate = true)
            }
            delay(3500L)
            val pcFinal = peerConnections[remoteUid]
            val finalConnected = pcFinal?.connectionState() == PeerConnection.PeerConnectionState.CONNECTED ||
                pcFinal?.iceConnectionState() == PeerConnection.IceConnectionState.CONNECTED ||
                pcFinal?.iceConnectionState() == PeerConnection.IceConnectionState.COMPLETED
            if (_state.value.connected && pcFinal != null && !finalConnected) {
                val hasTurn = VoiceSdpHelper.activeTurnIceServers(appContext).isNotEmpty() ||
                    extraIceServersInput.isNotEmpty()
                _state.value = _state.value.copy(
                    errorMessage = if (hasTurn) {
                        "Voice connection failed on this network. Tap Reconnect or check your TURN settings."
                    } else {
                        "Direct P2P voice is blocked by your network firewall. Add a TURN relay in Settings → Voice or switch Wi-Fi/data."
                    }
                )
            }
        }
    }

    private fun requestIceRecovery(remoteUid: String, immediate: Boolean, delayMs: Long = 1000L) {
        if (!_state.value.connected) return
        val activePc = peerConnections[remoteUid] ?: return
        if (iceRestartInFlight.putIfAbsent(remoteUid, true) != null) return
        scope.launch {
            try {
                if (!immediate && delayMs > 0L) delay(delayMs)
                val stillSame = peerConnections[remoteUid] === activePc && _state.value.connected
                if (stillSame && (immediate || activePc.connectionState() != PeerConnection.PeerConnectionState.CONNECTED)) {
                    iceRestartCounts[remoteUid] = (iceRestartCounts[remoteUid] ?: 0) + 1
                    if (selfUid < remoteUid) {
                        signalProcessor.createAndSendOffer(remoteUid, iceRestart = true)
                    } else {
                        repository.sendSignal(roomCode, remoteUid, signalType = "renegotiate")
                    }
                }
            } finally {
                iceRestartInFlight.remove(remoteUid)
            }
        }
    }

    private fun closePeer(remoteUid: String) {
        remoteAudioTracks.remove(remoteUid)?.setEnabled(false)
        peerConnections.remove(remoteUid)?.let { pc ->
            runCatching { pc.close(); pc.dispose() }
        }
        remoteDescSet.remove(remoteUid)
        pendingIce.remove(remoteUid)
        iceRestartInFlight.remove(remoteUid)
        iceRestartCounts.remove(remoteUid)
        natErrorTimers.remove(remoteUid)?.cancel()
        remotePeerAudioTimestamps.remove(remoteUid)
        val updated = _state.value.connectedPeerUids - remoteUid
        _state.value = _state.value.copy(
            connectedPeerUids = updated,
            statusText = when {
                updated.isNotEmpty() -> "LINKED · ${updated.size} PEER${if (updated.size == 1) "" else "S"}"
                _state.value.connected -> "CHANNEL OPEN · AWAITING PEERS"
                else -> "STANDBY"
            }
        )
    }

    private fun teardownConnections() {
        signalProcessor.stopAndClear()
        statsMonitor.stop()
        natErrorTimers.values.forEach { it.cancel() }
        natErrorTimers.clear()
        silentPeerJobs.values.forEach { it.cancel() }
        silentPeerJobs.clear()
        iceRestartCounts.clear()
        peerConnections.keys.toList().forEach { uid ->
            peerConnections.remove(uid)?.let { pc ->
                runCatching { pc.close(); pc.dispose() }
            }
        }
        remoteAudioTracks.clear()
        remoteDescSet.clear()
        pendingIce.clear()
        iceRestartInFlight.clear()
        remotePeerAudioTimestamps.clear()
        runCatching {
            localAudioTrack?.dispose()
            localAudioSource?.dispose()
        }
        localAudioTrack = null
        localAudioSource = null
    }

    companion object {
        private const val TAG = "VoiceCallManager"
        private const val REMOTE_AUDIO_VOLUME = 1.5

        fun parseTurnUrls(rawCsv: String): List<String> = VoiceSdpHelper.parseTurnUrls(rawCsv)

        fun configuredTurnIceServers(
            rawUrls: String = BuildConfig.TURN_URLS,
            username: String = BuildConfig.TURN_USERNAME,
            credential: String = BuildConfig.TURN_CREDENTIAL
        ): List<PeerConnection.IceServer> =
            VoiceSdpHelper.configuredTurnIceServers(rawUrls, username, credential)
    }
}
