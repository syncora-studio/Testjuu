import { $, isSafeReleaseUrl } from "./dom.js";
import { t } from "./i18n.js";

let loadedWebBuildKey = null;
let latestSeenBuildKey = null;
let dismissedWebBuildKey = null;
let lastVersionCheckAt = 0;
let versionCheckPending = false;

export function applyVersionMetadata(meta, isInitial) {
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
      ? t("update.availableFmt", { v: versionLabel, b: buildNum })
      : t("update.availableVer", { v: versionLabel });
    const inActiveRoom = Boolean($("room-view") && !$("room-view").classList.contains("hidden"));
    if (text) text.textContent = label;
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

export async function pollVersionFeed(isInitial = false) {
  const now = Date.now();
  if (versionCheckPending || (!isInitial && now - lastVersionCheckAt < 5 * 60 * 1000)) return;
  if (!navigator.onLine) return;
  lastVersionCheckAt = now;
  versionCheckPending = true;
  try {
    const resp = await fetch(`./version.json?t=${Date.now()}`, { cache: "no-store" });
    if (!resp.ok) return;
    const meta = await resp.json();
    applyVersionMetadata(meta, isInitial);
  } catch {
    // Offline or local preview without version.json; fail silently.
  } finally {
    versionCheckPending = false;
  }
}

export function initVersionFeed() {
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
  }, 15 * 60 * 1000);
  window.addEventListener("focus", () => pollVersionFeed(false));
  document.addEventListener("visibilitychange", () => {
    if (!document.hidden) pollVersionFeed(false);
  });
}
