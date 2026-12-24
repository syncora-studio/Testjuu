import { store, actions, displayName, photoUrl } from "./state.js";
import { $, el, sanitizeAvatarValue, showToast } from "./dom.js";
import { VoiceRtcManager } from "./voice-rtc.js";

const VOICE_TURN_STORAGE_KEY = "syncora_voice_turn_cfg";

export function loadVoiceTurnConfig() {
  try {
    const raw = localStorage.getItem(VOICE_TURN_STORAGE_KEY);
    if (!raw) return { turnUrls: "", turnUsername: "", turnCredential: "" };
    const parsed = JSON.parse(raw);
    return {
      turnUrls: String(parsed?.turnUrls || "").trim(),
      turnUsername: String(parsed?.turnUsername || "").trim(),
      turnCredential: String(parsed?.turnCredential || "").trim(),
    };
  } catch {
    return { turnUrls: "", turnUsername: "", turnCredential: "" };
  }
}

export function saveVoiceTurnConfig(cfg) {
  try {
    localStorage.setItem(VOICE_TURN_STORAGE_KEY, JSON.stringify({
      turnUrls: String(cfg?.turnUrls || "").trim(),
      turnUsername: String(cfg?.turnUsername || "").trim(),
      turnCredential: String(cfg?.turnCredential || "").trim(),
    }));
  } catch {}
}

export function initVoiceForRoom(roomCode) {
  if (store.voiceManager) {
    store.voiceManager.destroy();
    store.voiceManager = null;
  }
  if (!store.currentUser) return;
  const selfUid = store.currentUser.uid;
  const { addDoc, collection, deleteDoc, doc, onSnapshot, query, serverTimestamp, setDoc, where } = store.fsApi;
  const turnCfg = loadVoiceTurnConfig();
  if ($("voice-turn-urls-input")) $("voice-turn-urls-input").value = turnCfg.turnUrls;
  if ($("voice-turn-user-input")) $("voice-turn-user-input").value = turnCfg.turnUsername;
  if ($("voice-turn-cred-input")) $("voice-turn-cred-input").value = turnCfg.turnCredential;

  store.voiceManager = new VoiceRtcManager({
    selfUid,
    getTurnConfig: loadVoiceTurnConfig,
    sendSignal: (payload) => {
      if (store.activeRoomCode !== roomCode || !store.currentUser) return;
      return addDoc(collection(store.db, "rooms", roomCode, "signals"), {
        ...payload,
        createdAt: serverTimestamp(),
      });
    },
    deleteSignal: (signalId) => {
      if (store.activeRoomCode !== roomCode || !signalId) return;
      return deleteDoc(doc(store.db, "rooms", roomCode, "signals", signalId));
    },
    subscribeSignals: (onBatch) => {
      const q = query(
        collection(store.db, "rooms", roomCode, "signals"),
        where("toUid", "==", selfUid)
      );
      return onSnapshot(
        q,
        (snap) => {
          const items = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
          onBatch(items);
        },
        (err) => console.warn("Voice signal listener error:", err)
      );
    },
    updateParticipant: (voicePatch) => {
      if (store.activeRoomCode !== roomCode || !store.currentUser) return;
      return setDoc(doc(store.db, "rooms", roomCode, "participants", selfUid), {
        userId: selfUid,
        displayName: displayName(),
        photoUrl: photoUrl(),
        inVoice: Boolean(voicePatch.inVoice),
        micMuted: Boolean(voicePatch.micMuted),
        deafened: Boolean(voicePatch.deafened),
        speaking: Boolean(voicePatch.speaking),
        lastSeenAt: serverTimestamp(),
      });
    },
    onStateChange: (next) => {
      store.voiceUiState = next;
      renderVoiceUi();
      renderVoicePeers();
    },
    onSpeakingChange: (remoteSpeaking) => {
      store.isRemoteVoiceSpeaking = Boolean(remoteSpeaking);
      actions.recomputeAudioDucking?.();
    },
  });
  renderVoiceUi();
}

function drawVoiceLevelMeter(level, active, muted) {
  const canvas = $("voice-level-meter");
  if (!canvas) return;
  const ctx = canvas.getContext("2d");
  if (!ctx) return;
  const w = canvas.width;
  const h = canvas.height;
  ctx.clearRect(0, 0, w, h);
  const bars = 24;
  const gap = 3;
  const bw = (w - gap * (bars - 1)) / bars;
  const amp = active && !muted ? Math.max(0.08, Math.min(1, level)) : 0;
  for (let i = 0; i < bars; i += 1) {
    const wave = active && !muted
      ? (0.35 + 0.65 * Math.abs(Math.sin(i * 0.65 + store.phaseAnimPhase * 2.2))) * amp
      : 0.08;
    const bh = Math.max(3, Math.round(wave * (h - 6)));
    const x = i * (bw + gap);
    const y = Math.round((h - bh) / 2);
    ctx.fillStyle = active && !muted
      ? (wave > 0.25 ? "rgba(52, 211, 153, 0.9)" : "rgba(52, 211, 153, 0.45)")
      : "rgba(174, 181, 194, 0.25)";
    ctx.fillRect(x, y, bw, bh);
  }
}

export function renderVoiceUi() {
  const s = store.voiceUiState;
  $("voice-card")?.classList.toggle("live", s.connected);
  const badge = $("voice-status-badge");
  if (badge) badge.textContent = s.statusText || "Standby";

  const joinBtn = $("voice-join-btn");
  if (joinBtn) {
    joinBtn.disabled = s.connecting;
    joinBtn.textContent = s.connecting ? "Joining..." : s.connected ? "Leave voice" : "Join voice";
  }
  const muteBtn = $("voice-mute-btn");
  if (muteBtn) {
    muteBtn.disabled = !s.connected;
    muteBtn.textContent = s.micMuted ? "Unmute" : "Mute";
  }
  const deafenBtn = $("voice-deafen-btn");
  if (deafenBtn) {
    deafenBtn.disabled = !s.connected;
    deafenBtn.textContent = s.deafened ? "Undeafen" : "Deafen";
  }
  $("voice-reconnect-btn")?.classList.toggle("hidden", !s.connected);
  $("voice-resume-audio-btn")?.classList.toggle("hidden", !s.audioBlocked);

  const errBox = $("voice-error-box");
  if (errBox) {
    errBox.textContent = s.errorMessage || "";
    errBox.classList.toggle("hidden", !s.errorMessage);
  }

  const quickBtn = $("room-voice-btn");
  const quickLabel = $("room-voice-label");
  if (quickBtn) {
    quickBtn.classList.toggle("live", s.connected && !s.micMuted);
    quickBtn.classList.toggle("muted", s.connected && s.micMuted);
  }
  if (quickLabel) {
    quickLabel.textContent = s.connected
      ? (s.micMuted ? "Muted" : (s.connectedPeerUids.size > 0 ? `Live (${s.connectedPeerUids.size + 1})` : "Live"))
      : "Voice";
  }
  drawVoiceLevelMeter(s.localLevel, s.connected, s.micMuted);
}

export function renderVoicePeers() {
  const list = $("voice-peers-list");
  const badge = $("voice-tab-badge");
  const voiceCount = store.currentParticipants.filter((p) => p?.inVoice).length;
  if (badge) {
    badge.textContent = String(voiceCount);
    badge.classList.toggle("hidden", voiceCount === 0);
  }
  if (!list) return;
  list.replaceChildren();
  const sorted = [...store.currentParticipants].sort((a, b) => {
    const av = a?.inVoice ? 0 : 1;
    const bv = b?.inVoice ? 0 : 1;
    if (av !== bv) return av - bv;
    return String(a?.displayName || "").localeCompare(String(b?.displayName || ""));
  });
  if (sorted.length === 0) {
    list.appendChild(el("p", "meta-label", "No participants yet."));
    return;
  }
  for (const p of sorted) {
    const isSelf = store.currentUser && p.userId === store.currentUser.uid;
    const speaking = Boolean(
      isSelf
        ? (store.voiceUiState.connected && store.voiceUiState.localSpeaking)
        : (p.speaking || store.voiceUiState.remoteSpeakingUids.has(p.userId))
    );
    const row = el("div", `peer-row${p.inVoice ? " in-voice" : ""}${speaking ? " speaking" : ""}`);
    const av = el("div", "avatar");
    const cleanAvatar = sanitizeAvatarValue(p.photoUrl || "");
    if (cleanAvatar.startsWith("preset:")) {
      av.classList.add(`preset-${cleanAvatar.slice(7)}`);
      av.textContent = (p.displayName || "?").charAt(0).toUpperCase();
    } else if (cleanAvatar) {
      av.style.backgroundImage = `url("${cleanAvatar}")`;
    } else {
      av.textContent = (p.displayName || "?").charAt(0).toUpperCase();
    }
    const meta = el("div", "peer-meta");
    meta.appendChild(el("span", "peer-name", `${p.displayName || "Guest"}${isSelf ? " (You)" : ""}`));
    const stateLabel = p.inVoice
      ? (p.deafened ? "Deafened" : p.micMuted ? "Muted" : speaking ? "Speaking" : "In voice")
      : "Watching";
    meta.appendChild(el("span", "peer-state", stateLabel));
    const pill = el("span", `peer-badge${p.inVoice ? (p.micMuted ? " muted" : " live") : ""}`, p.inVoice ? (p.micMuted ? "Muted" : "Live") : "Idle");
    row.appendChild(av);
    row.appendChild(meta);
    row.appendChild(pill);
    list.appendChild(row);
  }
}

export function initVoiceUiBindings() {
  $("voice-join-btn")?.addEventListener("click", () => {
    if (!store.voiceManager) return;
    if (store.voiceUiState.connected) store.voiceManager.leaveVoice();
    else store.voiceManager.joinVoice();
  });
  $("voice-mute-btn")?.addEventListener("click", () => store.voiceManager?.toggleMute());
  $("voice-deafen-btn")?.addEventListener("click", () => store.voiceManager?.toggleDeafen());
  $("voice-reconnect-btn")?.addEventListener("click", () => store.voiceManager?.reconnectVoice());
  $("voice-resume-audio-btn")?.addEventListener("click", () => store.voiceManager?.resumeRemoteAudio());

  $("room-voice-btn")?.addEventListener("click", () => {
    const voiceTabBtn = $("voice-tab-btn");
    if (voiceTabBtn && !voiceTabBtn.classList.contains("active")) {
      voiceTabBtn.click();
    }
    if (!store.voiceManager) return;
    if (!store.voiceUiState.connected && !store.voiceUiState.connecting) {
      store.voiceManager.joinVoice();
    } else if (store.voiceUiState.connected) {
      store.voiceManager.toggleMute();
    }
  });

  $("voice-turn-toggle-btn")?.addEventListener("click", () => {
    $("voice-turn-panel")?.classList.toggle("hidden");
  });

  $("voice-turn-save-btn")?.addEventListener("click", () => {
    saveVoiceTurnConfig({
      turnUrls: $("voice-turn-urls-input")?.value || "",
      turnUsername: $("voice-turn-user-input")?.value || "",
      turnCredential: $("voice-turn-cred-input")?.value || "",
    });
    showToast("TURN relay settings saved");
    if (store.voiceUiState.connected) {
      store.voiceManager?.reconnectVoice();
    }
  });
}
