// Syncora Video Explorer scanner for accessible (same-origin) documents.
// Cross-origin iframes and in-memory blob URLs cannot be shared as room URLs.

const VIDEO_EXT_RE = /\.(?:m3u8|m3u|mpd|mp4|webm|m4v|mov)(?:[?&#]|$)/i;
const QUERY_VIDEO_EXT_RE = /[?&][^=&#]+=[^&#]*\.(?:m3u8|m3u|mpd|mp4|webm|m4v|mov)(?:[&#]|$)/i;
const HLS_EXT_RE = /\.m3u8(?:[?&#]|$)|\.m3u(?:[?&#]|$)|[?&][^=&#]+=[^&#]*\.m3u8(?:[&#]|$)|format=m3u8|type=m3u8|mime=application(?:%2f|\/)(?:x-mpegurl|vnd\.apple\.mpegurl)|master\.json/i;
const DASH_EXT_RE = /\.mpd(?:[?&#]|$)|[?&][^=&#]+=[^&#]*\.mpd(?:[&#]|$)|dash\+xml/i;
const WEBM_EXT_RE = /\.webm(?:[?&#]|$)|[?&][^=&#]+=[^&#]*\.webm(?:[&#]|$)|mime=video(?:%2f|\/)webm/i;
const NON_MEDIA_PATH_RE = /\.(?:vtt|srt|ass|jpg|jpeg|png|webp|svg|ico|css|js|woff|woff2|ttf|ts|m4s)(?:[?#]|$)/i;
const NOISE_RE = /(?:\/ads?\/|\/ad[-_]|preroll|vpaid|doubleclick|googlesyndication|storyboard|sprite|(?:^|[/?&_=-])vast(?:[/?&._=-]|$))/i;
const EMBED_RE = /(?:youtube\.com\/embed|youtube-nocookie\.com\/embed|player\.vimeo\.com|dailymotion\.com\/embed|player\.twitch\.tv|clips\.twitch\.tv|streamable\.com\/e|ok\.ru\/videoembed|archive\.org\/embed)/i;
const PHP_VIDEO_ENDPOINT_RE = /\/get_video(?:\.php)?\?[^#]+/i;
const INLINE_MEDIA_URL_RE = /(?:https?:(?:\\\/|\/){2}(?:\\\/|\\u0026|[^"'\s<>\\])+|\/[A-Za-z0-9_.\-/]*get_video\.php\?(?:\\u0026|[^"'\s<>\\])+)/gi;

export function isHlsStreamUrl(rawUrl) {
  const s = String(rawUrl || "").trim();
  return Boolean(s && !NOISE_RE.test(s) && HLS_EXT_RE.test(s));
}

export function isDirectVideoUrl(rawUrl) {
  const s = String(rawUrl || "").trim();
  if (!s || NON_MEDIA_PATH_RE.test(s) || NOISE_RE.test(s)) return false;
  return (
    VIDEO_EXT_RE.test(s) ||
    QUERY_VIDEO_EXT_RE.test(s) ||
    /mime=video(?:%2f|\/)/i.test(s) ||
    PHP_VIDEO_ENDPOINT_RE.test(s) ||
    (
      /[?&](?:videos|video|file|src|stream)=[^&#]+/i.test(s) &&
      /\.php(?:\?|$)/i.test(s)
    )
  );
}

export function isStreamCandidateUrl(rawUrl) {
  const s = String(rawUrl || "").trim();
  return Boolean(s && !NOISE_RE.test(s) && !NON_MEDIA_PATH_RE.test(s) && (isDirectVideoUrl(s) || EMBED_RE.test(s)));
}

export function classifyMediaType(rawUrl) {
  const s = String(rawUrl || "");
  if (isHlsStreamUrl(s)) return "HLS";
  if (DASH_EXT_RE.test(s)) return "DASH";
  if (WEBM_EXT_RE.test(s)) return "WEBM";
  if (EMBED_RE.test(s)) return "EMBED";
  if (isDirectVideoUrl(s)) return "MP4";
  return "VIDEO";
}

export function extractQueryMediaTitle(rawUrl) {
  try {
    const parsed = new URL(rawUrl);
    for (const [, value] of parsed.searchParams.entries()) {
      if (/\.(?:mp4|m3u8|webm|m4v|mov|mpd)$/i.test(value)) {
        const clean = value.split("/").pop().replace(/\.[^/.]+$/, "").replace(/[_-]+/g, " ").trim();
        if (clean) return clean.slice(0, 120);
      }
    }
  } catch {
    // Ignore invalid URL.
  }
  return "";
}

function resolveHttpUrl(raw, baseURI) {
  if (!raw || typeof raw !== "string") return "";
  const trimmed = raw.trim();
  if (!trimmed || /^(?:blob|data|javascript):/i.test(trimmed)) return "";
  try {
    const url = new URL(trimmed, baseURI);
    return url.protocol === "https:" || url.protocol === "http:" ? url.href : "";
  } catch {
    return "";
  }
}

function safeQueryAll(root, selector) {
  try {
    return root?.querySelectorAll ? [...root.querySelectorAll(selector)] : [];
  } catch {
    return [];
  }
}

function upsertMedia(found, rawUrl, baseURI, meta = {}) {
  const url = resolveHttpUrl(rawUrl, baseURI);
  if (!url) return;
  const title = (
    String(meta.title || "").trim() ||
    extractQueryMediaTitle(url) ||
    "Video"
  ).slice(0, 120);
  const type = meta.type || classifyMediaType(url);
  const poster = meta.poster ? resolveHttpUrl(meta.poster, baseURI) : "";
  const width = Number.isFinite(meta.width) && meta.width > 0 ? Math.round(meta.width) : 0;
  const height = Number.isFinite(meta.height) && meta.height > 0 ? Math.round(meta.height) : 0;
  const duration = Number.isFinite(meta.duration) && meta.duration > 0 ? Math.round(meta.duration) : 0;
  const source = meta.source || "DOM";

  const prev = found.get(url);
  if (prev) {
    if (!prev.poster && poster) prev.poster = poster;
    if (!prev.width && width) prev.width = width;
    if (!prev.height && height) prev.height = height;
    if (!prev.duration && duration) prev.duration = duration;
    if (prev.title === "Video" && title !== "Video") prev.title = title;
    if (prev.type === "VIDEO" && type !== "VIDEO") prev.type = type;
    return;
  }

  found.set(url, { url, title, type, poster, width, height, duration, source });
}

function scanDocument(document, found, depth = 0) {
  if (!document?.querySelectorAll || depth > 2) return;
  const baseURI = document.baseURI || "https://example.invalid/";
  const docTitle = String(document.title || "").trim();

  // 1) <video> and <source> elements with metadata
  for (const video of safeQueryAll(document, "video")) {
    const raw =
      video.currentSrc ||
      video.getAttribute?.("src") ||
      video.querySelector?.("source[src]")?.getAttribute?.("src");
    const vTitle = video.getAttribute?.("title") || video.getAttribute?.("aria-label") || docTitle || "Video";
    const meta = {
      title: vTitle,
      poster: video.getAttribute?.("poster") || video.poster || "",
      width: video.videoWidth || 0,
      height: video.videoHeight || 0,
      duration: video.duration || 0,
      source: "VIDEO",
    };
    if (raw) upsertMedia(found, raw, baseURI, meta);
    for (const srcEl of safeQueryAll(video, "source[src]")) {
      const sRaw = srcEl.getAttribute?.("src") || srcEl.src || "";
      if (sRaw) upsertMedia(found, sRaw, baseURI, meta);
    }
  }

  // 2) Links & data-* media attributes (catches get_video.php?videos=c11/EP1.mp4)
  const linkAttrs = ["href", "data-src", "data-url", "data-video", "data-file", "data-stream", "data-hls", "data-mp4"];
  for (const node of safeQueryAll(document, "a[href],[data-src],[data-url],[data-video],[data-file],[data-stream],[data-hls],[data-mp4]")) {
    for (const attr of linkAttrs) {
      const raw = node.getAttribute?.(attr) || "";
      if (!raw || !isStreamCandidateUrl(raw)) continue;
      const lbl = (node.getAttribute?.("title") || node.textContent || docTitle || "").trim();
      upsertMedia(found, raw, baseURI, { title: lbl, source: "LINK" });
    }
  }

  // 3) Meta tags (og:video, twitter:player:stream, itemprop=contentUrl)
  for (const metaEl of safeQueryAll(document, 'meta[property="og:video:secure_url"],meta[property="og:video:url"],meta[property="og:video"],meta[name="twitter:player:stream"],meta[itemprop="contentUrl"]')) {
    const content = metaEl.getAttribute?.("content") || metaEl.content || "";
    if (content && isStreamCandidateUrl(content)) {
      upsertMedia(found, content, baseURI, { title: docTitle, source: "META" });
    }
  }

  // 4) JSON-LD structured data
  for (const ld of safeQueryAll(document, 'script[type="application/ld+json"]')) {
    const txt = ld.textContent || "";
    const matches = txt.match(/"(?:contentUrl|embedUrl)"\s*:\s*"(https?:[^"]+)"/gi) || [];
    for (const m of matches) {
      const inner = m.match(/"(https?:[^"]+)"/i);
      if (inner?.[1]) {
        const clean = inner[1].replace(/\\\//g, "/");
        if (isStreamCandidateUrl(clean)) {
          upsertMedia(found, clean, baseURI, { title: docTitle, source: "JSONLD" });
        }
      }
    }
  }

  // 5) Inline scripts (escaped slashes + query-string video URLs)
  for (const scriptEl of safeQueryAll(document, "script:not([src])")) {
    const body = scriptEl.textContent || "";
    if (!body || body.length > 220000) continue;
    if (!/\.(?:m3u8|mp4|mpd|webm)|get_video/i.test(body)) continue;
    const matches = body.match(INLINE_MEDIA_URL_RE) || [];
    let count = 0;
    for (const raw of matches) {
      if (count >= 16) break;
      const cand = raw.replace(/\\\//g, "/").replace(/\\u0026/gi, "&");
      if (isStreamCandidateUrl(cand)) {
        upsertMedia(found, cand, baseURI, { title: docTitle, source: "SCRIPT" });
        count += 1;
      }
    }
  }

  // 6) Embed iframes + recursive same-origin frame scan
  for (const iframe of safeQueryAll(document, "iframe")) {
    const fs = iframe.getAttribute?.("src") || iframe.src || "";
    if (fs && EMBED_RE.test(fs)) {
      upsertMedia(found, fs, baseURI, { title: iframe.getAttribute?.("title") || docTitle, type: "EMBED", source: "IFRAME" });
    }
    try {
      const childDoc = iframe.contentDocument || iframe.contentWindow?.document;
      if (childDoc && childDoc !== document) {
        scanDocument(childDoc, found, depth + 1);
      }
    } catch {
      // Cross-origin iframes cannot be inspected directly in the browser.
    }
  }
}

export function explorePageMedia(document, win = null) {
  if (!document?.querySelectorAll) return [];
  const found = new Map();
  scanDocument(document, found, 0);

  // 7) Performance Resource Timing entries capture background HLS/M3U8, DASH, MP4, and PHP streams
  try {
    const perf = win?.performance || document.defaultView?.performance;
    const entries = perf?.getEntriesByType?.("resource") || [];
    for (let i = 0; i < entries.length && i < 400; i += 1) {
      const name = entries[i]?.name || "";
      if (name && isStreamCandidateUrl(name)) {
        upsertMedia(found, name, document.baseURI, { title: document.title || "", source: "NET" });
      }
    }
  } catch {
    // Ignore restricted performance APIs.
  }

  return [...found.values()];
}

// Backwards-compatible helper used by Video Lab checks and tests.
export function collectPageVideos(document) {
  if (!document?.querySelectorAll) return [];
  const found = new Map();
  for (const video of safeQueryAll(document, "video")) {
    const raw =
      video.currentSrc ||
      video.getAttribute?.("src") ||
      video.querySelector?.("source[src]")?.getAttribute?.("src");
    if (!raw) continue;
    const url = resolveHttpUrl(raw, document.baseURI);
    if (!url || found.has(url)) continue;
    const title =
      video.getAttribute?.("title") ||
      video.getAttribute?.("aria-label") ||
      document.title ||
      "Video";
    found.set(url, { url, title: title.trim().slice(0, 120) || "Video" });
  }
  return [...found.values()];
}
