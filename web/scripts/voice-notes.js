import { store, actions, displayName, photoUrl } from "./state.js";
import { $, el, SVG_ICONS, setBtnSvg, formatShortSec, showToast } from "./dom.js";

const MAX_VOICE_NOTE_MS = 25000;
const MAX_VOICE_DATA_CHARS = 255000;

let voiceNoteRecorder = null;
let voiceNoteStream = null;
let voiceNoteChunks = [];
let voiceNoteStartMs = 0;
let voiceNoteTickTimer = null;
let isStartingVoiceNote = false;
let activeVoiceAudio = null;
let playingVoiceProgress = 0;
const voiceBlobUrlCache = new Map();

export function pickSupportedAudioMime() {
  if (typeof MediaRecorder === "undefined") return "";
  const candidates = ["audio/webm;codecs=opus", "audio/webm", "audio/ogg;codecs=opus", "audio/mp4"];
  for (const c of candidates) {
    if (MediaRecorder.isTypeSupported?.(c)) return c;
  }
  return "";
}

export function normalizeAudioMime(rawMime) {
  const base = String(rawMime || "audio/webm").split(";")[0].trim().toLowerCase();
  if (["audio/webm", "audio/mp4", "audio/ogg", "audio/mpeg", "audio/wav", "audio/aac"].includes(base)) {
    return base;
  }
  return "audio/webm";
}

export function normalizeAudioDataUrl(rawUrl, fallbackMime) {
  const str = String(rawUrl || "");
  const commaIdx = str.indexOf(",");
  if (commaIdx === -1) return str;
  const base64 = str.slice(commaIdx + 1);
  return `data:${normalizeAudioMime(fallbackMime)};base64,${base64}`;
}

export function clearVoiceBlobCache() {
  for (const url of voiceBlobUrlCache.values()) {
    try {
      URL.revokeObjectURL(url);
    } catch {}
  }
  voiceBlobUrlCache.clear();
}

export function getPlayableVoiceUrl(msg) {
  const raw = String(msg?.audioData || "");
  if (!raw.startsWith("data:audio/")) return "";
  const key = msg.id || raw.slice(0, 64);
  if (voiceBlobUrlCache.has(key)) return voiceBlobUrlCache.get(key);
  try {
    const commaIdx = raw.indexOf(",");
    if (commaIdx === -1) return raw;
    const header = raw.slice(5, commaIdx);
    const mime = normalizeAudioMime(header);
    const b64 = raw.slice(commaIdx + 1).replace(/\s+/g, "");
    const bin = atob(b64);
    const bytes = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
    const blobUrl = URL.createObjectURL(new Blob([bytes], { type: mime }));
    voiceBlobUrlCache.set(key, blobUrl);
    return blobUrl;
  } catch {
    return raw;
  }
}

function setRecordingUi(active, elapsedMs = 0) {
  const text = `REC ${formatShortSec(elapsedMs)} / 0:25`;
  $("chat-voice-rec-bar")?.classList.toggle("hidden", !active);
  $("chat-composer-row")?.classList.toggle("hidden", active);
  if ($("chat-rec-timer")) $("chat-rec-timer").textContent = text;
  $("fs-voice-rec-bar")?.classList.toggle("hidden", !active);
  $("fs-composer-row")?.classList.toggle("hidden", active);
  if ($("fs-rec-timer")) $("fs-rec-timer").textContent = text;
  actions.recomputeAudioDucking?.();
  actions.updateFsDockHeight?.();
  if (active) actions.bumpFsHudActivity?.();
}

export async function startVoiceNoteRecording() {
  if (store.isRecordingVoiceNote || isStartingVoiceNote || !store.activeRoomCode || !store.currentUser) return;
  if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === "undefined") {
    showToast("Voice recording is not supported in this browser.");
    return;
  }
  isStartingVoiceNote = true;
  try {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true, video: false });
    if (!store.activeRoomCode || !store.currentUser) {
      stream.getTracks().forEach((t) => t.stop());
      return;
    }
    voiceNoteStream = stream;
    const mimeType = pickSupportedAudioMime();
    const opts = { audioBitsPerSecond: 16000 };
    if (mimeType) opts.mimeType = mimeType;
    voiceNoteChunks = [];
    try {
      voiceNoteRecorder = new MediaRecorder(voiceNoteStream, opts);
    } catch {
      voiceNoteRecorder = new MediaRecorder(voiceNoteStream);
    }
    voiceNoteRecorder.ondataavailable = (ev) => {
      if (ev.data && ev.data.size > 0) voiceNoteChunks.push(ev.data);
    };
    voiceNoteStartMs = Date.now();
    store.isRecordingVoiceNote = true;
    voiceNoteRecorder.start(250);
    setRecordingUi(true, 0);
    clearInterval(voiceNoteTickTimer);
    voiceNoteTickTimer = setInterval(() => {
      const elapsed = Date.now() - voiceNoteStartMs;
      setRecordingUi(true, elapsed);
      if (elapsed >= MAX_VOICE_NOTE_MS) {
        stopAndSendVoiceNote();
      }
    }, 250);
  } catch (err) {
    showToast(err?.message || "Microphone access denied.");
    cancelVoiceNoteRecording();
  } finally {
    isStartingVoiceNote = false;
  }
}

function cleanupVoiceRecorderTracks() {
  clearInterval(voiceNoteTickTimer);
  voiceNoteTickTimer = null;
  if (voiceNoteStream) {
    voiceNoteStream.getTracks().forEach((t) => t.stop());
    voiceNoteStream = null;
  }
  voiceNoteRecorder = null;
  voiceNoteChunks = [];
  store.isRecordingVoiceNote = false;
  setRecordingUi(false, 0);
}

export function cancelVoiceNoteRecording() {
  if (voiceNoteRecorder && voiceNoteRecorder.state !== "inactive") {
    try {
      voiceNoteRecorder.stop();
    } catch {}
  }
  cleanupVoiceRecorderTracks();
}

export async function stopAndSendVoiceNote() {
  if (!store.isRecordingVoiceNote || !voiceNoteRecorder || store.isSendingVoiceNote) return;
  store.isSendingVoiceNote = true;
  try {
    const { addDoc, collection, serverTimestamp } = store.fsApi;
    const recorder = voiceNoteRecorder;
    const elapsedMs = Math.max(400, Math.min(MAX_VOICE_NOTE_MS, Date.now() - voiceNoteStartMs));
    const cleanMime = normalizeAudioMime(recorder.mimeType || pickSupportedAudioMime() || "audio/webm");
    const blobPromise = new Promise((resolve) => {
      if (recorder.state === "inactive") {
        resolve(new Blob(voiceNoteChunks, { type: cleanMime }));
        return;
      }
      const fallbackTimer = setTimeout(() => {
        resolve(new Blob(voiceNoteChunks, { type: cleanMime }));
      }, 1500);
      recorder.onstop = () => {
        clearTimeout(fallbackTimer);
        resolve(new Blob(voiceNoteChunks, { type: cleanMime }));
      };
    });
    try {
      if (recorder.state !== "inactive") {
        recorder.requestData?.();
        recorder.stop();
      }
    } catch {}
    const blob = await blobPromise;
    cleanupVoiceRecorderTracks();
    if (!blob || blob.size < 300) {
      showToast("Voice message too short.");
      return;
    }
    const reader = new FileReader();
    const rawDataUrl = await new Promise((resolve, reject) => {
      reader.onloadend = () => resolve(String(reader.result || ""));
      reader.onerror = () => reject(new Error("Failed to encode audio."));
      reader.readAsDataURL(blob);
    });
    const dataUrl = normalizeAudioDataUrl(rawDataUrl, cleanMime);
    if (dataUrl.length > MAX_VOICE_DATA_CHARS) {
      showToast("Voice message is too large. Try a shorter clip.");
      return;
    }
    await addDoc(collection(store.db, "rooms", store.activeRoomCode, "messages"), {
      senderUid: store.currentUser.uid,
      senderName: displayName(),
      senderPhotoUrl: photoUrl(),
      text: "Voice message",
      kind: "VOICE",
      audioData: dataUrl,
      audioDurationMs: elapsedMs,
      hasTimestamp: false,
      videoPositionMs: 0,
      createdAt: serverTimestamp(),
    });
  } catch (err) {
    showToast(err?.message || "Failed to send voice message.");
  } finally {
    store.isSendingVoiceNote = false;
  }
}

export function stopVoiceNotePlayback() {
  if (activeVoiceAudio) {
    try {
      activeVoiceAudio.pause();
    } catch {}
    activeVoiceAudio = null;
  }
  store.playingVoiceMsgId = null;
  playingVoiceProgress = 0;
  actions.recomputeAudioDucking?.();
  syncVoiceBubbleStates();
}

export function toggleVoiceNotePlayback(msg) {
  if (!msg?.audioData || !msg.audioData.startsWith("data:audio/")) return;
  if (store.playingVoiceMsgId === msg.id && activeVoiceAudio) {
    stopVoiceNotePlayback();
    return;
  }
  stopVoiceNotePlayback();
  const playableUrl = getPlayableVoiceUrl(msg);
  if (!playableUrl) {
    showToast("Unable to decode voice message.");
    return;
  }
  const audio = new Audio(playableUrl);
  audio.preload = "auto";
  activeVoiceAudio = audio;
  store.playingVoiceMsgId = msg.id;
  playingVoiceProgress = 0;
  actions.recomputeAudioDucking?.();
  audio.addEventListener("timeupdate", () => {
    if (audio.duration > 0 && Number.isFinite(audio.duration)) {
      playingVoiceProgress = Math.min(1, audio.currentTime / audio.duration);
      updateVoiceBubbleBars();
    }
  });
  audio.addEventListener("ended", stopVoiceNotePlayback);
  audio.addEventListener("error", () => {
    stopVoiceNotePlayback();
    showToast("Audio format unsupported on this browser.");
  });
  syncVoiceBubbleStates();
  audio.play().catch((err) => {
    stopVoiceNotePlayback();
    showToast(err?.message || "Tap again to play voice message.");
  });
}

export function syncVoiceBubbleStates() {
  document.querySelectorAll(".voice-note-bubble").forEach((node) => {
    const active = node.dataset.msgId === store.playingVoiceMsgId;
    const btn = node.querySelector(".voice-play-btn");
    if (btn) {
      setBtnSvg(btn, active ? SVG_ICONS.pauseSm : SVG_ICONS.playSm);
      btn.title = active ? "Pause voice message" : "Play voice message";
    }
    const bars = node.querySelectorAll(".voice-bar");
    const litCount = active ? Math.round(playingVoiceProgress * bars.length) : 0;
    bars.forEach((b, i) => b.classList.toggle("active", i < litCount));
  });
}

export function updateVoiceBubbleBars() {
  document.querySelectorAll(".voice-note-bubble").forEach((node) => {
    if (node.dataset.msgId !== store.playingVoiceMsgId) return;
    const bars = node.querySelectorAll(".voice-bar");
    const litCount = Math.round(playingVoiceProgress * bars.length);
    bars.forEach((b, i) => b.classList.toggle("active", i < litCount));
  });
}

export function createVoiceNoteBubble(msg, compact = false) {
  const isPlaying = store.playingVoiceMsgId === msg.id;
  const bubble = el("div", `voice-note-bubble ${compact ? "compact" : ""}`);
  bubble.dataset.msgId = msg.id || "";
  const playBtn = el("button", "voice-play-btn");
  playBtn.type = "button";
  playBtn.setAttribute("aria-label", isPlaying ? "Pause voice message" : "Play voice message");
  playBtn.title = isPlaying ? "Pause voice message" : "Play voice message";
  setBtnSvg(playBtn, isPlaying ? SVG_ICONS.pauseSm : SVG_ICONS.playSm);
  playBtn.addEventListener("click", (e) => {
    e.stopPropagation();
    const latest = store.currentMessages.find((m) => m.id === msg.id) || msg;
    toggleVoiceNotePlayback(latest);
  });
  bubble.appendChild(playBtn);

  const bars = el("div", "voice-bars");
  const pattern = [35, 65, 90, 50, 80, 100, 45, 70, 85, 40, 60, 75, 55, 45];
  const lit = isPlaying ? Math.round(playingVoiceProgress * pattern.length) : 0;
  pattern.forEach((pct, idx) => {
    const b = el("span", `voice-bar ${idx < lit ? "active" : ""}`);
    b.style.height = `${Math.max(25, pct)}%`;
    bars.appendChild(b);
  });
  bubble.appendChild(bars);
  bubble.appendChild(el("span", "voice-dur", formatShortSec(msg.audioDurationMs)));
  return bubble;
}
