// Syncora Video Explorer — MV3 Background Service Worker
// Captures network MP4, HLS (.m3u8), DASH (.mpd), WebM, and streaming embeds per tab.

const tabMedia = new Map();
const MAX_ITEMS_PER_TAB = 40;
const MIN_VIDEO_BYTES = 250 * 1024;
const SESSION_KEY_PREFIX = "syncora_tab_";

const persistTimers = new Map();
const tabLastNavKey = new Map();

function navKeyOf(rawUrl) {
  try {
    const u = new URL(rawUrl);
    return `${u.origin}${u.pathname}`;
  } catch {
    return "";
  }
}

function cancelPersistTab(tabId) {
  const timer = persistTimers.get(tabId);
  if (timer) {
    clearTimeout(timer);
    persistTimers.delete(tabId);
  }
}

function schedulePersistTab(tabId) {
  if (!chrome.storage?.session || !Number.isInteger(tabId) || tabId < 0) return;
  cancelPersistTab(tabId);
  const timer = setTimeout(() => {
    persistTimers.delete(tabId);
    const map = tabMedia.get(tabId);
    const key = `${SESSION_KEY_PREFIX}${tabId}`;
    if (!map || map.size === 0) {
      chrome.storage.session.remove(key).catch(() => {});
    } else {
      chrome.storage.session.set({ [key]: [...map.values()] }).catch(() => {});
    }
  }, 150);
  persistTimers.set(tabId, timer);
}

async function restoreTabFromSession(tabId) {
  if (!chrome.storage?.session || !Number.isInteger(tabId) || tabId < 0) return;
  if (tabMedia.has(tabId)) return;
  try {
    const key = `${SESSION_KEY_PREFIX}${tabId}`;
    const data = await chrome.storage.session.get(key);
    const saved = data?.[key];
    if (Array.isArray(saved) && saved.length > 0 && !tabMedia.has(tabId)) {
      const map = new Map();
      for (const item of saved) {
        if (item?.url) map.set(item.url, item);
      }
      tabMedia.set(tabId, map);
    }
  } catch {
    // Session storage unavailable.
  }
}

const EXT_RE = /\.(?:m3u8|m3u|mpd|mp4|webm|m4v|mov|mkv|flv|ogv)(?:[?&#]|%3f|%26|%23|$)/i;
const QUERY_EXT_RE = /[?&][^=&#]+=[^&#]*\.(?:m3u8|m3u|mpd|mp4|webm|m4v|mov|mkv|flv|ogv)(?:[&#]|%3f|%26|%23|$)/i;
const HLS_RE = /\.m3u8(?:[?&#]|%3f|%26|%23|$)|\.m3u(?:[?&#]|%3f|%26|%23|$)|format=m3u8|type=m3u8|mime=application(?:%2f|\/)(?:x-mpegurl|vnd\.apple\.mpegurl)|master\.json/i;
const DASH_RE = /\.mpd(?:[?&#]|%3f|%26|%23|$)|dash\+xml/i;
const WEBM_RE = /\.webm(?:[?&#]|%3f|%26|%23|$)|mime=video(?:%2f|\/)webm/i;
const NON_MEDIA_PATH_RE = /\.(?:vtt|srt|ass|jpg|jpeg|png|webp|gif|svg|ico|css|js|woff|woff2|ttf|ts|m4s|mp3|m4a|aac|wav|opus)$/i;
const NOISE_RE = /(?:doubleclick|googlesyndication|popads|popcash|propeller|adsterra|exoclick|clickadu|juicyads|trafficjunky|hilltopads|monetag|\/ads?\/|\/ad[-_]|preroll|vpaid|storyboard|sprite|(?:^|[/?&_=-])vast(?:[/?&._=-]|$))/i;

const EMBED_RE = /(?:youtube\.com\/embed|youtube-nocookie\.com\/embed|vkvideo\.(?:ru|com)\/(?:video|clip)-?\d+_\d+|vkvideo\.(?:ru|com)\/(?:video|clip|playlist)\/|vk\.(?:com|ru)\/(?:video_ext\.php|(?:video|clip)-?\d+_\d+|video\/|clip\/|playlist\/-?\d+_\d+)|vk\.(?:com|ru)\/[^#]*[?&]z=(?:video|clip)-?\d+_\d+|ok\.ru\/(?:video|videoembed|live)\/\d+|odnoklassniki\.ru\/video\/\d+|(?:my|video)\.mail\.ru\/[^#]*\/(?:video|videoembed)(?:\/|$)|rutube\.ru\/(?:video|play\/embed|shorts)\/|sibnet\.ru\/(?:shell\.php|video\d+)|myvi\.(?:ru|top|tv)\/(?:watch|embed|video)\/|player\.vimeo\.com|vimeo\.com\/(?:video\/)?\d{6,}|dailymotion\.com\/(?:embed\/)?video\/|dai\.ly\/[a-z0-9]{5,}|streamable\.com\/(?:e\/)?(?!login|signup|signin|pricing|about|privacy|terms|contact|support|blog|careers|features|enterprise|help|status|settings|dashboard|account|profile|explore|home|search|cookies|dmca|tos|upgrade|videos|discover)[a-z0-9]{4,16}(?:[?#/]|$)|player\.twitch\.tv|clips\.twitch\.tv\/[a-z0-9_-]+|twitch\.tv\/(?:videos\/\d+|[^/?#]+\/clip\/)|kick\.com\/(?:videos?\/|[^/?#]+\/clips\/)|archive\.org\/(?:embed|details)\/|rumble\.com\/(?:embed\/)?v[a-z0-9]{4,}|bitchute\.com\/(?:video|embed)\/|player\.bilibili\.com|bilibili\.com\/video\/(?:bv|av)[a-z0-9]+|b23\.tv\/[a-z0-9]{4,}|embed\.nicovideo\.jp|nicovideo\.jp\/watch\/(?:sm|nm|so)\d+|nico\.ms\/(?:sm|nm|so)\d+|odysee\.com\/(?:@[^/?#]+\/[^/?#]+|\$\/embed\/)|loom\.com\/(?:share|embed)\/|coub\.com\/(?:view|embed)\/|wistia\.(?:com|net)\/(?:medias|embed)\/|drive\.google\.com\/file\/d\/|fb\.watch\/[a-z0-9_-]+|facebook\.com\/(?:reel\/\d+|[^/?#]+\/videos\/\d+|videos\/\d+|share\/v\/|watch\/?\?[^#]*v=\d+)|tiktok\.com\/(?:@[^/?#]+\/)?video\/\d+|v[mt]\.tiktok\.com\/[a-z0-9]+|instagram\.com\/(?:reel|reels|tv|p)\/|pixeldrain\.com\/[ul]\/|gofile\.io\/d\/|krakenfiles\.com\/view\/|dood\.|ds2play\.|filemoon\.|streamwish\.|strwish\.|wishembed\.|vidmoly\.|mixdrop\.|voe\.sx|streamtape\.|lulustream\.|luluvdo\.|vidsrc\.|2embed\.|superembed\.|autoembed\.|mp4upload\.|uqload\.|vidoza\.|upstream\.|sendvid\.|fembed\.|streamsb\.|sbplay\.|vidhide\.|vidhidevip\.|filelions\.|emturbovid\.|streamhub\.|hgcloud\.|goodstream\.|myvidplay\.|vidtube\.|strcloud\.|vembed\.|mivalyo\.|cybervynx\.|vidguard\.|streamlare\.|bunkr\.|\/embed[-/])/i;

function pathOnly(url) {
  return String(url || "").split("#")[0].split("?")[0].toLowerCase();
}

function classifyFormat(url, contentType = "") {
  const ct = String(contentType || "").toLowerCase();
  const s = String(url || "");
  if (ct.includes("mpegurl") || HLS_RE.test(s)) return "HLS";
  if (ct.includes("dash+xml") || DASH_RE.test(s)) return "DASH";
  if (ct.includes("video/webm") || WEBM_RE.test(s)) return "WEBM";
  if (ct.startsWith("video/") || EXT_RE.test(s) || QUERY_EXT_RE.test(s)) return "MP4";
  if (EMBED_RE.test(s)) return "EMBED";
  return "VIDEO";
}

function isMediaCandidate(url, contentType = "") {
  if (!url || !/^https?:\/\//i.test(url)) return false;
  if (NON_MEDIA_PATH_RE.test(pathOnly(url)) || NOISE_RE.test(url)) return false;
  const ct = String(contentType || "").toLowerCase();
  if (/^(?:video\/|application\/(?:vnd\.apple\.mpegurl|x-mpegurl|dash\+xml))/i.test(ct)) return true;
  if (/googlevideo\.com/i.test(url)) return false;
  return EXT_RE.test(url) || QUERY_EXT_RE.test(url) || HLS_RE.test(url) || DASH_RE.test(url) || EMBED_RE.test(url);
}

function scoreItem(item) {
  let score = 0;
  if (item.format === "HLS") score += 100;
  else if (item.format === "DASH") score += 92;
  else if (item.format === "MP4" || item.format === "WEBM") score += 75;
  else if (item.format === "EMBED") score += 45;
  const lower = String(item.url || "").toLowerCase();
  if (lower.includes("master.m3u8") || lower.includes("master.json")) score += 40;
  if (lower.includes("1080") || item.height >= 1080) score += 30;
  else if (lower.includes("720") || item.height >= 720) score += 20;
  if (item.bytes >= 10 * 1024 * 1024) score += 25;
  else if (item.bytes >= 1024 * 1024) score += 10;
  if (item.duration >= 60) score += 20;
  if (item.hiddenReason) score -= 80;
  return score;
}

function inferHideReason(item) {
  if (NOISE_RE.test(item.url)) return "ad";
  if (item.duration > 0 && item.duration < 20 && item.format !== "EMBED") return "short";
  if (item.bytes > 0 && item.bytes < MIN_VIDEO_BYTES && item.format !== "HLS" && item.format !== "DASH" && item.format !== "EMBED") {
    return "small";
  }
  return "";
}

function cleanTitle(raw, url) {
  const t = String(raw || "").trim();
  if (t && t.length > 1) return t.slice(0, 120);
  try {
    const u = new URL(url);
    const seg = u.pathname.split("/").filter(Boolean).pop() || u.hostname;
    return decodeURIComponent(seg).replace(/\.[^/.]+$/, "").replace(/[_-]+/g, " ").trim().slice(0, 120) || u.hostname;
  } catch {
    return "Video";
  }
}

function updateBadge(tabId) {
  const map = tabMedia.get(tabId);
  if (!map) {
    chrome.action.setBadgeText({ tabId, text: "" }).catch(() => {});
    return;
  }
  const mainCount = [...map.values()].filter((it) => !it.hiddenReason).length;
  const text = mainCount > 0 ? (mainCount > 99 ? "99+" : String(mainCount)) : "";
  chrome.action.setBadgeBackgroundColor({ tabId, color: "#23a55a" }).catch(() => {});
  chrome.action.setBadgeText({ tabId, text }).catch(() => {});
}

function upsertTabMedia(tabId, incoming) {
  if (!Number.isInteger(tabId) || tabId < 0) return;
  const url = String(incoming.url || "").trim();
  if (!isMediaCandidate(url, incoming.contentType)) return;

  let map = tabMedia.get(tabId);
  if (!map) {
    map = new Map();
    tabMedia.set(tabId, map);
  }

  const prev = map.get(url);
  const format = incoming.format || classifyFormat(url, incoming.contentType);
  const host = (() => {
    try {
      return new URL(url).hostname.replace(/^www\./, "");
    } catch {
      return "";
    }
  })();

  const resolvedFormat = prev?.format && prev.format !== "VIDEO" && format === "VIDEO" ? prev.format : format;
  const merged = {
    url,
    title: cleanTitle(incoming.title || prev?.title, url),
    format: resolvedFormat,
    poster: incoming.poster || prev?.poster || "",
    width: Math.max(prev?.width || 0, Number(incoming.width) || 0),
    height: Math.max(prev?.height || 0, Number(incoming.height) || 0),
    duration: Math.max(prev?.duration || 0, Number(incoming.duration) || 0),
    bytes: Math.max(prev?.bytes || 0, Number(incoming.bytes) || 0),
    source: incoming.source || prev?.source || "NET",
    host,
    isEmbedPage: resolvedFormat === "EMBED",
    discoveredAt: prev?.discoveredAt || Date.now(),
  };
  merged.hiddenReason = inferHideReason(merged);
  merged.score = scoreItem(merged);

  map.set(url, merged);

  if (map.size > MAX_ITEMS_PER_TAB) {
    const sorted = [...map.values()].sort((a, b) => a.score - b.score);
    map.delete(sorted[0].url);
  }

  schedulePersistTab(tabId);
  updateBadge(tabId);
}

chrome.webRequest.onBeforeRequest.addListener(
  (details) => {
    if (details.tabId < 0) return;
    if (isMediaCandidate(details.url)) {
      upsertTabMedia(details.tabId, {
        url: details.url,
        source: "NET",
      });
    }
  },
  { urls: ["http://*/*", "https://*/*"], types: ["media", "xmlhttprequest", "sub_frame", "other"] }
);

chrome.webRequest.onHeadersReceived.addListener(
  (details) => {
    if (details.tabId < 0) return;
    let contentType = "";
    let contentLength = 0;
    let totalRangeBytes = 0;
    for (const h of details.responseHeaders || []) {
      const name = String(h.name || "").toLowerCase();
      if (name === "content-type") contentType = h.value || "";
      if (name === "content-length") contentLength = Number.parseInt(h.value || "0", 10) || 0;
      if (name === "content-range") {
        // e.g. "bytes 0-65535/123456789" -> full file size is after "/"
        const match = String(h.value || "").match(/\/(\d+)\s*$/);
        if (match) totalRangeBytes = Number.parseInt(match[1], 10) || 0;
      }
    }
    const resolvedBytes = totalRangeBytes > 0 ? totalRangeBytes : contentLength;
    if (isMediaCandidate(details.url, contentType)) {
      upsertTabMedia(details.tabId, {
        url: details.url,
        contentType,
        bytes: resolvedBytes,
        source: "HDR",
      });
    }
  },
  { urls: ["http://*/*", "https://*/*"], types: ["media", "xmlhttprequest", "other"] },
  ["responseHeaders"]
);

chrome.tabs.onRemoved.addListener((tabId) => {
  cancelPersistTab(tabId);
  tabLastNavKey.delete(tabId);
  tabMedia.delete(tabId);
  chrome.storage?.session?.remove(`${SESSION_KEY_PREFIX}${tabId}`).catch(() => {});
});

chrome.tabs.onUpdated.addListener((tabId, changeInfo, tab) => {
  const targetUrl = changeInfo.url || tab?.url || "";
  const nextNavKey = targetUrl ? navKeyOf(targetUrl) : "";
  const prevNavKey = tabLastNavKey.get(tabId) || "";
  const urlChanged = Boolean(changeInfo.url && nextNavKey && nextNavKey !== prevNavKey);

  if (changeInfo.status === "loading" || urlChanged) {
    cancelPersistTab(tabId);
    tabMedia.delete(tabId);
    if (nextNavKey) tabLastNavKey.set(tabId, nextNavKey);
    chrome.storage?.session?.remove(`${SESSION_KEY_PREFIX}${tabId}`).catch(() => {});
    if (isMediaCandidate(targetUrl)) {
      upsertTabMedia(tabId, {
        url: targetUrl,
        title: tab?.title || "",
        source: "PAGE",
      });
    } else {
      updateBadge(tabId);
    }
  }
});

chrome.runtime.onMessage.addListener((message, sender, sendResponse) => {
  if (!message || typeof message !== "object") return false;

  if (message.type === "SYNCORA_MEDIA_BATCH") {
    const tabId = sender.tab?.id;
    if (Number.isInteger(tabId) && Array.isArray(message.items)) {
      for (const item of message.items) {
        upsertTabMedia(tabId, item);
      }
    }
    sendResponse({ ok: true });
    return false;
  }

  if (message.type === "SYNCORA_GET_TAB_MEDIA") {
    const tabId = message.tabId;
    restoreTabFromSession(tabId).then(() => {
      const map = tabMedia.get(tabId);
      const items = map
        ? [...map.values()].sort((a, b) => b.score - a.score)
        : [];
      sendResponse({ items });
    });
    return true;
  }

  if (message.type === "SYNCORA_CLEAR_TAB_MEDIA") {
    tabMedia.delete(message.tabId);
    chrome.storage?.session?.remove(`${SESSION_KEY_PREFIX}${message.tabId}`).catch(() => {});
    updateBadge(message.tabId);
    sendResponse({ ok: true });
    return false;
  }

  return false;
});
