import { initializeApp } from "https://www.gstatic.com/firebasejs/11.6.1/firebase-app.js";
import {
  getAuth,
  GoogleAuthProvider,
  onAuthStateChanged,
  signInWithPopup,
  signOut,
} from "https://www.gstatic.com/firebasejs/11.6.1/firebase-auth.js";
import {
  addDoc,
  arrayUnion,
  collection,
  deleteDoc,
  doc,
  getDoc,
  getFirestore,
  limitToLast,
  onSnapshot,
  orderBy,
  query,
  serverTimestamp,
  setDoc,
  updateDoc,
  where,
} from "https://www.gstatic.com/firebasejs/11.6.1/firebase-firestore.js";
import { FIREBASE_CONFIG, ICE_CONFIG } from "./config.js";

// Initialize Firebase targeting the EXACT same named database as the Android app
const app = initializeApp({
  apiKey: FIREBASE_CONFIG.apiKey,
  authDomain: FIREBASE_CONFIG.authDomain,
  projectId: FIREBASE_CONFIG.projectId,
  storageBucket: FIREBASE_CONFIG.storageBucket,
  messagingSenderId: FIREBASE_CONFIG.messagingSenderId,
});
const auth = getAuth(app);
const db = getFirestore(app, FIREBASE_CONFIG.databaseId);

// --- Shared Sticker Pack (exact 1:1 parity with Android Stickers.kt) ---
const STICKERS = [
  { id: "fire", glyph: "🔥", label: "HYPE", accent: "#f97316" },
  { id: "heart", glyph: "❤️", label: "LOVE", accent: "#ef4444" },
  { id: "laugh", glyph: "😂", label: "LOL", accent: "#f59e0b" },
  { id: "mindblown", glyph: "🤯", label: "WHOA", accent: "#a855f7" },
  { id: "clap", glyph: "👏", label: "GG", accent: "#10b981" },
  { id: "cry", glyph: "😭", label: "FEELS", accent: "#38bdf8" },
  { id: "popcorn", glyph: "🍿", label: "MOVIE", accent: "#eab308" },
  { id: "eyes", glyph: "👀", label: "WATCH", accent: "#00d4ff" },
  { id: "rocket", glyph: "🚀", label: "LAUNCH", accent: "#06b6d4" },
  { id: "star", glyph: "⭐", label: "10/10", accent: "#fbbf24" },
  { id: "skull", glyph: "💀", label: "DEAD", accent: "#94a3b8" },
  { id: "party", glyph: "🎉", label: "VIBE", accent: "#ec4899" },
  { id: "sync", glyph: "🔒", label: "LOCKED", accent: "#10b981" },
  { id: "alien", glyph: "🛸", label: "SCI-FI", accent: "#22d3ee" },
  { id: "warning", glyph: "⚠️", label: "SPOILER", accent: "#f59e0b" },
  { id: "coffee", glyph: "☕", label: "CHILL", accent: "#d97706" },
];

const LIBRARY_CATEGORIES = ["ALL", "MOVIE", "SERIES", "VIDEO", "STREAM"];

const QUICK_PRESETS = [
  {
    title: "NASA ISS Earth View",
    subtitle: "YouTube · Orbital telemetry feed",
    url: "https://www.youtube.com/watch?v=fO9e9jnhYK8",
    type: "YOUTUBE",
    posterUrl: "https://img.youtube.com/vi/fO9e9jnhYK8/hqdefault.jpg",
  },
  {
    title: "Sintel Open Film",
    subtitle: "Direct MP4 · Blender Foundation",
    url: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
    type: "DIRECT",
    posterUrl: "",
  },
  {
    title: "Big Buck Bunny",
    subtitle: "Direct MP4 · Reference 1080p stream",
    url: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
    type: "DIRECT",
    posterUrl: "",
  },
  {
    title: "Tears of Steel",
    subtitle: "Direct MP4 · Sci-Fi VFX benchmark",
    url: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
    type: "DIRECT",
    posterUrl: "",
  },
];

const ICE_SERVERS = [
  { urls: "stun:stun.l.google.com:19302" },
  { urls: "stun:stun1.l.google.com:19302" },
  { urls: "stun:stun2.l.google.com:19302" },
  { urls: "stun:stun3.l.google.com:19302" },
  { urls: "stun:stun4.l.google.com:19302" },
];
if (ICE_CONFIG && Array.isArray(ICE_CONFIG.turnUrls)) {
  const validTurnUrls = ICE_CONFIG.turnUrls
    .map((u) => String(u || "").trim())
    .filter((u) => /^turns?:/i.test(u));
  if (validTurnUrls.length > 0) {
    const entry = { urls: validTurnUrls };
    if (ICE_CONFIG.turnUsername) entry.username = String(ICE_CONFIG.turnUsername);
    if (ICE_CONFIG.turnCredential) entry.credential = String(ICE_CONFIG.turnCredential);
    ICE_SERVERS.push(entry);
  }
}

const LIVE_MSG_TTL_MS = 8000;
const MAX_VOICE_NOTE_MS = 25000;
const MAX_VOICE_DATA_CHARS = 255000;

const BLOCKED_AD_HOSTS = [
  "doubleclick.net",
  "googlesyndication.com",
  "googleadservices.com",
  "adservice.google.com",
  "google-analytics.com",
  "googletagmanager.com",
  "imasdk.googleapis.com",
  "ads.youtube.com",
  "popads.net",
  "popcash.net",
  "propellerads.com",
  "exoclick.com",
  "adsterra.com",
  "outbrain.com",
  "taboola.com",
  "clickadu.com",
  "trafficjunky.com",
  "juicyads.com",
];

const SHOWCASE_CONTENT = {
  sync: {
    img: "./assets/preview-sync.jpg",
    alt: "Synchronized optical lenses",
    eyebrow: "Clock Calibration",
    heading: "Frame-accurate sync across every network.",
    body: "Adaptive drift compensation keeps desktop browsers and Android phones locked together using lowest-RTT clock offset calibration and gentle playback-rate nudging — no jarring skips.",
    stats: [
      { val: "<350ms", lbl: "Lock window" },
      { val: "±6%", lbl: "Smooth nudge" },
      { val: "20", lbl: "Max viewers" },
    ],
  },
  voice: {
    img: "./assets/preview-voice.jpg",
    alt: "Acoustic waveform sculpture",
    eyebrow: "Live Voice & Chat",
    heading: "Speak or react without breaking focus.",
    body: "Auto-fading broadcast captions, crisp 25-second voice notes, sticker bursts, and full-duplex WebRTC voice rooms keep everyone close while the movie stays front and center.",
    stats: [
      { val: "25s", lbl: "Voice notes" },
      { val: "EN/AR", lbl: "Popup keyboard" },
      { val: "8s", lbl: "Auto-fade chat" },
    ],
  },
  mobile: {
    img: "./assets/preview-mobile.jpg",
    alt: "PhaseSync Android smartphone render",
    eyebrow: "Native Android",
    heading: "One screening room in your pocket.",
    body: "Built with Jetpack Compose, Media3 ExoPlayer, HLS streaming, and an ad-filtered YouTube bridge. Your rooms and saved library sync automatically with the web app.",
    stats: [
      { val: "HLS", lbl: "Native playback" },
      { val: "100%", lbl: "Room parity" },
      { val: "APK", lbl: "Direct download" },
    ],
  },
};

// --- App State ---
let currentUser = null;
let unsubRooms = null;
let unsubLibrary = null;
let libraryItems = [];
let lobbyTab = "labs";
let lobbyLibFilter = "ALL";
let roomLibFilter = "ALL";
let roomUnsubs = [];
let activeRoomCode = null;
let activeRoom = null;
let currentMessages = [];
let lastAppliedSeq = -1;
let lastAutoCorrectMs = 0;
let syncLockEnabled = true;
let attachTimestamp = false;
let fsAttachTimestamp = false;
let isSendingChat = false;
let isSendingSticker = false;
let isSendingReaction = false;
let isSendingVoiceNote = false;
let isJoiningVoice = false;
const MAX_PROCESSED_SIGNALS = 500;
let localPosMs = 0;
let localDurMs = 0;
let localPlaying = false;
let localRate = 1.0;
let localDriftMs = 0;
let isNudgingRate = false;
let syncStatus = "STANDBY";
let suppressEventsUntilMs = 0;
let currentParticipants = [];

// Clean Shield (Ad & Tracker Blocker) state
let shieldEnabled = (() => {
  try {
    return localStorage.getItem("ps_shield_enabled") !== "false";
  } catch {
    return true;
  }
})();
let shieldBlockedCount = 0;

// Unified media audio & seek drag state
let mediaMuted = false;
let mediaVolume = 100;
let isSeekingInline = false;
let isSeekingFs = false;
let stageClickTimer = null;

// RTT-aware lowest-latency clock-offset calibration
let serverClockOffsetMs = 0;
let bestRttMs = Number.POSITIVE_INFINITY;
let pendingWriteMidpointMs = null;
let pendingWriteRttMs = 0;

// Fullscreen & Built-in Custom Keyboard state
let isFullscreenActive = false;
let fsChatVisible = true;
let fsHistoryMode = false;
let fsComposerOpen = false;
let fsKbVisible = true;
let fsKbLang = "en"; // "en" | "ar" | "num"
let fsKbShift = false;
let fsHoveringChrome = false;
let fsHudTimer = null;
const fsSeenTimes = new Map();
let fsFadeTickTimer = null;

// Voice notes state
let voiceNoteRecorder = null;
let voiceNoteStream = null;
let voiceNoteChunks = [];
let voiceNoteStartMs = 0;
let voiceNoteTickTimer = null;
let isRecordingVoiceNote = false;
let isStartingVoiceNote = false;
let activeVoiceAudio = null;
let playingVoiceMsgId = null;
let playingVoiceProgress = 0;
const voiceBlobUrlCache = new Map();

// Video player handles
let ytApiReady = false;
let ytPlayer = null;
let loadedMediaKey = "";
let hlsInstance = null;
let telemetryTimer = null;

// WebRTC voice state
let voiceConnected = false;
let micMuted = false;
let deafened = false;
let localStream = null;
let localLevel = 0;
let audioCtx = null;
let analyser = null;
let voiceMeterRaf = null;
let lastSyncedSpeaking = false;
const peerConnections = new Map();
const remoteAudios = new Map();
const pendingIce = new Map();
const processedSignals = new Set();
let unsubSignals = null;
let phaseAnimPhase = 0;

// --- DOM Helpers ---
const $ = (id) => document.getElementById(id);

function el(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined && text !== null) node.textContent = String(text);
  return node;
}

// Static hardcoded inline SVG icons only — never pass untrusted/user input here.
const SVG_ICONS = {
  play: '<svg viewBox="0 0 24 24" width="15" height="15" fill="currentColor" aria-hidden="true"><path d="M7 4.5v15l12.5-7.5z"/></svg>',
  pause: '<svg viewBox="0 0 24 24" width="15" height="15" fill="currentColor" aria-hidden="true"><rect x="6" y="4.5" width="4.2" height="15" rx="1.2"/><rect x="13.8" y="4.5" width="4.2" height="15" rx="1.2"/></svg>',
  playSm: '<svg viewBox="0 0 24 24" width="12" height="12" fill="currentColor" aria-hidden="true"><path d="M7 4.5v15l12.5-7.5z"/></svg>',
  pauseSm: '<svg viewBox="0 0 24 24" width="12" height="12" fill="currentColor" aria-hidden="true"><rect x="6" y="4.5" width="4.2" height="15" rx="1.2"/><rect x="13.8" y="4.5" width="4.2" height="15" rx="1.2"/></svg>',
  volHigh: '<svg viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M15.54 8.46a5 5 0 0 1 0 7.07"/><path d="M19.07 4.93a10 10 0 0 1 0 14.14"/></svg>',
  volLow: '<svg viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M15.54 8.46a5 5 0 0 1 0 7.07"/></svg>',
  volMute: '<svg viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><line x1="23" y1="9" x2="17" y2="15"/><line x1="17" y1="9" x2="23" y2="15"/></svg>',
  close: '<svg viewBox="0 0 24 24" width="12" height="12" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" aria-hidden="true"><path d="M18 6 6 18M6 6l12 12"/></svg>',
  clock: '<svg viewBox="0 0 24 24" width="11" height="11" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></svg>',
};

function setBtnSvg(btn, svgMarkup) {
  if (!btn || btn.dataset.svgMarkup === svgMarkup) return;
  btn.innerHTML = svgMarkup;
  btn.dataset.svgMarkup = svgMarkup;
}

function setSliderPct(slider) {
  if (!slider) return;
  const min = Number(slider.min || 0);
  const max = Number(slider.max || 100);
  const val = Number(slider.value || 0);
  const pct = max > min ? Math.max(0, Math.min(100, ((val - min) / (max - min)) * 100)) : 0;
  slider.style.setProperty("--pct", `${pct.toFixed(1)}%`);
}

function safeHttpUrl(raw) {
  try {
    const u = new URL(String(raw || "").trim());
    return u.protocol === "https:" || u.protocol === "http:" ? u.href : "";
  } catch {
    return "";
  }
}

function findSticker(id) {
  if (!id) return null;
  return STICKERS.find((s) => s.id === id) || null;
}

function resolvedPosterUrl(item) {
  const explicit = safeHttpUrl(item?.posterUrl || "");
  if (explicit) return explicit;
  if (item?.mediaType === "YOUTUBE" && /^[a-zA-Z0-9_-]{11}$/.test(item?.youtubeId || "")) {
    return `https://img.youtube.com/vi/${item.youtubeId}/hqdefault.jpg`;
  }
  return "";
}

function showToast(msg) {
  const t = $("toast");
  t.textContent = msg;
  t.classList.remove("hidden");
  clearTimeout(showToast._timer);
  showToast._timer = setTimeout(() => t.classList.add("hidden"), 2800);
}

function showErrorBox(id, msg) {
  const box = $(id);
  if (!msg) {
    box.classList.add("hidden");
    box.textContent = "";
    return;
  }
  box.textContent = msg;
  box.classList.remove("hidden");
}

function normalizeCode(raw) {
  return String(raw || "")
    .toUpperCase()
    .replace(/[^A-Z0-9]/g, "")
    .slice(0, 6);
}

function generateRoomCode() {
  const chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const arr = new Uint8Array(6);
  crypto.getRandomValues(arr);
  return Array.from(arr, (b) => chars[b % chars.length]).join("");
}

function formatTimecode(ms, tenths = false) {
  const safe = Math.max(0, Math.floor(ms || 0));
  const totalSec = Math.floor(safe / 1000);
  const h = Math.floor(totalSec / 3600);
  const m = Math.floor((totalSec % 3600) / 60);
  const s = totalSec % 60;
  const d = Math.floor((safe % 1000) / 100);
  const pad = (n) => String(n).padStart(2, "0");
  if (h > 0) return tenths ? `${pad(h)}:${pad(m)}:${pad(s)}.${d}` : `${pad(h)}:${pad(m)}:${pad(s)}`;
  return tenths ? `${pad(m)}:${pad(s)}.${d}` : `${pad(m)}:${pad(s)}`;
}

function formatDrift(ms) {
  const clamped = Math.max(-99999, Math.min(99999, Math.round(ms)));
  const sign = clamped > 0 ? "+" : "";
  if (Math.abs(clamped) >= 1000) return `${sign}${(clamped / 1000).toFixed(1)}s`;
  return `${sign}${clamped}ms`;
}

function displayName() {
  if (!currentUser) return "Observer";
  return (currentUser.displayName || currentUser.email?.split("@")[0] || "Observer").slice(0, 60);
}

function photoUrl() {
  return safeHttpUrl(currentUser?.photoURL || "").slice(0, 500);
}

function extractYoutubeId(input) {
  const trimmed = String(input || "").trim();
  if (/^[a-zA-Z0-9_-]{11}$/.test(trimmed)) return trimmed;
  const match = trimmed.match(
    /(?:youtube\.com\/watch\?.*?v=|youtu\.be\/|youtube\.com\/embed\/|youtube\.com\/shorts\/|youtube\.com\/live\/)([a-zA-Z0-9_-]{11})/
  );
  return match ? match[1] : null;
}

function isBlockedAdHost(rawUrl) {
  try {
    const host = new URL(rawUrl).hostname.toLowerCase();
    return BLOCKED_AD_HOSTS.some((d) => host === d || host.endsWith(`.${d}`));
  } catch {
    return false;
  }
}

function stripTrackingParams(urlObj) {
  const toDelete = [];
  for (const key of urlObj.searchParams.keys()) {
    const k = key.toLowerCase();
    if (
      k.startsWith("utm_") ||
      k.startsWith("mc_") ||
      k === "fbclid" ||
      k === "gclid" ||
      k === "si" ||
      k === "feature" ||
      k === "ref" ||
      k === "igshid" ||
      k === "spm" ||
      k === "pp" ||
      k === "ab_channel"
    ) {
      toDelete.push(key);
    }
  }
  toDelete.forEach((k) => urlObj.searchParams.delete(k));
  return toDelete.length;
}

function updateShieldUi() {
  const btn = $("shield-toggle-btn");
  const lbl = $("shield-label");
  const fsTag = $("fs-shield-pill");
  if (btn) btn.classList.toggle("active", shieldEnabled);
  if (lbl) {
    lbl.textContent = shieldEnabled
      ? shieldBlockedCount > 0
        ? `Shield · ${shieldBlockedCount}`
        : "Shield"
      : "Shield Off";
  }
  if (fsTag) {
    fsTag.textContent = shieldEnabled
      ? shieldBlockedCount > 0
        ? `Shield On (${shieldBlockedCount})`
        : "Shield On"
      : "Shield Off";
    fsTag.classList.toggle("off", !shieldEnabled);
  }
}

// Intercept unexpected ad/redirect popups while inside a screening room
const nativeWindowOpen = window.open.bind(window);
window.open = function (...args) {
  const inRoom = !$("room-view")?.classList.contains("hidden");
  if (inRoom && shieldEnabled) {
    shieldBlockedCount += 1;
    updateShieldUi();
    showToast("Blocked popup window");
    return null;
  }
  return nativeWindowOpen(...args);
};

function parseMediaUrl(raw, customTitle = "") {
  const trimmed = String(raw || "").trim();
  if (!trimmed) throw new Error("Enter a YouTube or video URL.");
  if (trimmed.length > 1000) throw new Error("URL exceeds 1000 characters.");
  const ytId = extractYoutubeId(trimmed);
  if (ytId) {
    return {
      normalizedUrl: `https://www.youtube.com/watch?v=${ytId}`,
      type: "YOUTUBE",
      youtubeId: ytId,
      suggestedTitle: (customTitle.trim() || `YouTube · ${ytId}`).slice(0, 120),
    };
  }
  const safe = safeHttpUrl(trimmed);
  if (!safe) throw new Error("Only http:// or https:// video links are supported.");
  if (shieldEnabled && isBlockedAdHost(safe)) {
    shieldBlockedCount += 1;
    updateShieldUi();
    throw new Error("Blocked known ad or redirect link by Clean Shield.");
  }
  const urlObj = new URL(safe);
  if (shieldEnabled) {
    const stripped = stripTrackingParams(urlObj);
    if (stripped > 0) {
      shieldBlockedCount += stripped;
      updateShieldUi();
    }
  }
  const cleanHref = urlObj.href;
  const type = urlObj.pathname.toLowerCase().endsWith(".m3u8") || cleanHref.toLowerCase().includes(".m3u8?")
    ? "HLS"
    : "DIRECT";
  const lastSeg = urlObj.pathname.split("/").pop() || urlObj.host;
  const fallback = lastSeg.replace(/\.[^/.]+$/, "").replace(/[_-]+/g, " ").trim() || urlObj.host;
  return {
    normalizedUrl: cleanHref,
    type,
    youtubeId: "",
    suggestedTitle: (customTitle.trim() || fallback).slice(0, 120),
  };
}

function expectedRoomPositionMs(room) {
  if (!room) return 0;
  if (!room.playing) return Math.max(0, room.positionMs || 0);
  const nowServerMs = Date.now() + serverClockOffsetMs;
  const anchor = room.stateUpdatedAt?.toMillis ? room.stateUpdatedAt.toMillis() : nowServerMs;
  const elapsed = Math.max(0, nowServerMs - anchor);
  const rate = Math.max(0.25, Math.min(4.0, Number(room.playbackRate) || 1.0));
  return Math.min(86400000, Math.round((room.positionMs || 0) + elapsed * rate));
}

function recordServerAckIfSelfWrite(snap, room) {
  if (snap.metadata?.hasPendingWrites || !room || room.stateUpdatedBy !== currentUser?.uid) return;
  const serverMs = room.stateUpdatedAt?.toMillis?.();
  if (!serverMs || !pendingWriteMidpointMs) return;
  const sampleRtt = Math.max(0, pendingWriteRttMs || 0);
  const delta = serverMs - pendingWriteMidpointMs;
  pendingWriteMidpointMs = null;
  pendingWriteRttMs = 0;
  if (Math.abs(delta) < 600000) {
    // Prefer lowest-RTT samples for accurate cross-device clock offset (NTP-inspired)
    if (sampleRtt <= bestRttMs * 1.15 || !Number.isFinite(bestRttMs)) {
      bestRttMs = Math.min(bestRttMs, sampleRtt > 0 ? sampleRtt : bestRttMs);
      serverClockOffsetMs = delta;
    } else {
      serverClockOffsetMs = Math.round(serverClockOffsetMs * 0.85 + delta * 0.15);
    }
  }
}

// --- View Routing ---
function showView(view) {
  $("auth-view").classList.toggle("hidden", view !== "auth");
  $("lobby-view").classList.toggle("hidden", view !== "lobby");
  $("room-view").classList.toggle("hidden", view !== "room");
}

// --- Apple-style Animated Showcase Stage, Scroll Reveals & Shield Toggle ---
let showcaseDemoTimer = null;
let showcaseDemoSec = 6138; // 01:42:18
let heroReadoutTimer = null;
let activeShowcaseKey = "sync";

function formatDemoClock(totalSec) {
  const s = Math.max(0, totalSec % 86400);
  const hh = String(Math.floor(s / 3600)).padStart(2, "0");
  const mm = String(Math.floor((s % 3600) / 60)).padStart(2, "0");
  const ss = String(s % 60).padStart(2, "0");
  return `${hh}:${mm}:${ss}`;
}

function replaySwapAnim(node) {
  if (!node) return;
  node.classList.remove("showcase-swap-in");
  void node.offsetWidth;
  node.classList.add("showcase-swap-in");
}

function renderShowcaseLiveDemo(key) {
  activeShowcaseKey = key;
  const host = $("showcase-live-layer");
  if (!host) return;
  if (showcaseDemoTimer) {
    clearInterval(showcaseDemoTimer);
    showcaseDemoTimer = null;
  }
  host.replaceChildren();

  if (key === "sync") {
    const pair = el("div", "demo-sync-pair");
    const desk = el("div", "demo-node");
    desk.appendChild(el("span", "demo-node-label", "Desktop"));
    const deskTime = el("span", "demo-node-time", formatDemoClock(showcaseDemoSec));
    desk.appendChild(deskTime);
    desk.appendChild(el("span", "demo-node-state", "Locked · +4ms"));

    const beam = el("div", "demo-sync-beam");

    const mob = el("div", "demo-node");
    mob.appendChild(el("span", "demo-node-label", "Android"));
    const mobTime = el("span", "demo-node-time", formatDemoClock(showcaseDemoSec));
    mob.appendChild(mobTime);
    mob.appendChild(el("span", "demo-node-state", "Locked · +6ms"));

    pair.appendChild(desk);
    pair.appendChild(beam);
    pair.appendChild(mob);
    host.appendChild(pair);

    showcaseDemoTimer = setInterval(() => {
      if ($("auth-view")?.classList.contains("hidden") || activeShowcaseKey !== "sync") return;
      showcaseDemoSec += 1;
      const t = formatDemoClock(showcaseDemoSec);
      deskTime.textContent = t;
      mobTime.textContent = t;
    }, 1000);
  } else if (key === "voice") {
    const card = el("div", "demo-voice-card");
    const row = el("div", "demo-voice-row");
    const playTri = el("span", "preview-play-tri");
    setBtnSvg(playTri, SVG_ICONS.playSm);
    const eq = el("div", "demo-voice-eq");
    for (let i = 0; i < 10; i++) eq.appendChild(document.createElement("i"));
    const dur = el("span", "meta-mono", "0:08");
    row.appendChild(playTri);
    row.appendChild(eq);
    row.appendChild(dur);
    card.appendChild(row);
    const cap = el("div", "meta-mono", "Noor · Opus voice note · Auto-fade chat");
    cap.style.color = "var(--ink-secondary)";
    card.appendChild(cap);
    host.appendChild(card);
  } else if (key === "mobile") {
    const stack = el("div", "demo-mobile-stack");
    stack.appendChild(el("div", "demo-phone-pill", "ExoPlayer · HLS Adaptive"));
    stack.appendChild(el("div", "demo-phone-pill", "EN / AR Floating Keyboard"));
    stack.appendChild(el("div", "demo-phone-pill", "Clean Shield Active"));
    host.appendChild(stack);
  }
  replaySwapAnim(host);
}

function initShowcaseMotion() {
  const revealNodes = document.querySelectorAll("[data-reveal]");
  if ("IntersectionObserver" in window) {
    const observer = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) {
            entry.target.classList.add("is-visible");
            observer.unobserve(entry.target);
          }
        }
      },
      { threshold: 0.14 }
    );
    revealNodes.forEach((n) => observer.observe(n));
  } else {
    revealNodes.forEach((n) => n.classList.add("is-visible"));
  }

  const readoutEl = $("hero-sync-readout");
  const samples = ["Synced · +12ms", "Synced · +6ms", "Synced · +9ms", "Locked · +3ms", "Synced · +7ms"];
  let idx = 0;
  if (readoutEl) {
    if (heroReadoutTimer) clearInterval(heroReadoutTimer);
    heroReadoutTimer = setInterval(() => {
      if ($("auth-view")?.classList.contains("hidden")) return;
      idx = (idx + 1) % samples.length;
      readoutEl.textContent = samples[idx];
    }, 2600);
  }
}

document.querySelectorAll(".showcase-tab").forEach((btn) => {
  btn.addEventListener("click", () => {
    const key = btn.dataset.showcase;
    const data = SHOWCASE_CONTENT[key];
    if (!data) return;
    document.querySelectorAll(".showcase-tab").forEach((b) => b.classList.toggle("active", b === btn));
    const img = $("showcase-img");
    if (img) {
      img.src = data.img;
      img.alt = data.alt;
    }
    if ($("showcase-eyebrow")) $("showcase-eyebrow").textContent = data.eyebrow;
    if ($("showcase-heading")) $("showcase-heading").textContent = data.heading;
    if ($("showcase-body")) $("showcase-body").textContent = data.body;
    const stats = $("showcase-stats");
    if (stats) {
      stats.replaceChildren();
      for (const s of data.stats) {
        const box = el("div");
        box.appendChild(el("span", "stat-val", s.val));
        box.appendChild(el("span", "stat-lbl", s.lbl));
        stats.appendChild(box);
      }
    }
    renderShowcaseLiveDemo(key);
    replaySwapAnim($("showcase-copy-col"));
  });
});

renderShowcaseLiveDemo("sync");
initShowcaseMotion();

$("shield-toggle-btn")?.addEventListener("click", () => {
  shieldEnabled = !shieldEnabled;
  try {
    localStorage.setItem("ps_shield_enabled", String(shieldEnabled));
  } catch {}
  updateShieldUi();
  showToast(shieldEnabled ? "Clean Shield enabled" : "Clean Shield paused");
});
updateShieldUi();

// --- Auth ---
async function handleStartAuthOrLobby() {
  showErrorBox("auth-error", "");
  if (currentUser) {
    openLobby();
    return;
  }
  try {
    const provider = new GoogleAuthProvider();
    await signInWithPopup(auth, provider);
  } catch (err) {
    showErrorBox("auth-error", err.message || "Google Sign-In failed.");
  }
}

$("google-signin-btn").addEventListener("click", handleStartAuthOrLobby);
$("nav-signin-btn")?.addEventListener("click", handleStartAuthOrLobby);
$("download-signin-btn")?.addEventListener("click", handleStartAuthOrLobby);
$("brand-overview-btn")?.addEventListener("click", () => {
  showView("auth");
  window.scrollTo({ top: 0, behavior: "smooth" });
});

$("signout-btn").addEventListener("click", async () => {
  await exitRoom();
  cleanupLibrary();
  cleanupLobby();
  await signOut(auth);
});

onAuthStateChanged(auth, async (user) => {
  currentUser = user;
  const navBtn = $("nav-signin-btn");
  if (navBtn) navBtn.textContent = user ? "Open app" : "Sign in";
  const heroBtn = $("google-signin-btn");
  if (heroBtn) {
    const label = user ? "Open rooms" : "Continue with Google";
    const span = heroBtn.querySelector("span");
    if (span) span.textContent = label;
    else heroBtn.textContent = label;
  }
  if (!user) {
    cleanupLobby();
    cleanupLibrary();
    await exitRoom();
    showView("auth");
    return;
  }

  $("lobby-user-name").textContent = displayName();
  const p = photoUrl();
  if (p) {
    $("lobby-avatar").src = p;
    $("lobby-avatar").classList.remove("hidden");
    $("lobby-avatar-fallback").classList.add("hidden");
  } else {
    $("lobby-avatar").classList.add("hidden");
    $("lobby-avatar-fallback").textContent = displayName().charAt(0).toUpperCase();
    $("lobby-avatar-fallback").classList.remove("hidden");
  }

  await upsertUserProfile();
  startLibraryListener();
  const urlRoom = normalizeCode(new URLSearchParams(location.search).get("room"));
  if (urlRoom.length === 6) {
    await joinAndOpenRoom(urlRoom);
  } else {
    openLobby();
  }
});

async function upsertUserProfile(lastRoomCode = null) {
  if (!currentUser) return;
  try {
    const ref = doc(db, "users", currentUser.uid);
    const snap = await getDoc(ref);
    if (snap.exists()) {
      const payload = {
        displayName: displayName(),
        photoUrl: photoUrl(),
        updatedAt: serverTimestamp(),
      };
      if (lastRoomCode) payload.lastRoomCode = lastRoomCode;
      await updateDoc(ref, payload);
    } else {
      const payload = {
        userId: currentUser.uid,
        displayName: displayName(),
        photoUrl: photoUrl(),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      };
      if (lastRoomCode) payload.lastRoomCode = lastRoomCode;
      await setDoc(ref, payload);
    }
  } catch (err) {
    console.warn("Profile sync error:", err);
  }
}

// --- Personal Movie/Video Library (synced with Android) ---
function cleanupLibrary() {
  if (unsubLibrary) {
    unsubLibrary();
    unsubLibrary = null;
  }
  libraryItems = [];
  updateLibraryBadges();
}

function startLibraryListener() {
  if (unsubLibrary) unsubLibrary();
  if (!currentUser) return;
  const q = query(collection(db, "users", currentUser.uid, "library"), orderBy("createdAt", "desc"));
  unsubLibrary = onSnapshot(
    q,
    (snap) => {
      libraryItems = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      updateLibraryBadges();
      renderLobbyLibrary();
      renderRoomLibrary();
    },
    (err) => {
      console.warn("Library listener error:", err);
    }
  );
}

function updateLibraryBadges() {
  const badge = $("lobby-lib-badge");
  if (libraryItems.length > 0) {
    badge.textContent = String(libraryItems.length);
    badge.classList.remove("hidden");
  } else {
    badge.classList.add("hidden");
  }
  $("lib-tab-btn").textContent = libraryItems.length > 0 ? `Library (${libraryItems.length})` : "Library";
}

function renderFilterChips(containerId, activeFilter, onSelect) {
  const host = $(containerId);
  if (!host) return;
  host.replaceChildren();
  for (const cat of LIBRARY_CATEGORIES) {
    const btn = el("button", `filter-chip ${activeFilter === cat ? "active" : ""}`, cat);
    btn.addEventListener("click", () => onSelect(cat));
    host.appendChild(btn);
  }
}

function buildPosterCard(item, { mode }) {
  const card = el("article", "poster-card");
  const art = el("div", "poster-art");
  const poster = resolvedPosterUrl(item);
  if (poster) {
    const img = document.createElement("img");
    img.src = poster;
    img.alt = item.title || "Poster";
    img.loading = "lazy";
    img.onerror = () => {
      img.remove();
      const fb = el("div", "poster-fallback");
      fb.appendChild(el("span", "", "🎬"));
      art.prepend(fb);
    };
    art.appendChild(img);
  } else {
    const fb = el("div", "poster-fallback");
    fb.appendChild(el("span", "", "🎬"));
    fb.appendChild(el("span", "micro", item.mediaType || "LINK"));
    art.appendChild(fb);
  }

  art.appendChild(el("span", "poster-badge", item.category || "VIDEO"));
  const delBtn = el("button", "poster-delete-btn");
  delBtn.type = "button";
  delBtn.setAttribute("aria-label", "Remove from library");
  delBtn.title = "Remove from library";
  setBtnSvg(delBtn, SVG_ICONS.close);
  delBtn.addEventListener("click", async (e) => {
    e.stopPropagation();
    await deleteLibraryItem(item.id);
  });
  art.appendChild(delBtn);
  card.appendChild(art);

  const body = el("div", "poster-body");
  body.appendChild(el("div", "poster-title", item.title || "Untitled"));
  if (item.note) body.appendChild(el("div", "poster-note", item.note));

  const actions = el("div", "poster-actions");
  if (mode === "lobby") {
    const watchBtn = el("button", "btn-solid", "Watch");
    watchBtn.addEventListener("click", () => launchRoomFromLibrary(item));
    actions.appendChild(watchBtn);
  } else {
    const playBtn = el("button", "btn-solid", "Play");
    playBtn.addEventListener("click", async () => {
      try {
        await loadMediaLink(item.mediaUrl, item.title, resolvedPosterUrl(item));
      } catch (err) {
        showToast(err?.message || "Failed to load media.");
      }
    });
    const qBtn = el("button", "btn-outline", "+Q");
    qBtn.title = "Add to room queue";
    qBtn.addEventListener("click", async () => {
      try {
        await enqueueMediaLink(item.mediaUrl, item.title, resolvedPosterUrl(item));
      } catch (err) {
        showToast(err?.message || "Failed to enqueue.");
      }
    });
    actions.appendChild(playBtn);
    actions.appendChild(qBtn);
  }
  body.appendChild(actions);
  card.appendChild(body);
  return card;
}

function renderLobbyLibrary() {
  renderFilterChips("lobby-lib-filters", lobbyLibFilter, (cat) => {
    lobbyLibFilter = cat;
    renderLobbyLibrary();
  });
  const grid = $("lobby-library-grid");
  grid.replaceChildren();
  const filtered =
    lobbyLibFilter === "ALL" ? libraryItems : libraryItems.filter((i) => i.category === lobbyLibFilter);
  if (filtered.length === 0) {
    const empty = el("div", "console-card");
    empty.style.gridColumn = "1 / -1";
    empty.style.alignItems = "center";
    empty.style.textAlign = "center";
    empty.appendChild(el("div", "micro", "LIBRARY EMPTY"));
    empty.appendChild(
      el("p", "auth-desc", "Save your favorite movies, series, or YouTube links with cover posters. Launch a Watch Lab from any poster in one click.")
    );
    grid.appendChild(empty);
    return;
  }
  for (const item of filtered) {
    grid.appendChild(buildPosterCard(item, { mode: "lobby" }));
  }
}

function renderRoomLibrary() {
  renderFilterChips("room-lib-filters", roomLibFilter, (cat) => {
    roomLibFilter = cat;
    renderRoomLibrary();
  });
  const grid = $("room-library-grid");
  if (!grid) return;
  grid.replaceChildren();
  const filtered =
    roomLibFilter === "ALL" ? libraryItems : libraryItems.filter((i) => i.category === roomLibFilter);
  if (filtered.length === 0) {
    const empty = el("div", "micro", "NO SAVED TITLES · ADD MOVIES OR VIDEOS");
    empty.style.gridColumn = "1 / -1";
    empty.style.color = "var(--ink-muted)";
    empty.style.textAlign = "center";
    empty.style.padding = "24px 8px";
    grid.appendChild(empty);
    return;
  }
  for (const item of filtered) {
    grid.appendChild(buildPosterCard(item, { mode: "room" }));
  }
}

async function deleteLibraryItem(itemId) {
  if (!currentUser || !itemId) return;
  try {
    await deleteDoc(doc(db, "users", currentUser.uid, "library", itemId));
    showToast("Removed from library");
  } catch (err) {
    showToast(err?.message || "Unable to remove item.");
  }
}

async function launchRoomFromLibrary(item) {
  if (!currentUser) return;
  try {
    const poster = resolvedPosterUrl(item);
    const parsed = parseMediaUrl(item.mediaUrl, item.title);
    const code = await allocateRoomCode();
    await setDoc(doc(db, "rooms", code), {
      hostUid: currentUser.uid,
      title: (item.title || "Watch Lab").slice(0, 80),
      memberUids: [currentUser.uid],
      mediaUrl: parsed.normalizedUrl,
      mediaTitle: (item.title || parsed.suggestedTitle).slice(0, 120),
      mediaType: parsed.type,
      youtubeId: parsed.youtubeId,
      posterUrl: poster.slice(0, 1000),
      playing: false,
      positionMs: 0,
      playbackRate: 1.0,
      syncSeq: 1,
      stateUpdatedBy: currentUser.uid,
      stateUpdatedAt: serverTimestamp(),
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    await sendSystemMessage(code, `Created Watch Lab ${code}`);
    await sendSystemMessage(code, `Loaded ${item.title || parsed.suggestedTitle}`);
    await upsertUserProfile(code);
    enterRoom(code);
  } catch (err) {
    showToast(err?.message || "Could not launch lab from library.");
  }
}

// Add Library Modal
function updateLibPosterPreview() {
  const manual = safeHttpUrl($("lib-poster-input").value);
  const ytId = extractYoutubeId($("lib-url-input").value);
  const resolved = manual || (ytId ? `https://img.youtube.com/vi/${ytId}/hqdefault.jpg` : "");
  const img = $("lib-poster-preview");
  const placeholder = $("lib-poster-placeholder");
  if (resolved) {
    img.src = resolved;
    img.classList.remove("hidden");
    placeholder.classList.add("hidden");
  } else {
    img.classList.add("hidden");
    placeholder.classList.remove("hidden");
  }
}

function openLibraryModal() {
  showErrorBox("lib-error", "");
  $("lib-title-input").value = "";
  $("lib-url-input").value = "";
  $("lib-poster-input").value = "";
  $("lib-category-select").value = "MOVIE";
  $("lib-note-input").value = "";
  updateLibPosterPreview();
  $("library-modal").classList.remove("hidden");
}

$("open-add-library-btn").addEventListener("click", openLibraryModal);
$("lobby-lib-add-inline").addEventListener("click", openLibraryModal);
$("room-add-lib-btn").addEventListener("click", openLibraryModal);
$("lib-cancel-btn").addEventListener("click", () => $("library-modal").classList.add("hidden"));
$("lib-poster-input").addEventListener("input", updateLibPosterPreview);
$("lib-url-input").addEventListener("input", () => {
  const ytId = extractYoutubeId($("lib-url-input").value);
  if (ytId && !$("lib-poster-input").value.trim()) {
    $("lib-poster-input").value = `https://img.youtube.com/vi/${ytId}/hqdefault.jpg`;
  }
  updateLibPosterPreview();
});

$("lib-save-btn").addEventListener("click", async () => {
  if (!currentUser) return;
  showErrorBox("lib-error", "");
  try {
    const rawUrl = $("lib-url-input").value.trim();
    const rawTitle = $("lib-title-input").value.trim();
    const parsed = parseMediaUrl(rawUrl, rawTitle);
    const title = (rawTitle || parsed.suggestedTitle).slice(0, 120);
    const manualPoster = $("lib-poster-input").value.trim();
    let posterUrl = "";
    if (manualPoster) {
      const safeP = safeHttpUrl(manualPoster);
      if (!safeP) throw new Error("Poster URL must start with http:// or https://");
      posterUrl = safeP.slice(0, 1000);
    } else if (parsed.youtubeId) {
      posterUrl = `https://img.youtube.com/vi/${parsed.youtubeId}/hqdefault.jpg`;
    }
    const category = $("lib-category-select").value || "MOVIE";
    const note = $("lib-note-input").value.trim().slice(0, 200);

    await addDoc(collection(db, "users", currentUser.uid, "library"), {
      ownerUid: currentUser.uid,
      title,
      mediaUrl: parsed.normalizedUrl,
      posterUrl,
      mediaType: parsed.type,
      youtubeId: parsed.youtubeId,
      category,
      note,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    $("library-modal").classList.add("hidden");
    showToast(`Saved "${title}" to Library`);
  } catch (err) {
    showErrorBox("lib-error", err?.message || "Failed to save item.");
  }
});

// Lobby tab switching
document.querySelectorAll(".lobby-tab").forEach((btn) => {
  btn.addEventListener("click", () => {
    lobbyTab = btn.dataset.lobbyTab;
    document.querySelectorAll(".lobby-tab").forEach((b) => b.classList.toggle("active", b === btn));
    $("lobby-labs-pane").classList.toggle("hidden", lobbyTab !== "labs");
    $("lobby-library-pane").classList.toggle("hidden", lobbyTab !== "library");
    $("open-add-library-btn").classList.toggle("hidden", lobbyTab !== "library");
  });
});

// --- Lobby ---
function cleanupLobby() {
  if (unsubRooms) {
    unsubRooms();
    unsubRooms = null;
  }
}

function openLobby() {
  showView("lobby");
  cleanupLobby();
  renderLobbyLibrary();
  if (!currentUser) return;
  const q = query(collection(db, "rooms"), where("memberUids", "array-contains", currentUser.uid));
  unsubRooms = onSnapshot(
    q,
    (snap) => {
      const rooms = snap.docs
        .map((d) => ({ roomCode: d.id, ...d.data() }))
        .sort((a, b) => (b.updatedAt?.toMillis?.() || 0) - (a.updatedAt?.toMillis?.() || 0));
      renderRoomsGrid(rooms);
    },
    (err) => showErrorBox("lobby-error", err.message)
  );
}

function renderRoomsGrid(rooms) {
  $("rooms-count").textContent = String(rooms.length);
  const grid = $("rooms-grid");
  grid.replaceChildren();
  if (rooms.length === 0) {
    const empty = el("div", "console-card");
    empty.style.gridColumn = "1 / -1";
    empty.style.alignItems = "center";
    empty.style.textAlign = "center";
    empty.appendChild(el("div", "micro", "NO ACTIVE WATCH LABS"));
    empty.appendChild(
      el(
        "p",
        "auth-desc",
        "Click + New Lab to initialize a synchronized room, launch from your Library, or enter a 6-character code from Android."
      )
    );
    grid.appendChild(empty);
    return;
  }

  for (const room of rooms) {
    const card = el("article", "room-card");
    const posterUrl = resolvedPosterUrl(room);
    if (posterUrl) {
      const cover = el("div", "room-card-poster");
      const img = document.createElement("img");
      img.src = posterUrl;
      img.alt = room.mediaTitle || room.title;
      img.loading = "lazy";
      cover.appendChild(img);
      const overlay = el("div", "room-card-poster-overlay");
      const livePill = el("span", `sync-badge ${room.playing ? "emerald" : ""}`);
      livePill.appendChild(el("span", "dot"));
      livePill.appendChild(document.createTextNode(room.playing ? "Playing" : "Paused"));
      overlay.appendChild(livePill);
      cover.appendChild(overlay);
      card.appendChild(cover);
    }

    const body = el("div", "room-card-body");
    const top = el("div");
    top.style.display = "flex";
    top.style.justifyContent = "space-between";
    top.style.alignItems = "center";
    top.style.gap = "8px";
    top.appendChild(el("h3", "room-card-title", room.title || "Screening Room"));
    if (!posterUrl) {
      const livePill = el("span", `sync-badge ${room.playing ? "emerald" : ""}`);
      livePill.appendChild(el("span", "dot"));
      livePill.appendChild(document.createTextNode(room.playing ? "Playing" : "Paused"));
      top.appendChild(livePill);
    }
    body.appendChild(top);
    body.appendChild(el("p", "room-card-media", room.mediaTitle || "No video loaded"));
    const codeRow = el("div");
    codeRow.style.display = "flex";
    codeRow.style.justifyContent = "space-between";
    codeRow.style.alignItems = "center";
    const codeSpan = el("span", "meta-mono", room.roomCode);
    codeSpan.style.color = "var(--accent)";
    codeSpan.style.fontSize = "12.5px";
    codeSpan.style.fontWeight = "600";
    codeRow.appendChild(codeSpan);
    codeRow.appendChild(el("span", "sync-badge", room.mediaType === "NONE" ? "Empty" : room.mediaType));
    body.appendChild(codeRow);
    card.appendChild(body);

    const foot = el("div", "room-card-foot");
    const membersCount = Array.isArray(room.memberUids) ? room.memberUids.length : 1;
    foot.appendChild(el("span", "meta-label", `${membersCount} viewer${membersCount === 1 ? "" : "s"}`));
    foot.appendChild(el("span", "meta-label", room.hostUid === currentUser?.uid ? "Host" : "Guest"));
    card.appendChild(foot);

    card.addEventListener("click", () => enterRoom(room.roomCode));
    grid.appendChild(card);
  }
}

async function allocateRoomCode() {
  let code = generateRoomCode();
  for (let i = 0; i < 4; i++) {
    const check = await getDoc(doc(db, "rooms", code));
    if (!check.exists()) break;
    code = generateRoomCode();
  }
  return code;
}

$("join-code-input").addEventListener("input", (e) => {
  e.target.value = normalizeCode(e.target.value);
});
$("join-code-input").addEventListener("keydown", (e) => {
  if (e.key === "Enter") {
    e.preventDefault();
    $("join-room-btn").click();
  }
});

$("join-room-btn").addEventListener("click", () => {
  const code = normalizeCode($("join-code-input").value);
  if (code.length !== 6) {
    showErrorBox("lobby-error", "Enter a valid 6-character room code.");
    return;
  }
  joinAndOpenRoom(code);
});

$("open-create-btn").addEventListener("click", () => {
  showErrorBox("create-error", "");
  $("create-title-input").value = "";
  $("create-url-input").value = "";
  $("create-poster-input").value = "";
  $("create-modal").classList.remove("hidden");
});
$("create-cancel-btn").addEventListener("click", () => $("create-modal").classList.add("hidden"));

$("create-confirm-btn").addEventListener("click", async () => {
  if (!currentUser) return;
  showErrorBox("create-error", "");
  try {
    const title = ($("create-title-input").value.trim() || "Watch Lab Session").slice(0, 80);
    const rawUrl = $("create-url-input").value.trim();
    const rawPoster = $("create-poster-input").value.trim();
    const parsed = rawUrl ? parseMediaUrl(rawUrl) : null;
    const posterUrl = safeHttpUrl(rawPoster) || (parsed?.youtubeId ? `https://img.youtube.com/vi/${parsed.youtubeId}/hqdefault.jpg` : "");
    const code = await allocateRoomCode();

    await setDoc(doc(db, "rooms", code), {
      hostUid: currentUser.uid,
      title,
      memberUids: [currentUser.uid],
      mediaUrl: parsed ? parsed.normalizedUrl : "",
      mediaTitle: parsed ? parsed.suggestedTitle : "",
      mediaType: parsed ? parsed.type : "NONE",
      youtubeId: parsed ? parsed.youtubeId : "",
      posterUrl: posterUrl.slice(0, 1000),
      playing: false,
      positionMs: 0,
      playbackRate: 1.0,
      syncSeq: 1,
      stateUpdatedBy: currentUser.uid,
      stateUpdatedAt: serverTimestamp(),
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    await sendSystemMessage(code, `Created Watch Lab ${code}`);
    if (parsed) await sendSystemMessage(code, `Loaded ${parsed.suggestedTitle}`);
    await upsertUserProfile(code);
    $("create-modal").classList.add("hidden");
    enterRoom(code);
  } catch (err) {
    showErrorBox("create-error", err.message || "Unable to create watch lab.");
  }
});

async function joinAndOpenRoom(rawCode) {
  if (!currentUser) return;
  showErrorBox("lobby-error", "");
  const code = normalizeCode(rawCode);
  try {
    const ref = doc(db, "rooms", code);
    const snap = await getDoc(ref);
    if (!snap.exists()) {
      showErrorBox("lobby-error", `Room ${code} not found.`);
      openLobby();
      return;
    }
    const members = Array.isArray(snap.data().memberUids) ? snap.data().memberUids : [];
    if (!members.includes(currentUser.uid)) {
      if (members.length >= 20) {
        showErrorBox("lobby-error", `Room ${code} is full (max 20 observers).`);
        openLobby();
        return;
      }
      await updateDoc(ref, {
        memberUids: arrayUnion(currentUser.uid),
        updatedAt: serverTimestamp(),
      });
      await sendSystemMessage(code, `${displayName()} joined from desktop web`);
    }
    await upsertUserProfile(code);
    enterRoom(code);
  } catch (err) {
    showErrorBox("lobby-error", err.message || `Failed to join room ${code}.`);
    openLobby();
  }
}

// --- Room Entry / Exit ---
function enterRoom(roomCode) {
  cleanupLobby();
  teardownRoomListeners();
  activeRoomCode = roomCode;
  activeRoom = null;
  currentMessages = [];
  lastAppliedSeq = -1;
  loadedMediaKey = "";
  localPosMs = 0;
  localDurMs = 0;
  localDriftMs = 0;
  isNudgingRate = false;
  syncStatus = "STANDBY";
  fsChatVisible = true;
  fsHistoryMode = false;
  fsComposerOpen = false;
  fsHoveringChrome = false;
  fsSeenTimes.clear();
  $("messages-list")?.replaceChildren();
  $("fs-messages-list")?.replaceChildren();
  $("stage-pane").classList.remove("fs-chat-hidden", "fs-history-mode", "fs-hud-idle", "fs-composer-open");
  $("fs-quick-bar").classList.add("hidden");
  $("fs-chat-head").classList.add("hidden");
  $("fs-history-toggle-btn").textContent = "Live";
  $("fs-history-toggle-btn").classList.remove("active");

  history.replaceState(null, "", `?room=${roomCode}`);
  $("room-subtitle").textContent = roomCode;
  showView("room");
  renderRoomLibrary();
  upsertParticipant(false, false, false, false);

  // Room document listener
  roomUnsubs.push(
    onSnapshot(
      doc(db, "rooms", roomCode),
      (snap) => {
        if (!snap.exists()) {
          showToast("Watch lab no longer exists.");
          exitRoom().then(openLobby);
          return;
        }
        activeRoom = { roomCode: snap.id, ...snap.data() };
        recordServerAckIfSelfWrite(snap, activeRoom);
        $("room-title").textContent = activeRoom.title || "Watch Lab";
        $("fs-room-title").textContent = activeRoom.title || "Watch Lab";
        $("media-title-readout").textContent = activeRoom.mediaTitle || "Awaiting source...";
        $("rate-select").value = String(activeRoom.playbackRate || 1);
        handleRoomStateUpdate(activeRoom);
      },
      (err) => {
        showToast(err?.message || "Unable to sync room state.");
      }
    )
  );

  // Participants listener
  roomUnsubs.push(
    onSnapshot(
      collection(db, "rooms", roomCode, "participants"),
      (snap) => {
        currentParticipants = snap.docs
          .map((d) => ({ id: d.id, ...d.data() }))
          .sort((a, b) => Number(b.inVoice) - Number(a.inVoice));
        renderParticipants(currentParticipants);
        const voiceCount = currentParticipants.filter((p) => p.inVoice).length;
        $("voice-tab-btn").textContent = voiceCount > 0 ? `Voice (${voiceCount})` : "Voice";
        syncVoicePeers(currentParticipants);
      },
      (err) => {
        console.warn("Participants listener error:", err);
      }
    )
  );

  // Messages listener
  const msgQ = query(
    collection(db, "rooms", roomCode, "messages"),
    orderBy("createdAt", "asc"),
    limitToLast(150)
  );
  roomUnsubs.push(
    onSnapshot(
      msgQ,
      (snap) => {
        currentMessages = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
        renderMessages(currentMessages);
        renderFullscreenMessages(currentMessages);
      },
      (err) => {
        showToast(err?.message || "Unable to load chat messages.");
      }
    )
  );

  // Queue listener
  const queueQ = query(collection(db, "rooms", roomCode, "queue"), orderBy("createdAt", "asc"));
  roomUnsubs.push(
    onSnapshot(
      queueQ,
      (snap) => {
        const items = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
        $("queue-tab-btn").textContent = items.length > 0 ? `Queue (${items.length})` : "Queue";
        renderQueue(items);
      },
      (err) => {
        console.warn("Queue listener error:", err);
      }
    )
  );

  startTelemetryLoop();
}

function teardownRoomListeners() {
  for (const fn of roomUnsubs) fn();
  roomUnsubs = [];
  if (telemetryTimer) {
    clearInterval(telemetryTimer);
    telemetryTimer = null;
  }
  if (fsFadeTickTimer) {
    clearInterval(fsFadeTickTimer);
    fsFadeTickTimer = null;
  }
  clearTimeout(fsHudTimer);
  cancelVoiceNoteRecording();
  stopVoiceNotePlayback();
}

async function exitRoom() {
  if (isFullscreenActive) {
    await exitFullscreenMode();
  }
  if (voiceConnected) {
    await leaveVoice();
  }
  teardownRoomListeners();
  clearVoiceBlobCache();
  destroyPlayers();
  activeRoomCode = null;
  activeRoom = null;
  history.replaceState(null, "", location.pathname);
}

$("room-back-btn").addEventListener("click", async () => {
  await exitRoom();
  openLobby();
});

$("copy-code-btn").addEventListener("click", async () => {
  if (!activeRoomCode) return;
  try {
    await navigator.clipboard.writeText(activeRoomCode);
    showToast(`Copied room code ${activeRoomCode}`);
  } catch {
    showToast(`Room code: ${activeRoomCode}`);
  }
});

$("copy-link-btn").addEventListener("click", async () => {
  if (!activeRoomCode) return;
  const invite = `${location.origin}${location.pathname}?room=${activeRoomCode}`;
  try {
    await navigator.clipboard.writeText(invite);
    showToast("Copied invite link");
  } catch {
    showToast("Unable to copy invite link.");
  }
});

// --- Room Sidebar Tabs ---
document.querySelectorAll(".tab-btn").forEach((btn) => {
  btn.addEventListener("click", () => {
    const target = btn.dataset.tab;
    document.querySelectorAll(".tab-btn").forEach((b) => b.classList.toggle("active", b === btn));
    $("tab-chat").classList.toggle("hidden", target !== "chat");
    $("tab-voice").classList.toggle("hidden", target !== "voice");
    $("tab-queue").classList.toggle("hidden", target !== "queue");
    $("tab-library").classList.toggle("hidden", target !== "library");
  });
});

// --- Fullscreen Mode: True 2.2s Auto-Hide, Broadcast Chat & Custom EN/AR Keyboard ---
const FS_IDLE_HIDE_MS = 2200;
const QUICK_REACTIONS = ["🔥", "😂", "🤯", "❤️", "👏", "Pause?", "10/10", "Wait up"];

function isFsChromePinned() {
  return (
    fsComposerOpen ||
    isRecordingVoiceNote ||
    document.activeElement === $("fs-chat-input")
  );
}

function scheduleFsHudHide() {
  clearTimeout(fsHudTimer);
  const pane = $("stage-pane");
  if (!pane || !isFullscreenActive || isFsChromePinned()) return;
  fsHudTimer = setTimeout(() => {
    if (isFullscreenActive && !isFsChromePinned()) {
      fsHoveringChrome = false;
      pane.classList.add("fs-hud-idle");
    }
  }, FS_IDLE_HIDE_MS);
}

function bumpFsHudActivity() {
  const pane = $("stage-pane");
  if (!pane || !isFullscreenActive) return;
  pane.classList.remove("fs-hud-idle");
  scheduleFsHudHide();
}

function updateFsDockHeight() {
  const pane = $("stage-pane");
  const bar = $("fs-quick-bar");
  if (!pane || !bar) return;
  if (!fsComposerOpen || bar.classList.contains("hidden")) {
    pane.style.setProperty("--fs-dock-height", "0px");
    return;
  }
  requestAnimationFrame(() => {
    pane.style.setProperty("--fs-dock-height", `${bar.offsetHeight || 260}px`);
  });
}

function openFsComposer(showKb = fsKbVisible) {
  const pane = $("stage-pane");
  fsComposerOpen = true;
  fsKbVisible = showKb;
  pane.classList.add("fs-composer-open");
  pane.classList.remove("fs-hud-idle");
  $("fs-quick-bar").classList.remove("hidden");
  $("fs-custom-keyboard").classList.toggle("hidden", !fsKbVisible);
  $("fs-kb-toggle-btn").classList.toggle("active", fsKbVisible);
  clearTimeout(fsHudTimer);
  renderCustomKeyboard();
  updateFsDockHeight();
  const input = $("fs-chat-input");
  input.setAttribute("dir", "auto");
  if (!showKb) {
    setTimeout(() => input.focus(), 30);
  }
}

function closeFsComposer() {
  const pane = $("stage-pane");
  fsComposerOpen = false;
  if (pane) pane.classList.remove("fs-composer-open");
  $("fs-quick-bar")?.classList.add("hidden");
  $("fs-sticker-strip")?.classList.add("hidden");
  $("fs-sticker-btn")?.classList.remove("active");
  if (document.activeElement === $("fs-chat-input")) {
    $("fs-chat-input").blur();
  }
  updateFsDockHeight();
  scheduleFsHudHide();
}

function setFsKbVisible(visible) {
  fsKbVisible = visible;
  $("fs-custom-keyboard").classList.toggle("hidden", !visible);
  $("fs-kb-toggle-btn").classList.toggle("active", visible);
  if (visible) renderCustomKeyboard();
  updateFsDockHeight();
  bumpFsHudActivity();
}

function insertTextIntoFsInput(text) {
  const input = $("fs-chat-input");
  const start = input.selectionStart ?? input.value.length;
  const end = input.selectionEnd ?? input.value.length;
  const next = input.value.slice(0, start) + text + input.value.slice(end);
  if (next.length > 500) return;
  input.value = next;
  const caret = start + text.length;
  try {
    input.setSelectionRange(caret, caret);
  } catch {}
  syncComposerButtons(true);
  bumpFsHudActivity();
}

function backspaceFsInput() {
  const input = $("fs-chat-input");
  const start = input.selectionStart ?? input.value.length;
  const end = input.selectionEnd ?? input.value.length;
  if (start !== end) {
    input.value = input.value.slice(0, start) + input.value.slice(end);
    try {
      input.setSelectionRange(start, start);
    } catch {}
  } else if (start > 0) {
    input.value = input.value.slice(0, start - 1) + input.value.slice(start);
    try {
      input.setSelectionRange(start - 1, start - 1);
    } catch {}
  }
  syncComposerButtons(true);
  bumpFsHudActivity();
}

function makeKbKey(label, extraClass, onPress) {
  const btn = el("button", `kb-key ${extraClass || ""}`, label);
  btn.type = "button";
  btn.setAttribute("tabindex", "-1");
  btn.addEventListener("pointerdown", (e) => {
    e.preventDefault();
    onPress();
  });
  return btn;
}

function renderCustomKeyboard() {
  const host = $("fs-custom-keyboard");
  if (!host) return;
  host.replaceChildren();

  const enRows = [
    ["q", "w", "e", "r", "t", "y", "u", "i", "o", "p"],
    ["a", "s", "d", "f", "g", "h", "j", "k", "l"],
    ["z", "x", "c", "v", "b", "n", "m"],
  ];
  const arRows = [
    ["ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "د"],
    ["ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"],
    ["ئ", "ء", "ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ"],
  ];
  const numRows = [
    ["1", "2", "3", "4", "5", "6", "7", "8", "9", "0"],
    ["-", "/", ":", ";", "(", ")", "$", "&", "@", "\""],
    [".", ",", "?", "!", "'", "[", "]", "{", "}"],
  ];

  const activeRows = fsKbLang === "ar" ? arRows : fsKbLang === "num" ? numRows : enRows;

  activeRows.forEach((chars, rowIdx) => {
    const row = el("div", "kb-row");
    if (fsKbLang === "en" && rowIdx === 2) {
      row.appendChild(
        makeKbKey("⇧", `kb-fn ${fsKbShift ? "active" : ""}`, () => {
          fsKbShift = !fsKbShift;
          renderCustomKeyboard();
        })
      );
    }
    chars.forEach((ch) => {
      const out = fsKbLang === "en" && fsKbShift ? ch.toUpperCase() : ch;
      row.appendChild(
        makeKbKey(out, "", () => {
          insertTextIntoFsInput(out);
          if (fsKbLang === "en" && fsKbShift) {
            fsKbShift = false;
            renderCustomKeyboard();
          }
        })
      );
    });
    if (rowIdx === 2) {
      row.appendChild(makeKbKey("⌫", "kb-fn", backspaceFsInput));
    }
    host.appendChild(row);
  });

  // Bottom utility row: language switch, space, clear, send
  const bottom = el("div", "kb-row");
  if (fsKbLang === "en") {
    bottom.appendChild(makeKbKey("AR", "kb-fn", () => { fsKbLang = "ar"; renderCustomKeyboard(); }));
    bottom.appendChild(makeKbKey("123", "kb-fn", () => { fsKbLang = "num"; renderCustomKeyboard(); }));
  } else if (fsKbLang === "ar") {
    bottom.appendChild(makeKbKey("EN", "kb-fn", () => { fsKbLang = "en"; renderCustomKeyboard(); }));
    bottom.appendChild(makeKbKey("123", "kb-fn", () => { fsKbLang = "num"; renderCustomKeyboard(); }));
  } else {
    bottom.appendChild(makeKbKey("EN", "kb-fn", () => { fsKbLang = "en"; renderCustomKeyboard(); }));
    bottom.appendChild(makeKbKey("AR", "kb-fn", () => { fsKbLang = "ar"; renderCustomKeyboard(); }));
  }
  bottom.appendChild(
    makeKbKey(fsKbLang === "ar" ? "مسافة" : "Space", "kb-space", () => insertTextIntoFsInput(" "))
  );
  bottom.appendChild(
    makeKbKey("Clear", "kb-fn", () => {
      $("fs-chat-input").value = "";
      syncComposerButtons(true);
    })
  );
  bottom.appendChild(
    makeKbKey(fsKbLang === "ar" ? "إرسال" : "Send", "kb-send", () => sendChat(true))
  );
  host.appendChild(bottom);
  updateFsDockHeight();
}

function renderQuickReactions() {
  const host = $("fs-quick-reactions");
  if (!host) return;
  host.replaceChildren();
  for (const label of QUICK_REACTIONS) {
    const chip = el("button", "quick-chip", label);
    chip.type = "button";
    chip.addEventListener("click", async () => {
      if (!activeRoomCode || !currentUser || isSendingReaction) return;
      isSendingReaction = true;
      try {
        await addDoc(collection(db, "rooms", activeRoomCode, "messages"), {
          senderUid: currentUser.uid,
          senderName: displayName(),
          senderPhotoUrl: photoUrl(),
          text: label,
          kind: "CHAT",
          hasTimestamp: false,
          videoPositionMs: 0,
          createdAt: serverTimestamp(),
        });
      } catch (err) {
        showToast(err?.message || "Failed to send reaction.");
      } finally {
        isSendingReaction = false;
      }
      bumpFsHudActivity();
    });
    host.appendChild(chip);
  }
}
renderQuickReactions();

function setFsHistoryMode(enabled) {
  fsHistoryMode = enabled;
  $("stage-pane").classList.toggle("fs-history-mode", enabled);
  $("fs-chat-head").classList.toggle("hidden", !enabled);
  $("fs-history-toggle-btn").textContent = enabled ? "All" : "Live";
  $("fs-history-toggle-btn").classList.toggle("active", enabled);
  bumpFsHudActivity();
  renderFullscreenMessages(currentMessages);
}

function startFsFadeTicker() {
  if (fsFadeTickTimer) clearInterval(fsFadeTickTimer);
  fsFadeTickTimer = setInterval(() => {
    if (isFullscreenActive && fsChatVisible && !fsHistoryMode) {
      renderFullscreenMessages(currentMessages);
    }
  }, 900);
}

async function enterFullscreenMode() {
  const pane = $("stage-pane");
  pane.classList.add("is-fullscreen");
  isFullscreenActive = true;
  closeFsComposer();
  if (pane.requestFullscreen) {
    try {
      await pane.requestFullscreen();
    } catch {
      // Fallback CSS fullscreen already applied
    }
  }
  startFsFadeTicker();
  bumpFsHudActivity();
  renderFullscreenMessages(currentMessages);
}

async function exitFullscreenMode() {
  closeFsComposer();
  const pane = $("stage-pane");
  pane.classList.remove("is-fullscreen", "fs-hud-idle", "fs-composer-open");
  isFullscreenActive = false;
  fsHoveringChrome = false;
  clearTimeout(fsHudTimer);
  if (fsFadeTickTimer) {
    clearInterval(fsFadeTickTimer);
    fsFadeTickTimer = null;
  }
  if (document.fullscreenElement) {
    try {
      await document.exitFullscreen();
    } catch {}
  }
}

$("stage-pane").addEventListener("pointermove", bumpFsHudActivity);
$("stage-pane").addEventListener("pointerdown", bumpFsHudActivity);

const stageHitLayer = $("stage-hit-layer");
if (stageHitLayer) {
  stageHitLayer.addEventListener("pointermove", bumpFsHudActivity);
  stageHitLayer.addEventListener("click", (e) => {
    e.stopPropagation();
    bumpFsHudActivity();
    if (fsComposerOpen) {
      closeFsComposer();
      return;
    }
    clearTimeout(stageClickTimer);
    stageClickTimer = setTimeout(() => {
      togglePlayPause();
    }, 210);
  });
  stageHitLayer.addEventListener("dblclick", (e) => {
    e.stopPropagation();
    clearTimeout(stageClickTimer);
    if (isFullscreenActive) exitFullscreenMode();
    else enterFullscreenMode();
  });
}

// Never pin controls forever on hover (breaks touch devices & iframe focus transitions).
// Instead, moving over chrome refreshes the idle timer, and clicking a button blurs it cleanly.
["fs-hud-top", "fs-hud-bottom", "fs-wake-dock", "fs-quick-bar"].forEach((id) => {
  const node = $(id);
  if (!node) return;
  node.addEventListener("pointermove", (e) => {
    if (e.pointerType === "mouse") bumpFsHudActivity();
  });
  node.addEventListener("pointerleave", (e) => {
    if (e.pointerType === "mouse") {
      fsHoveringChrome = false;
      scheduleFsHudHide();
    }
  });
  node.addEventListener("click", (e) => {
    const btn = e.target?.closest?.("button");
    if (btn && btn !== $("fs-chat-input")) {
      setTimeout(() => {
        try {
          btn.blur();
        } catch {}
      }, 0);
    }
    fsHoveringChrome = false;
    scheduleFsHudHide();
  });
});

// When focus moves into the cross-origin YouTube iframe or another window, hide chrome after idle timeout.
window.addEventListener("blur", () => {
  if (isFullscreenActive && !isFsChromePinned()) {
    fsHoveringChrome = false;
    scheduleFsHudHide();
  }
});

document.addEventListener("mouseleave", () => {
  if (isFullscreenActive && !isFsChromePinned()) {
    fsHoveringChrome = false;
    scheduleFsHudHide();
  }
});

function handleFullscreenChange() {
  const fsEl = document.fullscreenElement || document.webkitFullscreenElement;
  const active = Boolean(fsEl);
  isFullscreenActive = active;
  $("stage-pane").classList.toggle("is-fullscreen", active);
  if (active) {
    startFsFadeTicker();
    bumpFsHudActivity();
    renderFullscreenMessages(currentMessages);
  } else {
    closeFsComposer();
    fsHoveringChrome = false;
    clearTimeout(fsHudTimer);
    if (fsFadeTickTimer) {
      clearInterval(fsFadeTickTimer);
      fsFadeTickTimer = null;
    }
    $("stage-pane").classList.remove("fs-hud-idle", "fs-composer-open");
  }
}

document.addEventListener("fullscreenchange", handleFullscreenChange);
document.addEventListener("webkitfullscreenchange", handleFullscreenChange);

document.addEventListener("keydown", (e) => {
  const tag = (document.activeElement?.tagName || "").toLowerCase();
  const typing = tag === "input" || tag === "textarea" || tag === "select";

  if (e.key === "Escape") {
    if (fsComposerOpen) {
      e.preventDefault();
      closeFsComposer();
      return;
    }
    if (isFullscreenActive && !document.fullscreenElement) {
      exitFullscreenMode();
    }
    return;
  }

  if (typing || $("room-view").classList.contains("hidden")) return;

  if (e.key === "f" || e.key === "F") {
    e.preventDefault();
    if (isFullscreenActive) exitFullscreenMode();
    else enterFullscreenMode();
  } else if (e.key === "m" || e.key === "M") {
    e.preventDefault();
    toggleMediaMute();
  } else if (e.key === "ArrowLeft") {
    e.preventDefault();
    seekRelative(-10000);
    bumpFsHudActivity();
  } else if (e.key === "ArrowRight") {
    e.preventDefault();
    seekRelative(10000);
    bumpFsHudActivity();
  } else if (isFullscreenActive && (e.key === "k" || e.key === "K" || e.key === "Enter")) {
    e.preventDefault();
    openFsComposer(true);
  } else if (isFullscreenActive && (e.key === "c" || e.key === "C")) {
    e.preventDefault();
    setFsChatVisible(!fsChatVisible);
  } else if (isFullscreenActive && (e.key === "h" || e.key === "H")) {
    e.preventDefault();
    setFsHistoryMode(!fsHistoryMode);
  } else if (e.key === " ") {
    e.preventDefault();
    togglePlayPause();
    bumpFsHudActivity();
  }
});

$("fullscreen-btn").addEventListener("click", () => {
  if (isFullscreenActive) exitFullscreenMode();
  else enterFullscreenMode();
});
$("fs-exit-btn").addEventListener("click", exitFullscreenMode);
$("fs-open-composer-btn").addEventListener("click", () => openFsComposer(true));
$("fs-quick-mic-btn").addEventListener("click", () => {
  openFsComposer(false);
  startVoiceNoteRecording();
});
$("fs-close-composer-btn").addEventListener("click", closeFsComposer);
$("fs-kb-toggle-btn").addEventListener("click", () => setFsKbVisible(!fsKbVisible));

function setFsChatVisible(visible) {
  fsChatVisible = visible;
  $("stage-pane").classList.toggle("fs-chat-hidden", !visible);
  $("fs-chat-toggle-btn").classList.toggle("active", visible);
  bumpFsHudActivity();
}
$("fs-chat-toggle-btn").addEventListener("click", () => setFsChatVisible(!fsChatVisible));
$("fs-history-toggle-btn").addEventListener("click", () => setFsHistoryMode(!fsHistoryMode));
$("fs-chat-hide-btn").addEventListener("click", () => setFsHistoryMode(false));

// --- Video Engine (YouTube IFrame + Native Video / HLS.js) ---
if (window.YT?.Player) {
  ytApiReady = true;
}
window.onYouTubeIframeAPIReady = () => {
  ytApiReady = true;
  if (activeRoom && activeRoom.mediaType === "YOUTUBE" && activeRoom.youtubeId) {
    ensureMediaLoaded(activeRoom);
  }
};

function destroyPlayers() {
  loadedMediaKey = "";
  if (hlsInstance) {
    hlsInstance.destroy();
    hlsInstance = null;
  }
  const vid = $("native-video");
  vid.pause();
  vid.removeAttribute("src");
  vid.load();
  vid.classList.add("hidden");

  if (ytPlayer) {
    try {
      ytPlayer.destroy();
    } catch {}
    ytPlayer = null;
  }
  $("yt-player-host").replaceChildren();
  $("yt-player-host").classList.add("hidden");
  $("stage-hit-layer")?.classList.add("hidden");
  $("stage-pause-overlay")?.classList.add("hidden");
  $("stage-pane")?.classList.remove("is-yt-paused");
  $("quality-select")?.classList.add("hidden");
  clearTimeout(ytOverlayHideTimer);
  $("empty-stage").classList.remove("hidden");
}

let ytOverlayHideTimer = null;
let ytCleanCropEnabled = false;
let nativeFitCoverEnabled = false;
let ytDesiredQuality = "default";

function updatePauseOverlayUi(show, titleOverride) {
  const overlay = $("stage-pause-overlay");
  const pane = $("stage-pane");
  if (!overlay || !pane) return;
  if (show) {
    clearTimeout(ytOverlayHideTimer);
    pane.classList.add("is-yt-paused");
    overlay.classList.remove("hidden");
    const titleEl = $("stage-pause-title");
    const subEl = $("stage-pause-sub");
    if (titleEl) titleEl.textContent = titleOverride || activeRoom?.mediaTitle || "Paused";
    if (subEl) subEl.textContent = "Click to play in sync";
  } else {
    overlay.classList.add("hidden");
    clearTimeout(ytOverlayHideTimer);
    ytOverlayHideTimer = setTimeout(() => {
      if (localPlaying) pane.classList.remove("is-yt-paused");
    }, 260);
  }
}

function applyPreferredYtQuality() {
  if (!ytPlayer) return;
  try {
    if (ytDesiredQuality === "default") {
      ytPlayer.setPlaybackQualityRange?.("default");
    } else {
      ytPlayer.setPlaybackQualityRange?.(ytDesiredQuality);
      ytPlayer.setPlaybackQuality?.(ytDesiredQuality);
    }
  } catch {}
}

function applyFitModeUi() {
  const pane = $("stage-pane");
  const vid = $("native-video");
  const btn = $("fit-mode-btn");
  const isYt = activeRoom?.mediaType === "YOUTUBE";
  pane?.classList.toggle("is-yt-clean-crop", Boolean(isYt && ytCleanCropEnabled));
  vid?.classList.toggle("video-fit-cover", Boolean(!isYt && nativeFitCoverEnabled));
  if (btn) {
    const active = isYt ? ytCleanCropEnabled : nativeFitCoverEnabled;
    btn.textContent = active ? "Crop" : "Fit";
    btn.classList.toggle("active-accent", active);
  }
}

function ensureMediaLoaded(room) {
  const type = room.mediaType || "NONE";
  if (type === "NONE") {
    destroyPlayers();
    return;
  }

  const key = type === "YOUTUBE" ? `YT:${room.youtubeId}` : `${type}:${room.mediaUrl}`;
  if (key === loadedMediaKey) return;
  loadedMediaKey = key;
  $("empty-stage").classList.add("hidden");
  $("stage-hit-layer")?.classList.remove("hidden");

  if (type === "YOUTUBE" && room.youtubeId) {
    if (hlsInstance) {
      hlsInstance.destroy();
      hlsInstance = null;
    }
    const vid = $("native-video");
    vid.pause();
    vid.classList.add("hidden");

    const host = $("yt-player-host");
    host.classList.remove("hidden");
    $("quality-select")?.classList.remove("hidden");
    applyFitModeUi();
    updatePauseOverlayUi(true, room.mediaTitle || "Ready to play");
    host.replaceChildren();
    const mount = el("div");
    mount.id = "yt-inner-frame";
    host.appendChild(mount);

    if (ytApiReady && window.YT?.Player) {
      suppressEventsUntilMs = Date.now() + 2000;
      ytPlayer = new window.YT.Player("yt-inner-frame", {
        host: "https://www.youtube-nocookie.com",
        videoId: room.youtubeId,
        playerVars: {
          autoplay: 0,
          controls: 0,
          playsinline: 1,
          rel: 0,
          modestbranding: 1,
          fs: 0,
          iv_load_policy: 3,
          disablekb: 1,
          cc_load_policy: 0,
          enablejsapi: 1,
          origin: location.origin,
        },
        events: {
          onReady: () => {
            applyMediaVolume();
            applyPreferredYtQuality();
            if (activeRoom) {
              applyTargetState(activeRoom);
              updatePauseOverlayUi(!activeRoom.playing, activeRoom.mediaTitle);
            }
          },
          onStateChange: (ev) => {
            // Suppress YouTube's forced title/More-videos overlay while paused, ended, cued, or unstarted
            if (ev.data === 1) {
              applyPreferredYtQuality();
              updatePauseOverlayUi(false);
            } else if (ev.data === 0 || ev.data === 2 || ev.data === 5 || ev.data === -1) {
              updatePauseOverlayUi(true, activeRoom?.mediaTitle);
            }
            if (Date.now() < suppressEventsUntilMs || !activeRoom || !syncLockEnabled) return;
            if (ev.data === 1 || ev.data === 2) {
              const playing = ev.data === 1;
              const posMs = Math.round((ytPlayer.getCurrentTime?.() || 0) * 1000);
              const rate = Number(activeRoom.playbackRate) || 1.0;
              pushPlaybackState(playing, posMs, rate);
            }
          },
          onError: (ev) => {
            const messages = {
              2: "Invalid YouTube video ID.",
              5: "HTML5 playback error for this video.",
              100: "YouTube video not found or private.",
              101: "Video owner disabled embedded playback.",
              150: "Video owner disabled embedded playback.",
            };
            showToast(messages[ev?.data] || `YouTube playback error (${ev?.data}).`);
          },
        },
      });
    } else {
      loadedMediaKey = "";
    }
  } else if (room.mediaUrl) {
    if (ytPlayer) {
      try {
        ytPlayer.destroy();
      } catch {}
      ytPlayer = null;
    }
    $("yt-player-host").classList.add("hidden");
    $("stage-pause-overlay")?.classList.add("hidden");
    $("stage-pane")?.classList.remove("is-yt-paused", "is-yt-clean-crop");
    $("quality-select")?.classList.add("hidden");
    applyFitModeUi();

    const safeUrl = safeHttpUrl(room.mediaUrl);
    if (!safeUrl) {
      loadedMediaKey = "";
      showToast("Unsupported or invalid media URL.");
      return;
    }

    const vid = $("native-video");
    vid.classList.remove("hidden");
    if (hlsInstance) {
      hlsInstance.destroy();
      hlsInstance = null;
    }
    suppressEventsUntilMs = Date.now() + 1800;

    if (type === "HLS" && window.Hls?.isSupported()) {
      hlsInstance = new window.Hls();
      hlsInstance.on(window.Hls.Events.ERROR, (_event, data) => {
        if (!data?.fatal) return;
        if (data.type === window.Hls.ErrorTypes.NETWORK_ERROR) {
          showToast("HLS network error (CORS, offline, or expired link). Retrying...");
          try {
            hlsInstance.startLoad();
          } catch {}
        } else if (data.type === window.Hls.ErrorTypes.MEDIA_ERROR) {
          showToast("HLS media decoding error. Recovering...");
          try {
            hlsInstance.recoverMediaError();
          } catch {}
        } else {
          showToast("Unable to play this HLS stream.");
          hlsInstance.destroy();
          hlsInstance = null;
        }
      });
      hlsInstance.loadSource(safeUrl);
      hlsInstance.attachMedia(vid);
    } else {
      vid.src = safeUrl;
    }
    vid.onloadedmetadata = () => {
      applyMediaVolume();
      if (activeRoom) applyTargetState(activeRoom);
    };
  }
}

const nativeVideo = $("native-video");
nativeVideo.addEventListener("error", () => {
  const err = nativeVideo.error;
  if (!err || !activeRoom || activeRoom.mediaType === "NONE") return;
  const reasons = {
    1: "Playback aborted.",
    2: "Network error while streaming video (check connection or CORS).",
    3: "Video decoding failed (unsupported codec).",
    4: "Stream format not supported, link expired, or blocked by CORS.",
  };
  showToast(reasons[err.code] || "Unable to play this video link.");
});
nativeVideo.addEventListener("play", () => {
  if (Date.now() < suppressEventsUntilMs || !activeRoom || !syncLockEnabled) return;
  pushPlaybackState(true, Math.round(nativeVideo.currentTime * 1000), Number(activeRoom.playbackRate) || 1);
});
nativeVideo.addEventListener("pause", () => {
  if (Date.now() < suppressEventsUntilMs || !activeRoom || !syncLockEnabled) return;
  pushPlaybackState(false, Math.round(nativeVideo.currentTime * 1000), Number(activeRoom.playbackRate) || 1);
});
nativeVideo.addEventListener("seeked", () => {
  if (Date.now() < suppressEventsUntilMs || !activeRoom || !syncLockEnabled) return;
  pushPlaybackState(!nativeVideo.paused, Math.round(nativeVideo.currentTime * 1000), Number(activeRoom.playbackRate) || 1);
});

function setLocalPlaybackRate(rate) {
  if (activeRoom?.mediaType === "YOUTUBE" && ytPlayer?.setPlaybackRate) {
    try {
      ytPlayer.setPlaybackRate(rate);
    } catch {}
  } else if (!$("native-video").classList.contains("hidden")) {
    $("native-video").playbackRate = rate;
  }
}

function handleRoomStateUpdate(room) {
  ensureMediaLoaded(room);
  if (room.mediaType === "NONE") {
    syncStatus = "STANDBY";
    localDriftMs = 0;
    isNudgingRate = false;
    updateTelemetryUi();
    return;
  }
  if (!syncLockEnabled) {
    syncStatus = "DECOUPLED";
    isNudgingRate = false;
    updateTelemetryUi();
    return;
  }
  const seq = Number(room.syncSeq) || 0;
  const isInitial = lastAppliedSeq < 0;
  const fromPeer = room.stateUpdatedBy !== currentUser?.uid;
  if (isInitial || (seq > lastAppliedSeq && fromPeer)) {
    lastAppliedSeq = seq;
    applyTargetState(room);
  } else if (seq > lastAppliedSeq) {
    lastAppliedSeq = seq;
  }
}

function applyTargetState(room) {
  const targetMs = expectedRoomPositionMs(room);
  const targetSec = targetMs / 1000;
  const rate = Math.max(0.25, Math.min(4.0, Number(room.playbackRate) || 1.0));
  suppressEventsUntilMs = Date.now() + 1800;
  isNudgingRate = false;
  syncStatus = "SYNCING";

  if (room.mediaType === "YOUTUBE" && ytPlayer?.seekTo) {
    ytPlayer.setPlaybackRate?.(rate);
    const cur = ytPlayer.getCurrentTime?.() || 0;
    if (Math.abs(cur - targetSec) > 0.65) ytPlayer.seekTo(targetSec, true);
    if (room.playing) ytPlayer.playVideo?.();
    else ytPlayer.pauseVideo?.();
  } else if (room.mediaType !== "NONE") {
    const vid = $("native-video");
    vid.playbackRate = rate;
    if (Math.abs((vid.currentTime || 0) - targetSec) > 0.65) {
      try {
        vid.currentTime = targetSec;
      } catch {}
    }
    if (room.playing) vid.play().catch(() => {});
    else vid.pause();
  }
  updateTelemetryUi();
}

async function pushPlaybackState(playing, positionMs, rate) {
  if (!activeRoomCode || !activeRoom || !currentUser) return;
  const prevSeq = lastAppliedSeq;
  const nextSeq = Math.floor(Number(activeRoom.syncSeq) || 0) + 1;
  lastAppliedSeq = nextSeq;
  const sendStartMs = Date.now();
  try {
    await updateDoc(doc(db, "rooms", activeRoomCode), {
      playing: Boolean(playing),
      positionMs: Math.max(0, Math.min(86400000, Math.round(positionMs || 0))),
      playbackRate: Math.max(0.25, Math.min(4.0, Number(rate) || 1.0)),
      syncSeq: Math.min(100000000, nextSeq),
      stateUpdatedBy: currentUser.uid,
      stateUpdatedAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    const ackMs = Date.now();
    pendingWriteRttMs = ackMs - sendStartMs;
    pendingWriteMidpointMs = Math.round((sendStartMs + ackMs) / 2);
  } catch (err) {
    if (lastAppliedSeq === nextSeq) lastAppliedSeq = prevSeq;
    console.warn("Playback sync write failed:", err);
  }
}

// Transport controls (-10s, Play/Pause, +10s)
function togglePlayPause() {
  if (!activeRoom || activeRoom.mediaType === "NONE") return;
  const targetPlaying = !localPlaying;
  suppressEventsUntilMs = Date.now() + 1200;
  if (activeRoom.mediaType === "YOUTUBE" && ytPlayer) {
    if (targetPlaying) ytPlayer.playVideo?.();
    else ytPlayer.pauseVideo?.();
  } else {
    const vid = $("native-video");
    if (targetPlaying) vid.play().catch(() => {});
    else vid.pause();
  }
  localPlaying = targetPlaying;
  if (activeRoom.mediaType === "YOUTUBE") {
    updatePauseOverlayUi(!targetPlaying, activeRoom.mediaTitle);
  }
  if (syncLockEnabled) {
    pushPlaybackState(targetPlaying, localPosMs, Number(activeRoom.playbackRate) || 1.0);
  }
  updateTelemetryUi();
}

function seekRelative(deltaMs) {
  if (!activeRoom || activeRoom.mediaType === "NONE") return;
  const maxPos = localDurMs > 0 ? localDurMs : 86400000;
  const targetMs = Math.max(0, Math.min(maxPos, localPosMs + deltaMs));
  suppressEventsUntilMs = Date.now() + 1200;
  if (activeRoom.mediaType === "YOUTUBE" && ytPlayer?.seekTo) {
    ytPlayer.seekTo(targetMs / 1000, true);
  } else {
    try {
      $("native-video").currentTime = targetMs / 1000;
    } catch {}
  }
  localPosMs = targetMs;
  if (syncLockEnabled) {
    pushPlaybackState(localPlaying, targetMs, Number(activeRoom.playbackRate) || 1.0);
  }
  updateTelemetryUi();
}

function applyMediaVolume() {
  const vol = Math.max(0, Math.min(100, Math.round(mediaVolume)));
  const iconSvg = mediaMuted || vol === 0 ? SVG_ICONS.volMute : vol < 50 ? SVG_ICONS.volLow : SVG_ICONS.volHigh;
  setBtnSvg($("mute-media-btn"), iconSvg);
  setBtnSvg($("fs-mute-btn"), iconSvg);
  const inlineVol = $("inline-vol-slider");
  const fsVol = $("fs-vol-slider");
  if (inlineVol) {
    inlineVol.value = String(mediaMuted ? 0 : vol);
    setSliderPct(inlineVol);
  }
  if (fsVol) {
    fsVol.value = String(mediaMuted ? 0 : vol);
    setSliderPct(fsVol);
  }

  const vid = $("native-video");
  if (vid) {
    vid.volume = vol / 100;
    vid.muted = mediaMuted || vol === 0;
  }
  if (ytPlayer) {
    try {
      if (mediaMuted || vol === 0) ytPlayer.mute?.();
      else {
        ytPlayer.unMute?.();
        ytPlayer.setVolume?.(vol);
      }
    } catch {}
  }
}

function seekToPositionMs(targetMs) {
  if (!activeRoom || activeRoom.mediaType === "NONE") return;
  const maxPos = localDurMs > 0 ? localDurMs : 86400000;
  const clamped = Math.max(0, Math.min(maxPos, Math.round(targetMs)));
  suppressEventsUntilMs = Date.now() + 1200;
  if (activeRoom.mediaType === "YOUTUBE" && ytPlayer?.seekTo) {
    ytPlayer.seekTo(clamped / 1000, true);
  } else {
    try {
      $("native-video").currentTime = clamped / 1000;
    } catch {}
  }
  localPosMs = clamped;
  if (syncLockEnabled) {
    pushPlaybackState(localPlaying, clamped, Number(activeRoom.playbackRate) || 1.0);
  }
  updateTelemetryUi();
}

function wireSeekSlider(id, setDragging) {
  const slider = $(id);
  if (!slider) return;
  slider.addEventListener("pointerdown", () => {
    setDragging(true);
    bumpFsHudActivity();
  });
  setSliderPct(slider);
  slider.addEventListener("input", () => {
    setSliderPct(slider);
    if (localDurMs > 0) {
      const previewMs = Math.round((Number(slider.value) / 1000) * localDurMs);
      if ($("fs-time-cur")) $("fs-time-cur").textContent = formatTimecode(previewMs);
      $("timecode-readout").textContent = `${formatTimecode(previewMs, true)} / ${formatTimecode(localDurMs)}`;
    }
    bumpFsHudActivity();
  });
  slider.addEventListener("change", () => {
    setDragging(false);
    if (localDurMs > 0) {
      seekToPositionMs((Number(slider.value) / 1000) * localDurMs);
    }
    bumpFsHudActivity();
  });
  slider.addEventListener("pointerup", () => setDragging(false));
  slider.addEventListener("pointercancel", () => setDragging(false));
}
wireSeekSlider("inline-seek-slider", (v) => { isSeekingInline = v; });
wireSeekSlider("fs-seek-slider", (v) => { isSeekingFs = v; });

function wireVolumeSlider(id) {
  const slider = $(id);
  if (!slider) return;
  setSliderPct(slider);
  slider.addEventListener("input", () => {
    mediaVolume = Number(slider.value) || 0;
    mediaMuted = mediaVolume === 0;
    setSliderPct(slider);
    applyMediaVolume();
    bumpFsHudActivity();
  });
}
wireVolumeSlider("inline-vol-slider");
wireVolumeSlider("fs-vol-slider");

function toggleMediaMute() {
  mediaMuted = !mediaMuted;
  if (!mediaMuted && mediaVolume === 0) mediaVolume = 80;
  applyMediaVolume();
  bumpFsHudActivity();
}
$("mute-media-btn")?.addEventListener("click", toggleMediaMute);
$("fs-mute-btn")?.addEventListener("click", toggleMediaMute);

$("play-pause-btn").addEventListener("click", togglePlayPause);
$("fs-play-btn").addEventListener("click", togglePlayPause);
$("stage-pause-overlay")?.addEventListener("click", (e) => {
  e.preventDefault();
  e.stopPropagation();
  togglePlayPause();
  bumpFsHudActivity();
});
$("quality-select")?.addEventListener("change", (e) => {
  ytDesiredQuality = e.target.value || "default";
  applyPreferredYtQuality();
  showToast(ytDesiredQuality === "default" ? "Quality set to Auto" : `Requested ${e.target.selectedOptions?.[0]?.textContent || ytDesiredQuality}`);
});
$("fit-mode-btn")?.addEventListener("click", () => {
  if (activeRoom?.mediaType === "YOUTUBE") {
    ytCleanCropEnabled = !ytCleanCropEnabled;
    showToast(ytCleanCropEnabled ? "Clean Crop enabled (bars hidden)" : "Full Frame enabled");
  } else {
    nativeFitCoverEnabled = !nativeFitCoverEnabled;
    showToast(nativeFitCoverEnabled ? "Fill screen enabled" : "Fit frame enabled");
  }
  applyFitModeUi();
});
$("rew-btn").addEventListener("click", () => seekRelative(-10000));
$("fs-rew-btn").addEventListener("click", () => seekRelative(-10000));
$("fwd-btn").addEventListener("click", () => seekRelative(10000));
$("fs-fwd-btn").addEventListener("click", () => seekRelative(10000));

// Two-tier adaptive sync telemetry loop
function startTelemetryLoop() {
  if (telemetryTimer) clearInterval(telemetryTimer);
  telemetryTimer = setInterval(() => {
    if (!activeRoom || activeRoom.mediaType === "NONE") {
      syncStatus = "STANDBY";
      localDriftMs = 0;
      isNudgingRate = false;
      updateTelemetryUi();
      return;
    }

    if (activeRoom.mediaType === "YOUTUBE" && ytPlayer?.getCurrentTime) {
      localPosMs = Math.round((ytPlayer.getCurrentTime() || 0) * 1000);
      localDurMs = Math.round((ytPlayer.getDuration() || 0) * 1000);
      localPlaying = ytPlayer.getPlayerState?.() === 1;
      localRate = ytPlayer.getPlaybackRate?.() || 1;
    } else if (!$("native-video").classList.contains("hidden")) {
      const vid = $("native-video");
      localPosMs = Math.round((vid.currentTime || 0) * 1000);
      localDurMs = Number.isFinite(vid.duration) ? Math.round(vid.duration * 1000) : 0;
      localPlaying = !vid.paused;
      localRate = vid.playbackRate || 1;
    }

    if (!syncLockEnabled) {
      syncStatus = "DECOUPLED";
      isNudgingRate = false;
    } else {
      const expected = expectedRoomPositionMs(activeRoom);
      const nominalRate = Math.max(0.25, Math.min(4.0, Number(activeRoom.playbackRate) || 1.0));
      localDriftMs = localPosMs - expected;
      const absDrift = Math.abs(localDriftMs);
      const playStateMismatch = Boolean(activeRoom.playing) !== Boolean(localPlaying);

      if (playStateMismatch || (!activeRoom.playing && absDrift > 500) || absDrift > 1800) {
        syncStatus = "DRIFT";
        isNudgingRate = false;
        if (Date.now() - lastAutoCorrectMs > 2500) {
          lastAutoCorrectMs = Date.now();
          applyTargetState(activeRoom);
        }
      } else if (activeRoom.playing && absDrift > 350) {
        // Tier 1: smooth micro-nudge playback rate (±6%) so audio never stutters
        syncStatus = "NUDGING";
        const nudgeFactor = localDriftMs > 0 ? 0.94 : 1.06;
        // Native HTML5/HLS supports arbitrary rates cleanly; YouTube rounds to presets so only nudge on native/HLS
        if (activeRoom.mediaType !== "YOUTUBE") {
          setLocalPlaybackRate(Number((nominalRate * nudgeFactor).toFixed(2)));
          isNudgingRate = true;
        }
      } else {
        if (isNudgingRate) {
          setLocalPlaybackRate(nominalRate);
          isNudgingRate = false;
        }
        syncStatus = "LOCKED";
      }
    }
    updateTelemetryUi();
  }, 280);
}

function updateTelemetryUi() {
  const colorClass =
    syncStatus === "LOCKED"
      ? "emerald"
      : syncStatus === "NUDGING"
        ? "cyan"
        : syncStatus === "DRIFT"
          ? "amber"
          : syncStatus === "SYNCING"
            ? "cyan"
            : "";
  const label =
    syncStatus === "STANDBY"
      ? "Idle"
      : syncStatus === "LOCKED"
        ? "Synced"
        : syncStatus === "NUDGING"
          ? "Adjusting"
          : syncStatus === "DRIFT"
            ? "Drift"
            : syncStatus === "SYNCING"
              ? "Syncing"
              : syncStatus === "DECOUPLED"
                ? "Free"
                : syncStatus;

  const pill = $("sync-status-pill");
  pill.className = `sync-badge ${colorClass}`;
  pill.replaceChildren(el("span", "dot"), document.createTextNode(label));

  const fsPill = $("fs-sync-pill");
  fsPill.className = `sync-badge ${colorClass}`;
  fsPill.replaceChildren(el("span", "dot"), document.createTextNode(label));

  const driftText = formatDrift(localDriftMs);
  const driftColor =
    syncStatus === "LOCKED"
      ? "var(--green)"
      : syncStatus === "DRIFT"
        ? "var(--amber)"
        : "var(--ink-secondary)";
  $("drift-readout").textContent = driftText;
  $("drift-readout").style.color = driftColor;
  $("fs-drift-readout").textContent = driftText;
  $("fs-drift-readout").style.color = driftColor;

  $("timecode-readout").textContent = `${formatTimecode(localPosMs, true)} / ${formatTimecode(localDurMs)}`;
  if ($("fs-time-cur")) $("fs-time-cur").textContent = formatTimecode(localPosMs);
  if ($("fs-time-dur")) $("fs-time-dur").textContent = formatTimecode(localDurMs);
  const progress = localDurMs > 0 ? Math.max(0, Math.min(1000, Math.round((localPosMs / localDurMs) * 1000))) : 0;
  const inlineSeek = $("inline-seek-slider");
  const fsSeek = $("fs-seek-slider");
  if (!isSeekingInline && inlineSeek) {
    inlineSeek.value = String(progress);
    setSliderPct(inlineSeek);
  }
  if (!isSeekingFs && fsSeek) {
    fsSeek.value = String(progress);
    setSliderPct(fsSeek);
  }
  const playSvg = localPlaying ? SVG_ICONS.pause : SVG_ICONS.play;
  setBtnSvg($("play-pause-btn"), playSvg);
  setBtnSvg($("fs-play-btn"), playSvg);
}

applyMediaVolume();
updateTelemetryUi();

// Animated dual-wave phase lock oscilloscope
function drawPhaseWave() {
  const canvas = $("phase-wave-canvas");
  if (canvas && !$("room-view").classList.contains("hidden")) {
    const dpr = window.devicePixelRatio || 1;
    const w = canvas.clientWidth || 160;
    const h = canvas.clientHeight || 28;
    if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) {
      canvas.width = Math.round(w * dpr);
      canvas.height = Math.round(h * dpr);
    }
    const ctx = canvas.getContext("2d");
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, w, h);

    const midY = h / 2;
    const amp = h * 0.34;
    ctx.strokeStyle = "#2a2a30";
    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.moveTo(0, midY);
    ctx.lineTo(w, midY);
    ctx.stroke();

    phaseAnimPhase += localPlaying ? 0.08 : 0.025;
    const phaseShift = Math.max(-1, Math.min(1, localDriftMs / 1800)) * Math.PI * 0.85;
    const freq = 2.6 * Math.PI * 2;
    const steps = 48;

    const strokeWave = (color, shift, alpha) => {
      ctx.strokeStyle = color;
      ctx.globalAlpha = alpha;
      ctx.lineWidth = 1.5;
      ctx.beginPath();
      for (let i = 0; i <= steps; i++) {
        const t = i / steps;
        const env = Math.sin(t * Math.PI);
        const x = t * w;
        const y = midY - Math.sin(t * freq - phaseAnimPhase + shift) * amp * env;
        if (i === 0) ctx.moveTo(x, y);
        else ctx.lineTo(x, y);
      }
      ctx.stroke();
      ctx.globalAlpha = 1;
    };

    strokeWave("#e54836", 0, Math.abs(localDriftMs) < 120 ? 0.45 : 0.8);
    const peerColor =
      syncStatus === "LOCKED"
        ? "#34b26c"
        : syncStatus === "DRIFT"
          ? "#dca53c"
          : syncStatus === "NUDGING" || syncStatus === "SYNCING"
            ? "#e54836"
            : "#6e6c73";
    strokeWave(peerColor, phaseShift, 1);
  }
  requestAnimationFrame(drawPhaseWave);
}
requestAnimationFrame(drawPhaseWave);

$("rate-select").addEventListener("change", (e) => {
  const rate = Number(e.target.value) || 1;
  isNudgingRate = false;
  setLocalPlaybackRate(rate);
  if (syncLockEnabled) pushPlaybackState(localPlaying, localPosMs, rate);
});

function manualResync() {
  if (!activeRoom || activeRoom.mediaType === "NONE") return;
  syncLockEnabled = true;
  $("synclock-btn").textContent = "Auto";
  $("synclock-btn").classList.add("active-accent");
  applyTargetState(activeRoom);
  showToast("Synced to room");
}
$("resync-btn").addEventListener("click", manualResync);
$("fs-resync-btn").addEventListener("click", manualResync);

$("synclock-btn").addEventListener("click", () => {
  syncLockEnabled = !syncLockEnabled;
  $("synclock-btn").textContent = syncLockEnabled ? "Auto" : "Free";
  $("synclock-btn").classList.toggle("active-accent", syncLockEnabled);
  if (syncLockEnabled && activeRoom) applyTargetState(activeRoom);
});

// --- Load Media Modal & Presets ---
function renderPresets() {
  const host = $("presets-list");
  host.replaceChildren();
  for (const preset of QUICK_PRESETS) {
    const row = el("div", "preset-row");
    const left = el("div");
    left.appendChild(el("div", "", preset.title)).style.fontWeight = "600";
    left.appendChild(el("div", "micro", preset.subtitle)).style.color = "var(--ink-muted)";
    row.appendChild(left);
    row.appendChild(el("span", "sync-badge", preset.type));
    row.addEventListener("click", async () => {
      try {
        await loadMediaLink(preset.url, preset.title, preset.posterUrl || "");
        $("load-modal").classList.add("hidden");
      } catch (err) {
        showErrorBox("load-error", err.message || "Unable to load preset.");
      }
    });
    host.appendChild(row);
  }
}
renderPresets();

const openLoadModal = () => {
  showErrorBox("load-error", "");
  $("load-url-input").value = "";
  $("load-title-input").value = "";
  $("load-poster-input").value = "";
  $("load-modal").classList.remove("hidden");
};
$("open-load-btn").addEventListener("click", openLoadModal);
$("empty-load-btn").addEventListener("click", openLoadModal);
$("queue-open-load-btn").addEventListener("click", openLoadModal);
$("load-close-btn").addEventListener("click", () => $("load-modal").classList.add("hidden"));

$("load-now-btn").addEventListener("click", async () => {
  try {
    await loadMediaLink(
      $("load-url-input").value,
      $("load-title-input").value,
      $("load-poster-input").value
    );
    $("load-modal").classList.add("hidden");
  } catch (err) {
    showErrorBox("load-error", err.message);
  }
});

$("load-queue-btn").addEventListener("click", async () => {
  try {
    await enqueueMediaLink(
      $("load-url-input").value,
      $("load-title-input").value,
      $("load-poster-input").value
    );
    $("load-modal").classList.add("hidden");
  } catch (err) {
    showErrorBox("load-error", err.message);
  }
});

async function enqueueMediaLink(rawUrl, customTitle = "", customPoster = "") {
  if (!activeRoomCode || !currentUser) return;
  const parsed = parseMediaUrl(rawUrl, customTitle);
  const posterUrl = safeHttpUrl(customPoster) || (parsed.youtubeId ? `https://img.youtube.com/vi/${parsed.youtubeId}/hqdefault.jpg` : "");
  await addDoc(collection(db, "rooms", activeRoomCode, "queue"), {
    addedByUid: currentUser.uid,
    addedByName: displayName(),
    mediaUrl: parsed.normalizedUrl,
    mediaTitle: parsed.suggestedTitle,
    mediaType: parsed.type,
    youtubeId: parsed.youtubeId,
    posterUrl: posterUrl.slice(0, 1000),
    createdAt: serverTimestamp(),
  });
  showToast(`Queued ${parsed.suggestedTitle}`);
}

async function loadMediaLink(rawUrl, customTitle = "", customPoster = "") {
  if (!activeRoomCode || !activeRoom || !currentUser) return;
  const parsed = parseMediaUrl(rawUrl, customTitle);
  const posterUrl = safeHttpUrl(customPoster) || (parsed.youtubeId ? `https://img.youtube.com/vi/${parsed.youtubeId}/hqdefault.jpg` : "");
  const nextSeq = Math.floor(Number(activeRoom.syncSeq) || 0) + 1;
  lastAppliedSeq = nextSeq;
  const sendStartMs = Date.now();
  await updateDoc(doc(db, "rooms", activeRoomCode), {
    mediaUrl: parsed.normalizedUrl,
    mediaTitle: parsed.suggestedTitle,
    mediaType: parsed.type,
    youtubeId: parsed.youtubeId,
    posterUrl: posterUrl.slice(0, 1000),
    playing: true,
    positionMs: 0,
    playbackRate: 1.0,
    syncSeq: Math.min(100000000, nextSeq),
    stateUpdatedBy: currentUser.uid,
    stateUpdatedAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  const ackMs = Date.now();
  pendingWriteRttMs = ackMs - sendStartMs;
  pendingWriteMidpointMs = Math.round((sendStartMs + ackMs) / 2);
  await sendSystemMessage(activeRoomCode, `Loaded [${parsed.type}] ${parsed.suggestedTitle}`);
  showToast(`Loaded ${parsed.suggestedTitle}`);
}

// --- Stickers Picker ---
function buildStickerStrip(containerId, onPick) {
  const host = $(containerId);
  if (!host) return;
  host.replaceChildren();
  for (const s of STICKERS) {
    const btn = el("button", "sticker-tile");
    btn.style.setProperty("--sticker-color", s.accent);
    btn.title = s.label;
    btn.appendChild(el("span", "g", s.glyph));
    btn.appendChild(el("span", "l", s.label));
    btn.addEventListener("click", () => onPick(s));
    host.appendChild(btn);
  }
}

buildStickerStrip("chat-sticker-strip", async (s) => {
  $("chat-sticker-strip").classList.add("hidden");
  $("chat-sticker-btn").classList.remove("active");
  await sendSticker(s);
});

buildStickerStrip("fs-sticker-strip", async (s) => {
  $("fs-sticker-strip").classList.add("hidden");
  $("fs-sticker-btn").classList.remove("active");
  await sendSticker(s);
});

$("chat-sticker-btn").addEventListener("click", () => {
  const hidden = $("chat-sticker-strip").classList.toggle("hidden");
  $("chat-sticker-btn").classList.toggle("active", !hidden);
});

$("fs-sticker-btn").addEventListener("click", () => {
  const hidden = $("fs-sticker-strip").classList.toggle("hidden");
  $("fs-sticker-btn").classList.toggle("active", !hidden);
  updateFsDockHeight();
  bumpFsHudActivity();
});

function createStickerBubble(sticker, compact = false) {
  const bubble = el("div", `sticker-bubble ${compact ? "compact" : ""}`);
  bubble.style.setProperty("--sticker-color", sticker.accent);
  bubble.appendChild(el("span", "sticker-glyph", sticker.glyph));
  bubble.appendChild(el("span", "sticker-label", sticker.label));
  return bubble;
}

// --- Cross-Platform Voice Messages (Record & Play) ---
function formatShortSec(ms) {
  const s = Math.max(0, Math.floor((ms || 0) / 1000));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;
}

function pickSupportedAudioMime() {
  if (typeof MediaRecorder === "undefined") return "";
  const candidates = ["audio/webm;codecs=opus", "audio/webm", "audio/ogg;codecs=opus", "audio/mp4"];
  for (const c of candidates) {
    if (MediaRecorder.isTypeSupported?.(c)) return c;
  }
  return "";
}

function normalizeAudioMime(rawMime) {
  const base = String(rawMime || "audio/webm").split(";")[0].trim().toLowerCase();
  if (base === "audio/webm" || base === "audio/mp4" || base === "audio/ogg" || base === "audio/mpeg" || base === "audio/wav" || base === "audio/aac") {
    return base;
  }
  return "audio/webm";
}

function normalizeAudioDataUrl(rawUrl, fallbackMime) {
  const str = String(rawUrl || "");
  const commaIdx = str.indexOf(",");
  if (commaIdx === -1) return str;
  const base64 = str.slice(commaIdx + 1);
  const cleanMime = normalizeAudioMime(fallbackMime);
  return `data:${cleanMime};base64,${base64}`;
}

function clearVoiceBlobCache() {
  for (const url of voiceBlobUrlCache.values()) {
    try {
      URL.revokeObjectURL(url);
    } catch {}
  }
  voiceBlobUrlCache.clear();
}

function getPlayableVoiceUrl(msg) {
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
  $("chat-voice-rec-bar").classList.toggle("hidden", !active);
  $("chat-composer-row").classList.toggle("hidden", active);
  $("chat-rec-timer").textContent = text;
  $("fs-voice-rec-bar").classList.toggle("hidden", !active);
  $("fs-composer-row").classList.toggle("hidden", active);
  $("fs-rec-timer").textContent = text;
  updateFsDockHeight();
  if (active) bumpFsHudActivity();
}

async function startVoiceNoteRecording() {
  if (isRecordingVoiceNote || isStartingVoiceNote || !activeRoomCode || !currentUser) return;
  if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === "undefined") {
    showToast("Voice recording is not supported in this browser.");
    return;
  }
  isStartingVoiceNote = true;
  try {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true, video: false });
    if (!activeRoomCode || !currentUser) {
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
    isRecordingVoiceNote = true;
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
  isRecordingVoiceNote = false;
  setRecordingUi(false, 0);
}

function cancelVoiceNoteRecording() {
  if (voiceNoteRecorder && voiceNoteRecorder.state !== "inactive") {
    try {
      voiceNoteRecorder.stop();
    } catch {}
  }
  cleanupVoiceRecorderTracks();
}

async function stopAndSendVoiceNote() {
  if (!isRecordingVoiceNote || !voiceNoteRecorder || isSendingVoiceNote) return;
  isSendingVoiceNote = true;
  try {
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
    await addDoc(collection(db, "rooms", activeRoomCode, "messages"), {
      senderUid: currentUser.uid,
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
    isSendingVoiceNote = false;
  }
}

function stopVoiceNotePlayback() {
  if (activeVoiceAudio) {
    try {
      activeVoiceAudio.pause();
    } catch {}
    activeVoiceAudio = null;
  }
  playingVoiceMsgId = null;
  playingVoiceProgress = 0;
  syncVoiceBubbleStates();
}

function toggleVoiceNotePlayback(msg) {
  if (!msg?.audioData || !msg.audioData.startsWith("data:audio/")) return;
  if (playingVoiceMsgId === msg.id && activeVoiceAudio) {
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
  playingVoiceMsgId = msg.id;
  playingVoiceProgress = 0;
  audio.addEventListener("timeupdate", () => {
    if (audio.duration > 0 && Number.isFinite(audio.duration)) {
      playingVoiceProgress = Math.min(1, audio.currentTime / audio.duration);
      updateVoiceBubbleBars();
    }
  });
  audio.addEventListener("ended", () => {
    stopVoiceNotePlayback();
  });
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

function syncVoiceBubbleStates() {
  document.querySelectorAll(".voice-note-bubble").forEach((node) => {
    const active = node.dataset.msgId === playingVoiceMsgId;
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

function updateVoiceBubbleBars() {
  document.querySelectorAll(".voice-note-bubble").forEach((node) => {
    if (node.dataset.msgId !== playingVoiceMsgId) return;
    const bars = node.querySelectorAll(".voice-bar");
    const litCount = Math.round(playingVoiceProgress * bars.length);
    bars.forEach((b, i) => b.classList.toggle("active", i < litCount));
  });
}

function createVoiceNoteBubble(msg, compact = false) {
  const isPlaying = playingVoiceMsgId === msg.id;
  const bubble = el("div", `voice-note-bubble ${compact ? "compact" : ""}`);
  bubble.dataset.msgId = msg.id || "";
  const playBtn = el("button", "voice-play-btn");
  playBtn.type = "button";
  playBtn.setAttribute("aria-label", isPlaying ? "Pause voice message" : "Play voice message");
  playBtn.title = isPlaying ? "Pause voice message" : "Play voice message";
  setBtnSvg(playBtn, isPlaying ? SVG_ICONS.pauseSm : SVG_ICONS.playSm);
  playBtn.addEventListener("click", (e) => {
    e.stopPropagation();
    const latest = currentMessages.find((m) => m.id === msg.id) || msg;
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

// --- Chat & Auto-Fading Fullscreen Broadcast Overlay (Keyed Diff — Zero Flicker) ---
function msgKey(msg, fallbackIdx = 0) {
  return msg.id || `${msg.senderUid || "sys"}:${msg.kind || "C"}:${fallbackIdx}:${(msg.text || "").slice(0, 18)}`;
}

function buildChatRow(msg) {
  const timeStr = msg.createdAt?.toDate
    ? msg.createdAt.toDate().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })
    : "";
  if (msg.kind === "SYSTEM") {
    const row = el("div", "sys-msg");
    row.appendChild(el("span", "", msg.text));
    row.appendChild(el("span", "msg-time", timeStr));
    return row;
  }
  const isSelf = msg.senderUid === currentUser?.uid;
  const box = el("div", `chat-msg ${isSelf ? "self" : ""}`);
  const head = el("div", "chat-msg-head");
  const nameEl = el("span", "", isSelf ? "You" : msg.senderName);
  nameEl.style.color = isSelf ? "var(--ink)" : "var(--green)";
  head.appendChild(nameEl);
  const tEl = el("span", "msg-time", timeStr);
  tEl.style.color = "var(--ink-muted)";
  head.appendChild(tEl);
  box.appendChild(head);

  const sticker = msg.kind === "STICKER" ? findSticker(msg.stickerId) : null;
  if (sticker) {
    box.appendChild(createStickerBubble(sticker, false));
  } else if (msg.kind === "VOICE" && msg.audioData) {
    box.appendChild(createVoiceNoteBubble(msg, false));
  } else {
    box.appendChild(el("p", "chat-msg-text", msg.text));
  }

  if (msg.hasTimestamp) {
    const chip = el("button", "ts-chip");
    chip.type = "button";
    const ico = el("span", "");
    ico.style.display = "inline-flex";
    setBtnSvg(ico, SVG_ICONS.clock);
    chip.appendChild(ico);
    chip.appendChild(document.createTextNode(` ${formatTimecode(msg.videoPositionMs)}`));
    chip.addEventListener("click", () => jumpToTimestamp(msg.videoPositionMs));
    box.appendChild(chip);
  }
  return box;
}

function renderMessages(messages) {
  const list = $("messages-list");
  if (!list) return;
  const nearBottom = list.scrollHeight - list.scrollTop - list.clientHeight < 96;

  if (messages.length === 0) {
    if (!list.querySelector(".chat-empty-state")) {
      list.replaceChildren();
      const empty = el("div", "meta-label chat-empty-state", "No messages yet");
      empty.style.color = "var(--ink-muted)";
      empty.style.textAlign = "center";
      empty.style.padding = "28px 0";
      list.appendChild(empty);
    }
    return;
  }

  list.querySelector(".chat-empty-state")?.remove();
  const existing = new Map();
  list.querySelectorAll("[data-msg-id]").forEach((n) => existing.set(n.dataset.msgId, n));

  const wanted = new Set();
  let addedAny = false;
  messages.forEach((msg, idx) => {
    const key = msgKey(msg, idx);
    wanted.add(key);
    let node = existing.get(key);
    if (!node) {
      node = buildChatRow(msg);
      node.dataset.msgId = key;
      list.appendChild(node);
      addedAny = true;
    } else {
      const timeEl = node.querySelector(".msg-time");
      if (timeEl && !timeEl.textContent && msg.createdAt?.toDate) {
        timeEl.textContent = msg.createdAt.toDate().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
      }
    }
  });
  for (const [key, node] of existing.entries()) {
    if (!wanted.has(key)) node.remove();
  }
  syncVoiceBubbleStates();
  if (addedAny || nearBottom) list.scrollTop = list.scrollHeight;
}

function buildFsChatRow(msg) {
  if (msg.kind === "SYSTEM") {
    return el("div", "fs-sys-msg", msg.text);
  }
  const isSelf = msg.senderUid === currentUser?.uid;
  const row = el("div", "fs-msg");
  const author = el("span", "fs-msg-author", `${isSelf ? "You" : msg.senderName || "Guest"}`);
  author.style.color = isSelf ? "var(--ink)" : "var(--green)";
  row.appendChild(author);

  const sticker = msg.kind === "STICKER" ? findSticker(msg.stickerId) : null;
  if (sticker) {
    row.appendChild(document.createElement("br"));
    row.appendChild(createStickerBubble(sticker, true));
  } else if (msg.kind === "VOICE" && msg.audioData) {
    row.appendChild(document.createElement("br"));
    row.appendChild(createVoiceNoteBubble(msg, true));
  } else {
    row.appendChild(document.createTextNode(msg.text || ""));
  }
  if (msg.hasTimestamp) {
    const chip = el("button", "ts-chip");
    chip.type = "button";
    chip.style.marginLeft = "6px";
    const ico = el("span", "");
    ico.style.display = "inline-flex";
    setBtnSvg(ico, SVG_ICONS.clock);
    chip.appendChild(ico);
    chip.appendChild(document.createTextNode(` ${formatTimecode(msg.videoPositionMs)}`));
    chip.addEventListener("click", () => jumpToTimestamp(msg.videoPositionMs));
    row.appendChild(chip);
  }
  return row;
}

function renderFullscreenMessages(messages) {
  const list = $("fs-messages-list");
  if (!list) return;
  const now = Date.now();
  const activeKeys = new Set();
  messages.forEach((msg, idx) => {
    const k = msgKey(msg, idx);
    activeKeys.add(k);
    if (!fsSeenTimes.has(k)) fsSeenTimes.set(k, now);
  });
  for (const k of fsSeenTimes.keys()) {
    if (!activeKeys.has(k)) fsSeenTimes.delete(k);
  }
  const visible = fsHistoryMode
    ? messages.slice(-50)
    : messages
        .filter((msg, idx) => {
          const k = msgKey(msg, idx);
          return now - (fsSeenTimes.get(k) || now) < LIVE_MSG_TTL_MS;
        })
        .slice(-6);

  const existing = new Map();
  list.querySelectorAll("[data-msg-id]").forEach((n) => existing.set(n.dataset.msgId, n));

  const wanted = new Set();
  let addedAny = false;
  visible.forEach((msg, idx) => {
    const k = msgKey(msg, idx);
    wanted.add(k);
    let node = existing.get(k);
    if (!node) {
      node = buildFsChatRow(msg);
      node.dataset.msgId = k;
      list.appendChild(node);
      addedAny = true;
    }
    if (msg.kind !== "SYSTEM") {
      const age = now - (fsSeenTimes.get(k) || now);
      node.classList.toggle("fading", !fsHistoryMode && age > LIVE_MSG_TTL_MS - 1400);
    }
  });
  for (const [k, node] of existing.entries()) {
    if (!wanted.has(k)) node.remove();
  }
  syncVoiceBubbleStates();
  if (addedAny) list.scrollTop = list.scrollHeight;
}

function jumpToTimestamp(ms) {
  const target = Math.max(0, Number(ms) || 0);
  suppressEventsUntilMs = Date.now() + 1200;
  if (activeRoom?.mediaType === "YOUTUBE") ytPlayer?.seekTo?.(target / 1000, true);
  else {
    try {
      $("native-video").currentTime = target / 1000;
    } catch {}
  }
  localPosMs = target;
  if (syncLockEnabled) pushPlaybackState(localPlaying, target, Number(activeRoom?.playbackRate) || 1);
}

async function sendSystemMessage(roomCode, text) {
  if (!currentUser) return;
  await addDoc(collection(db, "rooms", roomCode, "messages"), {
    senderUid: currentUser.uid,
    senderName: displayName(),
    senderPhotoUrl: photoUrl(),
    text: text.slice(0, 500),
    kind: "SYSTEM",
    hasTimestamp: false,
    videoPositionMs: 0,
    createdAt: serverTimestamp(),
  });
}

async function sendSticker(sticker) {
  if (!activeRoomCode || !currentUser || !sticker || isSendingSticker) return;
  isSendingSticker = true;
  try {
    await addDoc(collection(db, "rooms", activeRoomCode, "messages"), {
      senderUid: currentUser.uid,
      senderName: displayName(),
      senderPhotoUrl: photoUrl(),
      text: `[Sticker: ${sticker.label}]`,
      kind: "STICKER",
      stickerId: sticker.id,
      hasTimestamp: false,
      videoPositionMs: 0,
      createdAt: serverTimestamp(),
    });
  } catch (err) {
    showToast(err?.message || "Failed to send sticker.");
  } finally {
    isSendingSticker = false;
  }
}

function syncComposerButtons(fromFullscreen) {
  const input = $(fromFullscreen ? "fs-chat-input" : "chat-input");
  const hasText = input.value.trim().length > 0;
  $(fromFullscreen ? "fs-voice-btn" : "chat-voice-btn").classList.toggle("hidden", hasText);
  $(fromFullscreen ? "fs-chat-send-btn" : "chat-send-btn").classList.toggle("hidden", !hasText);
}

async function sendChat(fromFullscreen = false) {
  const input = $(fromFullscreen ? "fs-chat-input" : "chat-input");
  const text = input.value.trim();
  if (!text || !activeRoomCode || !currentUser || isSendingChat) return;
  isSendingChat = true;
  input.value = "";
  syncComposerButtons(fromFullscreen);
  const attach = fromFullscreen ? fsAttachTimestamp : attachTimestamp;
  if (fromFullscreen) {
    fsAttachTimestamp = false;
    $("fs-ts-btn").classList.remove("active");
  } else {
    attachTimestamp = false;
    $("attach-ts-btn").classList.remove("active");
  }
  try {
    await addDoc(collection(db, "rooms", activeRoomCode, "messages"), {
      senderUid: currentUser.uid,
      senderName: displayName(),
      senderPhotoUrl: photoUrl(),
      text: text.slice(0, 500),
      kind: "CHAT",
      hasTimestamp: attach,
      videoPositionMs: attach ? Math.max(0, Math.round(localPosMs)) : 0,
      createdAt: serverTimestamp(),
    });
  } catch (err) {
    input.value = text;
    syncComposerButtons(fromFullscreen);
    showToast(err?.message || "Failed to send message.");
  } finally {
    isSendingChat = false;
  }
}

$("chat-input").addEventListener("input", () => syncComposerButtons(false));
$("fs-chat-input").addEventListener("input", () => {
  syncComposerButtons(true);
  bumpFsHudActivity();
});
$("chat-voice-btn").addEventListener("click", startVoiceNoteRecording);
$("fs-voice-btn").addEventListener("click", startVoiceNoteRecording);
$("chat-rec-cancel-btn").addEventListener("click", cancelVoiceNoteRecording);
$("fs-rec-cancel-btn").addEventListener("click", cancelVoiceNoteRecording);
$("chat-rec-send-btn").addEventListener("click", stopAndSendVoiceNote);
$("fs-rec-send-btn").addEventListener("click", stopAndSendVoiceNote);

$("attach-ts-btn").addEventListener("click", () => {
  attachTimestamp = !attachTimestamp;
  $("attach-ts-btn").classList.toggle("active", attachTimestamp);
  $("chat-input").placeholder = attachTimestamp
    ? `Note at ${formatTimecode(localPosMs)}...`
    : "Message room...";
});
$("fs-ts-btn").addEventListener("click", () => {
  fsAttachTimestamp = !fsAttachTimestamp;
  $("fs-ts-btn").classList.toggle("active", fsAttachTimestamp);
  $("fs-chat-input").placeholder = fsAttachTimestamp
    ? `Note at ${formatTimecode(localPosMs)}...`
    : "Quick reply...";
});
$("chat-send-btn").addEventListener("click", () => sendChat(false));
$("chat-input").addEventListener("keydown", (e) => {
  if (e.key === "Enter") sendChat(false);
});
$("fs-chat-send-btn").addEventListener("click", () => sendChat(true));
$("fs-chat-input").addEventListener("keydown", (e) => {
  if (e.key === "Enter") {
    e.preventDefault();
    sendChat(true);
  } else if (e.key === "Escape") {
    e.preventDefault();
    closeFsComposer();
  }
});

// --- Queue ---
function renderQueue(items) {
  const list = $("queue-list");
  list.replaceChildren();
  if (items.length === 0) {
    const empty = el("div", "micro", "QUEUE EMPTY · ADD YOUTUBE, HLS, OR MP4 LINKS");
    empty.style.color = "var(--ink-muted)";
    empty.style.textAlign = "center";
    empty.style.padding = "28px 0";
    list.appendChild(empty);
    return;
  }
  for (const item of items) {
    const row = el("div", "queue-item");
    const poster = resolvedPosterUrl(item);
    if (poster) {
      const img = el("img", "queue-thumb");
      img.src = poster;
      img.alt = item.mediaTitle;
      row.appendChild(img);
    }
    const meta = el("div");
    meta.style.flex = "1";
    meta.style.minWidth = "0";
    const t = el("div", "", item.mediaTitle);
    t.style.fontWeight = "600";
    t.style.fontSize = "13px";
    t.style.whiteSpace = "nowrap";
    t.style.overflow = "hidden";
    t.style.textOverflow = "ellipsis";
    meta.appendChild(t);
    meta.appendChild(el("div", "micro", `${item.mediaType} · ${item.addedByName}`)).style.color = "var(--ink-muted)";
    row.appendChild(meta);

    const canRemove = item.addedByUid === currentUser?.uid || activeRoom?.hostUid === currentUser?.uid;
    const playBtn = el("button", "btn-outline", "Play");
    playBtn.addEventListener("click", async () => {
      try {
        await loadMediaLink(item.mediaUrl, item.mediaTitle, poster);
        if (canRemove) {
          await deleteDoc(doc(db, "rooms", activeRoomCode, "queue", item.id));
        }
      } catch (err) {
        showToast(err?.message || "Failed to play queued video.");
      }
    });
    row.appendChild(playBtn);
    if (canRemove) {
      const rmBtn = el("button", "btn-icon");
      rmBtn.type = "button";
      rmBtn.setAttribute("aria-label", "Remove from queue");
      rmBtn.title = "Remove from queue";
      setBtnSvg(rmBtn, SVG_ICONS.close);
      rmBtn.addEventListener("click", async () => {
        try {
          await deleteDoc(doc(db, "rooms", activeRoomCode, "queue", item.id));
        } catch (err) {
          showToast(err?.message || "Unable to remove queue item.");
        }
      });
      row.appendChild(rmBtn);
    }
    list.appendChild(row);
  }
}

// --- Participants & WebRTC Voice Intercom ---
async function upsertParticipant(inVoice, muted, deaf, speaking) {
  if (!activeRoomCode || !currentUser) return;
  try {
    await setDoc(doc(db, "rooms", activeRoomCode, "participants", currentUser.uid), {
      userId: currentUser.uid,
      displayName: displayName(),
      photoUrl: photoUrl(),
      inVoice: Boolean(inVoice),
      micMuted: Boolean(muted),
      deafened: Boolean(deaf),
      speaking: Boolean(speaking),
      lastSeenAt: serverTimestamp(),
    });
  } catch (err) {
    console.warn("Participant update error:", err);
  }
}

function renderParticipants(list) {
  $("observers-label").textContent = `People (${list.length})`;
  const host = $("participants-list");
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
    host.appendChild(row);
  }
}

function updateVoiceUi(statusText) {
  $("voice-card").classList.toggle("live", voiceConnected);
  $("join-voice-btn").classList.toggle("hidden", voiceConnected);
  $("voice-active-controls").classList.toggle("hidden", !voiceConnected);
  const pill = $("voice-status-pill");
  pill.className = `sync-badge ${voiceConnected ? "emerald" : ""}`;
  pill.replaceChildren(el("span", "dot"), document.createTextNode(statusText));
  $("mute-btn").textContent = micMuted ? "Unmute" : "Mute";
  $("mute-btn").classList.toggle("active-danger", micMuted);
  $("deafen-btn").textContent = deafened ? "Undeafen" : "Deafen";
  $("deafen-btn").classList.toggle("active-amber", deafened);
}

$("join-voice-btn").addEventListener("click", async () => {
  if (voiceConnected || isJoiningVoice) return;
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
    syncVoicePeers(currentParticipants);
  } catch (err) {
    showErrorBox("voice-error", err.message || "Microphone access denied.");
  } finally {
    isJoiningVoice = false;
  }
});

$("leave-voice-btn").addEventListener("click", leaveVoice);
$("mute-btn").addEventListener("click", () => {
  micMuted = !micMuted;
  localStream?.getAudioTracks().forEach((t) => (t.enabled = !micMuted));
  upsertParticipant(voiceConnected, micMuted, deafened, false);
  updateVoiceUi(connectedPeersLabel());
});
$("deafen-btn").addEventListener("click", () => {
  deafened = !deafened;
  remoteAudios.forEach((a) => (a.muted = deafened));
  upsertParticipant(voiceConnected, micMuted, deafened, lastSyncedSpeaking);
  updateVoiceUi(connectedPeersLabel());
});

function connectedPeersLabel() {
  if (!voiceConnected) return "Off";
  const count = Array.from(peerConnections.values()).filter((pc) => pc.connectionState === "connected").length;
  return count > 0 ? `Connected · ${count}` : "Waiting for peers";
}

function startSignalListener() {
  if (unsubSignals) unsubSignals();
  if (!activeRoomCode || !currentUser) return;
  const sigQ = query(
    collection(db, "rooms", activeRoomCode, "signals"),
    where("toUid", "==", currentUser.uid)
  );
  unsubSignals = onSnapshot(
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
        deleteDoc(doc(db, "rooms", activeRoomCode, "signals", d.id)).catch(() => {});
      });
    },
    (err) => {
      showErrorBox("voice-error", err?.message || "Voice signaling error.");
    }
  );
}

async function sendSignal(toUid, signalType, sdp = "", candidate = "", candidateMid = "", candidateIndex = -1) {
  if (!activeRoomCode || !currentUser || toUid === currentUser.uid) return;
  await addDoc(collection(db, "rooms", activeRoomCode, "signals"), {
    fromUid: currentUser.uid,
    toUid,
    signalType,
    sdp: String(sdp).slice(0, 20000),
    candidate: String(candidate).slice(0, 4000),
    candidateMid: String(candidateMid).slice(0, 64),
    candidateIndex: Number.isInteger(candidateIndex) ? Math.max(-1, Math.min(100, candidateIndex)) : -1,
    createdAt: serverTimestamp(),
  });
}

function getOrCreatePeer(remoteUid) {
  if (peerConnections.has(remoteUid)) return peerConnections.get(remoteUid);
  const pc = new RTCPeerConnection({ iceServers: ICE_SERVERS });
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
      );
    }
  };
  pc.ontrack = (ev) => {
    let audio = remoteAudios.get(remoteUid);
    if (!audio) {
      audio = document.createElement("audio");
      audio.autoplay = true;
      audio.muted = deafened;
      remoteAudios.set(remoteUid, audio);
    }
    audio.srcObject = ev.streams?.[0] || new MediaStream([ev.track]);
    audio.play().catch(() => {
      showToast("Click anywhere on the page to enable voice call audio.");
    });
  };
  pc.onconnectionstatechange = () => {
    updateVoiceUi(connectedPeersLabel());
    if (pc.connectionState === "failed" && voiceConnected && currentUser?.uid < remoteUid) {
      createOffer(remoteUid, true);
    }
  };
  peerConnections.set(remoteUid, pc);
  return pc;
}

function syncVoicePeers(participants) {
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
    await pc.setLocalDescription(offer);
    await sendSignal(remoteUid, "offer", pc.localDescription?.sdp || offer.sdp || "");
  } catch (err) {
    console.warn("WebRTC createOffer failed:", err);
  }
}

async function handleSignal(sig) {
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
      await pc.setLocalDescription(ans);
      if (peerConnections.get(remoteUid) !== pc || !voiceConnected) return;
      await sendSignal(remoteUid, "answer", pc.localDescription?.sdp || ans.sdp || "");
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
    } else if (sig.signalType === "bye") {
      closePeer(remoteUid);
    }
  } catch (err) {
    console.warn("WebRTC signal handling error:", err);
  }
}

function flushIce(remoteUid, pc) {
  const q = pendingIce.get(remoteUid) || [];
  pendingIce.delete(remoteUid);
  for (const c of q) pc.addIceCandidate(c).catch(() => {});
}

function closePeer(uid) {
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
    remoteAudios.delete(uid);
  }
  pendingIce.delete(uid);
  updateVoiceUi(connectedPeersLabel());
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
  voiceConnected = false;
  micMuted = false;
  deafened = false;
  localLevel = 0;
  lastSyncedSpeaking = false;
  await upsertParticipant(false, false, false, false);
  updateVoiceUi("Off");
}

window.addEventListener("pagehide", () => {
  if (voiceConnected) {
    leaveVoice().catch(() => {});
  }
});

function startVoiceMeter() {
  if (!localStream) return;
  audioCtx = new (window.AudioContext || window.webkitAudioContext)();
  if (audioCtx.state === "suspended") {
    audioCtx.resume().catch(() => {});
  }
  const source = audioCtx.createMediaStreamSource(localStream);
  analyser = audioCtx.createAnalyser();
  analyser.fftSize = 256;
  source.connect(analyser);
  const data = new Uint8Array(analyser.frequencyBinCount);

  const tick = () => {
    const canvas = $("voice-meter-canvas");
    if (analyser && canvas) {
      analyser.getByteFrequencyData(data);
      const avg = data.reduce((s, v) => s + v, 0) / data.length / 255;
      localLevel = micMuted ? 0 : Math.min(1, avg * 2.4);
      const speaking = localLevel > 0.05 && !micMuted;
      if (speaking !== lastSyncedSpeaking && voiceConnected) {
        lastSyncedSpeaking = speaking;
        upsertParticipant(true, micMuted, deafened, speaking);
      }

      const dpr = window.devicePixelRatio || 1;
      const w = canvas.clientWidth || 78;
      const h = canvas.clientHeight || 24;
      if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) {
        canvas.width = Math.round(w * dpr);
        canvas.height = Math.round(h * dpr);
      }
      const ctx = canvas.getContext("2d");
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, w, h);
      const bars = 12;
      const gap = 3;
      const bw = (w - gap * (bars - 1)) / bars;
      for (let i = 0; i < bars; i++) {
        const thresh = (i + 1) / bars;
        const lit = voiceConnected && !micMuted && localLevel >= thresh * 0.65;
        const bh = h * (0.28 + 0.72 * thresh);
        ctx.fillStyle =
          micMuted && i < 3
            ? "#e54836"
            : lit && i >= 9
              ? "#dca53c"
              : lit
                ? "#34b26c"
                : "#2a2a30";
        ctx.fillRect(i * (bw + gap), h - bh, bw, bh);
      }
    }
    voiceMeterRaf = requestAnimationFrame(tick);
  };
  voiceMeterRaf = requestAnimationFrame(tick);
}

// --- Live Release Sync (updates APK links, version badge & prompts open tabs to reload on new deploys) ---
let loadedWebBuildKey = null;
let latestSeenBuildKey = null;
let dismissedWebBuildKey = null;

function isSafeReleaseUrl(raw) {
  try {
    const u = new URL(String(raw || ""));
    return (
      u.protocol === "https:" &&
      (u.hostname === "github.com" || u.hostname === "vedir12.github.io") &&
      u.pathname.toLowerCase().startsWith("/vedir12/testjuu")
    );
  } catch {
    return false;
  }
}

function applyVersionMetadata(meta, isInitial) {
  if (!meta || typeof meta !== "object") return;
  const buildNum = Number(meta.buildNumber) || 0;
  const versionLabel = String(meta.version || "1.0").trim();
  const buildKey = buildNum > 0 ? `${versionLabel}#${buildNum}` : String(meta.commit || versionLabel);
  latestSeenBuildKey = buildKey;

  const chip = $("web-version-chip");
  if (chip) {
    chip.textContent = buildNum > 0 ? `v${versionLabel} · #${buildNum}` : `v${versionLabel}`;
  }

  if (isSafeReleaseUrl(meta.apkUrl)) {
    document.querySelectorAll("[data-apk-download]").forEach((link) => {
      link.setAttribute("href", meta.apkUrl);
    });
  }

  if (isInitial || loadedWebBuildKey === null) {
    loadedWebBuildKey = buildKey;
    return;
  }

  if (buildKey && buildKey !== loadedWebBuildKey && buildKey !== dismissedWebBuildKey) {
    const banner = $("update-banner");
    const text = $("update-banner-text");
    if (text) {
      text.textContent = buildNum > 0
        ? `New update v${versionLabel} (#${buildNum}) is live`
        : `New update v${versionLabel} is live`;
    }
    banner?.classList.remove("hidden");
  }
}

async function pollVersionFeed(isInitial = false) {
  try {
    const resp = await fetch(`./version.json?t=${Date.now()}`, { cache: "no-store" });
    if (!resp.ok) return;
    const meta = await resp.json();
    applyVersionMetadata(meta, isInitial);
  } catch {
    // Offline or local preview without version.json; fail silently.
  }
}

$("update-reload-btn")?.addEventListener("click", () => {
  location.reload();
});
$("update-dismiss-btn")?.addEventListener("click", () => {
  dismissedWebBuildKey = latestSeenBuildKey;
  $("update-banner")?.classList.add("hidden");
});

pollVersionFeed(true);
setInterval(() => {
  if (!document.hidden) pollVersionFeed(false);
}, 5 * 60 * 1000);
document.addEventListener("visibilitychange", () => {
  if (!document.hidden) pollVersionFeed(false);
});

