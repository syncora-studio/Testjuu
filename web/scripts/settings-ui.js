import { store } from "./state.js";
import { $, showToast } from "./dom.js";
import { applyLanguage, t } from "./i18n.js";
import { updateShieldUi } from "./media-shield.js";
import { updateTelemetryUi } from "./sync-engine.js";

const LANG_KEY = "syncora_lang";
const THEME_KEY = "syncora_theme";
const AUTO_SYNC_KEY = "syncora_auto_sync";
const FS_CHAT_KEY = "syncora_fs_chat";
const QUALITY_KEY = "syncora_quality";

function readStorage(key, fallback = "") {
  try {
    const val = localStorage.getItem(key);
    return val === null ? fallback : val;
  } catch {
    return fallback;
  }
}

function writeStorage(key, val) {
  try {
    localStorage.setItem(key, String(val));
  } catch {}
}

export function resolveTheme(pref) {
  const normalized = String(pref || "dark").toLowerCase();
  if (normalized === "light" || normalized === "dark") return normalized;
  return window.matchMedia?.("(prefers-color-scheme: light)").matches ? "light" : "dark";
}

export function applyThemePref(pref) {
  const safePref = ["dark", "light", "system"].includes(pref) ? pref : "dark";
  writeStorage(THEME_KEY, safePref);
  const resolved = resolveTheme(safePref);
  document.documentElement.dataset.theme = resolved;
  const themeMeta = document.querySelector('meta[name="theme-color"]');
  if (themeMeta) themeMeta.setAttribute("content", resolved === "light" ? "#f5f5f7" : "#121418");
  document.querySelectorAll("[data-theme-pref]").forEach((btn) => {
    btn.classList.toggle("active", btn.getAttribute("data-theme-pref") === safePref);
  });
}

export function applyWebLanguage(pref) {
  const safePref = ["system", "en", "ar", "fr", "es"].includes(pref) ? pref : "system";
  writeStorage(LANG_KEY, safePref);
  applyLanguage(safePref);
  if ($("landing-lang-select")) $("landing-lang-select").value = safePref;
  if ($("settings-lang-select")) $("settings-lang-select").value = safePref;
  const navBtn = $("nav-signin-btn");
  if (navBtn) {
    navBtn.textContent = store.currentUser ? t("nav.openApp") : t("nav.signin");
  }
  const heroBtn = $("google-signin-btn");
  if (heroBtn) {
    const label = store.currentUser ? t("hero.openRooms") : t("hero.getStarted");
    if (heroBtn.childNodes.length && heroBtn.firstChild?.nodeType === Node.TEXT_NODE) {
      heroBtn.firstChild.textContent = `${label} `;
    }
  }
  updateShieldUi();
  updateTelemetryUi();
  window.dispatchEvent(new CustomEvent("syncora:langchange"));
}

function syncSettingsModalControls() {
  const langPref = readStorage(LANG_KEY, "system");
  const themePref = readStorage(THEME_KEY, "dark");
  const qualityPref = readStorage(QUALITY_KEY, "default");
  if ($("settings-lang-select")) $("settings-lang-select").value = langPref;
  if ($("landing-lang-select")) $("landing-lang-select").value = langPref;
  document.querySelectorAll("[data-theme-pref]").forEach((btn) => {
    btn.classList.toggle("active", btn.getAttribute("data-theme-pref") === themePref);
  });
  if ($("settings-quality-select")) $("settings-quality-select").value = qualityPref;
  if ($("settings-autosync-toggle")) $("settings-autosync-toggle").checked = Boolean(store.syncLockEnabled);
  if ($("settings-fschat-toggle")) $("settings-fschat-toggle").checked = Boolean(store.fsChatVisible);
  if ($("settings-shield-toggle")) $("settings-shield-toggle").checked = Boolean(store.shieldEnabled);
  if ($("settings-version-val")) {
    $("settings-version-val").textContent = $("web-version-chip")?.textContent || "v1.0";
  }
}

export function openSettingsModal() {
  syncSettingsModalControls();
  $("settings-modal")?.classList.remove("hidden");
}

export function initWebSettings() {
  const savedLang = readStorage(LANG_KEY, "system");
  const savedTheme = readStorage(THEME_KEY, "dark");
  const savedAutoSync = readStorage(AUTO_SYNC_KEY, "true") !== "false";
  const savedFsChat = readStorage(FS_CHAT_KEY, "true") !== "false";
  const savedQuality = readStorage(QUALITY_KEY, "default");

  store.syncLockEnabled = savedAutoSync;
  store.fsChatVisible = savedFsChat;
  if ($("quality-select")) $("quality-select").value = savedQuality;

  applyThemePref(savedTheme);
  applyWebLanguage(savedLang);
  syncSettingsModalControls();

  $("landing-lang-select")?.addEventListener("change", (e) => {
    applyWebLanguage(e.target.value);
  });
  $("settings-lang-select")?.addEventListener("change", (e) => {
    applyWebLanguage(e.target.value);
  });

  document.querySelectorAll("[data-theme-pref]").forEach((btn) => {
    btn.addEventListener("click", () => {
      applyThemePref(btn.getAttribute("data-theme-pref"));
    });
  });

  $("settings-quality-select")?.addEventListener("change", (e) => {
    const val = e.target.value || "default";
    writeStorage(QUALITY_KEY, val);
    if ($("quality-select")) {
      $("quality-select").value = val;
      $("quality-select").dispatchEvent(new Event("change", { bubbles: true }));
    }
  });

  $("settings-autosync-toggle")?.addEventListener("change", (e) => {
    const enabled = Boolean(e.target.checked);
    writeStorage(AUTO_SYNC_KEY, enabled);
    if (store.syncLockEnabled !== enabled) {
      $("synclock-btn")?.click();
    }
  });

  $("settings-fschat-toggle")?.addEventListener("change", (e) => {
    const visible = Boolean(e.target.checked);
    writeStorage(FS_CHAT_KEY, visible);
    if (store.fsChatVisible !== visible) {
      $("fs-chat-toggle-btn")?.click();
    }
  });

  $("settings-shield-toggle")?.addEventListener("change", (e) => {
    const enabled = Boolean(e.target.checked);
    if (store.shieldEnabled !== enabled) {
      $("shield-toggle-btn")?.click();
    }
  });

  $("landing-settings-btn")?.addEventListener("click", openSettingsModal);
  $("lobby-settings-btn")?.addEventListener("click", openSettingsModal);
  $("room-settings-btn")?.addEventListener("click", openSettingsModal);
  $("settings-close-btn")?.addEventListener("click", () => $("settings-modal")?.classList.add("hidden"));
  $("settings-modal")?.addEventListener("click", (e) => {
    if (e.target === $("settings-modal")) $("settings-modal")?.classList.add("hidden");
  });

  window.matchMedia?.("(prefers-color-scheme: light)")?.addEventListener("change", () => {
    if (readStorage(THEME_KEY, "dark") === "system") {
      applyThemePref("system");
    }
  });

  if (!readStorage(LANG_KEY)) {
    // Keep synced badge clean if user didn't pick a custom preference yet
  }
  showToast; // imported for optional extension
}
