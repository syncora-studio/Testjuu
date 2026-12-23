import { STICKERS, LIBRARY_CATEGORIES, QUICK_PRESETS, SHOWCASE_CONTENT } from "./content.js";
import { loadFirebaseServices, isMobileOrEmbeddedBrowser, isPopupFallbackError } from "./firebase-bridge.js";
import { createVoiceIntercom } from "./voice-rtc.js";
import {
  collectPageVideos,
  explorePageMedia,
  attachNetworkMediaObserver,
  attachRedirectGuard,
  registrableDomain,
  isHlsStreamUrl,
  isDirectVideoUrl,
  extractQueryMediaTitle,
} from "./video-explorer.js";

// Lazy-loaded Firebase bindings (decoupled from static top-level CDN imports
// so the landing UI, offline notice, and version checker still load if offline).
let app = null;
let auth = null;
let db = null;
let backendReady = false;
let backendBootError = "";
let backendBootPromise = null;
let GoogleAuthProvider;
let onAuthStateChanged;
let signInWithPopup;
let signInWithRedirect;
let getRedirectResult;
let signOut;
let addDoc;
let arrayUnion;
let collection;
let deleteDoc;
let doc;
let getDoc;
let limitToLast;
let onSnapshot;
let orderBy;
let query;
let serverTimestamp;
let setDoc;
let updateDoc;
let where;

// WebRTC STUN/TURN configuration is managed inside ./voice-rtc.js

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
  "googletagservices.com",
  "pagead2.googlesyndication.com",
  "imasdk.googleapis.com",
  "ads.youtube.com",
  "popads.net",
  "popcash.net",
  "propellerads.com",
  "exoclick.com",
  "exosrv.com",
  "adsterra.com",
  "highperformanceformat.com",
  "outbrain.com",
  "taboola.com",
  "clickadu.com",
  "trafficjunky.com",
  "juicyads.com",
  "adnxs.com",
  "criteo.com",
  "criteo.net",
  "pubmatic.com",
  "rubiconproject.com",
  "openx.net",
  "casalemedia.com",
  "mgid.com",
  "revcontent.com",
  "scorecardresearch.com",
  "quantserve.com",
  "advertising.com",
  "moatads.com",
  "amazon-adsystem.com",
  "adroll.com",
  "media.net",
  "bidswitch.net",
  "smartadserver.com",
  "yieldmo.com",
  "triplelift.com",
  "sharethrough.com",
  "indexww.com",
  "adform.net",
  "hilltopads.net",
  "a-ads.com",
  "admaven.com",
  "monetag.com",
  "onesignal.com",
  "hotjar.com",
  "mixpanel.com",
  "segment.io",
  "amplitude.com",
  "clarity.ms",
  "newrelic.com",
  "nr-data.net",
  "propellerclick.com", "popunder.net", "magsrv.com", "tsyndicate.com", "realsrv.com",
  "effectivegatecpm.com", "profitablecpmrate.com", "topcreativeformat.com",
  "onclickalgo.com", "onclkds.com", "onclickmax.com", "onclicksuper.com", "onclickperformance.com",
  "oclasrv.com", "deloton.com", "ouo.io", "ouo.press", "bc.vc", "adf.ly", "linkvertise.com", "shorte.st",
  "ad-maven.com", "alwingulla.com", "upskittyan.com", "richpush.co", "evadav.com", "galaksion.com",
  "bidgear.com", "adcash.com", "trafficstars.com", "trafficforce.com", "plugrush.com",
  "zeroredirect.com", "directrev.com", "dtscout.com", "acscdn.com", "dolohen.com",
  "intentiq.com", "id5-sync.com", "liadm.com", "bluekai.com", "demdex.net", "krxd.net",
  "yandexadexchange.net", "an.yandex.ru", "mc.yandex.ru", "ads.yahoo.com",
  "stripchat.com", "chaturbate.com", "bongacams.com", "bet365.com", "1xbet.com", "melbet.com", "mostbet.com"
];

// --- App State ---
let currentUser = null;
let userProfile = null;
let unsubRooms = null;
let unsubLibrary = null;
let unsubFriends = null;
let unsubHistory = null;
let libraryItems = [];
let friendsList = [];
let historyList = [];
let lastRecordedHistoryKey = "";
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

// Unified media audio, ducking & seek drag state
let mediaMuted = false;
let mediaVolume = 100;
let audioDuckFactor = 1.0;
let audioDuckRestoreTimer = null;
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
let fsKbVisible = isMobileOrEmbeddedBrowser().isMobile;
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

// WebRTC voice state is managed by voiceIntercom (./voice-rtc.js)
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

// --- Redirect permission system (Open once, Block permanently, or ignore -> auto-block after 6s) ---
const BLOCKED_REDIRECT_STORAGE_KEY = "syncora_blocked_domains";
const blockedRedirectDomains = new Set();
try {
  const saved = JSON.parse(localStorage.getItem(BLOCKED_REDIRECT_STORAGE_KEY) || "[]");
  if (Array.isArray(saved)) {
    for (const d of saved) {
      const clean = String(d || "").trim().toLowerCase();
      if (clean) blockedRedirectDomains.add(clean);
    }
  }
} catch {
  // Ignore unavailable storage.
}
let pendingRedirectUrl = "";
let pendingRedirectTimer = null;

function saveBlockedRedirectDomains() {
  try {
    localStorage.setItem(BLOCKED_REDIRECT_STORAGE_KEY, JSON.stringify([...blockedRedirectDomains]));
  } catch {
    // Ignore storage quota errors.
  }
}

function redirectDomainForUrl(rawUrl) {
  try {
    return registrableDomain(new URL(String(rawUrl || ""), window.location.href).hostname);
  } catch {
    return "";
  }
}

function hideRedirectPrompt() {
  if (pendingRedirectTimer) {
    clearTimeout(pendingRedirectTimer);
    pendingRedirectTimer = null;
  }
  pendingRedirectUrl = "";
  $("redirect-prompt-banner")?.classList.add("hidden");
}

function blockRedirectDomain(domain) {
  const clean = String(domain || "").trim().toLowerCase();
  if (!clean) return;
  blockedRedirectDomains.add(clean);
  saveBlockedRedirectDomains();
}

function unblockRedirectDomain(domain) {
  const clean = String(domain || "").trim().toLowerCase();
  if (!clean || !blockedRedirectDomains.delete(clean)) return;
  saveBlockedRedirectDomains();
}

function requestExternalRedirect(rawUrl) {
  shieldBlockedCount += 1;
  updateShieldUi();
  const safe = safeHttpUrl(String(rawUrl || "").trim());
  if (!safe) return;
  let host = "";
  try {
    host = new URL(safe).hostname.toLowerCase();
  } catch {
    return;
  }
  const domain = registrableDomain(host);
  if (!domain || blockedRedirectDomains.has(domain) || isBlockedAdHost(safe)) {
    // Already ignored/blocked or known ad host -> drop silently without prompting.
    return;
  }
  if (pendingRedirectUrl) return;
  const banner = $("redirect-prompt-banner");
  const text = $("redirect-prompt-text");
  if (!banner || !text) {
    showToast(`Blocked redirect to ${domain}`);
    return;
  }
  pendingRedirectUrl = safe;
  text.textContent = `Open ${host}?`;
  banner.classList.remove("hidden");
  pendingRedirectTimer = setTimeout(() => {
    if (pendingRedirectUrl === safe) {
      blockRedirectDomain(domain);
      hideRedirectPrompt();
    }
  }, 6000);
}

$("redirect-prompt-block")?.addEventListener("click", () => {
  if (pendingRedirectUrl) blockRedirectDomain(redirectDomainForUrl(pendingRedirectUrl));
  hideRedirectPrompt();
});

$("redirect-prompt-open")?.addEventListener("click", () => {
  const target = pendingRedirectUrl;
  hideRedirectPrompt();
  if (!target) return;
  unblockRedirectDomain(redirectDomainForUrl(target));
  navigateWebBrowser(target);
});

// Intercept unexpected ad/redirect popups while inside a screening room or browser
const nativeWindowOpen = window.open.bind(window);
window.open = function (...args) {
  const inRoom = !$("room-view")?.classList.contains("hidden");
  const inBrowse = !$("lobby-browse-pane")?.classList.contains("hidden");
  if ((inRoom || inBrowse) && shieldEnabled) {
    const candidate = String(args[0] || "");
    if (candidate && candidate !== "about:blank") {
      requestExternalRedirect(candidate);
    } else {
      shieldBlockedCount += 1;
      updateShieldUi();
    }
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
  const type = isHlsStreamUrl(cleanHref) ? "HLS" : "DIRECT";
  const lastSeg = urlObj.pathname.split("/").pop() || urlObj.host;
  const fallback =
    extractQueryMediaTitle(cleanHref) ||
    lastSeg.replace(/\.[^/.]+$/, "").replace(/[_-]+/g, " ").trim() ||
    urlObj.host;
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
  document.body.classList.toggle("in-room-view", view === "room");
  window.dispatchEvent(new CustomEvent("phasesync:viewchange", { detail: { view } }));
}

// --- Apple-style Animated Showcase Stage, Scroll Reveals & Shield Toggle ---
let showcaseDemoTimer = null;
let showcaseDemoSec = 6138; // 01:42:18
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
  const stage = $("showcase-art");
  if (!stage) return;
  stage.dataset.mode = key;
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


}

document.querySelectorAll(".showcase-tab").forEach((btn) => {
  btn.addEventListener("click", () => {
    const key = btn.dataset.showcase;
    const data = SHOWCASE_CONTENT[key];
    if (!data) return;
    document.querySelectorAll(".showcase-tab").forEach((b) => {
      b.classList.toggle("active", b === btn);
      b.setAttribute("aria-selected", String(b === btn));
    });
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

// Interactive 3-step Auth Tutorial leading directly into Google Sign-In
const AUTH_TUTORIAL_STEPS = [
  {
    title: "Watch in sync",
    body: "Open a room or enter a friend's code to watch together.",
  },
  {
    title: "Clear voice calls",
    body: "Video volume dips softly whenever someone speaks.",
  },
  {
    title: "Clean fullscreen chat",
    body: "Tap once for controls and reply without leaving the video.",
  },
];
let authTutStep = 0;

function renderAuthTutorial() {
  const step = AUTH_TUTORIAL_STEPS[authTutStep] || AUTH_TUTORIAL_STEPS[0];
  const isLast = authTutStep === AUTH_TUTORIAL_STEPS.length - 1;
  if ($("tut-kicker")) $("tut-kicker").textContent = `${authTutStep + 1} / ${AUTH_TUTORIAL_STEPS.length}`;
  if ($("tut-title")) $("tut-title").textContent = step.title;
  if ($("tut-body")) $("tut-body").textContent = step.body;
  if ($("tut-prev-btn")) $("tut-prev-btn").disabled = authTutStep === 0;
  if ($("tut-skip-btn")) $("tut-skip-btn").classList.toggle("hidden", isLast);
  if ($("tut-next-btn")) $("tut-next-btn").textContent = isLast ? "Sign in with Google" : "Next →";
  document.querySelectorAll(".tut-dot").forEach((dot) => {
    dot.classList.toggle("active", Number(dot.dataset.tutStep) === authTutStep);
  });
}

$("tut-prev-btn")?.addEventListener("click", () => {
  if (authTutStep > 0) {
    authTutStep -= 1;
    renderAuthTutorial();
  }
});
$("tut-skip-btn")?.addEventListener("click", () => {
  authTutStep = AUTH_TUTORIAL_STEPS.length - 1;
  renderAuthTutorial();
});
$("tut-next-btn")?.addEventListener("click", () => {
  if (authTutStep < AUTH_TUTORIAL_STEPS.length - 1) {
    authTutStep += 1;
    renderAuthTutorial();
  } else {
    $("google-signin-btn")?.click();
  }
});
document.querySelectorAll(".tut-dot").forEach((dot) => {
  dot.addEventListener("click", () => {
    authTutStep = Number(dot.dataset.tutStep) || 0;
    renderAuthTutorial();
  });
});
renderAuthTutorial();

$("shield-toggle-btn")?.addEventListener("click", () => {
  shieldEnabled = !shieldEnabled;
  try {
    localStorage.setItem("ps_shield_enabled", String(shieldEnabled));
  } catch {}
  updateShieldUi();
  showToast(shieldEnabled ? "Clean Shield enabled" : "Clean Shield paused");
});
updateShieldUi();

// --- Network Resilience & Modular Auth ---
let authObserverAttached = false;
let isAuthenticating = false;

function updateNetworkBanner(offline, customMessage = "") {
  const banner = $("network-banner");
  const text = $("network-banner-text");
  if (!banner) return;
  if (!offline) {
    banner.classList.add("hidden");
    return;
  }
  if (text) {
    text.textContent = customMessage || "Connection interrupted — offline mode";
  }
  banner.classList.remove("hidden");
}

function setAuthButtonsBusy(busy) {
  const btns = [$("google-signin-btn"), $("nav-signin-btn"), $("download-signin-btn")];
  for (const b of btns) {
    if (!b) continue;
    b.disabled = busy;
    b.setAttribute("aria-busy", busy ? "true" : "false");
  }
}

async function handleAuthUserChanged(user) {
  currentUser = user;
  const navBtn = $("nav-signin-btn");
  if (navBtn) navBtn.textContent = user ? "Open app" : "Sign in";
  const heroBtn = $("google-signin-btn");
  if (heroBtn) {
    const label = user ? "Open rooms" : "Get started";
    const span = heroBtn.querySelector("span");
    if (heroBtn.childNodes.length && heroBtn.firstChild?.nodeType === Node.TEXT_NODE) {
      heroBtn.firstChild.textContent = `${label} `;
    } else if (span && !heroBtn.textContent.includes("Get started")) {
      span.textContent = label;
    }
  }
  if (!user) {
    cleanupLobby();
    cleanupLibrary();
    cleanupFriends();
    cleanupHistory();
    userProfile = null;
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
  startFriendsListener();
  startHistoryListener();
  const urlRoom = normalizeCode(new URLSearchParams(location.search).get("room"));
  if (urlRoom.length === 6) {
    await joinAndOpenRoom(urlRoom);
  } else {
    openLobby();
  }
}

async function initBackend({ retry = false } = {}) {
  if (backendReady) return true;
  if (backendBootPromise && !retry) return backendBootPromise;

  backendBootPromise = (async () => {
    try {
      const services = await loadFirebaseServices();
      app = services.app;
      auth = services.auth;
      db = services.db;
      ({
        GoogleAuthProvider,
        onAuthStateChanged,
        signInWithPopup,
        signInWithRedirect,
        getRedirectResult,
        signOut,
      } = services.authApi);
      ({
        addDoc,
        arrayUnion,
        collection,
        deleteDoc,
        doc,
        getDoc,
        limitToLast,
        onSnapshot,
        orderBy,
        query,
        serverTimestamp,
        setDoc,
        updateDoc,
        where,
      } = services.fsApi);

      backendReady = true;
      backendBootError = "";
      if (navigator.onLine !== false) {
        updateNetworkBanner(false);
      }

      // Complete pending Google redirect sign-in on mobile/in-app browsers
      try {
        await getRedirectResult(auth);
        try {
          sessionStorage.removeItem("ps_auth_redirect_pending");
        } catch {}
      } catch (redirectErr) {
        try {
          sessionStorage.removeItem("ps_auth_redirect_pending");
        } catch {}
        showErrorBox("auth-error", redirectErr?.message || "Google Sign-In redirect failed.");
      }

      if (!authObserverAttached) {
        authObserverAttached = true;
        onAuthStateChanged(auth, handleAuthUserChanged);
      }
      return true;
    } catch (err) {
      backendReady = false;
      backendBootError = err?.message || "Unable to connect to Syncora services.";
      updateNetworkBanner(true, navigator.onLine === false ? "Connection interrupted — offline mode" : backendBootError);
      return false;
    } finally {
      backendBootPromise = null;
    }
  })();

  return backendBootPromise;
}

async function handleStartAuthOrLobby() {
  showErrorBox("auth-error", "");
  if (currentUser) {
    openLobby();
    return;
  }
  if (isAuthenticating) return;
  if (navigator.onLine === false) {
    updateNetworkBanner(true, "You are offline. Reconnect to sign in.");
    showErrorBox("auth-error", "No internet connection. Reconnect and tap Retry.");
    return;
  }

  isAuthenticating = true;
  setAuthButtonsBusy(true);
  try {
    const ready = await initBackend({ retry: true });
    if (!ready || !auth || !GoogleAuthProvider) {
      showErrorBox("auth-error", backendBootError || "Could not load sign-in service. Check your connection and retry.");
      return;
    }

    const provider = new GoogleAuthProvider();
    provider.setCustomParameters({ prompt: "select_account" });
    const browserEnv = isMobileOrEmbeddedBrowser();

    if (browserEnv.preferRedirect) {
      try {
        sessionStorage.setItem("ps_auth_redirect_pending", "1");
      } catch {}
      await signInWithRedirect(auth, provider);
      return;
    }

    try {
      await signInWithPopup(auth, provider);
    } catch (popupErr) {
      const code = String(popupErr?.code || "").toLowerCase();
      if (isPopupFallbackError(popupErr) || (browserEnv.isMobile && code === "auth/popup-closed-by-user")) {
        try {
          sessionStorage.setItem("ps_auth_redirect_pending", "1");
        } catch {}
        await signInWithRedirect(auth, provider);
        return;
      }
      if (code === "auth/popup-closed-by-user") {
        showToast("Sign-in cancelled");
        return;
      }
      throw popupErr;
    }
  } catch (err) {
    showErrorBox("auth-error", err?.message || "Google Sign-In failed.");
  } finally {
    isAuthenticating = false;
    setAuthButtonsBusy(false);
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
  cleanupFriends();
  cleanupHistory();
  cleanupLobby();
  userProfile = null;
  if (auth && signOut) {
    await signOut(auth);
  }
});

$("network-retry-btn")?.addEventListener("click", async () => {
  const btn = $("network-retry-btn");
  if (btn) btn.disabled = true;
  try {
    const ok = await initBackend({ retry: true });
    await pollVersionFeed(false);
    if (ok && navigator.onLine !== false) {
      updateNetworkBanner(false);
      if (activeRoomCode && activeRoom) {
        manualResync();
        if (voiceIntercom.isConnected()) {
          voiceIntercom.reconnectVoice();
        }
      }
      showToast("Reconnected");
    } else if (navigator.onLine === false) {
      updateNetworkBanner(true, "Still offline — check internet connection");
    }
  } finally {
    if (btn) btn.disabled = false;
  }
});

window.addEventListener("offline", () => {
  updateNetworkBanner(true, "Connection interrupted — offline mode");
});
window.addEventListener("online", () => {
  updateNetworkBanner(false);
  initBackend({ retry: true }).then((ok) => {
    if (ok && activeRoomCode && activeRoom) {
      manualResync();
      if (voiceIntercom.isConnected()) {
        voiceIntercom.reconnectVoice();
      }
    }
  });
  pollVersionFeed(false);
});

if (navigator.onLine === false) {
  updateNetworkBanner(true, "Offline mode — cached overview loaded");
}
initBackend();

function normalizeFriendCode(raw) {
  return String(raw || "")
    .toUpperCase()
    .replace(/[^A-Z0-9]/g, "")
    .slice(0, 8);
}

function generateFriendCode() {
  const chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const arr = new Uint8Array(6);
  crypto.getRandomValues(arr);
  return Array.from(arr, (b) => chars[b % chars.length]).join("");
}

function applyProfileHeaderUi() {
  const name = (userProfile?.displayName || displayName()).trim();
  const avatarRaw = sanitizeAvatarValue(userProfile?.photoUrl || photoUrl());
  if ($("lobby-user-name")) $("lobby-user-name").textContent = name;
  const imgEl = $("lobby-avatar");
  const fbEl = $("lobby-avatar-fallback");
  if (avatarRaw && !avatarRaw.startsWith("preset:")) {
    if (imgEl) {
      imgEl.src = avatarRaw;
      imgEl.classList.remove("hidden");
    }
    if (fbEl) fbEl.classList.add("hidden");
  } else {
    if (imgEl) imgEl.classList.add("hidden");
    if (fbEl) {
      fbEl.textContent = name.charAt(0).toUpperCase() || "G";
      fbEl.className = "avatar";
      if (avatarRaw.startsWith("preset:")) {
        fbEl.classList.add(`preset-${avatarRaw.slice(7)}`);
      }
      fbEl.classList.remove("hidden");
    }
  }
  const code = userProfile?.friendCode || "------";
  if ($("friends-my-code")) $("friends-my-code").textContent = code;
  if ($("profile-friend-code")) $("profile-friend-code").textContent = code;
}

const AVATAR_PRESETS = ["preset:silver", "preset:aurora", "preset:cobalt", "preset:emerald", "preset:amber", "preset:slate"];

function sanitizeAvatarValue(raw) {
  const s = String(raw || "").trim();
  if (!s) return "";
  if (AVATAR_PRESETS.includes(s)) return s;
  if (/^data:image\/(jpeg|jpg|png|webp);base64,[A-Za-z0-9+/=]+$/.test(s) && s.length <= 140000) return s;
  return safeHttpUrl(s);
}

function sanitizeUsernameValue(raw) {
  const clean = String(raw || "").trim().toLowerCase().replace(/^@+/, "").replace(/[^a-z0-9._]/g, "").slice(0, 30);
  return clean.length >= 3 ? clean : "";
}

function buildSocialUrl(platform, raw) {
  const clean = String(raw || "").trim();
  if (!clean) return "";
  if (/^https?:\/\//i.test(clean)) return safeHttpUrl(clean);
  const handle = clean.replace(/^@+/, "").trim();
  if (!handle) return "";
  if (platform === "tiktok") return `https://www.tiktok.com/@${encodeURIComponent(handle)}`;
  if (platform === "youtube") return `https://www.youtube.com/@${encodeURIComponent(handle)}`;
  if (platform === "instagram") return `https://www.instagram.com/${encodeURIComponent(handle)}`;
  return "";
}

function renderAvatarPreviewEl(target, rawPhoto, name) {
  if (!target) return;
  const clean = sanitizeAvatarValue(rawPhoto);
  target.className = "avatar avatar-lg";
  target.style.backgroundImage = "";
  target.textContent = "";
  if (clean && clean.startsWith("preset:")) {
    target.classList.add(`preset-${clean.slice(7)}`);
    target.textContent = (name || "G").charAt(0).toUpperCase();
  } else if (clean) {
    target.style.backgroundImage = `url("${clean}")`;
  } else {
    target.textContent = (name || "G").charAt(0).toUpperCase();
  }
}

function compressAvatarFileToDataUrl(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error("Could not read image."));
    reader.onload = () => {
      const img = new Image();
      img.onerror = () => reject(new Error("Invalid image file."));
      img.onload = () => {
        const size = 128;
        const canvas = document.createElement("canvas");
        canvas.width = size;
        canvas.height = size;
        const ctx = canvas.getContext("2d");
        const minDim = Math.min(img.width, img.height);
        const sx = (img.width - minDim) / 2;
        const sy = (img.height - minDim) / 2;
        ctx.drawImage(img, sx, sy, minDim, minDim, 0, 0, size, size);
        const dataUrl = canvas.toDataURL("image/jpeg", 0.76);
        if (dataUrl.length > 135000) {
          reject(new Error("Image too large. Choose a smaller photo."));
          return;
        }
        resolve(dataUrl);
      };
      img.src = String(reader.result || "");
    };
    reader.readAsDataURL(file);
  });
}

async function syncFriendCodeEntry(code, name, photo, bio, username = "", tiktok = "", youtube = "", instagram = "") {
  if (!currentUser || !/^[A-Z0-9]{6,8}$/.test(code)) return;
  try {
    const codeRef = doc(db, "friendCodes", code);
    const snap = await getDoc(codeRef);
    const safeName = String(name || displayName()).trim().slice(0, 60) || "Observer";
    const safeBio = String(bio || "").trim().slice(0, 160);
    const safePhoto = sanitizeAvatarValue(photo || photoUrl());
    const safeUsername = sanitizeUsernameValue(username);
    const common = {
      displayName: safeName,
      photoUrl: safePhoto,
      bio: safeBio,
      username: safeUsername,
      tiktok: String(tiktok || "").trim().slice(0, 120),
      youtube: String(youtube || "").trim().slice(0, 120),
      instagram: String(instagram || "").trim().slice(0, 120),
      updatedAt: serverTimestamp(),
    };
    if (snap.exists() && snap.data()?.userId === currentUser.uid) {
      await updateDoc(codeRef, common);
    } else if (!snap.exists()) {
      await setDoc(codeRef, {
        userId: currentUser.uid,
        code,
        ...common,
        createdAt: serverTimestamp(),
      });
    }
  } catch (err) {
    console.warn("Friend code sync error:", err);
  }
}

async function allocateUniqueFriendCode() {
  for (let i = 0; i < 6; i += 1) {
    const candidate = generateFriendCode();
    try {
      const snap = await getDoc(doc(db, "friendCodes", candidate));
      if (!snap.exists() || snap.data()?.userId === currentUser?.uid) return candidate;
    } catch {
      return candidate;
    }
  }
  return generateFriendCode();
}

let webOnboardingPrompted = false;
let pendingProfilePhoto = "";
let profileModalIsOnboarding = false;

async function upsertUserProfile(lastRoomCode = null) {
  if (!currentUser) return;
  try {
    const ref = doc(db, "users", currentUser.uid);
    const snap = await getDoc(ref);
    if (snap.exists()) {
      const existing = snap.data() || {};
      const existingName = String(existing.displayName || "").trim();
      const existingBio = String(existing.bio || "").slice(0, 160);
      const existingPhoto = sanitizeAvatarValue(existing.photoUrl || photoUrl());
      const existingUsername = sanitizeUsernameValue(existing.username || "");
      const existingTiktok = String(existing.tiktok || "").trim().slice(0, 120);
      const existingYoutube = String(existing.youtube || "").trim().slice(0, 120);
      const existingInstagram = String(existing.instagram || "").trim().slice(0, 120);
      let friendCode = normalizeFriendCode(existing.friendCode || "");
      if (friendCode.length < 6) {
        friendCode = await allocateUniqueFriendCode();
      }
      const nextName = existingName || displayName();
      const payload = {
        displayName: nextName.slice(0, 60),
        photoUrl: existingPhoto,
        bio: existingBio,
        friendCode,
        updatedAt: serverTimestamp(),
      };
      if (lastRoomCode) payload.lastRoomCode = lastRoomCode;
      await updateDoc(ref, payload);
      userProfile = { userId: currentUser.uid, ...existing, ...payload };
      await syncFriendCodeEntry(
        friendCode, nextName, existingPhoto, existingBio,
        existingUsername, existingTiktok, existingYoutube, existingInstagram
      );
    } else {
      const friendCode = await allocateUniqueFriendCode();
      const nextName = displayName().slice(0, 60);
      const nextPhoto = sanitizeAvatarValue(photoUrl());
      const payload = {
        userId: currentUser.uid,
        displayName: nextName,
        photoUrl: nextPhoto,
        bio: "",
        username: "",
        tiktok: "",
        youtube: "",
        instagram: "",
        profileCompleted: false,
        friendCode,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      };
      if (lastRoomCode) payload.lastRoomCode = lastRoomCode;
      await setDoc(ref, payload);
      userProfile = { ...payload };
      await syncFriendCodeEntry(friendCode, nextName, nextPhoto, "");
    }
    applyProfileHeaderUi();
    if (!webOnboardingPrompted && userProfile && !userProfile.profileCompleted && !userProfile.username) {
      webOnboardingPrompted = true;
      openProfileModal(true);
    }
  } catch (err) {
    console.warn("Profile sync error:", err);
  }
}

async function saveUserProfile({ displayNameRaw, bioRaw, usernameRaw, photoRaw, tiktokRaw, youtubeRaw, instagramRaw, completed = true }) {
  if (!currentUser) return;
  const nextName = String(displayNameRaw || "").trim().slice(0, 60);
  const nextBio = String(bioRaw || "").trim().slice(0, 160);
  const nextUsername = sanitizeUsernameValue(usernameRaw);
  const nextPhoto = sanitizeAvatarValue(photoRaw ?? userProfile?.photoUrl ?? photoUrl());
  const nextTiktok = String(tiktokRaw || "").trim().slice(0, 120);
  const nextYoutube = String(youtubeRaw || "").trim().slice(0, 120);
  const nextInstagram = String(instagramRaw || "").trim().slice(0, 120);
  if (!nextName) throw new Error("Display name is required.");
  const ref = doc(db, "users", currentUser.uid);
  const friendCode = normalizeFriendCode(userProfile?.friendCode || "") || (await allocateUniqueFriendCode());
  const payload = {
    displayName: nextName,
    bio: nextBio,
    username: nextUsername,
    photoUrl: nextPhoto,
    tiktok: nextTiktok,
    youtube: nextYoutube,
    instagram: nextInstagram,
    profileCompleted: Boolean(completed),
    friendCode,
    updatedAt: serverTimestamp(),
  };
  await updateDoc(ref, payload);
  userProfile = { ...(userProfile || {}), ...payload };
  await syncFriendCodeEntry(
    friendCode, nextName, nextPhoto, nextBio,
    nextUsername, nextTiktok, nextYoutube, nextInstagram
  );
  applyProfileHeaderUi();
}

// --- Friends & Watch History (synced with Android) ---
function cleanupFriends() {
  if (unsubFriends) {
    unsubFriends();
    unsubFriends = null;
  }
  friendsList = [];
  updateFriendsBadge();
}

function updateFriendsBadge() {
  const badge = $("lobby-friends-badge");
  if (badge) {
    badge.textContent = String(friendsList.length);
    badge.classList.toggle("hidden", friendsList.length === 0);
  }
  if ($("friends-count")) $("friends-count").textContent = String(friendsList.length);
}

function startFriendsListener() {
  cleanupFriends();
  if (!currentUser) return;
  const q = collection(db, "users", currentUser.uid, "friends");
  unsubFriends = onSnapshot(
    q,
    (snap) => {
      friendsList = snap.docs
        .map((d) => ({ friendUid: d.id, ...d.data() }))
        .sort((a, b) => String(a.displayName || "").localeCompare(String(b.displayName || "")));
      updateFriendsBadge();
      renderFriendsList();
      if (activeRoomCode) voiceIntercom.renderParticipants(currentParticipants);
    },
    (err) => console.warn("Friends listener error:", err)
  );
}

function renderFriendsList() {
  const host = $("friends-list");
  if (!host) return;
  host.replaceChildren();
  if (friendsList.length === 0) {
    const empty = el("div", "console-card");
    empty.style.gridColumn = "1 / -1";
    empty.style.alignItems = "center";
    empty.style.textAlign = "center";
    empty.appendChild(el("div", "micro", "NO FRIENDS YET"));
    empty.appendChild(el("p", "auth-desc", "Share your friend code from your profile or enter a friend's code above."));
    host.appendChild(empty);
    return;
  }
  for (const friend of friendsList) {
    const card = el("article", "friend-card");
    const safePhoto = sanitizeAvatarValue(friend.photoUrl || "");
    if (safePhoto && !safePhoto.startsWith("preset:")) {
      const img = el("img", "avatar");
      img.src = safePhoto;
      img.loading = "lazy";
      img.decoding = "async";
      img.alt = friend.displayName || "Friend";
      card.appendChild(img);
    } else {
      const av = el("div", "avatar", (friend.displayName || "F").charAt(0).toUpperCase());
      if (safePhoto.startsWith("preset:")) av.classList.add(`preset-${safePhoto.slice(7)}`);
      card.appendChild(av);
    }
    const meta = el("div", "friend-card-meta");
    meta.appendChild(el("strong", "", friend.displayName || "Friend"));
    const bits = [];
    if (friend.username) bits.push(`@${friend.username}`);
    if (friend.bio || friend.friendCode) bits.push(friend.bio || friend.friendCode);
    meta.appendChild(el("span", "", bits.join(" · ") || "Connected"));
    const socials = [
      ["TikTok", buildSocialUrl("tiktok", friend.tiktok)],
      ["YouTube", buildSocialUrl("youtube", friend.youtube)],
      ["IG", buildSocialUrl("instagram", friend.instagram)],
    ].filter(([, url]) => Boolean(url));
    if (socials.length > 0) {
      const sRow = el("div", "friend-socials");
      for (const [label, url] of socials) {
        const a = el("a", "friend-social-chip", label);
        a.href = url;
        a.target = "_blank";
        a.rel = "noopener noreferrer";
        sRow.appendChild(a);
      }
      meta.appendChild(sRow);
    }
    card.appendChild(meta);
    const rmBtn = el("button", "btn-ghost btn-compact", "Remove");
    rmBtn.type = "button";
    rmBtn.addEventListener("click", () => removeFriend(friend.friendUid));
    card.appendChild(rmBtn);
    host.appendChild(card);
  }
}

function isFriendUid(uid) {
  return Boolean(uid) && friendsList.some((f) => f.friendUid === uid);
}

async function addFriendByCode(rawCode) {
  showErrorBox("friends-error", "");
  if (!currentUser) return;
  const code = normalizeFriendCode(rawCode);
  if (code.length < 6 || code.length > 8) {
    showErrorBox("friends-error", "Enter a valid 6-8 character friend code.");
    return;
  }
  if (code === userProfile?.friendCode) {
    showErrorBox("friends-error", "That is your own friend code.");
    return;
  }
  const snap = await getDoc(doc(db, "friendCodes", code));
  if (!snap.exists()) {
    showErrorBox("friends-error", `No user found for code ${code}.`);
    return;
  }
  const entry = snap.data() || {};
  if (!entry.userId || entry.userId === currentUser.uid) {
    showErrorBox("friends-error", "Cannot add yourself as a friend.");
    return;
  }
  const fRef = doc(db, "users", currentUser.uid, "friends", entry.userId);
  const fSnap = await getDoc(fRef);
  const basePayload = {
    friendCode: code,
    displayName: String(entry.displayName || "Friend").slice(0, 60),
    photoUrl: sanitizeAvatarValue(entry.photoUrl || ""),
    bio: String(entry.bio || "").slice(0, 160),
    username: sanitizeUsernameValue(entry.username || ""),
    tiktok: String(entry.tiktok || "").trim().slice(0, 120),
    youtube: String(entry.youtube || "").trim().slice(0, 120),
    instagram: String(entry.instagram || "").trim().slice(0, 120),
    updatedAt: serverTimestamp(),
  };
  if (fSnap.exists()) {
    await updateDoc(fRef, basePayload);
  } else {
    await setDoc(fRef, {
      friendUid: entry.userId,
      ...basePayload,
      createdAt: serverTimestamp(),
    });
  }
  $("friend-code-input").value = "";
  showToast(`Added ${basePayload.displayName} as a friend`);
}

async function addParticipantAsFriend(peer) {
  if (!currentUser || !peer?.userId || peer.userId === currentUser.uid) return;
  try {
    const fRef = doc(db, "users", currentUser.uid, "friends", peer.userId);
    const fSnap = await getDoc(fRef);
    const basePayload = {
      friendCode: "",
      displayName: String(peer.displayName || "Friend").slice(0, 60),
      photoUrl: safeHttpUrl(peer.photoUrl || ""),
      bio: "",
      updatedAt: serverTimestamp(),
    };
    if (fSnap.exists()) {
      await updateDoc(fRef, basePayload);
    } else {
      await setDoc(fRef, {
        friendUid: peer.userId,
        ...basePayload,
        createdAt: serverTimestamp(),
      });
    }
    showToast(`Added ${basePayload.displayName}`);
  } catch (err) {
    showToast(err?.message || "Unable to add friend.");
  }
}

async function removeFriend(friendUid) {
  if (!currentUser || !friendUid) return;
  try {
    await deleteDoc(doc(db, "users", currentUser.uid, "friends", friendUid));
    showToast("Friend removed");
  } catch (err) {
    showToast(err?.message || "Unable to remove friend.");
  }
}

function cleanupHistory() {
  if (unsubHistory) {
    unsubHistory();
    unsubHistory = null;
  }
  historyList = [];
}

function startHistoryListener() {
  cleanupHistory();
  if (!currentUser) return;
  const q = collection(db, "users", currentUser.uid, "history");
  unsubHistory = onSnapshot(
    q,
    (snap) => {
      historyList = snap.docs
        .map((d) => ({ id: d.id, ...d.data() }))
        .sort((a, b) => (b.updatedAt?.toMillis?.() || Date.now()) - (a.updatedAt?.toMillis?.() || Date.now()))
        .slice(0, 40);
      renderHistoryList();
    },
    (err) => console.warn("History listener error:", err)
  );
}

function computeHistoryEntryId(mediaUrl) {
  let h = 2166136261;
  const s = String(mediaUrl || "");
  for (let i = 0; i < s.length; i += 1) {
    h ^= s.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return `h_${(h >>> 0).toString(36)}`;
}

async function recordWatchHistory(room) {
  if (!currentUser || !room || !room.mediaUrl || room.mediaType === "NONE") return;
  const safeUrl = safeHttpUrl(room.mediaUrl);
  if (!safeUrl || safeUrl.length < 8) return;
  const allowedTypes = new Set(["YOUTUBE", "DIRECT", "HLS"]);
  const mediaType = allowedTypes.has(room.mediaType) ? room.mediaType : "DIRECT";
  const dedupeKey = `${room.roomCode || ""}|${safeUrl}`;
  if (dedupeKey === lastRecordedHistoryKey) return;
  lastRecordedHistoryKey = dedupeKey;
  try {
    const entryId = computeHistoryEntryId(safeUrl);
    const hRef = doc(db, "users", currentUser.uid, "history", entryId);
    const snap = await getDoc(hRef);
    const poster = resolvedPosterUrl(room);
    const safePoster = poster && poster.length >= 8 ? poster.slice(0, 1000) : "";
    const pos = Math.max(0, Math.min(86400000, Math.round(Number(room.positionMs) || 0)));
    const mutablePayload = {
      title: String(room.mediaTitle || room.title || "Watch Party").slice(0, 120),
      mediaUrl: safeUrl.slice(0, 1000),
      posterUrl: safePoster,
      mediaType,
      youtubeId: String(room.youtubeId || "").slice(0, 32),
      roomCode: String(room.roomCode || activeRoomCode || "").slice(0, 16),
      positionMs: pos,
      updatedAt: serverTimestamp(),
    };
    if (snap.exists()) {
      await updateDoc(hRef, mutablePayload);
    } else {
      await setDoc(hRef, {
        ownerUid: currentUser.uid,
        ...mutablePayload,
        createdAt: serverTimestamp(),
      });
    }
  } catch (err) {
    console.warn("History record error:", err);
  }
}

async function deleteHistoryEntry(entryId) {
  if (!currentUser || !entryId) return;
  try {
    await deleteDoc(doc(db, "users", currentUser.uid, "history", entryId));
  } catch (err) {
    showToast(err?.message || "Unable to remove history item.");
  }
}

function renderHistoryList() {
  const host = $("history-list");
  if (!host) return;
  host.replaceChildren();
  if (historyList.length === 0) {
    const empty = el("div", "console-card");
    empty.style.alignItems = "center";
    empty.style.textAlign = "center";
    empty.appendChild(el("div", "micro", "NO WATCH HISTORY YET"));
    empty.appendChild(el("p", "auth-desc", "Videos you load or play inside a room appear here automatically."));
    host.appendChild(empty);
    return;
  }
  for (const item of historyList) {
    const row = el("article", "history-card");
    const poster = resolvedPosterUrl(item);
    if (poster) {
      const img = el("img", "history-thumb");
      img.src = poster;
      img.loading = "lazy";
      img.decoding = "async";
      img.alt = "";
      img.onerror = () => {
        const fb = el("div", "history-thumb history-thumb-fallback", item.mediaType || "VIDEO");
        img.replaceWith(fb);
      };
      row.appendChild(img);
    } else {
      row.appendChild(el("div", "history-thumb history-thumb-fallback", item.mediaType || "VIDEO"));
    }
    const meta = el("div", "history-meta");
    meta.appendChild(el("strong", "", item.title || "Watch Party"));
    const bits = [item.mediaType || "VIDEO"];
    if (item.positionMs > 0) bits.push(formatTimecode(item.positionMs));
    if (item.roomCode) bits.push(item.roomCode);
    meta.appendChild(el("span", "", bits.join(" · ")));
    row.appendChild(meta);
    const watchBtn = el("button", "btn-outline btn-compact", "Watch");
    watchBtn.type = "button";
    watchBtn.addEventListener("click", () => {
      if (item.roomCode && /^[A-Z0-9]{6}$/.test(item.roomCode)) {
        joinAndOpenRoom(item.roomCode);
      } else {
        $("create-title-input").value = item.title || "";
        $("create-url-input").value = item.mediaUrl || "";
        $("create-poster-input").value = poster || "";
        $("create-modal").classList.remove("hidden");
      }
    });
    row.appendChild(watchBtn);
    const delBtn = el("button", "btn-ghost btn-compact", "Remove");
    delBtn.type = "button";
    delBtn.addEventListener("click", () => deleteHistoryEntry(item.id));
    row.appendChild(delBtn);
    host.appendChild(row);
  }
}

// Profile modal & Friends UI bindings
function highlightSelectedPreset(val) {
  document.querySelectorAll(".avatar-preset-btn").forEach((btn) => {
    btn.classList.toggle("selected", btn.dataset.preset === val);
  });
}

function openProfileModal(isOnboarding = false) {
  profileModalIsOnboarding = Boolean(isOnboarding);
  applyProfileHeaderUi();
  showErrorBox("profile-error", "");
  pendingProfilePhoto = sanitizeAvatarValue(userProfile?.photoUrl || photoUrl());
  const nameVal = userProfile?.displayName || displayName();
  $("profile-name-input").value = nameVal;
  if ($("profile-username-input")) $("profile-username-input").value = userProfile?.username || "";
  $("profile-bio-input").value = userProfile?.bio || "";
  if ($("profile-tiktok-input")) $("profile-tiktok-input").value = userProfile?.tiktok || "";
  if ($("profile-youtube-input")) $("profile-youtube-input").value = userProfile?.youtube || "";
  if ($("profile-instagram-input")) $("profile-instagram-input").value = userProfile?.instagram || "";
  if ($("profile-modal-title")) {
    $("profile-modal-title").textContent = profileModalIsOnboarding ? "Set up your profile" : "Your profile";
  }
  if ($("profile-modal-sub")) {
    $("profile-modal-sub").textContent = profileModalIsOnboarding
      ? "Choose a photo, display name, username & optional socials."
      : "Synced with Android · pick a photo, username & socials.";
  }
  if ($("profile-code-wrap")) $("profile-code-wrap").classList.toggle("hidden", profileModalIsOnboarding);
  if ($("profile-cancel-btn")) $("profile-cancel-btn").textContent = profileModalIsOnboarding ? "Skip" : "Cancel";
  if ($("profile-save-btn")) $("profile-save-btn").textContent = profileModalIsOnboarding ? "Save & continue" : "Save profile";
  highlightSelectedPreset(pendingProfilePhoto);
  renderAvatarPreviewEl($("profile-avatar-preview"), pendingProfilePhoto, nameVal);
  $("profile-modal").classList.remove("hidden");
}
$("open-profile-btn")?.addEventListener("click", () => openProfileModal(false));
document.querySelectorAll(".avatar-preset-btn").forEach((btn) => {
  btn.addEventListener("click", () => {
    pendingProfilePhoto = btn.dataset.preset || "";
    highlightSelectedPreset(pendingProfilePhoto);
    renderAvatarPreviewEl($("profile-avatar-preview"), pendingProfilePhoto, $("profile-name-input")?.value || displayName());
  });
});
$("profile-photo-file")?.addEventListener("change", async (e) => {
  const file = e.target?.files?.[0];
  if (!file) return;
  showErrorBox("profile-error", "");
  try {
    pendingProfilePhoto = await compressAvatarFileToDataUrl(file);
    highlightSelectedPreset("");
    renderAvatarPreviewEl($("profile-avatar-preview"), pendingProfilePhoto, $("profile-name-input")?.value || displayName());
  } catch (err) {
    showErrorBox("profile-error", err?.message || "Could not process photo.");
  }
});
$("profile-cancel-btn")?.addEventListener("click", async () => {
  $("profile-modal").classList.add("hidden");
  if (profileModalIsOnboarding && currentUser) {
    profileModalIsOnboarding = false;
    try {
      await updateDoc(doc(db, "users", currentUser.uid), {
        profileCompleted: true,
        updatedAt: serverTimestamp(),
      });
      if (userProfile) userProfile.profileCompleted = true;
    } catch {}
  }
});
$("profile-copy-code-btn")?.addEventListener("click", async () => {
  const code = userProfile?.friendCode || "";
  if (!code) return;
  try {
    await navigator.clipboard.writeText(code);
    showToast(`Copied friend code ${code}`);
  } catch {
    showToast(`Friend code: ${code}`);
  }
});
$("friends-copy-code-btn")?.addEventListener("click", async () => {
  const code = userProfile?.friendCode || "";
  if (!code) return;
  try {
    await navigator.clipboard.writeText(code);
    showToast(`Copied friend code ${code}`);
  } catch {
    showToast(`Friend code: ${code}`);
  }
});
$("profile-save-btn")?.addEventListener("click", async () => {
  showErrorBox("profile-error", "");
  try {
    await saveUserProfile({
      displayNameRaw: $("profile-name-input").value,
      usernameRaw: $("profile-username-input")?.value || "",
      bioRaw: $("profile-bio-input").value,
      photoRaw: pendingProfilePhoto,
      tiktokRaw: $("profile-tiktok-input")?.value || "",
      youtubeRaw: $("profile-youtube-input")?.value || "",
      instagramRaw: $("profile-instagram-input")?.value || "",
      completed: true,
    });
    profileModalIsOnboarding = false;
    $("profile-modal").classList.add("hidden");
    showToast("Profile saved");
  } catch (err) {
    showErrorBox("profile-error", err?.message || "Unable to save profile.");
  }
});
$("add-friend-btn")?.addEventListener("click", () => {
  addFriendByCode($("friend-code-input").value).catch((err) => {
    showErrorBox("friends-error", err?.message || "Unable to add friend.");
  });
});
$("add-friend-form")?.addEventListener("submit", (e) => {
  e.preventDefault();
  addFriendByCode($("friend-code-input").value).catch((err) => {
    showErrorBox("friends-error", err?.message || "Unable to add friend.");
  });
});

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
    $("lobby-browse-pane")?.classList.toggle("hidden", lobbyTab !== "browse");
    $("lobby-library-pane").classList.toggle("hidden", lobbyTab !== "library");
    $("lobby-friends-pane")?.classList.toggle("hidden", lobbyTab !== "friends");
    $("lobby-history-pane")?.classList.toggle("hidden", lobbyTab !== "history");
    $("open-add-library-btn").classList.toggle("hidden", lobbyTab !== "library");
    if (lobbyTab === "friends") renderFriendsList();
    if (lobbyTab === "history") renderHistoryList();
    if (lobbyTab === "browse") syncBrowserShieldUi();
  });
});

// --- Built-in Web Video Browser ---
const webBrowserHistory = [];
let webBrowserDetected = null;
let explorerPageVideos = [];
let explorerNetworkVideos = [];
let detachExplorerNetworkObserver = null;
let detachIframeRedirectGuard = null;

function syncBrowserShieldUi() {
  const btn = $("browser-shield-btn");
  const lbl = $("browser-shield-label");
  if (btn) btn.classList.toggle("active", shieldEnabled);
  if (lbl) lbl.textContent = shieldEnabled ? "Shield on" : "Shield off";
}

const WEB_BROWSER_HOME_URL = "https://www.google.com/?hl=en";
let browserHlsInstance = null;
let selectedSearchEngine = "google";

const SEARCH_ENGINE_HINTS = {
  google: "Search Google or paste YouTube, Vimeo, HLS, MP4...",
  youtube: "Search YouTube videos & streams...",
  archive: "Search Archive.org open films...",
  vimeo: "Search Vimeo HD films...",
  direct: "Paste direct HLS (.m3u8), MP4, WebM, or embed link...",
};

function resolveWebBrowserUrl(raw, engine = selectedSearchEngine) {
  const trimmed = String(raw || "").trim();
  if (!trimmed) return "";
  if (/^https?:\/\//i.test(trimmed)) return trimmed;
  if (trimmed.includes(".") && !trimmed.includes(" ")) return `https://${trimmed}`;
  const q = encodeURIComponent(trimmed);
  if (engine === "youtube") return `https://www.youtube.com/results?search_query=${q}`;
  if (engine === "archive") return `https://archive.org/search?query=${q}`;
  if (engine === "vimeo") return `https://vimeo.com/search?q=${q}`;
  return `https://www.google.com/search?hl=en&q=${q}`;
}

function showBrowserStartHome() {
  destroyBrowserHls();
  const empty = $("browser-empty");
  const frame = $("browser-frame");
  const video = $("browser-video-preview");
  const input = $("browser-url-input");
  const extLink = $("browser-external-link");
  if (video) {
    video.pause();
    video.src = "";
    video.classList.add("hidden");
  }
  if (frame) {
    frame.src = "about:blank";
    frame.classList.add("hidden");
  }
  if (empty) empty.classList.remove("hidden");
  if (input) input.value = "";
  if (extLink) extLink.href = WEB_BROWSER_HOME_URL;
  setBrowserDetectedMedia(null);
  showErrorBox("browser-error", "");
}

function extractEmbeddableVideo(target) {
  const vimeoMatch = target.match(/vimeo\.com\/(?:video\/)?(\d{6,12})/i);
  if (vimeoMatch) return { provider: "VIMEO", embedUrl: `https://player.vimeo.com/video/${vimeoMatch[1]}`, label: `Vimeo · ${vimeoMatch[1]}` };
  const dmMatch = target.match(/dailymotion\.com\/video\/([a-zA-Z0-9]+)/i) || target.match(/dai\.ly\/([a-zA-Z0-9]+)/i);
  if (dmMatch) return { provider: "DAILYMOTION", embedUrl: `https://www.dailymotion.com/embed/video/${dmMatch[1]}`, label: `Dailymotion · ${dmMatch[1]}` };
  const streamableMatch = target.match(/streamable\.com\/(?:e\/)?([a-zA-Z0-9]+)/i);
  if (streamableMatch) return { provider: "STREAMABLE", embedUrl: `https://streamable.com/e/${streamableMatch[1]}`, label: `Streamable · ${streamableMatch[1]}` };
  const okMatch = target.match(/ok\.ru\/video(?:embed)?\/(\d+)/i);
  if (okMatch) return { provider: "OK.RU", embedUrl: `https://ok.ru/videoembed/${okMatch[1]}`, label: `OK.ru · ${okMatch[1]}` };
  const archiveMatch = target.match(/archive\.org\/details\/([^/?#]+)/i);
  if (archiveMatch && archiveMatch[1].toLowerCase() !== "movies") {
    return { provider: "ARCHIVE", embedUrl: `https://archive.org/embed/${archiveMatch[1]}`, label: `Archive · ${archiveMatch[1]}` };
  }
  const twitchClipMatch = target.match(/clips\.twitch\.tv\/([a-zA-Z0-9_-]+)/i);
  if (twitchClipMatch) {
    return { provider: "TWITCH", embedUrl: `https://clips.twitch.tv/embed?clip=${twitchClipMatch[1]}&parent=${location.hostname}`, label: `Twitch Clip` };
  }
  return null;
}

function isFrameBlockedHost(host, fullUrl = "") {
  const blocked = ["google.com", "www.google.com", "youtube.com", "www.youtube.com", "m.youtube.com", "tiktok.com", "www.tiktok.com", "instagram.com", "www.instagram.com", "facebook.com", "www.facebook.com"];
  if (blocked.some((h) => host === h || host.endsWith(`.${h}`))) return true;
  if ((host === "vimeo.com" || host === "www.vimeo.com") && fullUrl.includes("/search")) return true;
  return false;
}

function setBrowserDetectedMedia(parsed) {
  webBrowserDetected = parsed || null;
  if (!parsed) explorerPageVideos = [];
  updateExplorerCount();
  const bar = $("browser-detected-bar");
  const thumb = $("browser-detected-thumb");
  const typeEl = $("browser-detected-type");
  const titleEl = $("browser-detected-title");
  if (!bar) return;
  if (!webBrowserDetected) {
    bar.classList.add("hidden");
    return;
  }
  const poster = resolvedPosterUrl({
    ...webBrowserDetected,
    mediaType: webBrowserDetected.mediaType || webBrowserDetected.type,
  });
  if (thumb) {
    if (poster) {
      thumb.src = poster;
      thumb.classList.remove("hidden");
    } else {
      thumb.classList.add("hidden");
    }
  }
  if (typeEl) typeEl.textContent = webBrowserDetected.type || "VIDEO";
  if (titleEl) titleEl.textContent = webBrowserDetected.suggestedTitle || "Supported video";
  bar.classList.remove("hidden");
}

let explorerFilter = "ALL";

function upsertNetworkExplorerVideo(entry) {
  if (!entry?.url) return;
  const idx = explorerNetworkVideos.findIndex((item) => item.url === entry.url);
  if (idx >= 0) {
    const prev = explorerNetworkVideos[idx];
    if (prev.type === "VIDEO" && entry.type && entry.type !== "VIDEO") prev.type = entry.type;
    if (!prev.contentType && entry.contentType) prev.contentType = entry.contentType;
    if (prev.title === "Video" && entry.title && entry.title !== "Video") prev.title = entry.title;
    return;
  }
  explorerNetworkVideos.push(entry);
  updateExplorerCount();
  if ($("video-explorer-dialog")?.open) renderVideoExplorer(false);
}

function resetNetworkExplorerObserver() {
  if (detachExplorerNetworkObserver) {
    detachExplorerNetworkObserver();
    detachExplorerNetworkObserver = null;
  }
  if (detachIframeRedirectGuard) {
    detachIframeRedirectGuard();
    detachIframeRedirectGuard = null;
  }
  explorerNetworkVideos = [];
}

function explorerCandidates() {
  const candidates = [];
  if (webBrowserDetected) candidates.push(webBrowserDetected);
  for (const video of [...explorerPageVideos, ...explorerNetworkVideos]) {
    const existing = candidates.find((item) => item.normalizedUrl === video.url);
    if (existing) {
      if (!existing.posterUrl && video.poster) existing.posterUrl = video.poster;
      if (!existing.width && video.width) existing.width = video.width;
      if (!existing.height && video.height) existing.height = video.height;
      if (!existing.duration && video.duration) existing.duration = video.duration;
      if ((!existing.displayType || existing.displayType === "VIDEO") && video.type && video.type !== "VIDEO") {
        existing.displayType = video.type;
      }
      continue;
    }
    try {
      const parsed = parseMediaUrl(video.url, video.title);
      candidates.push({
        ...parsed,
        displayType: video.type || parsed.type,
        posterUrl: video.poster || "",
        width: video.width || 0,
        height: video.height || 0,
        duration: video.duration || 0,
        source: video.source || "DOM",
      });
    } catch {
      // The player does not support every media address.
    }
  }
  return candidates;
}

function updateExplorerCount() {
  const count = $("video-explorer-count");
  if (count) count.textContent = String(explorerCandidates().length);
}

function readAccessiblePageVideos() {
  const frame = $("browser-frame");
  explorerPageVideos = [];
  if (frame && !frame.classList.contains("hidden")) {
    try {
      const page = frame.contentDocument;
      if (page && page.URL !== "about:blank") {
        explorerPageVideos = explorePageMedia(page, frame.contentWindow);
        if (frame.contentWindow) {
          if (detachExplorerNetworkObserver) detachExplorerNetworkObserver();
          detachExplorerNetworkObserver = attachNetworkMediaObserver(
            frame.contentWindow,
            upsertNetworkExplorerVideo
          );
          if (detachIframeRedirectGuard) detachIframeRedirectGuard();
          detachIframeRedirectGuard = attachRedirectGuard(
            frame.contentWindow,
            requestExternalRedirect
          );
        }
      }
    } catch {
      // Cross-origin pages are not accessible to the web app.
    }
  }
  updateExplorerCount();
}

function formatExplorerDuration(sec) {
  const s = Math.max(0, Math.round(sec || 0));
  const m = Math.floor(s / 60);
  const rem = s % 60;
  return `${String(m).padStart(2, "0")}:${String(rem).padStart(2, "0")}`;
}

function renderVideoExplorer(refreshPage = true) {
  if (refreshPage) readAccessiblePageVideos();
  const list = $("video-explorer-list");
  const description = $("video-explorer-description");
  if (!list) return;
  list.replaceChildren();
  const allVideos = explorerCandidates();
  const hlsCount = allVideos.filter((v) => v.type === "HLS" || v.displayType === "HLS").length;
  const mp4Count = allVideos.filter((v) => v.type === "DIRECT" && v.displayType !== "EMBED").length;

  let filterBar = $("video-explorer-filters");
  if (!filterBar && list.parentElement) {
    filterBar = document.createElement("div");
    filterBar.id = "video-explorer-filters";
    filterBar.className = "video-explorer-filters";
    list.parentElement.insertBefore(filterBar, list);
  }
  if (filterBar) {
    filterBar.replaceChildren();
    if (allVideos.length > 0 && (hlsCount > 0 || mp4Count > 0)) {
      const tabs = [["ALL", `All (${allVideos.length})`]];
      if (mp4Count > 0) tabs.push(["DIRECT", `MP4 / Video (${mp4Count})`]);
      if (hlsCount > 0) tabs.push(["HLS", `HLS (${hlsCount})`]);
      for (const [key, label] of tabs) {
        const chip = document.createElement("button");
        chip.type = "button";
        chip.className = `video-explorer-chip${explorerFilter === key ? " active" : ""}`;
        chip.textContent = label;
        chip.addEventListener("click", () => {
          explorerFilter = key;
          renderVideoExplorer();
        });
        filterBar.append(chip);
      }
    }
  }

  const videos =
    explorerFilter === "HLS"
      ? allVideos.filter((v) => v.type === "HLS" || v.displayType === "HLS")
      : explorerFilter === "DIRECT"
      ? allVideos.filter((v) => v.type === "DIRECT" && v.displayType !== "EMBED")
      : allVideos;

  if (description) {
    description.textContent = allVideos.length
      ? "Choose a detected MP4, HLS/M3U8, or video link to watch together."
      : "No shareable video found. Open a direct MP4/HLS link or try a same-origin page that allows embedded playback.";
  }

  for (const video of videos) {
    const row = document.createElement("div");
    row.className = "video-explorer-item";

    const main = document.createElement("div");
    main.className = "video-explorer-item-main";

    const thumb = document.createElement("div");
    thumb.className = "video-explorer-thumb";
    const poster = resolvedPosterUrl({
      ...video,
      mediaType: video.mediaType || video.type,
    });
    if (poster) {
      const img = document.createElement("img");
      img.src = poster;
      img.alt = "";
      img.loading = "lazy";
      thumb.append(img);
    } else {
      thumb.textContent = (video.displayType || video.type || "VIDEO").slice(0, 6);
    }

    const info = document.createElement("div");
    info.className = "video-explorer-info";
    const title = document.createElement("strong");
    title.textContent = video.suggestedTitle || "Video";

    const metaBits = [video.displayType || video.type || "VIDEO"];
    try {
      const u = new URL(video.normalizedUrl);
      metaBits.push(u.hostname.replace(/^www\./, ""));
    } catch {}
    if (video.width > 0 && video.height > 0) metaBits.push(`${video.width}x${video.height}`);
    if (video.duration > 0) metaBits.push(formatExplorerDuration(video.duration));
    const kind = document.createElement("small");
    kind.textContent = metaBits.join(" · ");

    const pathEl = document.createElement("span");
    pathEl.className = "video-explorer-path";
    try {
      const u = new URL(video.normalizedUrl);
      pathEl.textContent = (u.pathname + u.search).slice(0, 80);
    } catch {
      pathEl.textContent = video.normalizedUrl.slice(0, 80);
    }

    info.append(title, kind, pathEl);
    main.append(thumb, info);

    const actions = document.createElement("div");
    actions.className = "video-explorer-actions";

    const copyBtn = document.createElement("button");
    copyBtn.type = "button";
    copyBtn.className = "btn-ghost btn-compact";
    copyBtn.textContent = "Copy link";
    copyBtn.addEventListener("click", async () => {
      try {
        await navigator.clipboard.writeText(video.normalizedUrl);
        copyBtn.textContent = "Copied";
        setTimeout(() => { copyBtn.textContent = "Copy link"; }, 1600);
      } catch {
        showToast("Unable to copy link");
      }
    });

    const watch = document.createElement("button");
    watch.type = "button";
    watch.className = "btn-solid btn-compact";
    watch.textContent = "Watch together";
    watch.addEventListener("click", () => {
      setBrowserDetectedMedia(video);
      $("video-explorer-dialog")?.close();
      $("browser-watch-btn")?.click();
    });

    actions.append(copyBtn, watch);
    row.append(main, actions);
    list.append(row);
  }
}

$("browser-frame")?.addEventListener("load", readAccessiblePageVideos);
$("video-explorer-btn")?.addEventListener("click", () => {
  explorerFilter = "ALL";
  renderVideoExplorer();
  $("video-explorer-dialog")?.showModal();
});
$("video-explorer-close")?.addEventListener("click", () => $("video-explorer-dialog")?.close());

function destroyBrowserHls() {
  if (browserHlsInstance) {
    try { browserHlsInstance.destroy(); } catch {}
    browserHlsInstance = null;
  }
}

function navigateWebBrowser(rawInput, pushHistory = true) {
  showErrorBox("browser-error", "");
  destroyBrowserHls();
  const target = resolveWebBrowserUrl(rawInput);
  if (!target) return;
  explorerPageVideos = [];
  resetNetworkExplorerObserver();
  const input = $("browser-url-input");
  const empty = $("browser-empty");
  const frame = $("browser-frame");
  const video = $("browser-video-preview");
  const extLink = $("browser-external-link");
  if (input) input.value = target;
  if (extLink) extLink.href = target;

  let host = "";
  try {
    host = new URL(target).hostname.toLowerCase();
  } catch {
    showErrorBox("browser-error", "Enter a valid http:// or https:// address.");
    return;
  }
  if (shieldEnabled && BLOCKED_AD_HOSTS.some((h) => host === h || host.endsWith(`.${h}`))) {
    showErrorBox("browser-error", "Blocked known ad or redirect host by Clean Shield.");
    return;
  }
  unblockRedirectDomain(registrableDomain(host));

  if (pushHistory && webBrowserHistory[webBrowserHistory.length - 1] !== target) {
    webBrowserHistory.push(target);
  }

  let parsed = null;
  try {
    parsed = parseMediaUrl(target);
  } catch {
    parsed = null;
  }
  const embedOther = extractEmbeddableVideo(target);
  const isHls = isHlsStreamUrl(target);
  const isDirectVideo = !isHls && isDirectVideoUrl(target);
  const isYoutube = Boolean(parsed?.youtubeId);

  if (isYoutube || isDirectVideo || isHls) {
    setBrowserDetectedMedia(parsed);
  } else if (embedOther) {
    setBrowserDetectedMedia({
      normalizedUrl: target,
      type: embedOther.provider,
      mediaType: "DIRECT",
      youtubeId: "",
      suggestedTitle: embedOther.label,
    });
  } else {
    setBrowserDetectedMedia(null);
  }

  if (isDirectVideo && video && frame) {
    empty?.classList.add("hidden");
    frame.classList.add("hidden");
    frame.src = "about:blank";
    video.src = parsed?.normalizedUrl || target;
    video.classList.remove("hidden");
  } else if (isHls && video && frame) {
    empty?.classList.add("hidden");
    frame.classList.add("hidden");
    frame.src = "about:blank";
    const hlsUrl = parsed?.normalizedUrl || target;
    if (window.Hls?.isSupported?.()) {
      browserHlsInstance = new window.Hls({ lowLatencyMode: false, maxBufferLength: 20 });
      browserHlsInstance.loadSource(hlsUrl);
      browserHlsInstance.attachMedia(video);
    } else {
      video.src = hlsUrl;
    }
    video.classList.remove("hidden");
  } else if (isYoutube && frame && video) {
    empty?.classList.add("hidden");
    video.pause();
    video.src = "";
    video.classList.add("hidden");
    frame.src = `https://www.youtube-nocookie.com/embed/${parsed.youtubeId}?rel=0`;
    frame.classList.remove("hidden");
  } else if (embedOther && frame && video) {
    empty?.classList.add("hidden");
    video.pause();
    video.src = "";
    video.classList.add("hidden");
    frame.src = embedOther.embedUrl;
    frame.classList.remove("hidden");
  } else if (isFrameBlockedHost(host, target) && frame && video) {
    video.pause();
    video.src = "";
    video.classList.add("hidden");
    frame.classList.add("hidden");
    frame.src = "about:blank";
    empty?.classList.remove("hidden");
    window.open(target, "_blank", "noopener,noreferrer");
    showToast("Opened in browser tab (site blocks web iframes)");
  } else if (frame && video) {
    empty?.classList.add("hidden");
    video.pause();
    video.src = "";
    video.classList.add("hidden");
    frame.src = target;
    frame.classList.remove("hidden");
  }
}

document.querySelectorAll(".engine-pill").forEach((pill) => {
  pill.addEventListener("click", () => {
    selectedSearchEngine = pill.dataset.engine || "google";
    document.querySelectorAll(".engine-pill").forEach((p) => p.classList.toggle("active", p === pill));
    const startInput = $("browser-start-input");
    if (startInput) startInput.placeholder = SEARCH_ENGINE_HINTS[selectedSearchEngine] || SEARCH_ENGINE_HINTS.google;
  });
});

$("browser-start-form")?.addEventListener("submit", (e) => {
  e.preventDefault();
  const q = $("browser-start-input")?.value || "";
  if (!q.trim()) return;
  navigateWebBrowser(resolveWebBrowserUrl(q, selectedSearchEngine));
});

$("browser-go-btn")?.addEventListener("click", () => {
  const val = $("browser-url-input")?.value || "";
  if (!val.trim()) {
    showBrowserStartHome();
    return;
  }
  navigateWebBrowser(val);
});
$("browser-home-btn")?.addEventListener("click", () => showBrowserStartHome());
$("browser-url-input")?.addEventListener("keydown", (e) => {
  if (e.key === "Enter") {
    e.preventDefault();
    const val = $("browser-url-input")?.value || "";
    if (!val.trim()) showBrowserStartHome();
    else navigateWebBrowser(val);
  }
});
$("browser-back-btn")?.addEventListener("click", () => {
  if (webBrowserHistory.length > 1) {
    webBrowserHistory.pop();
    navigateWebBrowser(webBrowserHistory[webBrowserHistory.length - 1], false);
  } else {
    webBrowserHistory.length = 0;
    showBrowserStartHome();
  }
});
$("browser-shield-btn")?.addEventListener("click", () => {
  shieldEnabled = !shieldEnabled;
  try {
    localStorage.setItem("ps_shield_enabled", String(shieldEnabled));
  } catch {}
  updateShieldUi();
  syncBrowserShieldUi();
  showToast(shieldEnabled ? "Clean Shield enabled" : "Clean Shield paused");
});
document.querySelectorAll(".browser-quick-chip").forEach((chip) => {
  chip.addEventListener("click", () => navigateWebBrowser(chip.dataset.browseUrl || ""));
});
$("browser-watch-btn")?.addEventListener("click", async () => {
  if (!currentUser || !webBrowserDetected) return;
  showErrorBox("browser-error", "");
  const btn = $("browser-watch-btn");
  if (btn) btn.disabled = true;
  try {
    const parsed = webBrowserDetected;
    const posterUrl = resolvedPosterUrl({
      ...parsed,
      mediaType: parsed.mediaType || parsed.type,
    });
    const title = (parsed.suggestedTitle || "Watch Party").slice(0, 80);
    const code = await allocateRoomCode();
    await setDoc(doc(db, "rooms", code), {
      hostUid: currentUser.uid,
      title,
      memberUids: [currentUser.uid],
      mediaUrl: parsed.normalizedUrl,
      mediaTitle: parsed.suggestedTitle,
      mediaType: parsed.type,
      youtubeId: parsed.youtubeId || "",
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
    await sendSystemMessage(code, `Created Watch Room ${code}`);
    await sendSystemMessage(code, `Loaded ${parsed.suggestedTitle}`);
    await upsertUserProfile(code);
    enterRoom(code);
  } catch (err) {
    showErrorBox("browser-error", err?.message || "Unable to open watch room.");
  } finally {
    if (btn) btn.disabled = false;
  }
});
syncBrowserShieldUi();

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
      img.decoding = "async";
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
  voiceIntercom.upsertParticipant(false, false, false, false);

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
        voiceIntercom.renderParticipants(currentParticipants);
        const voiceCount = currentParticipants.filter((p) => p.inVoice).length;
        $("voice-tab-btn").textContent = voiceCount > 0 ? `Voice (${voiceCount})` : "Voice";
        voiceIntercom.syncVoicePeers(currentParticipants);
        recomputeAudioDucking();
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
  if (voiceIntercom.isConnected()) {
    await voiceIntercom.leaveVoice();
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

  let leftRows;
  let rightRows;
  if (fsKbLang === "ar") {
    leftRows = [
      ["ض", "ص", "ث", "ق", "ف", "غ"],
      ["ش", "س", "ي", "ب", "ل", "ا"],
      ["ئ", "ء", "ؤ", "ر", "لا"],
    ];
    rightRows = [
      ["ع", "ه", "خ", "ح", "ج", "د"],
      ["ت", "ن", "م", "ك", "ط"],
      ["ى", "ة", "و", "ز", "ظ"],
    ];
  } else if (fsKbLang === "num") {
    leftRows = [
      ["1", "2", "3", "4", "5"],
      ["-", "/", ":", ";", "("],
      [".", ",", "?", "!", "'"],
    ];
    rightRows = [
      ["6", "7", "8", "9", "0"],
      [")", "$", "&", "@", "\""],
      ["[", "]", "{", "}"],
    ];
  } else {
    leftRows = [
      ["q", "w", "e", "r", "t"],
      ["a", "s", "d", "f", "g"],
      ["z", "x", "c"],
    ];
    rightRows = [
      ["y", "u", "i", "o", "p"],
      ["h", "j", "k", "l"],
      ["v", "b", "n", "m"],
    ];
  }

  const leftWing = el("div", "kb-wing kb-wing-left");
  const rightWing = el("div", "kb-wing kb-wing-right");

  const appendCharRows = (wing, rows, isLeft) => {
    rows.forEach((chars, rowIdx) => {
      const row = el("div", "kb-row");
      if (isLeft && fsKbLang === "en" && rowIdx === 2) {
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
      if (!isLeft && rowIdx === 2) {
        row.appendChild(makeKbKey("⌫", "kb-fn", backspaceFsInput));
      }
      wing.appendChild(row);
    });
  };

  appendCharRows(leftWing, leftRows, true);
  appendCharRows(rightWing, rightRows, false);

  const leftBottom = el("div", "kb-row");
  if (fsKbLang === "en") {
    leftBottom.appendChild(makeKbKey("AR", "kb-fn", () => { fsKbLang = "ar"; renderCustomKeyboard(); }));
    leftBottom.appendChild(makeKbKey("123", "kb-fn", () => { fsKbLang = "num"; renderCustomKeyboard(); }));
  } else if (fsKbLang === "ar") {
    leftBottom.appendChild(makeKbKey("EN", "kb-fn", () => { fsKbLang = "en"; renderCustomKeyboard(); }));
    leftBottom.appendChild(makeKbKey("123", "kb-fn", () => { fsKbLang = "num"; renderCustomKeyboard(); }));
  } else {
    leftBottom.appendChild(makeKbKey("EN", "kb-fn", () => { fsKbLang = "en"; renderCustomKeyboard(); }));
    leftBottom.appendChild(makeKbKey("AR", "kb-fn", () => { fsKbLang = "ar"; renderCustomKeyboard(); }));
  }
  leftBottom.appendChild(
    makeKbKey(fsKbLang === "ar" ? "مسافة" : "Space", "kb-space", () => insertTextIntoFsInput(" "))
  );
  leftWing.appendChild(leftBottom);

  const rightBottom = el("div", "kb-row");
  rightBottom.appendChild(
    makeKbKey(fsKbLang === "ar" ? "مسافة" : "Space", "kb-space", () => insertTextIntoFsInput(" "))
  );
  rightBottom.appendChild(
    makeKbKey("Clear", "kb-fn", () => {
      $("fs-chat-input").value = "";
      syncComposerButtons(true);
    })
  );
  rightBottom.appendChild(
    makeKbKey(fsKbLang === "ar" ? "إرسال" : "Send", "kb-send", () => sendChat(true))
  );
  rightWing.appendChild(rightBottom);

  host.appendChild(leftWing);
  host.appendChild(rightWing);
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
  } else if (e.key === "ArrowLeft" || e.key === "MediaRewind") {
    e.preventDefault();
    seekRelative(-10000);
    bumpFsHudActivity();
  } else if (e.key === "ArrowRight" || e.key === "MediaFastForward") {
    e.preventDefault();
    seekRelative(10000);
    bumpFsHudActivity();
  } else if ((e.key === "ArrowUp" || e.key === "ArrowDown") && isFullscreenActive) {
    bumpFsHudActivity();
  } else if (e.key === "MediaPlayPause" || e.key === "MediaPlay" || e.key === "MediaPause") {
    e.preventDefault();
    togglePlayPause();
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
  recordWatchHistory(room);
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

let lastSyncWriteAtMs = 0;
let lastSyncWritePlaying = null;
let lastSyncWriteRate = 1.0;
let lastSyncWritePosMs = -1;

async function pushPlaybackState(playing, positionMs, rate) {
  if (!activeRoomCode || !activeRoom || !currentUser) return;
  const safePlaying = Boolean(playing);
  const safePos = Math.max(0, Math.min(86400000, Math.round(positionMs || 0)));
  const safeRate = Math.max(0.25, Math.min(4.0, Number(rate) || 1.0));
  const nowMs = Date.now();
  const elapsed = nowMs - lastSyncWriteAtMs;
  const sameMode = lastSyncWritePlaying === safePlaying && Math.abs(lastSyncWriteRate - safeRate) < 0.01;
  const expectedPrev = safePlaying && lastSyncWritePosMs >= 0 ? lastSyncWritePosMs + elapsed * safeRate : lastSyncWritePosMs;
  const posDelta = expectedPrev >= 0 ? Math.abs(safePos - expectedPrev) : Infinity;
  if (sameMode && elapsed < 1200 && posDelta < 450) return;

  lastSyncWriteAtMs = nowMs;
  lastSyncWritePlaying = safePlaying;
  lastSyncWriteRate = safeRate;
  lastSyncWritePosMs = safePos;

  const prevSeq = lastAppliedSeq;
  const nextSeq = Math.floor(Number(activeRoom.syncSeq) || 0) + 1;
  lastAppliedSeq = nextSeq;
  const sendStartMs = Date.now();
  try {
    await updateDoc(doc(db, "rooms", activeRoomCode), {
      playing: safePlaying,
      positionMs: safePos,
      playbackRate: safeRate,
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

function updateAudioDuckPill() {
  const ducking = audioDuckFactor < 0.99 && !mediaMuted && mediaVolume > 0;
  $("audio-duck-pill")?.classList.toggle("hidden", !ducking);
  $("fs-duck-pill")?.classList.toggle("hidden", !ducking);
}

function recomputeAudioDucking() {
  let target = 1.0;
  const remoteFirestoreSpeaking = currentParticipants.some(
    (p) => p.inVoice && p.userId !== currentUser?.uid && p.speaking && !p.micMuted
  );
  if (isRecordingVoiceNote || Boolean(playingVoiceMsgId)) {
    target = 0.15;
  } else if (
    voiceIntercom.isConnected() &&
    !voiceIntercom.isDeafened() &&
    (voiceIntercom.isRemoteSpeaking() || remoteFirestoreSpeaking)
  ) {
    target = 0.22;
  }

  if (target < audioDuckFactor - 0.01) {
    clearTimeout(audioDuckRestoreTimer);
    audioDuckRestoreTimer = null;
    audioDuckFactor = target;
    applyMediaVolume();
    updateAudioDuckPill();
  } else if (target > audioDuckFactor + 0.01) {
    if (!audioDuckRestoreTimer) {
      audioDuckRestoreTimer = setTimeout(() => {
        audioDuckRestoreTimer = null;
        audioDuckFactor = target;
        applyMediaVolume();
        updateAudioDuckPill();
      }, 650);
    }
  } else {
    updateAudioDuckPill();
  }
}

function applyMediaVolume() {
  const userVol = Math.max(0, Math.min(100, Math.round(mediaVolume)));
  const effectiveVol = mediaMuted || userVol === 0
    ? 0
    : Math.max(2, Math.min(100, Math.round(userVol * audioDuckFactor)));
  const iconSvg = mediaMuted || userVol === 0 ? SVG_ICONS.volMute : userVol < 50 ? SVG_ICONS.volLow : SVG_ICONS.volHigh;
  setBtnSvg($("mute-media-btn"), iconSvg);
  setBtnSvg($("fs-mute-btn"), iconSvg);
  const inlineVol = $("inline-vol-slider");
  const fsVol = $("fs-vol-slider");
  if (inlineVol) {
    inlineVol.value = String(mediaMuted ? 0 : userVol);
    setSliderPct(inlineVol);
  }
  if (fsVol) {
    fsVol.value = String(mediaMuted ? 0 : userVol);
    setSliderPct(fsVol);
  }

  const vid = $("native-video");
  if (vid) {
    vid.volume = effectiveVol / 100;
    vid.muted = mediaMuted || userVol === 0;
  }
  if (ytPlayer) {
    try {
      if (mediaMuted || userVol === 0) ytPlayer.mute?.();
      else {
        ytPlayer.unMute?.();
        ytPlayer.setVolume?.(effectiveVol);
      }
    } catch {}
  }
  updateAudioDuckPill();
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

// Animated dual-wave phase lock oscilloscope (paused when out of room / fullscreen / hidden, throttled on mobile)
let lastPhaseWaveMs = 0;
function drawPhaseWave(now = 0) {
  const inRoom = !$("room-view")?.classList.contains("hidden");
  const isLowPower = document.body.classList.contains("low-power-mode") || (navigator.deviceMemory && navigator.deviceMemory <= 4);
  const frameGap = isLowPower ? 55 : 22;
  const canvas = $("phase-wave-canvas");
  if (canvas && inRoom && !document.hidden && !isFullscreenActive && now - lastPhaseWaveMs >= frameGap) {
    lastPhaseWaveMs = now;
    const dpr = Math.min(window.devicePixelRatio || 1, isLowPower ? 1.5 : 2);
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

    phaseAnimPhase += (localPlaying ? 0.08 : 0.025) * (isLowPower ? 1.5 : 1);
    const phaseShift = Math.max(-1, Math.min(1, localDriftMs / 1800)) * Math.PI * 0.85;
    const freq = 2.6 * Math.PI * 2;
    const steps = isLowPower ? 32 : 48;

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

    strokeWave("#c9d2df", 0, Math.abs(localDriftMs) < 120 ? 0.35 : 0.72);
    const peerColor =
      syncStatus === "LOCKED"
        ? "#34b26c"
        : syncStatus === "DRIFT"
          ? "#dca53c"
          : syncStatus === "NUDGING" || syncStatus === "SYNCING"
            ? "#c9d2df"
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
  recordWatchHistory({
    roomCode: activeRoomCode,
    mediaUrl: parsed.normalizedUrl,
    mediaTitle: parsed.suggestedTitle,
    mediaType: parsed.type,
    youtubeId: parsed.youtubeId,
    posterUrl,
    positionMs: 0,
  });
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
  recomputeAudioDucking();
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
  recomputeAudioDucking();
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
  recomputeAudioDucking();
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

// --- Participants & WebRTC Voice Intercom (delegated to ./voice-rtc.js) ---
const voiceIntercom = createVoiceIntercom({
  $,
  el,
  showToast,
  showErrorBox,
  safeHttpUrl,
  onRemoteSpeakingChange: () => recomputeAudioDucking(),
  getServices: () =>
    backendReady
      ? {
          db,
          fsApi: {
            addDoc,
            collection,
            deleteDoc,
            doc,
            onSnapshot,
            query,
            serverTimestamp,
            setDoc,
            where,
          },
        }
      : null,
  getSession: () => ({
    activeRoomCode,
    currentUser,
    displayName,
    photoUrl,
    getParticipants: () => currentParticipants,
    isFriend: isFriendUid,
    onAddFriend: addParticipantAsFriend,
  }),
});
voiceIntercom.bindUiEvents();

window.addEventListener("pagehide", () => {
  if (voiceIntercom.isConnected()) {
    voiceIntercom.leaveVoice().catch(() => {});
  }
});

// --- Live Release Sync (updates APK links, version badge & prompts open tabs to reload on new deploys) ---
let loadedWebBuildKey = null;
let latestSeenBuildKey = null;
let dismissedWebBuildKey = null;

function isSafeReleaseUrl(raw) {
  try {
    const u = new URL(String(raw || ""));
    const path = u.pathname.toLowerCase();
    return (
      u.protocol === "https:" &&
      (u.hostname === "github.com" || u.hostname === "syncora-studio.github.io" || u.hostname === "vedir12.github.io") &&
      (path.startsWith("/syncora-studio/syncora") || path.startsWith("/vedir12/testjuu"))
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
    const label = buildNum > 0
      ? `Update v${versionLabel} (#${buildNum}) ready`
      : `Update v${versionLabel} ready`;
    const inActiveRoom = Boolean($("room-view") && !$("room-view").classList.contains("hidden"));
    if (text) text.textContent = inActiveRoom ? label : `${label} — refreshing...`;
    banner?.classList.remove("hidden");

    if (!inActiveRoom && !window.__syncoraAutoReloadTimer) {
      let left = 5;
      window.__syncoraAutoReloadTimer = setInterval(async () => {
        left -= 1;
        if (left > 0) {
          if (text) text.textContent = `${label} — refreshing in ${left}s`;
          return;
        }
        clearInterval(window.__syncoraAutoReloadTimer);
        window.__syncoraAutoReloadTimer = null;
        try {
          if ("caches" in window) {
            const keys = await caches.keys();
            await Promise.all(keys.map((k) => caches.delete(k)));
          }
        } catch {}
        location.reload();
      }, 1000);
    }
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

$("update-reload-btn")?.addEventListener("click", async () => {
  if (window.__syncoraAutoReloadTimer) {
    clearInterval(window.__syncoraAutoReloadTimer);
    window.__syncoraAutoReloadTimer = null;
  }
  try {
    if ("caches" in window) {
      const keys = await caches.keys();
      await Promise.all(keys.map((k) => caches.delete(k)));
    }
  } catch {}
  location.reload();
});
$("update-dismiss-btn")?.addEventListener("click", () => {
  if (window.__syncoraAutoReloadTimer) {
    clearInterval(window.__syncoraAutoReloadTimer);
    window.__syncoraAutoReloadTimer = null;
  }
  dismissedWebBuildKey = latestSeenBuildKey;
  $("update-banner")?.classList.add("hidden");
});

pollVersionFeed(true);
setInterval(() => {
  if (!document.hidden) pollVersionFeed(false);
}, 60 * 1000);
window.addEventListener("focus", () => pollVersionFeed(false));
document.addEventListener("visibilitychange", () => {
  if (!document.hidden) pollVersionFeed(false);
});

