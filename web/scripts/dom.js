import { STICKERS } from "./content.js";

export const $ = (id) => document.getElementById(id);

export function el(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined && text !== null) node.textContent = String(text);
  return node;
}

// Static hardcoded inline SVG icons only — never pass untrusted/user input here.
export const SVG_ICONS = {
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

export function setBtnSvg(btn, svgMarkup) {
  if (!btn || btn.dataset.svgMarkup === svgMarkup) return;
  btn.innerHTML = svgMarkup;
  btn.dataset.svgMarkup = svgMarkup;
}

export function setSliderPct(slider) {
  if (!slider) return;
  const min = Number(slider.min || 0);
  const max = Number(slider.max || 100);
  const val = Number(slider.value || 0);
  const pct = max > min ? Math.max(0, Math.min(100, ((val - min) / (max - min)) * 100)) : 0;
  slider.style.setProperty("--pct", `${pct.toFixed(1)}%`);
}

export function safeHttpUrl(raw) {
  try {
    const u = new URL(String(raw || "").trim());
    return u.protocol === "https:" || u.protocol === "http:" ? u.href : "";
  } catch {
    return "";
  }
}

export function findSticker(id) {
  if (!id) return null;
  return STICKERS.find((s) => s.id === id) || null;
}

export function extractYouTubeIdFromUrl(raw) {
  const s = String(raw || "").trim();
  if (!s) return "";
  if (/^[a-zA-Z0-9_-]{11}$/.test(s)) return s;
  try {
    const u = new URL(s);
    const host = u.hostname.toLowerCase().replace(/^www\./, "").replace(/^m\./, "");
    if (host === "youtu.be") {
      const id = u.pathname.split("/").filter(Boolean)[0] || "";
      return /^[a-zA-Z0-9_-]{11}$/.test(id) ? id : "";
    }
    if (host === "youtube.com" || host === "music.youtube.com" || host === "youtube-nocookie.com") {
      const v = u.searchParams.get("v") || "";
      if (/^[a-zA-Z0-9_-]{11}$/.test(v)) return v;
      const parts = u.pathname.split("/").filter(Boolean);
      const markerIdx = parts.findIndex((p) => ["embed", "shorts", "live", "v"].includes(p));
      if (markerIdx >= 0 && /^[a-zA-Z0-9_-]{11}$/.test(parts[markerIdx + 1] || "")) {
        return parts[markerIdx + 1];
      }
    }
  } catch {
    return "";
  }
  return "";
}

export function resolvedPosterUrl(item) {
  const explicit = safeHttpUrl(item?.posterUrl || "");
  if (explicit) return explicit;
  const ytId = /^[a-zA-Z0-9_-]{11}$/.test(item?.youtubeId || "")
    ? item.youtubeId
    : extractYouTubeIdFromUrl(item?.mediaUrl || "");
  if (ytId) {
    return `https://i.ytimg.com/vi/${ytId}/hqdefault.jpg`;
  }
  return "";
}

export function showToast(msg) {
  const t = $("toast");
  if (!t) return;
  t.textContent = msg;
  t.classList.remove("hidden");
  clearTimeout(showToast._timer);
  showToast._timer = setTimeout(() => t.classList.add("hidden"), 2800);
}

export function showErrorBox(id, msg) {
  const box = $(id);
  if (!box) return;
  if (!msg) {
    box.classList.add("hidden");
    box.textContent = "";
    return;
  }
  box.textContent = msg;
  box.classList.remove("hidden");
}

export function normalizeCode(raw) {
  return String(raw || "")
    .toUpperCase()
    .replace(/[^A-Z0-9]/g, "")
    .slice(0, 6);
}

export function generateRoomCode() {
  const chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const arr = new Uint8Array(6);
  crypto.getRandomValues(arr);
  return Array.from(arr, (b) => chars[b % chars.length]).join("");
}

export function formatTimecode(ms, tenths = false) {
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

export function formatDrift(ms) {
  const clamped = Math.max(-99999, Math.min(99999, Math.round(ms)));
  const sign = clamped > 0 ? "+" : "";
  if (Math.abs(clamped) >= 1000) return `${sign}${(clamped / 1000).toFixed(1)}s`;
  return `${sign}${clamped}ms`;
}

export function formatShortSec(ms) {
  const s = Math.max(0, Math.floor((ms || 0) / 1000));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;
}

export function normalizeFriendCode(raw) {
  return String(raw || "")
    .toUpperCase()
    .replace(/[^A-Z0-9]/g, "")
    .slice(0, 8);
}

export function generateFriendCode() {
  const chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const arr = new Uint8Array(6);
  crypto.getRandomValues(arr);
  return Array.from(arr, (b) => chars[b % chars.length]).join("");
}

export const AVATAR_PRESETS = ["preset:silver", "preset:aurora", "preset:cobalt", "preset:emerald", "preset:amber", "preset:slate"];

export function sanitizeAvatarValue(raw) {
  const s = String(raw || "").trim();
  if (!s) return "";
  if (AVATAR_PRESETS.includes(s)) return s;
  if (/^data:image\/(jpeg|jpg|png|webp);base64,[A-Za-z0-9+/=]+$/.test(s) && s.length <= 140000) return s;
  return safeHttpUrl(s);
}

export function sanitizeUsernameValue(raw) {
  const clean = String(raw || "").trim().toLowerCase().replace(/^@+/, "").replace(/[^a-z0-9._]/g, "").slice(0, 30);
  return clean.length >= 3 ? clean : "";
}

export function buildSocialUrl(platform, raw) {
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

export function renderAvatarPreviewEl(target, rawPhoto, name) {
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

export function compressAvatarFileToDataUrl(file) {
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

export const SYNCORA_AUDIO_PREFIX = "SYNCORA_AUDIO:";

export function isAudioControlMessage(msg) {
  return String(msg?.text || "").trim().startsWith(SYNCORA_AUDIO_PREFIX);
}

export function isSafeReleaseUrl(raw) {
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
