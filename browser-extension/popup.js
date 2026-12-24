const DEFAULT_SYNCORA_URL = "https://syncora-studio.github.io/syncora";
const LEGACY_PREVIEW_HOST_RE = /^https?:\/\/ais-(?:pre|dev)-[^/]+\.run\.app/i;

const STRINGS = {
  ar: {
    dir: "rtl",
    title: "مستكشف الفيديو",
    count: (n) => `${n} فيديو مكتشف`,
    appUrl: "رابط تطبيق Syncora للويب",
    roomCode: "رمز الغرفة (اختياري للبث المباشر)",
    saveSettings: "حفظ الإعدادات",
    resetUrl: "الرابط الرسمي",
    filterAll: "الكل",
    filterEmbed: "تضمين",
    mainBadge: "رئيسي",
    embedBadge: "مشغل مضمّن",
    liveBadge: "مباشر",
    shortBadge: "مقطع قصير",
    smallBadge: "حجم صغير",
    adBadge: "إعلان",
    save: "حفظ للمكتبة",
    cast: "فتح في الغرفة",
    copy: "نسخ",
    copied: "تم النسخ!",
    copyFailed: "تعذر النسخ",
    invalidUrl: "الرابط يجب أن يبدأ بـ https:// أو http://",
    hiddenSection: (n) => `مقاطع مخفية (${n})`,
    empty: "لم يتم اكتشاف فيديو رئيسي بعد.\nشغّل الفيديو داخل الصفحة لثانية ثم اضغط إعادة الفحص ↻.",
    savedSettings: "تم حفظ الإعدادات",
    resetSettings: "تمت استعادة رابط Syncora الرسمي",
    durMinutes: (m, s) => (m > 0 ? `${m} دقيقة` : `${s} ث`),
  },
  en: {
    dir: "ltr",
    title: "Video Explorer",
    count: (n) => `${n} video(s) found`,
    appUrl: "Syncora Web App URL",
    roomCode: "Room code (optional for instant open)",
    saveSettings: "Save settings",
    resetUrl: "Official URL",
    filterAll: "All",
    filterEmbed: "Embed",
    mainBadge: "MAIN",
    embedBadge: "Embedded player",
    liveBadge: "LIVE",
    shortBadge: "Short clip",
    smallBadge: "Tiny file",
    adBadge: "Ad/noise",
    save: "Save",
    cast: "Open in Room",
    copy: "Copy",
    copied: "Copied!",
    copyFailed: "Copy failed",
    invalidUrl: "URL must start with https:// or http://",
    hiddenSection: (n) => `Auto-hidden (${n})`,
    empty: "No main video detected yet.\nPlay the video on the page for a moment, then click rescan ↻.",
    savedSettings: "Settings saved",
    resetSettings: "Restored official Syncora URL",
    durMinutes: (m, s) => (m > 0 ? `${m} min` : `${s}s`),
  },
  fr: {
    dir: "ltr",
    title: "Explorateur vidéo",
    count: (n) => `${n} vidéo(s) trouvée(s)`,
    appUrl: "URL Web Syncora",
    roomCode: "Code de salle (optionnel)",
    saveSettings: "Enregistrer",
    resetUrl: "URL officielle",
    filterAll: "Tout",
    filterEmbed: "Intégré",
    mainBadge: "PRINCIPAL",
    embedBadge: "Lecteur intégré",
    liveBadge: "DIRECT",
    shortBadge: "Clip court",
    smallBadge: "Petit fichier",
    adBadge: "Publicité",
    save: "Enregistrer",
    cast: "Ouvrir en salle",
    copy: "Copier",
    copied: "Copié !",
    copyFailed: "Échec de copie",
    invalidUrl: "L'URL doit commencer par https:// ou http://",
    hiddenSection: (n) => `Masqués automatiquement (${n})`,
    empty: "Aucune vidéo principale détectée.\nLancez la vidéo sur la page puis cliquez sur actualiser ↻.",
    savedSettings: "Paramètres enregistrés",
    resetSettings: "URL officielle Syncora restaurée",
    durMinutes: (m, s) => (m > 0 ? `${m} min` : `${s}s`),
  },
  es: {
    dir: "ltr",
    title: "Explorador de video",
    count: (n) => `${n} video(s) encontrados`,
    appUrl: "URL Web de Syncora",
    roomCode: "Código de sala (opcional)",
    saveSettings: "Guardar ajustes",
    resetUrl: "URL oficial",
    filterAll: "Todo",
    filterEmbed: "Incrustado",
    mainBadge: "PRINCIPAL",
    embedBadge: "Reproductor incrustado",
    liveBadge: "EN VIVO",
    shortBadge: "Clip corto",
    smallBadge: "Archivo pequeño",
    adBadge: "Anuncio",
    save: "Guardar",
    cast: "Abrir en sala",
    copy: "Copiar",
    copied: "¡Copiado!",
    copyFailed: "Error al copiar",
    invalidUrl: "La URL debe empezar por https:// o http://",
    hiddenSection: (n) => `Ocultos automáticamente (${n})`,
    empty: "No se detectó ningún video principal.\nReproduce el video un instante y pulsa actualizar ↻.",
    savedSettings: "Ajustes guardados",
    resetSettings: "URL oficial de Syncora restaurada",
    durMinutes: (m, s) => (m > 0 ? `${m} min` : `${s}s`),
  },
};

function detectBrowserLang() {
  const sys = String(navigator.language || "en").toLowerCase().slice(0, 2);
  return STRINGS[sys] ? sys : "en";
}

let state = {
  lang: detectBrowserLang(),
  appUrl: DEFAULT_SYNCORA_URL,
  roomCode: "",
  filter: "ALL",
  showHidden: false,
  items: [],
  activeTabId: null,
};

const probedVideos = new Set();
const $ = (id) => document.getElementById(id);

function showToast(text) {
  const el = $("toast");
  el.textContent = text;
  el.classList.remove("hidden");
  clearTimeout(showToast._timer);
  showToast._timer = setTimeout(() => el.classList.add("hidden"), 2200);
}

function formatBytes(bytes) {
  if (!bytes || bytes <= 0) return "";
  if (bytes >= 1024 * 1024 * 1024) return `${(bytes / (1024 * 1024 * 1024)).toFixed(1)} GB`;
  if (bytes >= 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  return `${Math.round(bytes / 1024)} KB`;
}

function formatDuration(sec, lang) {
  if (!sec || sec <= 0) return "";
  const totalSec = Math.round(sec);
  const h = Math.floor(totalSec / 3600);
  const m = Math.floor((totalSec % 3600) / 60);
  const s = totalSec % 60;
  const clock = h > 0
    ? `${h}:${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`
    : `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
  const t = STRINGS[lang] || STRINGS.en;
  const totalMin = Math.round(totalSec / 60);
  if (totalSec >= 60) {
    return `${clock} · ${t.durMinutes(totalMin, totalSec)}`;
  }
  return `${clock} · ${t.durMinutes(0, totalSec)}`;
}

function qualityLabel(item) {
  if (item.height >= 2160) return "4K";
  if (item.height >= 1440) return "1440p";
  if (item.height >= 1080) return "1080p";
  if (item.height >= 720) return "720p";
  if (item.height >= 480) return "480p";
  if (item.height >= 360) return "360p";
  return item.format || "VIDEO";
}

function encodePayload(obj) {
  const json = JSON.stringify(obj);
  const bytes = new TextEncoder().encode(json);
  let bin = "";
  for (const b of bytes) bin += String.fromCharCode(b);
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function sanitizeAppUrl(raw) {
  const candidate = String(raw || "").trim() || DEFAULT_SYNCORA_URL;
  if (LEGACY_PREVIEW_HOST_RE.test(candidate)) return DEFAULT_SYNCORA_URL;
  try {
    const u = new URL(candidate);
    if (u.protocol === "https:" || u.protocol === "http:") {
      return u.href.replace(/\/+$/, "");
    }
  } catch {
    // Fallback below.
  }
  return "";
}

async function resolveTargetBaseUrl() {
  const configured = sanitizeAppUrl(state.appUrl) || DEFAULT_SYNCORA_URL;
  try {
    const tabs = await chrome.tabs.query({});
    const configuredOrigin = new URL(configured).origin;
    const matchTab = tabs.find((tab) => {
      const u = String(tab.url || "");
      if (!u.startsWith("http")) return false;
      try {
        const parsed = new URL(u);
        return (
          parsed.origin === configuredOrigin ||
          parsed.hostname === "syncora-studio.github.io" ||
          (parsed.hostname.includes("syncora") && parsed.pathname.includes("syncora"))
        );
      } catch {
        return false;
      }
    });
    if (matchTab?.url) {
      const parsed = new URL(matchTab.url);
      if (parsed.hostname === "syncora-studio.github.io") {
        return `${parsed.origin}/syncora`;
      }
      return `${parsed.origin}${parsed.pathname.replace(/\/+$/, "")}`;
    }
  } catch {
    // Fallback to configured URL.
  }
  return configured;
}

async function openSyncoraAction(action, item) {
  const base = await resolveTargetBaseUrl();
  const payload = {
    action,
    url: item.url,
    title: String(item.title || "Video").trim().slice(0, 120) || "Video",
    poster: item.poster || "",
    roomCode: state.roomCode ? state.roomCode.toUpperCase() : "",
  };
  const encoded = encodePayload(payload);
  let target = `${base}/#syncora_import=${encoded}`;
  try {
    const u = new URL(base);
    const cleanPath = u.pathname.replace(/\/+$/, "");
    u.pathname = cleanPath || "/";
    u.search = "";
    u.hash = `syncora_import=${encoded}`;
    target = u.href;
  } catch {
    // Keep fallback string.
  }
  chrome.tabs.create({ url: target });
}

function applyLocale() {
  const t = STRINGS[state.lang] || STRINGS.en;
  document.documentElement.lang = state.lang;
  document.documentElement.dir = t.dir;
  $("lang-select").value = state.lang;
  $("title-text").textContent = t.title;
  $("label-app-url").textContent = t.appUrl;
  $("label-room-code").textContent = t.roomCode;
  $("save-settings-btn").textContent = t.saveSettings;
  $("reset-url-btn").textContent = t.resetUrl;
  $("filter-all").textContent = t.filterAll;
  $("filter-embed").textContent = t.filterEmbed;
}

function matchFilter(item) {
  if (state.filter === "ALL") return true;
  if (state.filter === "HLS") return item.format === "HLS";
  if (state.filter === "DASH") return item.format === "DASH";
  if (state.filter === "VIDEO") return item.format === "MP4" || item.format === "WEBM" || item.format === "VIDEO";
  if (state.filter === "EMBED") return item.format === "EMBED";
  return true;
}

function createCard(item, isTopMain) {
  const t = STRINGS[state.lang] || STRINGS.en;
  const card = document.createElement("article");
  card.className = `card${isTopMain ? " main" : ""}`;

  const top = document.createElement("div");
  top.className = "card-top";

  const qLabel = qualityLabel(item);
  const badge = document.createElement("div");
  badge.className = `badge-box${item.format === "EMBED" ? " embed" : item.height >= 720 ? " hd" : ""}`;
  const mainQ = document.createElement("span");
  mainQ.textContent = qLabel;
  badge.appendChild(mainQ);
  if (qLabel !== item.format) {
    const subFmt = document.createElement("span");
    subFmt.className = "badge-sub";
    subFmt.textContent = item.format;
    badge.appendChild(subFmt);
  }

  const info = document.createElement("div");
  info.className = "card-info";

  const badgesLine = document.createElement("div");
  badgesLine.className = "badges-line";
  if (isTopMain) {
    const p = document.createElement("span");
    p.className = "pill pill-main";
    p.textContent = t.mainBadge;
    badgesLine.appendChild(p);
  }
  if (item.isLive) {
    const p = document.createElement("span");
    p.className = "pill pill-live";
    p.textContent = t.liveBadge;
    badgesLine.appendChild(p);
  } else if (item.duration > 0) {
    const p = document.createElement("span");
    p.className = "pill pill-dur";
    p.textContent = `⏱ ${formatDuration(item.duration, state.lang)}`;
    badgesLine.appendChild(p);
  }
  if (item.format === "EMBED") {
    const p = document.createElement("span");
    p.className = "pill pill-warn";
    p.textContent = t.embedBadge;
    badgesLine.appendChild(p);
  }
  if (item.hiddenReason) {
    const p = document.createElement("span");
    p.className = "pill pill-warn";
    p.textContent = item.hiddenReason === "short" ? t.shortBadge : item.hiddenReason === "small" ? t.smallBadge : t.adBadge;
    badgesLine.appendChild(p);
  }

  const title = document.createElement("p");
  title.className = "card-title";
  title.textContent = item.title || item.host || "Video";

  const metaParts = [];
  if (item.width > 0 && item.height > 0) metaParts.push(`${item.width}×${item.height}`);
  if (item.bytes > 0) metaParts.push(formatBytes(item.bytes));
  if (item.host) metaParts.push(item.host);
  if (metaParts.length === 0) metaParts.push(item.format);
  const meta = document.createElement("p");
  meta.className = "card-meta";
  meta.textContent = metaParts.join(" · ");

  if (badgesLine.children.length > 0) info.appendChild(badgesLine);
  info.appendChild(title);
  info.appendChild(meta);
  top.appendChild(badge);
  top.appendChild(info);

  const actions = document.createElement("div");
  actions.className = "actions";

  const saveBtn = document.createElement("button");
  saveBtn.className = "btn btn-primary";
  saveBtn.type = "button";
  saveBtn.textContent = t.save;
  saveBtn.addEventListener("click", () => openSyncoraAction("save", item));

  const castBtn = document.createElement("button");
  castBtn.className = "btn btn-cast";
  castBtn.type = "button";
  castBtn.textContent = t.cast;
  castBtn.addEventListener("click", () => openSyncoraAction("cast", item));

  const copyBtn = document.createElement("button");
  copyBtn.className = "btn btn-icon";
  copyBtn.type = "button";
  copyBtn.textContent = t.copy;
  copyBtn.addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(item.url);
      showToast(t.copied);
    } catch {
      showToast(t.copyFailed);
    }
  });

  actions.appendChild(saveBtn);
  actions.appendChild(castBtn);
  actions.appendChild(copyBtn);

  card.appendChild(top);
  card.appendChild(actions);
  return card;
}

function probeDirectVideoInPopup(item) {
  if (!item || (item.format !== "MP4" && item.format !== "WEBM" && item.format !== "VIDEO")) return;
  if (item.duration > 0 && item.height > 0) return;
  if (probedVideos.has(item.url) || probedVideos.size >= 4) return;
  probedVideos.add(item.url);

  const vid = document.createElement("video");
  vid.preload = "metadata";
  vid.muted = true;
  let settled = false;
  const cleanup = () => {
    if (settled) return;
    settled = true;
    clearTimeout(timer);
    vid.removeAttribute("src");
    vid.load();
  };
  const timer = setTimeout(cleanup, 4000);
  vid.onloadedmetadata = () => {
    const dur = Number.isFinite(vid.duration) && vid.duration > 0 ? Math.round(vid.duration) : 0;
    const w = vid.videoWidth || 0;
    const h = vid.videoHeight || 0;
    cleanup();
    if (dur > 0 || h > 0) {
      item.duration = Math.max(item.duration || 0, dur);
      item.width = Math.max(item.width || 0, w);
      item.height = Math.max(item.height || 0, h);
      render();
    }
  };
  vid.onerror = cleanup;
  vid.src = item.url;
}

function render() {
  const t = STRINGS[state.lang] || STRINGS.en;
  const mainItems = state.items.filter((it) => !it.hiddenReason);
  const hiddenItems = state.items.filter((it) => Boolean(it.hiddenReason));
  const filteredMain = mainItems.filter(matchFilter);

  $("subtitle-text").textContent = t.count(mainItems.length);

  const list = $("list-container");
  list.replaceChildren();
  if (filteredMain.length === 0) {
    const empty = document.createElement("div");
    empty.className = "empty";
    empty.textContent = t.empty;
    list.appendChild(empty);
  } else {
    filteredMain.forEach((item, idx) => {
      list.appendChild(createCard(item, idx === 0 && !item.hiddenReason));
      probeDirectVideoInPopup(item);
    });
  }

  const hiddenSection = $("hidden-section");
  const hiddenList = $("hidden-list");
  if (hiddenItems.length > 0) {
    hiddenSection.classList.remove("hidden");
    $("hidden-toggle-label").textContent = t.hiddenSection(hiddenItems.length);
    $("hidden-toggle-arrow").textContent = state.showHidden ? "▴" : "▾";
    hiddenList.classList.toggle("hidden", !state.showHidden);
    hiddenList.replaceChildren();
    hiddenItems.forEach((item) => hiddenList.appendChild(createCard(item, false)));
  } else {
    hiddenSection.classList.add("hidden");
  }
}

async function fetchTabMedia() {
  if (!Number.isInteger(state.activeTabId)) return;
  try {
    const res = await chrome.runtime.sendMessage({
      type: "SYNCORA_GET_TAB_MEDIA",
      tabId: state.activeTabId,
    });
    state.items = Array.isArray(res?.items) ? res.items : [];
  } catch {
    state.items = [];
  }
  render();
}

async function triggerRescan() {
  if (!Number.isInteger(state.activeTabId)) return;
  try {
    await chrome.tabs.sendMessage(state.activeTabId, { type: "SYNCORA_FORCE_SCAN" });
  } catch {
    try {
      await chrome.scripting.executeScript({
        target: { tabId: state.activeTabId, allFrames: true },
        files: ["content.js"],
      });
    } catch {
      // Tab may be chrome:// or restricted.
    }
  }
  chrome.runtime.sendMessage({ type: "SYNCORA_PROBE_LIST", tabId: state.activeTabId }).catch(() => {});
  setTimeout(fetchTabMedia, 380);
}

async function init() {
  const stored = await chrome.storage.sync.get(["syncoraAppUrl", "syncoraRoomCode", "syncoraLang"]);
  const rawStoredUrl = String(stored.syncoraAppUrl || "").trim();
  if (rawStoredUrl) {
    if (LEGACY_PREVIEW_HOST_RE.test(rawStoredUrl)) {
      state.appUrl = DEFAULT_SYNCORA_URL;
      await chrome.storage.sync.set({ syncoraAppUrl: DEFAULT_SYNCORA_URL });
    } else {
      state.appUrl = sanitizeAppUrl(rawStoredUrl) || DEFAULT_SYNCORA_URL;
    }
  }
  if (stored.syncoraRoomCode) state.roomCode = stored.syncoraRoomCode;
  if (STRINGS[stored.syncoraLang]) state.lang = stored.syncoraLang;

  $("app-url-input").value = state.appUrl;
  $("room-code-input").value = state.roomCode;
  applyLocale();

  const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
  state.activeTabId = tab?.id ?? null;

  await fetchTabMedia();
  triggerRescan();

  chrome.runtime.onMessage.addListener((msg) => {
    if (msg?.type === "SYNCORA_MEDIA_UPDATED" && msg.tabId === state.activeTabId) {
      fetchTabMedia();
    }
  });

  $("lang-select").addEventListener("change", async (e) => {
    const next = e.target.value;
    if (!STRINGS[next]) return;
    state.lang = next;
    await chrome.storage.sync.set({ syncoraLang: next });
    applyLocale();
    render();
  });

  $("rescan-btn").addEventListener("click", triggerRescan);

  $("settings-btn").addEventListener("click", () => {
    $("settings-panel").classList.toggle("hidden");
  });

  $("reset-url-btn").addEventListener("click", async () => {
    state.appUrl = DEFAULT_SYNCORA_URL;
    $("app-url-input").value = DEFAULT_SYNCORA_URL;
    await chrome.storage.sync.set({ syncoraAppUrl: DEFAULT_SYNCORA_URL });
    showToast((STRINGS[state.lang] || STRINGS.en).resetSettings);
  });

  $("save-settings-btn").addEventListener("click", async () => {
    const t = STRINGS[state.lang] || STRINGS.en;
    const cleanUrl = sanitizeAppUrl($("app-url-input").value);
    if (!cleanUrl) {
      showToast(t.invalidUrl);
      return;
    }
    const rawRoom = $("room-code-input").value.trim().toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 6);
    state.appUrl = cleanUrl;
    state.roomCode = rawRoom;
    $("app-url-input").value = cleanUrl;
    $("room-code-input").value = rawRoom;
    await chrome.storage.sync.set({ syncoraAppUrl: cleanUrl, syncoraRoomCode: rawRoom });
    $("settings-panel").classList.add("hidden");
    showToast(t.savedSettings);
  });

  document.querySelectorAll(".chip").forEach((chip) => {
    chip.addEventListener("click", () => {
      document.querySelectorAll(".chip").forEach((c) => c.classList.remove("active"));
      chip.classList.add("active");
      state.filter = chip.dataset.filter || "ALL";
      render();
    });
  });

  $("hidden-toggle-btn").addEventListener("click", () => {
    state.showHidden = !state.showHidden;
    render();
  });
}

init();
