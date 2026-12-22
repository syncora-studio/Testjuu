// Modular WebRTC voice intercom manager for PhaseSync Web
// Features multi-STUN + TURN config, DOM-attached playsInline audio for mobile browsers,
// bidirectional ICE restart recovery, and visibility-aware meter throttling.
import { ICE_CONFIG } from "../config.js";

const MAX_PROCESSED_SIGNALS = 500;

function buildIceServers() {
  const servers = [
    { urls: "stun:stun.l.google.com:19302" },
    { urls: "stun:stun1.l.google.com:19302" },
    { urls: "stun:stun2.l.google.com:19302" },
    { urls: "stun:stun3.l.google.com:19302" },
    { urls: "stun:stun4.l.google.com:19302" },
    { urls: "stun:stun.cloudflare.com:3478" },
  ];
  let hasTurn = false;
  if (ICE_CONFIG && Array.isArray(ICE_CONFIG.turnUrls)) {
    const validTurnUrls = ICE_CONFIG.turnUrls
      .map((u) => String(u || "").trim())
      .filter((u) => /^turns?:/i.test(u));
    if (validTurnUrls.length > 0) {
      hasTurn = true;
      const entry = { urls: validTurnUrls };
      if (ICE_CONFIG.turnUsername) entry.username = String(ICE_CONFIG.turnUsername);
      if (ICE_CONFIG.turnCredential) entry.credential = String(ICE_CONFIG.turnCredential);
      servers.push(entry);
    }
  }
  return { servers, hasTurn };
}

export function createVoiceIntercom(ctx) {
  const { $, el, showToast, showErrorBox, safeHttpUrl, getServices, getSession, onRemoteSpeakingChange } = ctx;
  const { servers: iceServers, hasTurn } = buildIceServers();

  let voiceConnected = false;
  let isJoiningVoice = false;
  let micMuted = false;
  let deafened = false;
  let localStream = null;
  let localLevel = 0;
  let remoteSpeechActive = false;
  let audioCtx = null;
  let analyser = null;
  let voiceMeterRaf = null;
  let lastMeterDrawMs = 0;
  let lastSyncedSpeaking = false;
  let unsubSignals = null;

  const peerConnections = new Map();
  const remoteAudios = new Map();
  const remoteAnalysers = new Map();
  const pendingIce = new Map();
  const iceRestartTimers = new Map();
  const natFailureTimers = new Map();
  const iceRestartCounts = new Map();
  const iceRestartInFlight = new Set();
  const processedSignals = new Set();

  function getAudioSink() {
    let sink = $("voice-audio-sink");
    if (!sink) {
      sink = document.createElement("div");
      sink.id = "voice-audio-sink";
      sink.className = "hidden";
      document.body.appendChild(sink);
    }
    return sink;
  }

  function connectedPeersLabel() {
    if (!voiceConnected) return "Off";
    const count = Array.from(peerConnections.values()).filter(
      (pc) => pc.connectionState === "connected" || pc.iceConnectionState === "connected" || pc.iceConnectionState === "completed"
    ).length;
    return count > 0 ? `Connected · ${count}` : "Waiting for peers";
  }

  function setRemoteSpeechState(active) {
    const next = Boolean(active && voiceConnected && !deafened);
    if (next !== remoteSpeechActive) {
      remoteSpeechActive = next;
      try {
        onRemoteSpeakingChange?.(remoteSpeechActive);
      } catch {}
    }
  }

  function updateCommsVoiceDock(participantsList = null) {
    const dock = $("comms-voice-dock");
    if (!dock) return;
    const list = participantsList || getSession().getParticipants?.() || [];
    const inVoicePeers = list.filter((p) => p.inVoice);
    const shouldShow = voiceConnected || inVoicePeers.length > 0;
    dock.classList.toggle("hidden", !shouldShow);
    dock.classList.toggle("passive", !voiceConnected);
    const titleEl = $("comms-voice-title");
    const subEl = $("comms-voice-sub");
    if (titleEl) {
      titleEl.textContent = voiceConnected ? "Voice Connected" : "Voice Channel Active";
    }
    if (subEl) {
      const speakingNames = inVoicePeers.filter((p) => p.speaking).map((p) => p.displayName).slice(0, 2);
      if (speakingNames.length > 0) {
        subEl.textContent = `Speaking: ${speakingNames.join(", ")}`;
      } else {
        subEl.textContent = `${inVoicePeers.length || (voiceConnected ? 1 : 0)} in voice`;
      }
    }
    const dockMute = $("dock-mute-btn");
    const dockDeaf = $("dock-deafen-btn");
    const dockLeave = $("dock-leave-btn");
    if (dockMute) {
      dockMute.classList.toggle("hidden", !voiceConnected);
      dockMute.textContent = micMuted ? "Unmute" : "Mute";
      dockMute.classList.toggle("active", micMuted);
    }
    if (dockDeaf) {
      dockDeaf.classList.toggle("hidden", !voiceConnected);
      dockDeaf.textContent = deafened ? "Undeafen" : "Deafen";
      dockDeaf.classList.toggle("amber", deafened);
    }
    if (dockLeave) {
      dockLeave.classList.toggle("hidden", !voiceConnected);
    }
  }

  function updateVoiceUi(statusText) {
    $("voice-card")?.classList.toggle("live", voiceConnected);
    $("join-voice-btn")?.classList.toggle("hidden", voiceConnected);
    $("voice-active-controls")?.classList.toggle("hidden", !voiceConnected);
    const pill = $("voice-status-pill");
    if (pill) {
      pill.className = `sync-badge ${voiceConnected ? "emerald" : ""}`;
      pill.replaceChildren(el("span", "dot"), document.createTextNode(statusText));
    }
    const muteBtn = $("mute-btn");
    if (muteBtn) {
      muteBtn.textContent = micMuted ? "Unmute" : "Mute";
      muteBtn.classList.toggle("active-danger", micMuted);
    }
    const deafBtn = $("deafen-btn");
    if (deafBtn) {
      deafBtn.textContent = deafened ? "Undeafen" : "Deafen";
      deafBtn.classList.toggle("active-amber", deafened);
    }
    updateCommsVoiceDock();
  }

  async function upsertParticipant(inVoice, muted, deaf, speaking) {
    const { activeRoomCode, currentUser, displayName, photoUrl } = getSession();
    const svc = getServices();
    if (!activeRoomCode || !currentUser || !svc) return;
    const { db, fsApi } = svc;
    try {
      await fsApi.setDoc(fsApi.doc(db, "rooms", activeRoomCode, "participants", currentUser.uid), {
        userId: currentUser.uid,
        displayName: displayName(),
        photoUrl: photoUrl(),
        inVoice: Boolean(inVoice),
        micMuted: Boolean(muted),
        deafened: Boolean(deaf),
        speaking: Boolean(speaking),
        lastSeenAt: fsApi.serverTimestamp(),
      });
    } catch (err) {
      console.warn("Participant update error:", err);
    }
  }

  function renderParticipants(list) {
    updateCommsVoiceDock(list);
    const { currentUser, isFriend, onAddFriend } = getSession();
    const label = $("observers-label");
    if (label) label.textContent = `People (${list.length})`;
    const host = $("participants-list");
    if (!host) return;
    host.replaceChildren();
    for (const peer of list) {
      const isSelf = peer.userId === currentUser?.uid;
      const inVoice = isSelf ? voiceConnected : peer.inVoice;
      const muted = isSelf ? micMuted : peer.micMuted;
      const speaking = isSelf ? localLevel > 0.05 && !micMuted : peer.speaking;

      const row = el("div", `peer-row ${inVoice && speaking ? "speaking" : ""}`);
      const safePhoto = safeHttpUrl(peer.photoUrl || "");
      if (safePhoto) {
        const img = el("img", "avatar");
        img.src = safePhoto;
        img.alt = peer.displayName;
        row.appendChild(img);
      } else {
        row.appendChild(el("div", "avatar", (peer.displayName || "O").charAt(0).toUpperCase()));
      }

      const meta = el("div");
      meta.style.flex = "1";
      meta.style.minWidth = "0";
      meta.appendChild(el("div", "", isSelf ? `${peer.displayName} (You)` : peer.displayName)).style.fontSize = "13px";
      const statusText = !inVoice ? "Text only" : muted ? "Muted" : speaking ? "Speaking" : "In voice";
      const statusEl = el("div", "meta-label", statusText);
      statusEl.style.color = !inVoice
        ? "var(--ink-muted)"
        : muted
          ? "var(--accent)"
          : speaking
            ? "var(--green)"
            : "var(--ink-secondary)";
      meta.appendChild(statusEl);
      row.appendChild(meta);

      if (!isSelf && typeof onAddFriend === "function") {
        const already = typeof isFriend === "function" && isFriend(peer.userId);
        const fBtn = el("button", already ? "btn-ghost btn-compact peer-friend-btn added" : "btn-outline btn-compact peer-friend-btn", already ? "✓" : "+ Friend");
        fBtn.type = "button";
        fBtn.disabled = already;
        fBtn.title = already ? "Already friends" : "Add friend";
        fBtn.setAttribute("aria-label", already ? "Already friends" : `Add ${peer.displayName} as friend`);
        if (!already) {
          fBtn.addEventListener("click", () => onAddFriend(peer));
        }
        row.appendChild(fBtn);
      }

      host.appendChild(row);
    }
  }

  async function sendSignal(toUid, signalType, sdp = "", candidate = "", candidateMid = "", candidateIndex = -1) {
    const { activeRoomCode, currentUser } = getSession();
    const svc = getServices();
    if (!activeRoomCode || !currentUser || !svc || toUid === currentUser.uid) return;
    const { db, fsApi } = svc;
    await fsApi.addDoc(fsApi.collection(db, "rooms", activeRoomCode, "signals"), {
      fromUid: currentUser.uid,
      toUid,
      signalType,
      sdp: String(sdp).slice(0, 20000),
      candidate: String(candidate).slice(0, 4000),
      candidateMid: String(candidateMid).slice(0, 64),
      candidateIndex: Number.isInteger(candidateIndex) ? Math.max(-1, Math.min(100, candidateIndex)) : -1,
      createdAt: fsApi.serverTimestamp(),
    });
  }

  function scheduleIceRecovery(remoteUid, delayMs = 1500) {
    if (!voiceConnected || iceRestartInFlight.has(remoteUid)) return;
    if (iceRestartTimers.has(remoteUid)) return;
    const timer = setTimeout(() => {
      iceRestartTimers.delete(remoteUid);
      const pc = peerConnections.get(remoteUid);
      if (!pc || !voiceConnected) return;
      if (pc.connectionState === "connected" || pc.iceConnectionState === "connected") return;
      triggerIceRecovery(remoteUid);
    }, delayMs);
    iceRestartTimers.set(remoteUid, timer);
  }

  function clearIceRecoveryTimer(remoteUid) {
    const t = iceRestartTimers.get(remoteUid);
    if (t) {
      clearTimeout(t);
      iceRestartTimers.delete(remoteUid);
    }
  }

  function clearNatFailureTimer(remoteUid) {
    const t = natFailureTimers.get(remoteUid);
    if (t) {
      clearTimeout(t);
      natFailureTimers.delete(remoteUid);
    }
  }

  function scheduleNatFailureBanner(remoteUid) {
    if (!voiceConnected || natFailureTimers.has(remoteUid)) return;
    const timer = setTimeout(() => {
      natFailureTimers.delete(remoteUid);
      const pc = peerConnections.get(remoteUid);
      if (!voiceConnected || !pc) return;
      const connected =
        pc.connectionState === "connected" ||
        pc.iceConnectionState === "connected" ||
        pc.iceConnectionState === "completed";
      if (connected) return;
      if ((iceRestartCounts.get(remoteUid) || 0) < 2) {
        triggerIceRecovery(remoteUid);
      }
      setTimeout(() => {
        const pcLater = peerConnections.get(remoteUid);
        if (!voiceConnected || !pcLater) return;
        const okLater =
          pcLater.connectionState === "connected" ||
          pcLater.iceConnectionState === "connected" ||
          pcLater.iceConnectionState === "completed";
        if (!okLater && !hasTurn) {
          showErrorBox("voice-error", "Direct P2P voice is blocked by your network firewall. Tap Reconnect or configure TURN.");
        }
      }, 3000);
    }, 3000);
    natFailureTimers.set(remoteUid, timer);
  }

  function triggerIceRecovery(remoteUid) {
    const { currentUser } = getSession();
    if (!voiceConnected || !currentUser || iceRestartInFlight.has(remoteUid)) return;
    iceRestartInFlight.add(remoteUid);
    iceRestartCounts.set(remoteUid, (iceRestartCounts.get(remoteUid) || 0) + 1);
    if (currentUser.uid < remoteUid) {
      createOffer(remoteUid, true).finally(() => {
        setTimeout(() => iceRestartInFlight.delete(remoteUid), 2500);
      });
    } else {
      sendSignal(remoteUid, "renegotiate").catch(() => {}).finally(() => {
        setTimeout(() => iceRestartInFlight.delete(remoteUid), 2500);
      });
    }
  }

  function unlockBlockedAudios() {
    remoteAudios.forEach((audio) => {
      if (audio.paused && audio.srcObject) {
        audio.play().catch(() => {});
      }
    });
  }

  function getOrCreatePeer(remoteUid) {
    if (peerConnections.has(remoteUid)) return peerConnections.get(remoteUid);
    const pc = new RTCPeerConnection({
      iceServers,
      iceCandidatePoolSize: 4,
      bundlePolicy: "max-bundle",
      rtcpMuxPolicy: "require",
    });

    if (localStream) {
      localStream.getTracks().forEach((track) => pc.addTrack(track, localStream));
    }

    pc.onicecandidate = (ev) => {
      if (ev.candidate) {
        sendSignal(
          remoteUid,
          "ice",
          "",
          ev.candidate.candidate,
          ev.candidate.sdpMid || "",
          ev.candidate.sdpMLineIndex ?? -1
        ).catch(() => {});
      }
    };

    pc.ontrack = (ev) => {
      let audio = remoteAudios.get(remoteUid);
      if (!audio) {
        audio = document.createElement("audio");
        audio.autoplay = true;
        audio.playsInline = true;
        audio.muted = deafened;
        getAudioSink().appendChild(audio);
        remoteAudios.set(remoteUid, audio);
      }
      const stream = ev.streams?.[0] || new MediaStream([ev.track]);
      audio.srcObject = stream;
      if (audioCtx && !remoteAnalysers.has(remoteUid)) {
        try {
          const src = audioCtx.createMediaStreamSource(stream);
          const remoteAn = audioCtx.createAnalyser();
          remoteAn.fftSize = 128;
          src.connect(remoteAn);
          remoteAnalysers.set(remoteUid, { analyser: remoteAn, data: new Uint8Array(remoteAn.frequencyBinCount) });
        } catch {}
      }
      audio.play().catch(() => {
        showToast("Tap anywhere to unlock incoming voice audio.");
        document.addEventListener("pointerdown", unlockBlockedAudios, { once: true });
      });
    };

    const handleStateTransition = () => {
      updateVoiceUi(connectedPeersLabel());
      if (
        pc.connectionState === "connected" ||
        pc.iceConnectionState === "connected" ||
        pc.iceConnectionState === "completed"
      ) {
        clearIceRecoveryTimer(remoteUid);
        clearNatFailureTimer(remoteUid);
        iceRestartCounts.delete(remoteUid);
        iceRestartInFlight.delete(remoteUid);
        showErrorBox("voice-error", "");
      } else if (pc.connectionState === "failed" || pc.iceConnectionState === "failed") {
        scheduleIceRecovery(remoteUid, 700);
        scheduleNatFailureBanner(remoteUid);
      } else if (pc.connectionState === "disconnected" || pc.iceConnectionState === "disconnected") {
        scheduleIceRecovery(remoteUid, 2500);
      }
    };

    pc.onconnectionstatechange = handleStateTransition;
    pc.oniceconnectionstatechange = handleStateTransition;

    peerConnections.set(remoteUid, pc);
    return pc;
  }

  function tuneOpusSdp(sdp) {
    if (!sdp) return sdp;
    const lines = sdp.split("\r\n");
    let opusPt = null;
    for (const line of lines) {
      const m = /^a=rtpmap:(\d+)\s+opus\/48000/i.exec(line);
      if (m) {
        opusPt = m[1];
        break;
      }
    }
    let audioIdx = -1;
    let hasBw = false;
    for (let i = 0; i < lines.length; i++) {
      if (lines[i].startsWith("m=audio ")) audioIdx = i;
      if (audioIdx >= 0 && lines[i].startsWith("b=AS:")) hasBw = true;
      if (opusPt && lines[i].startsWith(`a=fmtp:${opusPt} `)) {
        if (!lines[i].includes("maxaveragebitrate=")) lines[i] += ";maxaveragebitrate=24000";
        if (!lines[i].includes("usedtx=")) lines[i] += ";usedtx=1";
        if (!lines[i].includes("useinbandfec=")) lines[i] += ";useinbandfec=1";
        if (!lines[i].includes("stereo=")) lines[i] += ";stereo=0";
      }
    }
    if (audioIdx >= 0 && !hasBw) lines.splice(audioIdx + 1, 0, "b=AS:24");
    return lines.join("\r\n");
  }

  async function createOffer(remoteUid, iceRestart = false) {
    try {
      const pc = getOrCreatePeer(remoteUid);
      if (!iceRestart && pc.signalingState !== "stable") return;
      if (iceRestart && pc.restartIce) {
        try {
          pc.restartIce();
        } catch {}
      }
      const offer = await pc.createOffer({
        offerToReceiveAudio: true,
        offerToReceiveVideo: false,
        iceRestart: Boolean(iceRestart),
      });
      const tunedOffer = { type: offer.type, sdp: tuneOpusSdp(offer.sdp || "") };
      await pc.setLocalDescription(tunedOffer);
      await sendSignal(remoteUid, "offer", pc.localDescription?.sdp || tunedOffer.sdp || "");
    } catch (err) {
      console.warn("WebRTC createOffer failed:", err);
    }
  }

  function flushIce(remoteUid, pc) {
    const q = pendingIce.get(remoteUid) || [];
    pendingIce.delete(remoteUid);
    for (const c of q) pc.addIceCandidate(c).catch(() => {});
  }

  function closePeer(uid) {
    clearIceRecoveryTimer(uid);
    clearNatFailureTimer(uid);
    iceRestartCounts.delete(uid);
    iceRestartInFlight.delete(uid);
    remoteAnalysers.delete(uid);
    const pc = peerConnections.get(uid);
    if (pc) {
      pc.close();
      peerConnections.delete(uid);
    }
    const audio = remoteAudios.get(uid);
    if (audio) {
      try {
        audio.pause();
      } catch {}
      audio.srcObject = null;
      audio.remove();
      remoteAudios.delete(uid);
    }
    pendingIce.delete(uid);
    if (remoteAnalysers.size === 0) setRemoteSpeechState(false);
    updateVoiceUi(connectedPeersLabel());
  }

  async function handleSignal(sig) {
    const { currentUser } = getSession();
    const remoteUid = sig.fromUid;
    if (!remoteUid || remoteUid === currentUser?.uid) return;
    try {
      if (sig.signalType === "offer") {
        const pc = getOrCreatePeer(remoteUid);
        const offerCollision = pc.signalingState !== "stable";
        const polite = String(currentUser.uid) > String(remoteUid);
        if (offerCollision && !polite) return;
        if (offerCollision) {
          await pc.setLocalDescription({ type: "rollback" }).catch(() => {});
        }
        if (peerConnections.get(remoteUid) !== pc || !voiceConnected) return;
        await pc.setRemoteDescription({ type: "offer", sdp: sig.sdp });
        if (peerConnections.get(remoteUid) !== pc || !voiceConnected) return;
        const ans = await pc.createAnswer();
        if (peerConnections.get(remoteUid) !== pc || !voiceConnected) return;
        const tunedAns = { type: ans.type, sdp: tuneOpusSdp(ans.sdp || "") };
        await pc.setLocalDescription(tunedAns);
        if (peerConnections.get(remoteUid) !== pc || !voiceConnected) return;
        await sendSignal(remoteUid, "answer", pc.localDescription?.sdp || tunedAns.sdp || "");
        flushIce(remoteUid, pc);
      } else if (sig.signalType === "answer") {
        const pc = peerConnections.get(remoteUid);
        if (pc && pc.signalingState === "have-local-offer") {
          await pc.setRemoteDescription({ type: "answer", sdp: sig.sdp });
          if (peerConnections.get(remoteUid) !== pc || !voiceConnected) return;
          flushIce(remoteUid, pc);
        }
      } else if (sig.signalType === "ice" && sig.candidate) {
        const candidateObj = {
          candidate: sig.candidate,
          sdpMid: sig.candidateMid || null,
          sdpMLineIndex: sig.candidateIndex >= 0 ? sig.candidateIndex : 0,
        };
        const pc = peerConnections.get(remoteUid);
        if (pc && pc.remoteDescription) {
          await pc.addIceCandidate(candidateObj).catch(() => {});
        } else {
          const q = pendingIce.get(remoteUid) || [];
          if (q.length < 64) {
            q.push(candidateObj);
            pendingIce.set(remoteUid, q);
          }
        }
      } else if (sig.signalType === "renegotiate") {
        if (voiceConnected && String(currentUser.uid) < String(remoteUid)) {
          await createOffer(remoteUid, true);
        }
      } else if (sig.signalType === "bye") {
        closePeer(remoteUid);
      }
    } catch (err) {
      console.warn("WebRTC signal handling error:", err);
    }
  }

  function startSignalListener() {
    if (unsubSignals) unsubSignals();
    const { activeRoomCode, currentUser } = getSession();
    const svc = getServices();
    if (!activeRoomCode || !currentUser || !svc) return;
    const { db, fsApi } = svc;
    const sigQ = fsApi.query(
      fsApi.collection(db, "rooms", activeRoomCode, "signals"),
      fsApi.where("toUid", "==", currentUser.uid)
    );
    unsubSignals = fsApi.onSnapshot(
      sigQ,
      (snap) => {
        snap.docs.forEach((d) => {
          if (processedSignals.has(d.id)) return;
          processedSignals.add(d.id);
          if (processedSignals.size > MAX_PROCESSED_SIGNALS) {
            const oldest = processedSignals.values().next().value;
            if (oldest) processedSignals.delete(oldest);
          }
          const sig = d.data();
          handleSignal(sig);
          fsApi.deleteDoc(fsApi.doc(db, "rooms", activeRoomCode, "signals", d.id)).catch(() => {});
        });
      },
      (err) => {
        showErrorBox("voice-error", err?.message || "Voice signaling error.");
      }
    );
  }

  function startVoiceMeter() {
    if (!localStream) return;
    const AudioContextCtor = window.AudioContext || window.webkitAudioContext;
    if (!AudioContextCtor) return;
    audioCtx = new AudioContextCtor();
    if (audioCtx.state === "suspended") {
      audioCtx.resume().catch(() => {});
    }
    const source = audioCtx.createMediaStreamSource(localStream);
    analyser = audioCtx.createAnalyser();
    analyser.fftSize = 256;
    source.connect(analyser);
    const data = new Uint8Array(analyser.frequencyBinCount);

    const tick = (now) => {
      if (!voiceConnected) {
        voiceMeterRaf = null;
        return;
      }
      if (document.hidden) {
        voiceMeterRaf = requestAnimationFrame(tick);
        return;
      }
      // Cap meter updates to ~20fps to preserve mobile battery.
      if (now - lastMeterDrawMs >= 50) {
        lastMeterDrawMs = now;
        const canvas = $("voice-meter-canvas");
        if (analyser) {
          analyser.getByteFrequencyData(data);
          const avg = data.reduce((s, v) => s + v, 0) / data.length / 255;
          localLevel = micMuted ? 0 : Math.min(1, avg * 2.4);
          const speaking = localLevel > 0.05 && !micMuted;
          if (speaking !== lastSyncedSpeaking && voiceConnected) {
            lastSyncedSpeaking = speaking;
            upsertParticipant(true, micMuted, deafened, speaking);
          }

          if (canvas && canvas.clientWidth > 0) {
            const dpr = Math.min(window.devicePixelRatio || 1, 2);
            const w = canvas.clientWidth || 78;
            const h = canvas.clientHeight || 24;
            if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) {
              canvas.width = Math.round(w * dpr);
              canvas.height = Math.round(h * dpr);
            }
            const c2d = canvas.getContext("2d");
            c2d.setTransform(dpr, 0, 0, dpr, 0, 0);
            c2d.clearRect(0, 0, w, h);
            const bars = 12;
            const gap = 3;
            const bw = (w - gap * (bars - 1)) / bars;
            for (let i = 0; i < bars; i++) {
              const thresh = (i + 1) / bars;
              const lit = voiceConnected && !micMuted && localLevel >= thresh * 0.65;
              const bh = h * (0.28 + 0.72 * thresh);
              c2d.fillStyle =
                micMuted && i < 3
                  ? "#6b7280"
                  : lit && i >= 9
                    ? "#dca53c"
                    : lit
                      ? "#34b26c"
                      : "#2a2a30";
              c2d.fillRect(i * (bw + gap), h - bh, bw, bh);
            }
          }
        }
        // Poll remote audio analysers for responsive incoming voice ducking
        if (!deafened && remoteAnalysers.size > 0) {
          let maxRemote = 0;
          for (const entry of remoteAnalysers.values()) {
            entry.analyser.getByteFrequencyData(entry.data);
            const avgR = entry.data.reduce((s, v) => s + v, 0) / entry.data.length / 255;
            if (avgR > maxRemote) maxRemote = avgR;
          }
          setRemoteSpeechState(maxRemote > 0.032);
        } else {
          setRemoteSpeechState(false);
        }
      }
      voiceMeterRaf = requestAnimationFrame(tick);
    };
    voiceMeterRaf = requestAnimationFrame(tick);
  }

  function syncVoicePeers(participants) {
    const { currentUser } = getSession();
    if (!voiceConnected || !currentUser) return;
    const voiceRemote = new Set(
      participants.filter((p) => p.inVoice && p.userId && p.userId !== currentUser.uid).map((p) => p.userId)
    );
    for (const uid of Array.from(peerConnections.keys())) {
      if (!voiceRemote.has(uid)) closePeer(uid);
    }
    for (const uid of voiceRemote) {
      if (!peerConnections.has(uid) && currentUser.uid < uid) {
        createOffer(uid, false);
      }
    }
  }

  function reconnectVoice() {
    if (!voiceConnected) return;
    showErrorBox("voice-error", "");
    updateVoiceUi("Reconnecting...");
    unlockBlockedAudios();
    for (const uid of Array.from(peerConnections.keys())) {
      clearNatFailureTimer(uid);
      iceRestartCounts.delete(uid);
      iceRestartInFlight.delete(uid);
      triggerIceRecovery(uid);
    }
  }

  async function leaveVoice() {
    const peers = Array.from(peerConnections.keys());
    if (localStream) {
      localStream.getTracks().forEach((t) => {
        t.enabled = false;
        t.stop();
      });
      localStream = null;
    }
    for (const uid of peers) {
      sendSignal(uid, "bye").catch(() => {});
      closePeer(uid);
    }
    if (unsubSignals) {
      unsubSignals();
      unsubSignals = null;
    }
    processedSignals.clear();
    if (voiceMeterRaf) {
      cancelAnimationFrame(voiceMeterRaf);
      voiceMeterRaf = null;
    }
    if (audioCtx) {
      audioCtx.close().catch(() => {});
      audioCtx = null;
      analyser = null;
    }
    remoteAnalysers.clear();
    voiceConnected = false;
    micMuted = false;
    deafened = false;
    localLevel = 0;
    lastSyncedSpeaking = false;
    setRemoteSpeechState(false);
    await upsertParticipant(false, false, false, false);
    updateVoiceUi("Off");
  }

  function toggleMute() {
    if (!voiceConnected) return;
    micMuted = !micMuted;
    localStream?.getAudioTracks().forEach((t) => (t.enabled = !micMuted));
    upsertParticipant(voiceConnected, micMuted, deafened, false);
    updateVoiceUi(connectedPeersLabel());
  }

  function toggleDeafen() {
    if (!voiceConnected) return;
    deafened = !deafened;
    remoteAudios.forEach((a) => (a.muted = deafened));
    if (deafened) setRemoteSpeechState(false);
    upsertParticipant(voiceConnected, micMuted, deafened, lastSyncedSpeaking);
    updateVoiceUi(connectedPeersLabel());
  }

  function bindUiEvents() {
    $("join-voice-btn")?.addEventListener("click", async () => {
      if (voiceConnected || isJoiningVoice) return;
      if (!navigator.mediaDevices?.getUserMedia) {
        showErrorBox("voice-error", "Microphone API requires HTTPS or a modern browser.");
        return;
      }
      isJoiningVoice = true;
      showErrorBox("voice-error", "");
      try {
        localStream = await navigator.mediaDevices.getUserMedia({
          audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true },
          video: false,
        });
        voiceConnected = true;
        micMuted = false;
        deafened = false;
        updateVoiceUi("Waiting for peers");
        await upsertParticipant(true, false, false, false);
        startSignalListener();
        startVoiceMeter();
        syncVoicePeers(getSession().getParticipants());
      } catch (err) {
        showErrorBox("voice-error", err?.message || "Microphone access denied.");
      } finally {
        isJoiningVoice = false;
      }
    });

    $("leave-voice-btn")?.addEventListener("click", leaveVoice);
    $("dock-leave-btn")?.addEventListener("click", leaveVoice);
    $("reconnect-voice-btn")?.addEventListener("click", reconnectVoice);
    $("mute-btn")?.addEventListener("click", toggleMute);
    $("dock-mute-btn")?.addEventListener("click", toggleMute);
    $("deafen-btn")?.addEventListener("click", toggleDeafen);
    $("dock-deafen-btn")?.addEventListener("click", toggleDeafen);
  }

  return {
    bindUiEvents,
    upsertParticipant,
    renderParticipants,
    syncVoicePeers,
    reconnectVoice,
    leaveVoice,
    isConnected: () => voiceConnected,
    isDeafened: () => deafened,
    isRemoteSpeaking: () => remoteSpeechActive,
  };
}
