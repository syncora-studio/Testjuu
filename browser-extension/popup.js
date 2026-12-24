const DEFAULT_SYNCORA_URL = "https://ais-pre-ggt474epqv6is4p3l5jdhp-760198579229.europe-west3.run.app";

const STRINGS = {
  ar: {
    dir: "rtl",
    langToggle: "EN",
    title: "مستكشف الفيديو",
    count: (n) => `${n} فيديو مكتشف`,
    appUrl: "رابط تطبيق Syncora للويب",
    roomCode: "رمز الغرفة (اختياري للبث المباشر)",
    saveSettings: "حفظ الإعدادات",
    filterAll: "الكل",
    filterEmbed: "تضمين",
    mainBadge: "رئيسي",
    embedBadge: "صفحة تضمين",
    shortBadge: "مقطع قصير",
    smallBadge: "حجم صغير",
    adBadge: "إعلان/ضجيج",
    save: "حفظ للمكتبة",
    cast: "بث للتلفاز/الغرفة",
    watch: "مشاهدة الآن",
    copy: "نسخ",
    copied: "تم النسخ!",
    hiddenSection: (n) => `مخفي تلقائياً (${n})`,
    empty: "لم يتم اكتشاف فيديو رئيسي بعد.\nشغّل الفيديو داخل الصفحة ثم اضغط إعادة الفحص.",
    savedSettings: "تم حفظ الإعدادات",
  },
  en: {
    dir: "ltr",
    langToggle: "عربي",
    title: "Video Explorer",
    count: (n) => `${n} video(s) found`,
    appUrl: "Syncora Web App URL",
    roomCode: "Room code (optional for instant cast)",
    saveSettings: "Save settings",
    filterAll: "All",
    filterEmbed: "Embed",
    mainBadge: "MAIN",
    embedBadge: "Embed page",
    shortBadge: "Short clip",
    smallBadge: "Tiny file",
    adBadge: "Ad/noise",
    save: "Save",
    cast: "Cast to Room/TV",
    watch: "Watch now",
    copy: "Copy",
    copied: "Copied!",
    hiddenSection: (n) => `Auto-hidden (${n})`,
    empty: "No main video detected yet.\nStart playing the video on the page, then click rescan.",
    savedSettings: "Settings saved",
  },
};

let state = {
  lang: (navigator.language || "").toLowerCase().startsWith("ar") ? "ar" : "en",
  appUrl: DEFAULT_SYNCORA_URL,
  roomCode: "",
  filter: "ALL",
  showHidden: false,
  items: [],
  activeTabId: null,
};

const $ = (id) => document.getElementById(id);

function showToast(text) {
  const el = $("toast");
  el.textContent = text;
  el.classList.remove("hidden");
  clearTimeout(showToast._timer);
  showToast._timer = setTimeout(() => el.classList.add("hidden"), 2000);
}

function formatBytes(bytes) {
  if (!bytes || bytes <= 0) return "";
  if (bytes >= 1024 * 1024 * 1024) return `${(bytes / (1024 * 1024 * 1024)).toFixed(1)} GB`;
  if (bytes >= 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  return `${Math.round(bytes / 1024)} KB`;
}

function formatDuration(sec) {
  if (!sec || sec <= 0) return "";
  const h = Math.floor(sec / 3600);
  const m = Math.floor((sec % 3600) / 60);
  const s = sec % 60;
  return h > 0
    ? `${h}:${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`
    : `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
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

function openSyncoraAction(action, item) {
  const base = sanitizeAppUrl(state.appUrl) || DEFAULT_SYNCORA_URL;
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
    u.hash = `syncora_import=${encoded}`;
    target = u.href;
  } catch {
    // Keep string fallback above.
  }
  chrome.tabs.create({ url: target });
}

function applyLocale() {
  const t = STRINGS[state.lang];
  document.documentElement.lang = state.lang;
  document.documentElement.dir = t.dir;
  $("lang-btn").textContent = t.langToggle;
  $("title-text").textContent = t.title;
  $("label-app-url").textContent = t.appUrl;
  $("label-room-code").textContent = t.roomCode;
  $("save-settings-btn").textContent = t.saveSettings;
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
  const t = STRINGS[state.lang];
  const card = document.createElement("article");
  card.className = `card${isTopMain ? " main" : ""}`;

  const top = document.createElement("div");
  top.className = "card-top";

  const badge = document.createElement("div");
  badge.className = `badge-box${item.format === "EMBED" ? " embed" : ""}`;
  badge.textContent = item.height >= 2160 ? "4K" : item.height >= 1080 ? "1080p" : item.height >= 720 ? "720p" : item.format;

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

  const metaParts = [item.format];
  if (item.duration > 0) metaParts.push(formatDuration(item.duration));
  if (item.bytes > 0) metaParts.push(formatBytes(item.bytes));
  if (item.host) metaParts.push(item.host);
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
      showToast("Copy failed");
    }
  });

  actions.appendChild(saveBtn);
  actions.appendChild(castBtn);
  actions.appendChild(copyBtn);

  card.appendChild(top);
  card.appendChild(actions);
  return card;
}

function render() {
  const t = STRINGS[state.lang];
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
    // Content script isn't injected yet on tabs opened before extension install/reload.
    try {
      await chrome.scripting.executeScript({
        target: { tabId: state.activeTabId, allFrames: true },
        files: ["content.js"],
      });
    } catch {
      // Tab may be chrome:// or restricted.
    }
  }
  setTimeout(fetchTabMedia, 350);
}

async function init() {
  const stored = await chrome.storage.sync.get(["syncoraAppUrl", "syncoraRoomCode", "syncoraLang"]);
  if (stored.syncoraAppUrl) state.appUrl = stored.syncoraAppUrl;
  if (stored.syncoraRoomCode) state.roomCode = stored.syncoraRoomCode;
  if (stored.syncoraLang === "ar" || stored.syncoraLang === "en") state.lang = stored.syncoraLang;

  $("app-url-input").value = state.appUrl;
  $("room-code-input").value = state.roomCode;
  applyLocale();

  const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
  state.activeTabId = tab?.id ?? null;

  await fetchTabMedia();
  triggerRescan();

  $("lang-btn").addEventListener("click", async () => {
    state.lang = state.lang === "ar" ? "en" : "ar";
    await chrome.storage.sync.set({ syncoraLang: state.lang });
    applyLocale();
    render();
  });

  $("rescan-btn").addEventListener("click", triggerRescan);

  $("settings-btn").addEventListener("click", () => {
    $("settings-panel").classList.toggle("hidden");
  });

  $("save-settings-btn").addEventListener("click", async () => {
    const cleanUrl = sanitizeAppUrl($("app-url-input").value);
    if (!cleanUrl) {
      showToast(state.lang === "ar" ? "الرابط يجب أن يبدأ بـ https:// أو http://" : "URL must start with https:// or http://");
      return;
    }
    const rawRoom = $("room-code-input").value.trim().toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 6);
    state.appUrl = cleanUrl;
    state.roomCode = rawRoom;
    $("app-url-input").value = cleanUrl;
    $("room-code-input").value = rawRoom;
    await chrome.storage.sync.set({ syncoraAppUrl: cleanUrl, syncoraRoomCode: rawRoom });
    $("settings-panel").classList.add("hidden");
    showToast(STRINGS[state.lang].savedSettings);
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
