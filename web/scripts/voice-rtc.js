// Syncora Live WebRTC Voice Room (audio-only mesh signaling over Firestore)
// Interoperates directly with Android VoiceCallManager.kt and firestore.rules /rooms/{roomCode}/signals.

export const ALLOWED_SIGNAL_TYPES = new Set(["offer", "answer", "ice", "bye", "renegotiate"]);
export const MAX_SDP_LEN = 20000;
export const MAX_CANDIDATE_LEN = 4000;
export const MAX_MID_LEN = 64;
const MAX_PROCESSED_SIGNALS = 500;
const MAX_PENDING_ICE = 64;
const DEADLOCK_NUDGE_MS = 3800;
const LOCAL_SPEAKING_THRESHOLD = 0.045;
const REMOTE_SPEAKING_THRESHOLD = 0.025;
const REMOTE_SPEAKING_HOLD_MS = 550;

export const DEFAULT_STUN_SERVERS = [
  { urls: "stun:stun.l.google.com:19302" },
  { urls: "stun:stun1.l.google.com:19302" },
  { urls: "stun:stun2.l.google.com:19302" },
  { urls: "stun:stun3.l.google.com:19302" },
  { urls: "stun:stun4.l.google.com:19302" },
  { urls: "stun:stun.cloudflare.com:3478" },
];

export function parseTurnUrls(rawCsv = "") {
  const seen = new Set();
  const out = [];
  for (const part of String(rawCsv || "").split(",")) {
    const url = part.trim();
    if (!url) continue;
    if (!/^turns?:/i.test(url)) continue;
    if (!seen.has(url)) {
      seen.add(url);
      out.push(url);
    }
  }
  return out;
}

export function buildIceServers({ turnUrls = "", turnUsername = "", turnCredential = "" } = {}) {
  const servers = DEFAULT_STUN_SERVERS.map((s) => ({ ...s }));
  const urls = parseTurnUrls(turnUrls);
  if (urls.length > 0) {
    const entry = { urls };
    const u = String(turnUsername || "").trim();
    const p = String(turnCredential || "").trim();
    if (u) entry.username = u;
    if (p) entry.credential = p;
    servers.push(entry);
  }
  return servers;
}

export function shouldInitiateOffer(selfUid, remoteUid) {
  if (!selfUid || !remoteUid || selfUid === remoteUid) return false;
  return String(selfUid) < String(remoteUid);
}

export function buildSignalPayload({
  fromUid,
  toUid,
  signalType,
  sdp = "",
  candidate = "",
  candidateMid = "",
  candidateIndex = -1,
}) {
  const from = String(fromUid || "").trim();
  const to = String(toUid || "").trim();
  const type = String(signalType || "").trim();
  if (!from || !to || from === to || !ALLOWED_SIGNAL_TYPES.has(type)) {
    return null;
  }
  const sdpStr = String(sdp || "");
  const candStr = String(candidate || "");
  const midStr = String(candidateMid || "").slice(0, MAX_MID_LEN);
  if (sdpStr.length > MAX_SDP_LEN || candStr.length > MAX_CANDIDATE_LEN) {
    return null;
  }
  const rawIdx = Number.isInteger(candidateIndex) ? candidateIndex : -1;
  const clampedIdx = Math.max(-1, Math.min(100, rawIdx));
  return {
    fromUid: from,
    toUid: to,
    signalType: type,
    sdp: sdpStr,
    candidate: candStr,
    candidateMid: midStr,
    candidateIndex: clampedIdx,
  };
}

export function validateSignalDoc(data) {
  if (!data || typeof data !== "object") return false;
  if (typeof data.fromUid !== "string" || !data.fromUid || data.fromUid.length > 128) return false;
  if (typeof data.toUid !== "string" || !data.toUid || data.toUid.length > 128) return false;
  if (data.fromUid === data.toUid) return false;
  if (!ALLOWED_SIGNAL_TYPES.has(data.signalType)) return false;
  if (typeof data.sdp !== "string" || data.sdp.length > MAX_SDP_LEN) return false;
  if (typeof data.candidate !== "string" || data.candidate.length > MAX_CANDIDATE_LEN) return false;
  if (typeof data.candidateMid !== "string" || data.candidateMid.length > MAX_MID_LEN) return false;
  if (!Number.isInteger(data.candidateIndex) || data.candidateIndex < -1 || data.candidateIndex > 100) return false;
  return true;
}

export function tuneOpusForLowBandwidth(sdp) {
  if (!sdp || typeof sdp !== "string") return sdp || "";
  const eol = sdp.includes("\r\n") ? "\r\n" : "\n";
  const lines = sdp.split(/\r?\n/);
  let opusPayload = null;
  for (const line of lines) {
    const m = line.match(/^a=rtpmap:(\d+)\s+opus\/48000/i);
    if (m) {
      opusPayload = m[1];
      break;
    }
  }
  let hasBandwidth = false;
  let audioLineIdx = -1;
  for (let i = 0; i < lines.length; i += 1) {
    const line = lines[i];
    if (line.startsWith("m=audio ")) audioLineIdx = i;
    if (audioLineIdx >= 0 && line.startsWith("b=AS:")) hasBandwidth = true;
    if (opusPayload !== null && line.startsWith(`a=fmtp:${opusPayload} `)) {
      let updated = line;
      if (!updated.includes("maxaveragebitrate=")) updated += ";maxaveragebitrate=24000";
      if (!updated.includes("usedtx=")) updated += ";usedtx=1";
      if (!updated.includes("useinbandfec=")) updated += ";useinbandfec=1";
      if (!updated.includes("stereo=")) updated += ";stereo=0";
      lines[i] = updated;
    }
  }
  if (audioLineIdx >= 0 && !hasBandwidth) {
    lines.splice(audioLineIdx + 1, 0, "b=AS:24");
  }
  return lines.join(eol);
}

function friendlyMicError(err) {
  if (typeof window !== "undefined" && !window.isSecureContext) {
    return "Microphone requires HTTPS (or localhost).";
  }
  const name = String(err?.name || "");
  if (name === "NotAllowedError" || name === "PermissionDeniedError") {
    return "Microphone access denied. Allow mic permission in your browser settings.";
  }
  if (name === "NotFoundError" || name === "DevicesNotFoundError") {
    return "No microphone detected on this device.";
  }
  if (name === "NotReadableError" || name === "TrackStartError") {
    return "Microphone is busy in another app.";
  }
  return err?.message || "Could not start voice chat.";
}

export class VoiceRtcManager {
  constructor({
    selfUid,
    sendSignal,
    deleteSignal,
    subscribeSignals,
    updateParticipant,
    getTurnConfig,
    onStateChange,
    onSpeakingChange,
  }) {
    this.selfUid = selfUid;
    this.sendSignal = sendSignal;
    this.deleteSignal = deleteSignal;
    this.subscribeSignals = subscribeSignals;
    this.updateParticipant = updateParticipant;
    this.getTurnConfig = getTurnConfig || (() => ({}));
    this.onStateChange = onStateChange || (() => {});
    this.onSpeakingChange = onSpeakingChange || (() => {});

    this.state = {
      connected: false,
      connecting: false,
      micMuted: false,
      deafened: false,
      localSpeaking: false,
      localLevel: 0,
      remoteSpeaking: false,
      remoteSpeakingUids: new Set(),
      connectedPeerUids: new Set(),
      audioBlocked: false,
      statusText: "Standby",
      errorMessage: "",
    };

    this.localStream = null;
    this.peers = new Map();
    this.remoteAudioEls = new Map();
    this.remoteDescSet = new Map();
    this.pendingIce = new Map();
    this.iceRestartInFlight = new Set();
    this.iceRestartCounts = new Map();
    this.natErrorTimers = new Map();
    this.silentPeerTimers = new Map();
    this.remoteAudioTimestamps = new Map();
    this.processedSignals = new Set();
    this.unsubSignals = null;

    this.audioCtx = null;
    this.analyser = null;
    this.analyserBuf = null;
    this.pollTimer = null;
    this.lastSyncedSpeaking = false;
    this.lastEmittedRemoteSpeaking = false;
    this.audioSink = null;
    this.isDestroyed = false;
  }

  _emit(patch = {}) {
    this.state = { ...this.state, ...patch };
    this.onStateChange({
      ...this.state,
      connectedPeerUids: new Set(this.state.connectedPeerUids),
      remoteSpeakingUids: new Set(this.state.remoteSpeakingUids),
    });
  }

  _ensureAudioSink() {
    if (this.audioSink && this.audioSink.isConnected) return this.audioSink;
    const host = document.createElement("div");
    host.style.display = "none";
    host.setAttribute("aria-hidden", "true");
    document.body.appendChild(host);
    this.audioSink = host;
    return host;
  }

  _hasCustomTurn() {
    const cfg = this.getTurnConfig() || {};
    return parseTurnUrls(cfg.turnUrls || "").length > 0;
  }

  async joinVoice() {
    if (this.isDestroyed || this.state.connected || this.state.connecting) return;
    if (!navigator.mediaDevices?.getUserMedia || typeof RTCPeerConnection === "undefined") {
      this._emit({
        errorMessage: "WebRTC live voice is not supported in this browser.",
        statusText: "Unsupported",
      });
      return;
    }

    this._emit({ connecting: true, statusText: "Requesting microphone...", errorMessage: "" });
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: {
          echoCancellation: true,
          noiseSuppression: true,
          autoGainControl: true,
        },
        video: false,
      });

      if (this.isDestroyed) {
        stream.getTracks().forEach((t) => t.stop());
        return;
      }

      this.localStream = stream;
      for (const track of stream.getAudioTracks()) {
        track.enabled = !this.state.micMuted;
      }

      this._setupLocalMeter(stream);
      this._emit({
        connected: true,
        connecting: false,
        statusText: "Channel open · waiting for peers",
        errorMessage: "",
      });

      Promise.resolve(
        this.updateParticipant({
          inVoice: true,
          micMuted: this.state.micMuted,
          deafened: this.state.deafened,
          speaking: false,
        })
      ).catch(() => {});

      this.unsubSignals = this.subscribeSignals((signals) => {
        for (const sig of signals) {
          if (!sig?.id || this.processedSignals.has(sig.id)) continue;
          this.processedSignals.add(sig.id);
          if (this.processedSignals.size > MAX_PROCESSED_SIGNALS) {
            const oldest = this.processedSignals.values().next().value;
            this.processedSignals.delete(oldest);
          }
          if (validateSignalDoc(sig)) {
            this._handleSignal(sig).catch(() => {});
          }
          Promise.resolve(this.deleteSignal(sig.id)).catch(() => {});
        }
      });

      this._startPolling();
    } catch (err) {
      this._teardown();
      this._emit({
        connected: false,
        connecting: false,
        statusText: "Microphone error",
        errorMessage: friendlyMicError(err),
      });
    }
  }

  async leaveVoice({ updateRemote = true } = {}) {
    const peerIds = [...this.peers.keys()];
    const prevMuted = this.state.micMuted;
    const prevDeafened = this.state.deafened;
    const wasConnected = this.state.connected;

    this._teardown();
    this._emit({
      connected: false,
      connecting: false,
      micMuted: false,
      deafened: false,
      localSpeaking: false,
      localLevel: 0,
      remoteSpeaking: false,
      remoteSpeakingUids: new Set(),
      connectedPeerUids: new Set(),
      audioBlocked: false,
      statusText: "Standby",
      errorMessage: "",
    });
    if (this.lastEmittedRemoteSpeaking) {
      this.lastEmittedRemoteSpeaking = false;
      this.onSpeakingChange(false);
    }

    if (updateRemote && wasConnected) {
      for (const peerUid of peerIds) {
        const payload = buildSignalPayload({
          fromUid: this.selfUid,
          toUid: peerUid,
          signalType: "bye",
        });
        if (payload) Promise.resolve(this.sendSignal(payload)).catch(() => {});
      }
      Promise.resolve(
        this.updateParticipant({
          inVoice: false,
          micMuted: prevMuted,
          deafened: prevDeafened,
          speaking: false,
        })
      ).catch(() => {});
    }
  }

  toggleMute() {
    const nextMuted = !this.state.micMuted;
    if (this.localStream) {
      for (const track of this.localStream.getAudioTracks()) {
        track.enabled = !nextMuted;
      }
    }
    this._emit({
      micMuted: nextMuted,
      localSpeaking: nextMuted ? false : this.state.localSpeaking,
      localLevel: nextMuted ? 0 : this.state.localLevel,
    });
    if (this.state.connected) {
      this.lastSyncedSpeaking = false;
      Promise.resolve(
        this.updateParticipant({
          inVoice: true,
          micMuted: nextMuted,
          deafened: this.state.deafened,
          speaking: false,
        })
      ).catch(() => {});
    }
  }

  toggleDeafen() {
    const nextDeafened = !this.state.deafened;
    for (const audio of this.remoteAudioEls.values()) {
      audio.muted = nextDeafened;
    }
    this._emit({ deafened: nextDeafened });
    if (this.state.connected) {
      Promise.resolve(
        this.updateParticipant({
          inVoice: true,
          micMuted: this.state.micMuted,
          deafened: nextDeafened,
          speaking: this.state.localSpeaking,
        })
      ).catch(() => {});
    }
  }

  reconnectVoice() {
    if (!this.state.connected) return;
    for (const timer of this.natErrorTimers.values()) clearTimeout(timer);
    this.natErrorTimers.clear();
    this.iceRestartCounts.clear();
    this._emit({ statusText: "Reconnecting...", errorMessage: "" });
    for (const remoteUid of this.peers.keys()) {
      this._requestIceRecovery(remoteUid, true);
    }
  }

  resumeRemoteAudio() {
    let anyBlocked = false;
    const promises = [];
    for (const audio of this.remoteAudioEls.values()) {
      audio.muted = this.state.deafened;
      const p = audio.play?.();
      if (p && typeof p.catch === "function") {
        promises.push(
          p.catch(() => {
            anyBlocked = true;
          })
        );
      }
    }
    Promise.all(promises).then(() => {
      if (!this.isDestroyed && this.state.audioBlocked !== anyBlocked) {
        this._emit({ audioBlocked: anyBlocked });
      }
    });
  }

  onParticipantsUpdated(participants) {
    if (!this.state.connected || this.isDestroyed) return;
    const remoteVoiceUids = new Set(
      (participants || [])
        .filter((p) => p?.inVoice && p.userId && p.userId !== this.selfUid)
        .map((p) => p.userId)
    );

    for (const uid of [...this.peers.keys()]) {
      if (!remoteVoiceUids.has(uid)) this._closePeer(uid);
    }

    for (const remoteUid of remoteVoiceUids) {
      if (!this.peers.has(remoteUid)) {
        if (shouldInitiateOffer(this.selfUid, remoteUid)) {
          this._clearSilentTimer(remoteUid);
          this._createAndSendOffer(remoteUid, false);
        } else if (!this.silentPeerTimers.has(remoteUid)) {
          const timer = setTimeout(() => {
            this.silentPeerTimers.delete(remoteUid);
            if (this.state.connected && !this.peers.has(remoteUid)) {
              const payload = buildSignalPayload({
                fromUid: this.selfUid,
                toUid: remoteUid,
                signalType: "renegotiate",
              });
              if (payload) Promise.resolve(this.sendSignal(payload)).catch(() => {});
            }
          }, DEADLOCK_NUDGE_MS);
          this.silentPeerTimers.set(remoteUid, timer);
        }
      } else {
        this._clearSilentTimer(remoteUid);
      }
    }

    for (const uid of [...this.silentPeerTimers.keys()]) {
      if (!remoteVoiceUids.has(uid)) this._clearSilentTimer(uid);
    }

    this._updateStatusLabel(remoteVoiceUids.size);
  }

  destroy() {
    if (this.isDestroyed) return;
    const wasConnected = this.state.connected;
    const peerIds = [...this.peers.keys()];
    this.isDestroyed = true;
    this._teardown();
    if (this.audioSink) {
      this.audioSink.remove();
      this.audioSink = null;
    }
    if (wasConnected) {
      for (const peerUid of peerIds) {
        const payload = buildSignalPayload({
          fromUid: this.selfUid,
          toUid: peerUid,
          signalType: "bye",
        });
        if (payload) Promise.resolve(this.sendSignal(payload)).catch(() => {});
      }
      Promise.resolve(
        this.updateParticipant({
          inVoice: false,
          micMuted: this.state.micMuted,
          deafened: this.state.deafened,
          speaking: false,
        })
      ).catch(() => {});
    }
  }

  _updateStatusLabel(remoteCount = this.peers.size) {
    const linked = this.state.connectedPeerUids.size;
    let statusText = "Channel open · waiting for peers";
    if (linked > 0) statusText = `Connected · ${linked} peer${linked === 1 ? "" : "s"}`;
    else if (remoteCount > 0) statusText = "Connecting audio...";
    this._emit({ statusText });
  }

  _clearSilentTimer(uid) {
    const t = this.silentPeerTimers.get(uid);
    if (t) {
      clearTimeout(t);
      this.silentPeerTimers.delete(uid);
    }
  }

  _setupLocalMeter(stream) {
    try {
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      if (!AudioCtx) return;
      const ctx = new AudioCtx();
      const source = ctx.createMediaStreamSource(stream);
      const analyser = ctx.createAnalyser();
      analyser.fftSize = 256;
      source.connect(analyser);
      if (ctx.state === "suspended") ctx.resume?.().catch(() => {});
      this.audioCtx = ctx;
      this.analyser = analyser;
      this.analyserBuf = new Uint8Array(analyser.frequencyBinCount);
    } catch {
      this.audioCtx = null;
      this.analyser = null;
      this.analyserBuf = null;
    }
  }

  _measureLocalLevel() {
    if (this.state.micMuted || !this.analyser || !this.analyserBuf) return 0;
    try {
      this.analyser.getByteTimeDomainData(this.analyserBuf);
      let sum = 0;
      for (let i = 0; i < this.analyserBuf.length; i += 1) {
        const v = (this.analyserBuf[i] - 128) / 128;
        sum += v * v;
      }
      return Math.min(1, Math.sqrt(sum / this.analyserBuf.length) * 3.2);
    } catch {
      return 0;
    }
  }

  _startPolling() {
    if (this.pollTimer) clearInterval(this.pollTimer);
    this.pollTimer = setInterval(async () => {
      if (!this.state.connected || this.isDestroyed) return;
      const localLevel = this._measureLocalLevel();
      const localSpeaking = !this.state.micMuted && localLevel > LOCAL_SPEAKING_THRESHOLD;

      if (localSpeaking !== this.lastSyncedSpeaking) {
        this.lastSyncedSpeaking = localSpeaking;
        Promise.resolve(
          this.updateParticipant({
            inVoice: true,
            micMuted: this.state.micMuted,
            deafened: this.state.deafened,
            speaking: localSpeaking,
          })
        ).catch(() => {});
      }

      const now = Date.now();
      for (const [remoteUid, pc] of this.peers.entries()) {
        if (typeof pc.getStats !== "function") continue;
        try {
          const stats = await pc.getStats();
          let level = 0;
          stats.forEach((report) => {
            if (report.type === "inbound-rtp" && (report.kind === "audio" || report.mediaType === "audio")) {
              if (typeof report.audioLevel === "number") {
                level = Math.max(level, report.audioLevel);
              }
            }
          });
          if (!this.state.deafened && level > REMOTE_SPEAKING_THRESHOLD) {
            this.remoteAudioTimestamps.set(remoteUid, now);
          }
        } catch {
          // Ignore transient stats errors while closing.
        }
      }

      const activeRemote = new Set();
      if (!this.state.deafened) {
        for (const [uid, ts] of this.remoteAudioTimestamps.entries()) {
          if (this.peers.has(uid) && now - ts < REMOTE_SPEAKING_HOLD_MS) {
            activeRemote.add(uid);
          }
        }
      }
      const anyRemoteSpeaking = activeRemote.size > 0;
      if (anyRemoteSpeaking !== this.lastEmittedRemoteSpeaking) {
        this.lastEmittedRemoteSpeaking = anyRemoteSpeaking;
        this.onSpeakingChange(anyRemoteSpeaking);
      }

      this._emit({
        localLevel,
        localSpeaking,
        remoteSpeaking: anyRemoteSpeaking,
        remoteSpeakingUids: activeRemote,
      });
    }, 180);
  }

  _getOrCreatePeer(remoteUid) {
    const existing = this.peers.get(remoteUid);
    if (existing) return existing;

    const pc = new RTCPeerConnection({
      iceServers: buildIceServers(this.getTurnConfig()),
      bundlePolicy: "max-bundle",
      rtcpMuxPolicy: "require",
      iceCandidatePoolSize: 4,
    });

    if (this.localStream) {
      for (const track of this.localStream.getAudioTracks()) {
        pc.addTrack(track, this.localStream);
      }
    }

    pc.onicecandidate = (ev) => {
      if (!ev.candidate || this.peers.get(remoteUid) !== pc || !this.state.connected) return;
      const payload = buildSignalPayload({
        fromUid: this.selfUid,
        toUid: remoteUid,
        signalType: "ice",
        candidate: ev.candidate.candidate,
        candidateMid: ev.candidate.sdpMid || "",
        candidateIndex: typeof ev.candidate.sdpMLineIndex === "number" ? ev.candidate.sdpMLineIndex : -1,
      });
      if (payload) Promise.resolve(this.sendSignal(payload)).catch(() => {});
    };

    pc.ontrack = (ev) => {
      if (this.peers.get(remoteUid) !== pc) return;
      const stream = ev.streams?.[0] || new MediaStream([ev.track]);
      let audio = this.remoteAudioEls.get(remoteUid);
      if (!audio) {
        audio = document.createElement("audio");
        audio.autoplay = true;
        audio.playsInline = true;
        this._ensureAudioSink().appendChild(audio);
        this.remoteAudioEls.set(remoteUid, audio);
      }
      audio.srcObject = stream;
      audio.muted = this.state.deafened;
      audio.volume = 1.0;
      const playPromise = audio.play?.();
      if (playPromise && typeof playPromise.catch === "function") {
        playPromise.catch(() => {
          this._emit({ audioBlocked: true });
        });
      }
    };

    pc.onconnectionstatechange = () => {
      if (this.peers.get(remoteUid) !== pc) return;
      const updated = new Set(this.state.connectedPeerUids);
      let errorMessage = this.state.errorMessage;
      switch (pc.connectionState) {
        case "connected":
          updated.add(remoteUid);
          this.iceRestartInFlight.delete(remoteUid);
          this.iceRestartCounts.delete(remoteUid);
          this._clearNatTimer(remoteUid);
          errorMessage = "";
          break;
        case "failed":
          updated.delete(remoteUid);
          this._requestIceRecovery(remoteUid, true);
          this._scheduleNatFailureBanner(remoteUid);
          break;
        case "disconnected":
          updated.delete(remoteUid);
          this._requestIceRecovery(remoteUid, false, 2500);
          break;
        case "closed":
          updated.delete(remoteUid);
          this._clearNatTimer(remoteUid);
          this.iceRestartCounts.delete(remoteUid);
          break;
        default:
          break;
      }
      const statusText =
        updated.size > 0
          ? `Connected · ${updated.size} peer${updated.size === 1 ? "" : "s"}`
          : pc.connectionState === "connecting"
            ? "Connecting audio..."
            : "Channel open · waiting for peers";
      this._emit({ connectedPeerUids: updated, statusText, errorMessage });
    };

    pc.oniceconnectionstatechange = () => {
      if (this.peers.get(remoteUid) !== pc) return;
      if (pc.iceConnectionState === "connected" || pc.iceConnectionState === "completed") {
        this._clearNatTimer(remoteUid);
        this.iceRestartCounts.delete(remoteUid);
        if (this.state.errorMessage) this._emit({ errorMessage: "" });
      } else if (pc.iceConnectionState === "disconnected") {
        this._requestIceRecovery(remoteUid, false, 2500);
      } else if (pc.iceConnectionState === "failed") {
        this._requestIceRecovery(remoteUid, false, 900);
        this._scheduleNatFailureBanner(remoteUid);
      }
    };

    this.peers.set(remoteUid, pc);
    this.remoteDescSet.set(remoteUid, false);
    return pc;
  }

  _clearNatTimer(remoteUid) {
    const t = this.natErrorTimers.get(remoteUid);
    if (t) {
      clearTimeout(t);
      this.natErrorTimers.delete(remoteUid);
    }
  }

  _scheduleNatFailureBanner(remoteUid) {
    if (this.natErrorTimers.has(remoteUid)) return;
    const timer = setTimeout(() => {
      this.natErrorTimers.delete(remoteUid);
      const pc = this.peers.get(remoteUid);
      const isOk =
        pc &&
        (pc.connectionState === "connected" ||
          pc.iceConnectionState === "connected" ||
          pc.iceConnectionState === "completed");
      if (!this.state.connected || !pc || isOk) return;
      const attempt = this.iceRestartCounts.get(remoteUid) || 0;
      if (attempt < 2) {
        this._requestIceRecovery(remoteUid, true);
        return;
      }
      this._emit({
        errorMessage: this._hasCustomTurn()
          ? "Voice connection failed on this network. Click Reconnect or verify your TURN relay."
          : "Direct P2P voice is blocked by NAT/firewall. Add a TURN relay below or switch networks.",
      });
    }, 3200);
    this.natErrorTimers.set(remoteUid, timer);
  }

  _requestIceRecovery(remoteUid, immediate, delayMs = 1000) {
    if (!this.state.connected) return;
    const pc = this.peers.get(remoteUid);
    if (!pc || this.iceRestartInFlight.has(remoteUid)) return;
    this.iceRestartInFlight.add(remoteUid);
    setTimeout(async () => {
      try {
        if (!this.state.connected || this.peers.get(remoteUid) !== pc) return;
        if (immediate || pc.connectionState !== "connected") {
          this.iceRestartCounts.set(remoteUid, (this.iceRestartCounts.get(remoteUid) || 0) + 1);
          if (shouldInitiateOffer(this.selfUid, remoteUid)) {
            await this._createAndSendOffer(remoteUid, true);
          } else {
            const payload = buildSignalPayload({
              fromUid: this.selfUid,
              toUid: remoteUid,
              signalType: "renegotiate",
            });
            if (payload) await this.sendSignal(payload);
          }
        }
      } catch {
        // Ignore transient renegotiation errors.
      } finally {
        this.iceRestartInFlight.delete(remoteUid);
      }
    }, immediate ? 0 : delayMs);
  }

  async _createAndSendOffer(remoteUid, iceRestart = false) {
    const pc = this._getOrCreatePeer(remoteUid);
    if (!iceRestart && pc.signalingState !== "stable") return;
    try {
      const offer = await pc.createOffer({
        offerToReceiveAudio: true,
        offerToReceiveVideo: false,
        iceRestart,
      });
      if (this.peers.get(remoteUid) !== pc || !this.state.connected) return;
      const tunedSdp = tuneOpusForLowBandwidth(offer.sdp || "");
      await pc.setLocalDescription({ type: "offer", sdp: tunedSdp });
      const payload = buildSignalPayload({
        fromUid: this.selfUid,
        toUid: remoteUid,
        signalType: "offer",
        sdp: pc.localDescription?.sdp || tunedSdp,
      });
      if (payload) await this.sendSignal(payload);
    } catch {
      // Ignored if peer closed mid-negotiation.
    }
  }

  async _handleSignal(sig) {
    const remoteUid = sig.fromUid;
    if (!remoteUid || remoteUid === this.selfUid || !this.state.connected) return;

    if (sig.signalType === "offer") {
      const pc = this._getOrCreatePeer(remoteUid);
      const collision = pc.signalingState !== "stable";
      const polite = !shouldInitiateOffer(this.selfUid, remoteUid);
      if (collision && !polite) return;
      if (collision) {
        await pc.setLocalDescription({ type: "rollback" }).catch(() => {});
      }
      await pc.setRemoteDescription({ type: "offer", sdp: sig.sdp });
      if (this.peers.get(remoteUid) !== pc || !this.state.connected) return;
      this.remoteDescSet.set(remoteUid, true);
      await this._flushPendingIce(remoteUid, pc);
      const answer = await pc.createAnswer({
        offerToReceiveAudio: true,
        offerToReceiveVideo: false,
      });
      const tunedSdp = tuneOpusForLowBandwidth(answer.sdp || "");
      await pc.setLocalDescription({ type: "answer", sdp: tunedSdp });
      const payload = buildSignalPayload({
        fromUid: this.selfUid,
        toUid: remoteUid,
        signalType: "answer",
        sdp: pc.localDescription?.sdp || tunedSdp,
      });
      if (payload) await this.sendSignal(payload);
      return;
    }

    if (sig.signalType === "answer") {
      const pc = this.peers.get(remoteUid);
      if (!pc || pc.signalingState !== "have-local-offer") return;
      await pc.setRemoteDescription({ type: "answer", sdp: sig.sdp });
      if (this.peers.get(remoteUid) !== pc || !this.state.connected) return;
      this.remoteDescSet.set(remoteUid, true);
      await this._flushPendingIce(remoteUid, pc);
      return;
    }

    if (sig.signalType === "ice") {
      if (!sig.candidate) return;
      const candidateInit = {
        candidate: sig.candidate,
        sdpMid: sig.candidateMid || null,
        sdpMLineIndex: sig.candidateIndex >= 0 ? sig.candidateIndex : 0,
      };
      const pc = this.peers.get(remoteUid);
      if (pc && this.remoteDescSet.get(remoteUid)) {
        await pc.addIceCandidate(candidateInit).catch(() => {});
      } else {
        const list = this.pendingIce.get(remoteUid) || [];
        if (list.length < MAX_PENDING_ICE) list.push(candidateInit);
        this.pendingIce.set(remoteUid, list);
      }
      return;
    }

    if (sig.signalType === "renegotiate") {
      if (this.state.connected && shouldInitiateOffer(this.selfUid, remoteUid)) {
        await this._createAndSendOffer(remoteUid, true);
      }
      return;
    }

    if (sig.signalType === "bye") {
      this._closePeer(remoteUid);
    }
  }

  async _flushPendingIce(remoteUid, pc) {
    const queued = this.pendingIce.get(remoteUid);
    if (!queued) return;
    this.pendingIce.delete(remoteUid);
    for (const c of queued) {
      await pc.addIceCandidate(c).catch(() => {});
    }
  }

  _closePeer(remoteUid) {
    this._clearSilentTimer(remoteUid);
    this._clearNatTimer(remoteUid);
    const audio = this.remoteAudioEls.get(remoteUid);
    if (audio) {
      audio.srcObject = null;
      audio.remove();
      this.remoteAudioEls.delete(remoteUid);
    }
    const pc = this.peers.get(remoteUid);
    if (pc) {
      try { pc.close(); } catch {}
      this.peers.delete(remoteUid);
    }
    this.remoteDescSet.delete(remoteUid);
    this.pendingIce.delete(remoteUid);
    this.iceRestartInFlight.delete(remoteUid);
    this.iceRestartCounts.delete(remoteUid);
    this.remoteAudioTimestamps.delete(remoteUid);

    const updated = new Set(this.state.connectedPeerUids);
    updated.delete(remoteUid);
    const speaking = new Set(this.state.remoteSpeakingUids);
    speaking.delete(remoteUid);
    const anyRemote = speaking.size > 0;
    if (anyRemote !== this.lastEmittedRemoteSpeaking) {
      this.lastEmittedRemoteSpeaking = anyRemote;
      this.onSpeakingChange(anyRemote);
    }
    this._emit({
      connectedPeerUids: updated,
      remoteSpeakingUids: speaking,
      remoteSpeaking: anyRemote,
      statusText:
        updated.size > 0
          ? `Connected · ${updated.size} peer${updated.size === 1 ? "" : "s"}`
          : this.state.connected
            ? "Channel open · waiting for peers"
            : "Standby",
    });
  }

  _teardown() {
    if (this.unsubSignals) {
      try { this.unsubSignals(); } catch {}
      this.unsubSignals = null;
    }
    if (this.pollTimer) {
      clearInterval(this.pollTimer);
      this.pollTimer = null;
    }
    for (const timer of this.natErrorTimers.values()) clearTimeout(timer);
    this.natErrorTimers.clear();
    for (const timer of this.silentPeerTimers.values()) clearTimeout(timer);
    this.silentPeerTimers.clear();
    for (const audio of this.remoteAudioEls.values()) {
      audio.srcObject = null;
      audio.remove();
    }
    this.remoteAudioEls.clear();
    for (const pc of this.peers.values()) {
      try { pc.close(); } catch {}
    }
    this.peers.clear();
    this.remoteDescSet.clear();
    this.pendingIce.clear();
    this.iceRestartInFlight.clear();
    this.iceRestartCounts.clear();
    this.remoteAudioTimestamps.clear();
    this.processedSignals.clear();
    this.lastSyncedSpeaking = false;

    if (this.localStream) {
      for (const track of this.localStream.getTracks()) {
        try { track.stop(); } catch {}
      }
      this.localStream = null;
    }
    if (this.audioCtx) {
      try { this.audioCtx.close?.(); } catch {}
      this.audioCtx = null;
    }
    this.analyser = null;
    this.analyserBuf = null;
  }
}
