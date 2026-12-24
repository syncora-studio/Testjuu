// Syncora Video Explorer — MV3 Background Service Worker
// Captures network MP4, HLS (.m3u8), DASH (.mpd), WebM, Mega.nz, and embed streams per tab
// and probes manifest/ISO-BMFF headers for accurate duration & resolution.

const tabMedia = new Map();
const MAX_ITEMS_PER_TAB = 40;
const MIN_VIDEO_BYTES = 250 * 1024;
const SESSION_KEY_PREFIX = "syncora_tab_";

const persistTimers = new Map();
const tabLastNavKey = new Map();
const probeCache = new Map();
const inFlightProbes = new Set();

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

const EMBED_RE = /(?:mega\.(?:nz|co\.nz)\/(?:file|embed)\/[^#?\s]+|youtube\.com\/embed|youtube-nocookie\.com\/embed|vkvideo\.(?:ru|com)\/(?:video|clip)-?\d+_\d+|vkvideo\.(?:ru|com)\/(?:video|clip|playlist)\/|vk\.(?:com|ru)\/(?:video_ext\.php|(?:video|clip)-?\d+_\d+|video\/|clip\/|playlist\/-?\d+_\d+)|vk\.(?:com|ru)\/[^#]*[?&]z=(?:video|clip)-?\d+_\d+|ok\.ru\/(?:video|videoembed|live)\/\d+|odnoklassniki\.ru\/video\/\d+|(?:my|video)\.mail\.ru\/[^#]*\/(?:video|videoembed)(?:\/|$)|rutube\.ru\/(?:video|play\/embed|shorts)\/|sibnet\.ru\/(?:shell\.php|video\d+)|myvi\.(?:ru|top|tv)\/(?:watch|embed|video)\/|player\.vimeo\.com|vimeo\.com\/(?:video\/)?\d{6,}|dailymotion\.com\/(?:embed\/)?video\/|dai\.ly\/[a-z0-9]{5,}|streamable\.com\/(?:e\/)?(?!login|signup|signin|pricing|about|privacy|terms|contact|support|blog|careers|features|enterprise|help|status|settings|dashboard|account|profile|explore|home|search|cookies|dmca|tos|upgrade|videos|discover)[a-z0-9]{4,16}(?:[?#/]|$)|player\.twitch\.tv|clips\.twitch\.tv\/[a-z0-9_-]+|twitch\.tv\/(?:videos\/\d+|[^/?#]+\/clip\/)|kick\.com\/(?:videos?\/|[^/?#]+\/clips\/)|archive\.org\/(?:embed|details)\/|rumble\.com\/(?:embed\/)?v[a-z0-9]{4,}|bitchute\.com\/(?:video|embed)\/|player\.bilibili\.com|bilibili\.com\/video\/(?:bv|av)[a-z0-9]+|b23\.tv\/[a-z0-9]{4,}|embed\.nicovideo\.jp|nicovideo\.jp\/watch\/(?:sm|nm|so)\d+|nico\.ms\/(?:sm|nm|so)\d+|odysee\.com\/(?:@[^/?#]+\/[^/?#]+|\$\/embed\/)|loom\.com\/(?:share|embed)\/|coub\.com\/(?:view|embed)\/|wistia\.(?:com|net)\/(?:medias|embed)\/|drive\.google\.com\/file\/d\/|fb\.watch\/[a-z0-9_-]+|facebook\.com\/(?:reel\/\d+|[^/?#]+\/videos\/\d+|videos\/\d+|share\/v\/|watch\/?\?[^#]*v=\d+)|tiktok\.com\/(?:@[^/?#]+\/)?video\/\d+|v[mt]\.tiktok\.com\/[a-z0-9]+|instagram\.com\/(?:reel|reels|tv|p)\/|pixeldrain\.com\/[ul]\/|gofile\.io\/d\/|krakenfiles\.com\/view\/|mediafire\.com\/(?:file|watch)\/|dood\.|ds2play\.|filemoon\.|streamwish\.|strwish\.|wishembed\.|vidmoly\.|mixdrop\.|voe\.sx|streamtape\.|lulustream\.|luluvdo\.|vidsrc\.|2embed\.|superembed\.|autoembed\.|mp4upload\.|uqload\.|vidoza\.|upstream\.|sendvid\.|fembed\.|streamsb\.|sbplay\.|vidhide\.|vidhidevip\.|filelions\.|emturbovid\.|streamhub\.|hgcloud\.|goodstream\.|myvidplay\.|vidtube\.|strcloud\.|vembed\.|mivalyo\.|cybervynx\.|vidguard\.|streamlare\.|bunkr\.|\/embed[-/])/i;

function canonicalizeUrl(rawUrl) {
  const s = String(rawUrl || "").trim();
  if (!s) return "";
  try {
    const u = new URL(s);
    const host = u.hostname.toLowerCase();
    // Canonicalize Mega file links -> Mega embed links while preserving #decryptionKey
    if ((host === "mega.nz" || host.endsWith(".mega.nz") || host === "mega.co.nz") && u.pathname.startsWith("/file/")) {
      u.pathname = "/embed/" + u.pathname.slice("/file/".length);
      return u.href;
    }
    return u.href;
  } catch {
    return s;
  }
}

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

function inferHeightFromUrl(url) {
  const lower = String(url || "").toLowerCase();
  if (/(?:^|[/_.\-?&=])(2160p?|4k|uhd)(?:[/_.\-?&#]|$)/.test(lower)) return 2160;
  if (/(?:^|[/_.\-?&=])(1440p?|2k|qhd)(?:[/_.\-?&#]|$)/.test(lower)) return 1440;
  if (/(?:^|[/_.\-?&=])(1080p?|fhd)(?:[/_.\-?&#]|$)/.test(lower)) return 1080;
  if (/(?:^|[/_.\-?&=])(720p?|hd)(?:[/_.\-?&#]|$)/.test(lower)) return 720;
  if (/(?:^|[/_.\-?&=])480p?(?:[/_.\-?&#]|$)/.test(lower)) return 480;
  if (/(?:^|[/_.\-?&=])360p?(?:[/_.\-?&#]|$)/.test(lower)) return 360;
  return 0;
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
  else if (item.format === "EMBED") score += 50;
  const lower = String(item.url || "").toLowerCase();
  if (lower.includes("master.m3u8") || lower.includes("master.json")) score += 40;
  if (item.height >= 2160) score += 36;
  else if (lower.includes("1080") || item.height >= 1080) score += 30;
  else if (lower.includes("720") || item.height >= 720) score += 20;
  if (item.bytes >= 10 * 1024 * 1024) score += 25;
  else if (item.bytes >= 1024 * 1024) score += 10;
  if (item.duration >= 60) score += 24;
  else if (item.duration > 0) score += 8;
  if (item.hiddenReason) score -= 80;
  return score;
}

function inferHideReason(item) {
  if (NOISE_RE.test(item.url)) return "ad";
  if (item.duration > 0 && item.duration < 15 && item.format !== "EMBED" && !item.isLive) return "short";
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

function notifyPopupUpdated(tabId) {
  chrome.runtime.sendMessage({ type: "SYNCORA_MEDIA_UPDATED", tabId }).catch(() => {});
}

// --- Manifest & ISO BMFF MP4 Probers ---

async function fetchTextTimeout(url, timeoutMs = 4500) {
  const ctrl = new AbortController();
  const tid = setTimeout(() => ctrl.abort(), timeoutMs);
  try {
    const res = await fetch(url, { signal: ctrl.signal, credentials: "include" });
    if (!res.ok) return null;
    const ct = res.headers.get("content-type") || "";
    const text = await res.text();
    return { text, ct, finalUrl: res.url || url };
  } catch {
    return null;
  } finally {
    clearTimeout(tid);
  }
}

async function fetchRangeBytes(url, startByte, endByte, timeoutMs = 4000) {
  const ctrl = new AbortController();
  const tid = setTimeout(() => ctrl.abort(), timeoutMs);
  try {
    const res = await fetch(url, {
      signal: ctrl.signal,
      headers: { Range: `bytes=${startByte}-${endByte}` },
      credentials: "include",
    });
    if (!res.ok && res.status !== 206) return null;
    let totalBytes = 0;
    const cr = res.headers.get("content-range") || "";
    const crMatch = cr.match(/\/(\d+)\s*$/);
    if (crMatch) totalBytes = Number.parseInt(crMatch[1], 10) || 0;
    else {
      const cl = Number.parseInt(res.headers.get("content-length") || "0", 10) || 0;
      if (res.status === 200) totalBytes = cl;
    }
    const buf = new Uint8Array(await res.arrayBuffer());
    return { buf, totalBytes };
  } catch {
    return null;
  } finally {
    clearTimeout(tid);
  }
}

function parseIso8601Duration(str) {
  const m = String(str || "").match(/^P(?:(\d+)D)?T?(?:(\d+)H)?(?:(\d+)M)?(?:([\d.]+)S)?$/i);
  if (!m) return 0;
  const d = Number(m[1] || 0);
  const h = Number(m[2] || 0);
  const min = Number(m[3] || 0);
  const sec = Number(m[4] || 0);
  return Math.round(d * 86400 + h * 3600 + min * 60 + sec);
}

function parseHlsPlaylistMetrics(text, baseUrl) {
  const lines = String(text || "").split(/\r?\n/);
  let totalSec = 0;
  let maxW = 0;
  let maxH = 0;
  let bestVariantUrl = "";
  let bestBw = -1;
  let hasSegments = false;
  let isLive = false;

  for (let i = 0; i < lines.length; i += 1) {
    const line = lines[i].trim();
    if (!line) continue;
    if (line.startsWith("#EXTINF:")) {
      hasSegments = true;
      const num = Number.parseFloat(line.slice(8).split(",")[0]);
      if (Number.isFinite(num) && num > 0) totalSec += num;
    } else if (line.startsWith("#EXT-X-STREAM-INF:")) {
      const resM = line.match(/RESOLUTION=(\d+)x(\d+)/i);
      const bwM = line.match(/BANDWIDTH=(\d+)/i);
      const w = resM ? Number.parseInt(resM[1], 10) : 0;
      const h = resM ? Number.parseInt(resM[2], 10) : 0;
      const bw = bwM ? Number.parseInt(bwM[1], 10) : 0;
      if (h > maxH) { maxH = h; maxW = w; }
      for (let j = i + 1; j < lines.length; j += 1) {
        const next = lines[j].trim();
        if (!next || next.startsWith("#")) continue;
        if (bw >= bestBw) {
          bestBw = bw;
          try { bestVariantUrl = new URL(next, baseUrl).href; } catch {}
        }
        break;
      }
    }
  }

  if (hasSegments && !/#EXT-X-ENDLIST/i.test(text)) {
    isLive = true;
  }

  return {
    duration: Math.round(totalSec),
    width: maxW,
    height: maxH,
    bestVariantUrl,
    isLive,
  };
}

function parseMp4HeaderBuffer(buf) {
  // Scan top-level and nested moov/mvhd/tkhd boxes in Uint8Array for duration and dimensions.
  if (!buf || buf.length < 16) return null;
  const view = new DataView(buf.buffer, buf.byteOffset, buf.byteLength);
  let duration = 0;
  let width = 0;
  let height = 0;

  function boxType(offset) {
    return String.fromCharCode(buf[offset], buf[offset + 1], buf[offset + 2], buf[offset + 3]);
  }

  function scanRange(start, end, depth = 0) {
    if (depth > 4) return;
    let pos = start;
    while (pos + 8 <= end) {
      let size = view.getUint32(pos, false);
      const type = boxType(pos + 4);
      let header = 8;
      if (size === 1 && pos + 16 <= end) {
        const hi = view.getUint32(pos + 8, false);
        const lo = view.getUint32(pos + 12, false);
        size = hi * 0x100000000 + lo;
        header = 16;
      } else if (size === 0) {
        size = end - pos;
      }
      if (size < header || pos + size > end) {
        if (type === "moov" || type === "trak" || type === "mdia") {
          // Container box truncated past buffer end: still descend as far as buffered
          scanRange(pos + header, end, depth + 1);
        }
        break;
      }

      if (type === "mvhd" && pos + header + 20 <= end) {
        const version = buf[pos + header];
        if (version === 0 && pos + header + 20 <= end) {
          const timescale = view.getUint32(pos + header + 12, false);
          const durUnits = view.getUint32(pos + header + 16, false);
          if (timescale > 0 && durUnits > 0) {
            duration = Math.round(durUnits / timescale);
          }
        } else if (version === 1 && pos + header + 32 <= end) {
          const timescale = view.getUint32(pos + header + 20, false);
          const hi = view.getUint32(pos + header + 24, false);
          const lo = view.getUint32(pos + header + 28, false);
          const durUnits = hi * 0x100000000 + lo;
          if (timescale > 0 && durUnits > 0) {
            duration = Math.round(durUnits / timescale);
          }
        }
      } else if (type === "tkhd" && pos + header + 84 <= end) {
        const version = buf[pos + header];
        const wOff = version === 1 ? pos + header + 88 : pos + header + 76;
        if (wOff + 8 <= pos + size && wOff + 8 <= end) {
          const w = view.getUint32(wOff, false) >>> 16;
          const h = view.getUint32(wOff + 4, false) >>> 16;
          if (w > 64 && h > 64 && w <= 7680 && h <= 4320 && h > height) {
            width = w;
            height = h;
          }
        }
      } else if (type === "moov" || type === "trak") {
        scanRange(pos + header, pos + size, depth + 1);
      }
      pos += size;
    }
  }

  scanRange(0, buf.length, 0);
  if (!duration && !height) return null;
  return { duration, width, height };
}

async function probeItemMetadata(tabId, item) {
  const url = item?.url;
  if (!url || !/^https?:\/\//i.test(url)) return;
  if (item.format === "EMBED") return;
  if (item.duration > 0 && item.height > 0) return;

  const cached = probeCache.get(url);
  if (cached) {
    applyProbedMeta(tabId, url, cached);
    return;
  }
  if (inFlightProbes.has(url)) return;
  inFlightProbes.add(url);

  try {
    let meta = null;

    if (item.format === "HLS") {
      const first = await fetchTextTimeout(url, 4500);
      if (first && first.text.includes("#EXTM3U")) {
        const m1 = parseHlsPlaylistMetrics(first.text, first.finalUrl || url);
        let dur = m1.duration;
        let isLive = m1.isLive;
        if (dur === 0 && m1.bestVariantUrl) {
          const sub = await fetchTextTimeout(m1.bestVariantUrl, 4500);
          if (sub && sub.text.includes("#EXTM3U")) {
            const m2 = parseHlsPlaylistMetrics(sub.text, sub.finalUrl || m1.bestVariantUrl);
            dur = m2.duration;
            isLive = m2.isLive;
          }
        }
        meta = {
          duration: dur,
          width: m1.width,
          height: m1.height,
          isLive,
        };
      }
    } else if (item.format === "DASH") {
      const mpd = await fetchTextTimeout(url, 4500);
      if (mpd && /<MPD/i.test(mpd.text)) {
        const durAttr = mpd.text.match(/mediaPresentationDuration="([^"]+)"/i)?.[1] || "";
        const duration = parseIso8601Duration(durAttr);
        const isLive = /type="dynamic"/i.test(mpd.text);
        let maxW = 0;
        let maxH = 0;
        for (const rep of mpd.text.matchAll(/<Representation\b[^>]*>/gi)) {
          const w = Number.parseInt(rep[0].match(/\bwidth="(\d+)"/i)?.[1] || "0", 10);
          const h = Number.parseInt(rep[0].match(/\bheight="(\d+)"/i)?.[1] || "0", 10);
          if (h > maxH) { maxH = h; maxW = w; }
        }
        meta = { duration, width: maxW, height: maxH, isLive };
      }
    } else if (item.format === "MP4" || item.format === "WEBM" || item.format === "VIDEO") {
      const head = await fetchRangeBytes(url, 0, 65535, 3800);
      if (head) {
        let parsed = parseMp4HeaderBuffer(head.buf);
        if (!parsed && head.totalBytes > 131072) {
          const tailStart = Math.max(65536, head.totalBytes - 98304);
          const tail = await fetchRangeBytes(url, tailStart, head.totalBytes - 1, 3800);
          if (tail) parsed = parseMp4HeaderBuffer(tail.buf);
        }
        meta = {
          duration: parsed?.duration || 0,
          width: parsed?.width || 0,
          height: parsed?.height || 0,
          bytes: head.totalBytes || 0,
          isLive: false,
        };
      }
    }

    if (meta) {
      if (probeCache.size > 120) {
        probeCache.delete(probeCache.keys().next().value);
      }
      probeCache.set(url, meta);
      applyProbedMeta(tabId, url, meta);
    }
  } finally {
    inFlightProbes.delete(url);
  }
}

function applyProbedMeta(tabId, url, meta) {
  const map = tabMedia.get(tabId);
  const existing = map?.get(url);
  if (!existing || !meta) return;
  const next = {
    ...existing,
    duration: Math.max(existing.duration || 0, Number(meta.duration) || 0),
    width: Math.max(existing.width || 0, Number(meta.width) || 0),
    height: Math.max(existing.height || 0, Number(meta.height) || 0),
    bytes: Math.max(existing.bytes || 0, Number(meta.bytes) || 0),
    isLive: Boolean(existing.isLive || meta.isLive),
  };
  next.hiddenReason = inferHideReason(next);
  next.score = scoreItem(next);
  map.set(url, next);
  schedulePersistTab(tabId);
  updateBadge(tabId);
  notifyPopupUpdated(tabId);
}

function upsertTabMedia(tabId, incoming) {
  if (!Number.isInteger(tabId) || tabId < 0) return;
  const url = canonicalizeUrl(incoming.url);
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
  const inferredH = inferHeightFromUrl(url);
  const merged = {
    url,
    title: cleanTitle(incoming.title || prev?.title, url),
    format: resolvedFormat,
    poster: incoming.poster || prev?.poster || "",
    width: Math.max(prev?.width || 0, Number(incoming.width) || 0),
    height: Math.max(prev?.height || 0, Number(incoming.height) || 0, inferredH),
    duration: Math.max(prev?.duration || 0, Number(incoming.duration) || 0),
    bytes: Math.max(prev?.bytes || 0, Number(incoming.bytes) || 0),
    isLive: Boolean(prev?.isLive || incoming.isLive),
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

  if ((merged.format === "HLS" || merged.format === "DASH" || merged.format === "MP4") && (!merged.duration || !merged.height)) {
    probeItemMetadata(tabId, merged).catch(() => {});
  }
}

function applyActiveVideoMetaToTab(tabId, meta) {
  if (!Number.isInteger(tabId) || tabId < 0 || !meta) return;
  const map = tabMedia.get(tabId);
  if (!map || map.size === 0) return;
  const dur = Number.isFinite(meta.duration) && meta.duration > 0 ? Math.round(meta.duration) : 0;
  const w = Number(meta.width) || 0;
  const h = Number(meta.height) || 0;
  const poster = String(meta.poster || "").trim();
  const title = String(meta.title || "").trim();
  if (!dur && !h && !poster) return;

  let changed = false;
  for (const [key, item] of map.entries()) {
    if (item.hiddenReason) continue;
    const isTargetPage = meta.canonicalPageUrl && canonicalizeUrl(meta.canonicalPageUrl) === key;
    const shouldEnrich = isTargetPage || (!item.duration && dur > 0) || (!item.height && h > 0);
    if (!shouldEnrich) continue;
    const next = {
      ...item,
      duration: Math.max(item.duration || 0, dur),
      width: Math.max(item.width || 0, w),
      height: Math.max(item.height || 0, h),
      poster: item.poster || poster,
      title: item.title === item.host && title ? title.slice(0, 120) : item.title,
    };
    next.hiddenReason = inferHideReason(next);
    next.score = scoreItem(next);
    map.set(key, next);
    changed = true;
  }
  if (changed) {
    schedulePersistTab(tabId);
    updateBadge(tabId);
    notifyPopupUpdated(tabId);
  }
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
      if (message.activeMeta) {
        applyActiveVideoMetaToTab(tabId, message.activeMeta);
      }
    }
    sendResponse({ ok: true });
    return false;
  }

  if (message.type === "SYNCORA_VIDEO_META") {
    const tabId = sender.tab?.id;
    if (Number.isInteger(tabId)) {
      if (message.canonicalItem) upsertTabMedia(tabId, message.canonicalItem);
      if (message.meta) applyActiveVideoMetaToTab(tabId, message.meta);
    }
    sendResponse({ ok: true });
    return false;
  }

  if (message.type === "SYNCORA_PROBE_LIST") {
    const tabId = message.tabId;
    const map = tabMedia.get(tabId);
    if (map) {
      for (const item of map.values()) {
        if (!item.hiddenReason && (!item.duration || !item.height)) {
          probeItemMetadata(tabId, item).catch(() => {});
        }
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
      for (const item of items.slice(0, 6)) {
        if (!item.hiddenReason && (!item.duration || !item.height)) {
          probeItemMetadata(tabId, item).catch(() => {});
        }
      }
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
