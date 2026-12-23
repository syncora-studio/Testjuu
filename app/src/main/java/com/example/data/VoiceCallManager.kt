package com.example.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.CandidatePairChangeEvent
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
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
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _state = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private var factory: PeerConnectionFactory? = null
    private var localAudioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null

    private val peerConnections = ConcurrentHashMap<String, PeerConnection>()
    private val remoteAudioTracks = ConcurrentHashMap<String, AudioTrack>()
    private val pendingIce = ConcurrentHashMap<String, MutableList<IceCandidate>>()
    private val remoteDescSet = ConcurrentHashMap<String, Boolean>()
    private val iceRestartInFlight = ConcurrentHashMap<String, Boolean>()
    private val iceRestartCounts = ConcurrentHashMap<String, Int>()
    private val natErrorTimers = ConcurrentHashMap<String, Job>()
    private val remotePeerAudioTimestamps = ConcurrentHashMap<String, Long>()
    private val processedSignalIds = LinkedHashSet<String>()
    private val signalIdLock = Any()

    private var signalCollectorJob: Job? = null
    private var statsJob: Job? = null
    private var lastSyncedSpeaking = false
    private var previousAudioMode = AudioManager.MODE_NORMAL
    private var previousSpeakerOn = false
    private var audioFocusRequest: AudioFocusRequest? = null

    private val extraIceServersInput: List<PeerConnection.IceServer> = extraIceServers
    private var audioDeviceModule: JavaAudioDeviceModule? = null
    private var silentPeerJobs = ConcurrentHashMap<String, Job>()

    private fun buildActiveIceServers(): List<PeerConnection.IceServer> = listOf(
        PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun3.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun4.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer()
    ) + activeTurnIceServers() + extraIceServersInput

    private fun activeTurnIceServers(): List<PeerConnection.IceServer> {
        val prefs = appContext.getSharedPreferences("phasesync_settings", Context.MODE_PRIVATE)
        val userUrls = prefs.getString("turn_urls", "").orEmpty().trim()
        val userName = prefs.getString("turn_username", "").orEmpty().trim()
        val userCred = prefs.getString("turn_credential", "").orEmpty().trim()
        val customTurn = if (userUrls.isNotBlank()) {
            configuredTurnIceServers(userUrls, userName, userCred)
        } else emptyList()
        return if (customTurn.isNotEmpty()) customTurn else configuredTurnIceServers()
    }

    fun joinVoice() {
        if (_state.value.connected || _state.value.connecting) return
        _state.value = _state.value.copy(
            connecting = true,
            statusText = "INITIALIZING AUDIO",
            errorMessage = null
        )

        try {
            ensureFactoryInitialized()
            configureAudioForVoice(speakerOn = _state.value.speakerOn)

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

            startSignalListener()
            startAudioLevelPolling()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize WebRTC voice intercom", e)
            teardownConnections()
            restoreAudioMode()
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
        restoreAudioMode()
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
        applySpeakerphone(nextSpeaker)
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

    /**
     * Synchronizes active WebRTC peer connections with the room's current voice participants.
     * Uses deterministic lexicographical UID election so only one side sends the SDP offer.
     */
    fun onParticipantsUpdated(participants: List<Participant>) {
        if (!_state.value.connected) return

        val remoteVoiceUids = participants
            .filter { it.inVoice && it.userId != selfUid && it.userId.isNotBlank() }
            .map { it.userId }
            .toSet()

        // Drop departed peers
        val toRemove = peerConnections.keys.filter { it !in remoteVoiceUids }
        toRemove.forEach { closePeer(it) }

        // Initiate offers only if selfUid < remoteUid; if selfUid > remoteUid and no offer arrives,
        // nudge the offerer with renegotiate after a short delay to avoid silent deadlocks.
        remoteVoiceUids.forEach { remoteUid ->
            if (!peerConnections.containsKey(remoteUid)) {
                if (selfUid < remoteUid) {
                    silentPeerJobs.remove(remoteUid)?.cancel()
                    createAndSendOffer(remoteUid)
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
        restoreAudioMode()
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

    @Suppress("DEPRECATION")
    private fun configureAudioForVoice(speakerOn: Boolean) {
        previousAudioMode = audioManager.mode
        previousSpeakerOn = audioManager.isSpeakerphoneOn
        requestVoiceAudioFocus()
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        applySpeakerphone(speakerOn)
    }

    private fun hasExternalAudioHeadset(): Boolean {
        return try {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { dev ->
                dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    dev.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
            }
        } catch (_: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun applySpeakerphone(speakerOn: Boolean) {
        try {
            val useSpeaker = speakerOn && !hasExternalAudioHeadset()
            var routedModern = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val outputs = audioManager.availableCommunicationDevices
                val targetDevice = if (useSpeaker) {
                    outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                } else {
                    outputs.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                    } ?: outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                }
                if (targetDevice != null) {
                    routedModern = audioManager.setCommunicationDevice(targetDevice)
                }
            }
            // Do NOT invoke legacy isSpeakerphoneOn after setCommunicationDevice succeeds on API 31+,
            // as it overrides/breaks speaker routing on Samsung/Xiaomi/Pixel devices.
            if (!routedModern) {
                audioManager.isSpeakerphoneOn = useSpeaker
            }
            // Warn if the call stream volume is muted at the system level.
            val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
            if (currentVol == 0 && maxVol > 0) {
                Log.w(TAG, "STREAM_VOICE_CALL volume is 0 — user may not hear remote peer")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to toggle speakerphone", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun requestVoiceAudioFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener { }
                    .build()
                audioFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to request voice audio focus", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun restoreAudioMode() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                audioManager.abandonAudioFocus(null)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            }
            audioManager.isSpeakerphoneOn = previousSpeakerOn
            audioManager.mode = previousAudioMode
        } catch (_: Exception) {
        }
    }

    private fun startSignalListener() {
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

    private fun startAudioLevelPolling() {
        statsJob?.cancel()
        statsJob = scope.launch(Dispatchers.Default) {
            while (isActive && _state.value.connected) {
                val entries = peerConnections.entries.toList()
                if (entries.isEmpty()) {
                    _state.value = _state.value.copy(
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
                                if (stats.type == "media-source" && remoteUid == primaryUid && !_state.value.micMuted) {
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
                            if (!_state.value.deafened && remoteLevel > 0.025f) {
                                remotePeerAudioTimestamps[remoteUid] = now
                            }
                            val anyRemoteActive = !_state.value.deafened &&
                                remotePeerAudioTimestamps.entries.any { (uid, ts) ->
                                    peerConnections.containsKey(uid) && (now - ts) < 550L
                                }

                            if (remoteUid == primaryUid) {
                                val speaking = !_state.value.micMuted && localLevel > 0.04f
                                _state.value = _state.value.copy(
                                    localLevel = if (_state.value.micMuted) 0f else localLevel,
                                    localSpeaking = speaking,
                                    remoteSpeaking = anyRemoteActive
                                )
                                if (speaking != lastSyncedSpeaking) {
                                    lastSyncedSpeaking = speaking
                                    scope.launch {
                                        repository.upsertParticipant(
                                            roomCode = roomCode,
                                            inVoice = true,
                                            micMuted = _state.value.micMuted,
                                            deafened = _state.value.deafened,
                                            speaking = speaking
                                        )
                                    }
                                }
                            } else if (anyRemoteActive != _state.value.remoteSpeaking) {
                                _state.value = _state.value.copy(remoteSpeaking = anyRemoteActive)
                            }
                        }
                    }
                    if (_state.value.micMuted && _state.value.localSpeaking) {
                        lastSyncedSpeaking = false
                        _state.value = _state.value.copy(localLevel = 0f, localSpeaking = false)
                    }
                }
                delay(200L)
            }
        }
    }

    private fun getOrCreatePeerConnection(remoteUid: String): PeerConnection? {
        peerConnections[remoteUid]?.let { return it }
        val rtcConfig = PeerConnection.RTCConfiguration(buildActiveIceServers()).apply {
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
                val activePc = peerConnections[remoteUid]
                if (selfPc != null && activePc !== selfPc) return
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
                    Log.d(TAG, "Attached remote audio track for $remoteUid (deafened=${_state.value.deafened})")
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

        localAudioTrack?.let { track ->
            pc.addTrack(track, listOf("phasesync_audio_stream"))
        }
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

            val attempt = iceRestartCounts[remoteUid] ?: 0
            if (attempt < 2) {
                requestIceRecovery(remoteUid, immediate = true)
            }
            delay(3500L)
            val pcFinal = peerConnections[remoteUid]
            val finalConnected = pcFinal?.connectionState() == PeerConnection.PeerConnectionState.CONNECTED ||
                pcFinal?.iceConnectionState() == PeerConnection.IceConnectionState.CONNECTED ||
                pcFinal?.iceConnectionState() == PeerConnection.IceConnectionState.COMPLETED
            if (_state.value.connected && pcFinal != null && !finalConnected) {
                val hasTurn = activeTurnIceServers().isNotEmpty() || extraIceServersInput.isNotEmpty()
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
                val state = activePc.connectionState()
                if (stillSame && (immediate || state != PeerConnection.PeerConnectionState.CONNECTED)) {
                    iceRestartCounts[remoteUid] = (iceRestartCounts[remoteUid] ?: 0) + 1
                    if (selfUid < remoteUid) {
                        createAndSendOffer(remoteUid, iceRestart = true)
                    } else {
                        repository.sendSignal(roomCode, remoteUid, signalType = "renegotiate")
                    }
                }
            } finally {
                iceRestartInFlight.remove(remoteUid)
            }
        }
    }

    private fun createAndSendOffer(remoteUid: String, iceRestart: Boolean = false) {
        val pc = getOrCreatePeerConnection(remoteUid) ?: return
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
        pc.createOffer(object : SimpleSdpObserver("createOffer") {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null || peerConnections[remoteUid] !== pc || !_state.value.connected) return
                val tuned = SessionDescription(sdp.type, tuneOpusForLowBandwidth(sdp.description))
                pc.setLocalDescription(object : SimpleSdpObserver("setLocalOffer") {
                    override fun onSetSuccess() {
                        if (peerConnections[remoteUid] !== pc || !_state.value.connected) return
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

    private fun tuneOpusForLowBandwidth(sdp: String): String {
        if (sdp.isBlank()) return sdp
        val lines = sdp.split("\r\n").toMutableList()
        val opusPayload = Regex("""^a=rtpmap:(\d+)\s+opus/48000""", RegexOption.IGNORE_CASE)
            .let { rx -> lines.firstNotNullOfOrNull { rx.find(it)?.groupValues?.getOrNull(1) } }
        var hasBandwidth = false
        var audioLineIdx = -1
        for (i in lines.indices) {
            val line = lines[i]
            if (line.startsWith("m=audio ")) audioLineIdx = i
            if (audioLineIdx >= 0 && line.startsWith("b=AS:")) hasBandwidth = true
            if (opusPayload != null && line.startsWith("a=fmtp:$opusPayload ")) {
                var updated = line
                if (!updated.contains("maxaveragebitrate=")) updated += ";maxaveragebitrate=24000"
                if (!updated.contains("usedtx=")) updated += ";usedtx=1"
                if (!updated.contains("useinbandfec=")) updated += ";useinbandfec=1"
                if (!updated.contains("stereo=")) updated += ";stereo=0"
                lines[i] = updated
            }
        }
        if (audioLineIdx >= 0 && !hasBandwidth) {
            lines.add(audioLineIdx + 1, "b=AS:24")
        }
        return lines.joinToString("\r\n")
    }

    private fun handleSignal(sig: VoiceSignal) {
        val remoteUid = sig.fromUid
        if (remoteUid.isBlank() || remoteUid == selfUid) return

        when (sig.signalType) {
            "offer" -> {
                val pc = getOrCreatePeerConnection(remoteUid) ?: return
                val collision = pc.signalingState() != PeerConnection.SignalingState.STABLE
                val polite = selfUid > remoteUid
                if (collision && !polite) {
                    return
                }
                val applyRemoteOffer = {
                    val desc = SessionDescription(SessionDescription.Type.OFFER, sig.sdp)
                    pc.setRemoteDescription(object : SimpleSdpObserver("setRemoteOffer") {
                        override fun onSetSuccess() {
                            if (peerConnections[remoteUid] !== pc || !_state.value.connected) return
                            remoteDescSet[remoteUid] = true
                            flushPendingIce(remoteUid, pc)
                            val constraints = MediaConstraints().apply {
                                mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                                mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
                            }
                            pc.createAnswer(object : SimpleSdpObserver("createAnswer") {
                                override fun onCreateSuccess(answerSdp: SessionDescription?) {
                                    if (answerSdp == null || peerConnections[remoteUid] !== pc || !_state.value.connected) return
                                    val tuned = SessionDescription(
                                        answerSdp.type,
                                        tuneOpusForLowBandwidth(answerSdp.description)
                                    )
                                    pc.setLocalDescription(object : SimpleSdpObserver("setLocalAnswer") {
                                        override fun onSetSuccess() {
                                            if (peerConnections[remoteUid] !== pc || !_state.value.connected) return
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
                    pc.setLocalDescription(object : SimpleSdpObserver("rollbackOffer") {
                        override fun onSetSuccess() {
                            if (peerConnections[remoteUid] !== pc || !_state.value.connected) return
                            applyRemoteOffer()
                        }
                    }, SessionDescription(SessionDescription.Type.ROLLBACK, ""))
                } else {
                    applyRemoteOffer()
                }
            }

            "answer" -> {
                val pc = peerConnections[remoteUid] ?: return
                if (pc.signalingState() != PeerConnection.SignalingState.HAVE_LOCAL_OFFER) {
                    return
                }
                val desc = SessionDescription(SessionDescription.Type.ANSWER, sig.sdp)
                pc.setRemoteDescription(object : SimpleSdpObserver("setRemoteAnswer") {
                    override fun onSetSuccess() {
                        if (peerConnections[remoteUid] !== pc || !_state.value.connected) return
                        remoteDescSet[remoteUid] = true
                        flushPendingIce(remoteUid, pc)
                    }
                }, desc)
            }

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
                if (_state.value.connected && selfUid < remoteUid) {
                    createAndSendOffer(remoteUid, iceRestart = true)
                }
            }

            "bye" -> closePeer(remoteUid)
        }
    }

    private fun flushPendingIce(remoteUid: String, pc: PeerConnection) {
        val queued = pendingIce.remove(remoteUid) ?: return
        queued.forEach { pc.addIceCandidate(it) }
    }

    private fun closePeer(remoteUid: String) {
        remoteAudioTracks.remove(remoteUid)?.setEnabled(false)
        peerConnections.remove(remoteUid)?.let { pc ->
            try {
                pc.close()
                pc.dispose()
            } catch (_: Exception) {
            }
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
            statusText = if (updated.isNotEmpty()) {
                "LINKED · ${updated.size} PEER${if (updated.size == 1) "" else "S"}"
            } else if (_state.value.connected) {
                "CHANNEL OPEN · AWAITING PEERS"
            } else {
                "STANDBY"
            }
        )
    }

    private fun teardownConnections() {
        signalCollectorJob?.cancel()
        signalCollectorJob = null
        statsJob?.cancel()
        statsJob = null
        natErrorTimers.values.forEach { it.cancel() }
        natErrorTimers.clear()
        silentPeerJobs.values.forEach { it.cancel() }
        silentPeerJobs.clear()
        iceRestartCounts.clear()
        peerConnections.keys.toList().forEach { uid ->
            peerConnections.remove(uid)?.let { pc ->
                try {
                    pc.close()
                    pc.dispose()
                } catch (_: Exception) {
                }
            }
        }
        remoteAudioTracks.clear()
        remoteDescSet.clear()
        pendingIce.clear()
        iceRestartInFlight.clear()
        remotePeerAudioTimestamps.clear()
        synchronized(signalIdLock) {
            processedSignalIds.clear()
        }
        try {
            localAudioTrack?.dispose()
            localAudioSource?.dispose()
        } catch (_: Exception) {
        }
        localAudioTrack = null
        localAudioSource = null
    }

    private open class SimpleSdpObserver(private val label: String) : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {
            Log.w(TAG, "$label create failure: $error")
        }
        override fun onSetFailure(error: String?) {
            Log.w(TAG, "$label set failure: $error")
        }
    }

    companion object {
        private const val TAG = "VoiceCallManager"
        private const val MAX_PROCESSED_SIGNALS = 500
        private const val MAX_PENDING_ICE = 64
        private const val REMOTE_AUDIO_VOLUME = 1.5

        fun parseTurnUrls(rawCsv: String): List<String> =
            rawCsv.split(',')
                .map { it.trim() }
                .filter { url ->
                    url.startsWith("turn:", ignoreCase = true) ||
                        url.startsWith("turns:", ignoreCase = true)
                }
                .distinct()

        fun configuredTurnIceServers(
            rawUrls: String = BuildConfig.TURN_URLS,
            username: String = BuildConfig.TURN_USERNAME,
            credential: String = BuildConfig.TURN_CREDENTIAL
        ): List<PeerConnection.IceServer> {
            val urls = parseTurnUrls(rawUrls)
            if (urls.isEmpty()) return emptyList()
            val builder = PeerConnection.IceServer.builder(urls)
            if (username.isNotBlank()) builder.setUsername(username)
            if (credential.isNotBlank()) builder.setPassword(credential)
            return listOf(builder.createIceServer())
        }
    }
}
