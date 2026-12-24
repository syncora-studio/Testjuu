import { store } from "./state.js";
import { $, safeHttpUrl, showToast } from "./dom.js";
import { t } from "./i18n.js";
import { isHlsStreamUrl, extractQueryMediaTitle, extractEmbedSrc, canonicalizeMediaUrl } from "./video-explorer.js";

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
  "stripchat.com", "chaturbate.com", "bongacams.com", "bet365.com", "1xbet.com", "melbet.com", "mostbet.com",
];

export function extractYoutubeId(input) {
  const trimmed = String(input || "").trim();
  if (/^[a-zA-Z0-9_-]{11}$/.test(trimmed)) return trimmed;
  const match = trimmed.match(
    /(?:youtube\.com\/watch\?.*?v=|youtu\.be\/|youtube\.com\/embed\/|youtube\.com\/shorts\/|youtube\.com\/live\/)([a-zA-Z0-9_-]{11})/
  );
  return match ? match[1] : null;
}

export function isBlockedAdHost(rawUrl) {
  try {
    const host = new URL(rawUrl).hostname.toLowerCase();
    return BLOCKED_AD_HOSTS.some((d) => host === d || host.endsWith(`.${d}`));
  } catch {
    return false;
  }
}

export function stripTrackingParams(urlObj) {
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

export function updateShieldUi() {
  const btn = $("shield-toggle-btn");
  const lbl = $("shield-label");
  const fsTag = $("fs-shield-pill");
  if (btn) btn.classList.toggle("active", store.shieldEnabled);
  if (lbl) {
    lbl.textContent = store.shieldEnabled
      ? store.shieldBlockedCount > 0
        ? t("room.shieldCount", { n: store.shieldBlockedCount })
        : t("room.shield")
      : t("room.shieldOff");
  }
  if (fsTag) {
    fsTag.textContent = store.shieldEnabled
      ? store.shieldBlockedCount > 0
        ? t("room.shieldOnCount", { n: store.shieldBlockedCount })
        : t("room.shieldOn")
      : t("room.shieldOff");
    fsTag.classList.toggle("off", !store.shieldEnabled);
  }
}

export function parseMediaUrl(raw, customTitle = "") {
  const unwrapped = extractEmbedSrc(raw);
  const trimmed = canonicalizeMediaUrl(unwrapped);
  if (!trimmed) throw new Error(t("err.enterUrl"));
  if (trimmed.length > 2048) throw new Error("URL exceeds 2048 characters.");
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
  if (!safe) throw new Error(t("err.urlProtocol"));
  if (store.shieldEnabled && isBlockedAdHost(safe)) {
    store.shieldBlockedCount += 1;
    updateShieldUi();
    throw new Error(t("err.urlBlocked"));
  }
  const urlObj = new URL(canonicalizeMediaUrl(safe));
  if (store.shieldEnabled) {
    const stripped = stripTrackingParams(urlObj);
    if (stripped > 0) {
      store.shieldBlockedCount += stripped;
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

export function initShieldBindings() {
  const nativeWindowOpen = window.open.bind(window);
  window.open = function (...args) {
    const inRoom = !$("room-view")?.classList.contains("hidden");
    if (inRoom && store.shieldEnabled) {
      store.shieldBlockedCount += 1;
      updateShieldUi();
      showToast(t("toast.popupBlocked"));
      return null;
    }
    return nativeWindowOpen(...args);
  };

  $("shield-toggle-btn")?.addEventListener("click", () => {
    store.shieldEnabled = !store.shieldEnabled;
    try {
      localStorage.setItem("ps_shield_enabled", String(store.shieldEnabled));
    } catch {}
    updateShieldUi();
    showToast(store.shieldEnabled ? t("toast.shieldOn") : t("toast.shieldOff"));
  });
  updateShieldUi();
}
