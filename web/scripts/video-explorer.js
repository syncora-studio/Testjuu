// Syncora Video Explorer scanner for accessible (same-origin) documents.
// Cross-origin iframes and in-memory blob URLs cannot be shared as room URLs.

const VIDEO_EXT_RE = /\.(?:m3u8|m3u|mpd|mp4|webm|m4v|mov|mkv|flv|ogv)(?:[?&#]|%3f|%26|%23|$)/i;
const QUERY_VIDEO_EXT_RE = /[?&][^=&#]+=[^&#]*\.(?:m3u8|m3u|mpd|mp4|webm|m4v|mov|mkv|flv|ogv)(?:[&#]|%3f|%26|%23|$)/i;
const HLS_EXT_RE = /\.m3u8(?:[?&#]|%3f|%26|%23|$)|\.m3u(?:[?&#]|%3f|%26|%23|$)|[?&][^=&#]+=[^&#]*\.m3u8(?:[&#]|%3f|%26|%23|$)|format=m3u8|type=m3u8|mime=application(?:%2f|\/)(?:x-mpegurl|vnd\.apple\.mpegurl)|master\.json/i;
const DASH_EXT_RE = /\.mpd(?:[?&#]|%3f|%26|%23|$)|[?&][^=&#]+=[^&#]*\.mpd(?:[&#]|%3f|%26|%23|$)|dash\+xml/i;
const WEBM_EXT_RE = /\.webm(?:[?&#]|%3f|%26|%23|$)|[?&][^=&#]+=[^&#]*\.webm(?:[&#]|%3f|%26|%23|$)|mime=video(?:%2f|\/)webm/i;
const NON_MEDIA_PATH_RE = /\.(?:vtt|srt|ass|jpg|jpeg|png|webp|svg|ico|css|js|woff|woff2|ttf|ts|m4s)$/i;
const NOISE_RE = /(?:\/ads?\/|\/ad[-_]|preroll|vpaid|doubleclick|googlesyndication|storyboard|sprite|(?:^|[/?&_=-])vast(?:[/?&._=-]|$))/i;
const EMBED_RE = /(?:youtube\.com\/embed|youtube-nocookie\.com\/embed|mega\.(?:nz|co\.nz)\/(?:file|embed)\/[^#?\s]+|mediafire\.com\/(?:file|watch)\/[^#?\s]+|vkvideo\.(?:ru|com)\/(?:video|clip)-?\d+_\d+|vkvideo\.(?:ru|com)\/(?:video|clip|playlist)\/|vk\.(?:com|ru)\/(?:video_ext\.php|(?:video|clip)-?\d+_\d+|video\/|clip\/|playlist\/-?\d+_\d+)|vk\.(?:com|ru)\/[^#]*[?&]z=(?:video|clip)-?\d+_\d+|ok\.ru\/(?:video|videoembed|live)\/\d+|odnoklassniki\.ru\/video\/\d+|(?:my|video)\.mail\.ru\/[^#]*\/(?:video|videoembed)(?:\/|$)|rutube\.ru\/(?:video|play\/embed|shorts)\/|sibnet\.ru\/(?:shell\.php|video\d+)|myvi\.(?:ru|top|tv)\/(?:watch|embed|video)\/|player\.vimeo\.com|vimeo\.com\/(?:video\/)?\d{6,}|vimeo\.com\/(?:channels\/[^/?#]+\/\d+|showcase\/\d+|groups\/[^/?#]+\/videos\/\d+)|dailymotion\.com\/(?:embed\/)?video\/|dai\.ly\/[a-z0-9]{5,}|streamable\.com\/(?:e\/)?(?!login|signup|signin|pricing|about|privacy|terms|contact|support|blog|careers|features|enterprise|help|status|settings|dashboard|account|profile|explore|home|search|cookies|dmca|tos|upgrade|videos|discover)[a-z0-9]{4,16}(?:[?#/]|$)|player\.twitch\.tv|clips\.twitch\.tv\/[a-z0-9_-]+|twitch\.tv\/(?:videos\/\d+|[^/?#]+\/clip\/)|kick\.com\/(?:videos?\/|[^/?#]+\/clips\/)|archive\.org\/(?:embed|details)\/|rumble\.com\/(?:embed\/)?v[a-z0-9]{4,}|bitchute\.com\/(?:video|embed)\/|player\.bilibili\.com|bilibili\.com\/video\/(?:bv|av)[a-z0-9]+|b23\.tv\/[a-z0-9]{4,}|embed\.nicovideo\.jp|nicovideo\.jp\/watch\/(?:sm|nm|so)\d+|nico\.ms\/(?:sm|nm|so)\d+|odysee\.com\/(?:@[^/?#]+\/[^/?#]+|\$\/embed\/)|loom\.com\/(?:share|embed)\/|coub\.com\/(?:view|embed)\/|wistia\.(?:com|net)\/(?:medias|embed)\/|drive\.google\.com\/file\/d\/|fb\.watch\/[a-z0-9_-]+|facebook\.com\/(?:reel\/\d+|[^/?#]+\/videos\/\d+|videos\/\d+|share\/v\/|watch\/?\?[^#]*v=\d+)|tiktok\.com\/(?:@[^/?#]+\/)?video\/\d+|v[mt]\.tiktok\.com\/[a-z0-9]+|instagram\.com\/(?:reel|reels|tv|p)\/|pixeldrain\.com\/[ul]\/|gofile\.io\/d\/|krakenfiles\.com\/view\/|dood\.|ds2play\.|filemoon\.|streamwish\.|strwish\.|wishembed\.|sfastwish\.|cdnwish\.|awish\.|dwish\.|mwish\.|hlswish\.|playerwish\.|flashwish\.|vidmoly\.|mixdrop\.|voe\.sx|streamtape\.|lulustream\.|luluvdo\.|vidsrc\.|2embed\.|embasic\.|superembed\.|autoembed\.|mp4upload\.|uqload\.|vidoza\.|upstream\.|sendvid\.|fembed\.|streamsb\.|sbplay\.|vidhide\.|vidhidevip\.|filelions\.|alions\.|d0000d\.|d0o0d\.|doodstream\.|emturbovid\.|streamhub\.|hgcloud\.|goodstream\.|myvidplay\.|vidtube\.|strcloud\.|vembed\.|mivalyo\.|cybervynx\.|vidguard\.|videa\.hu|streamlare\.|vcdnlare\.|earnvids\.|rpmvid\.|listeamed\.|turbovidhls\.|abyss\.to|yourupload\.|okstream\.|drop\.download|hydrax\.|vidspeed\.|embedrise\.|streamruby\.|rubyvid\.|vidara\.|smoothpre\.|callistanise\.|minochinos\.|bunkr\.|\/embed[-/])/i;
const PHP_VIDEO_ENDPOINT_RE = /\/(?:get_video|video|stream|play|dl|file)(?:\.php)?\?[^#]+/i;
const INLINE_MEDIA_URL_RE = /(?:https?:(?:\\\/|\\u002f|\/){2}(?:\\\/|\\u002f|\\u0026|[^"'\s<>\\])+|\/\/[A-Za-z0-9.-]+\.[A-Za-z]{2,}(?:\\\/|\\u002f|\/)(?:\\\/|\\u002f|\\u0026|[^"'\s<>\\])+|\/[A-Za-z0-9_.\-/]*(?:get_video|video|stream|play|dl|file)\.php\?(?:\\u0026|[^"'\s<>\\])+|(?:\.\/|\/)?[A-Za-z0-9_.\-/]+\.(?:m3u8|mp4|mpd|webm|mkv|flv|mov|m4v)(?:\?(?:\\u0026|[^"'\s<>\\])*)?)/gi;

function pathOnlyOf(rawUrl) {
  return String(rawUrl || "").split("#")[0].split("?")[0].toLowerCase();
}

export function isHlsStreamUrl(rawUrl) {
  const s = String(rawUrl || "").trim();
  return Boolean(s && !NOISE_RE.test(s) && HLS_EXT_RE.test(s));
}

export function isDirectVideoUrl(rawUrl) {
  const s = String(rawUrl || "").trim();
  if (!s || NON_MEDIA_PATH_RE.test(pathOnlyOf(s)) || NOISE_RE.test(s)) return false;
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
  return Boolean(s && !NOISE_RE.test(s) && !NON_MEDIA_PATH_RE.test(pathOnlyOf(s)) && (isDirectVideoUrl(s) || EMBED_RE.test(s)));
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

export function extractEmbedSrc(rawInput) {
  const trimmed = String(rawInput || "").trim();
  if (!trimmed.includes("<") || !trimmed.includes(">")) return trimmed;
  const tagRe = /<(?:iframe|video|source|embed)\b[^>]*\bsrc\s*=\s*(?:"([^"]+)"|'([^']+)'|([^\s"'<>]+))/gi;
  let m;
  while ((m = tagRe.exec(trimmed)) !== null) {
    let src = String(m[1] || m[2] || m[3] || "").replace(/&amp;/gi, "&").trim();
    if (!src || /^(?:blob|data|javascript):/i.test(src)) continue;
    if (src.startsWith("//")) src = `https:${src}`;
    if (/^https?:\/\//i.test(src)) return src;
  }
  const urlMatch = trimmed.match(/https?:\/\/[^\s"'<>]+/i);
  return urlMatch ? urlMatch[0].replace(/&amp;/gi, "&").trim() : trimmed;
}

export function canonicalizeMediaUrl(rawUrl) {
  const trimmed = String(rawUrl || "").trim();
  if (!/^https?:\/\//i.test(trimmed)) return trimmed;
  try {
    const u = new URL(trimmed);
    const h = u.hostname.toLowerCase();
    if (/^(?:www\.|m\.)?mega\.(?:nz|co\.nz)$/i.test(h)) {
      if (u.pathname.toLowerCase().startsWith("/file/")) {
        u.pathname = `/embed/${u.pathname.slice(6)}`;
        return u.href;
      }
      if ((u.pathname === "/" || u.pathname === "") && u.hash.startsWith("#!")) {
        const parts = u.hash.slice(2).split("!");
        if (parts[0] && parts[1]) {
          return `https://mega.nz/embed/${parts[0]}#${parts[1]}`;
        }
      }
    }
    return u.href;
  } catch {
    return trimmed;
  }
}

export function isEmbedFrameUrl(rawUrl) {
  const s = canonicalizeMediaUrl(extractEmbedSrc(rawUrl));
  if (!s || isDirectVideoUrl(s) || NOISE_RE.test(s)) return false;
  return EMBED_RE.test(s);
}

function resolveHttpUrl(raw, baseURI) {
  if (!raw || typeof raw !== "string") return "";
  const trimmed = extractEmbedSrc(raw).trim();
  if (!trimmed || /^(?:blob|data|javascript):/i.test(trimmed)) return "";
  try {
    const url = new URL(trimmed, baseURI);
    return url.protocol === "https:" || url.protocol === "http:" ? canonicalizeMediaUrl(url.href) : "";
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

  // 1) <video> and <source> elements with metadata (including active MSE blob: metadata)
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
    if (raw) {
      if (/^blob:/i.test(raw) && EMBED_RE.test(baseURI) && (meta.duration > 0 || meta.width > 0 || meta.height > 0)) {
        upsertMedia(found, baseURI, baseURI, { ...meta, type: "EMBED", source: "MSE" });
      } else {
        upsertMedia(found, raw, baseURI, meta);
      }
    }
    for (const srcEl of safeQueryAll(video, "source[src]")) {
      const sRaw = srcEl.getAttribute?.("src") || srcEl.src || "";
      if (sRaw) upsertMedia(found, sRaw, baseURI, meta);
    }
  }

  // 2) Links & multi-server data-* attributes (watch.php, dramacafe, cimanow, etc.)
  const linkAttrs = [
    "href", "data-src", "data-lazy-src", "data-url", "data-video", "data-file",
    "data-stream", "data-hls", "data-hls-src", "data-mp4", "data-mp4-src",
    "data-embed", "data-server", "data-link", "data-watch", "data-player",
    "data-iframe", "data-source",
  ];
  const linkSelector = "a[href]," + linkAttrs.slice(1).map((a) => `[${a}]`).join(",");
  for (const node of safeQueryAll(document, linkSelector)) {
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

  // 5) Inline scripts (http(s), \u002f escaped, protocol-relative //..., and relative media paths)
  for (const scriptEl of safeQueryAll(document, "script:not([src])")) {
    const body = scriptEl.textContent || "";
    if (!body || body.length > 260000) continue;
    if (!/\.(?:m3u8|mp4|mpd|webm|mkv|flv|mov|m4v)|(?:get_video|video|stream|play|dl|file)\.php/i.test(body)) continue;
    const matches = body.match(INLINE_MEDIA_URL_RE) || [];
    let count = 0;
    for (const raw of matches) {
      if (count >= 24) break;
      const cand = raw
        .replace(/\\\//g, "/")
        .replace(/\\u002f/gi, "/")
        .replace(/\\u0026/gi, "&");
      if (isStreamCandidateUrl(cand)) {
        upsertMedia(found, cand, baseURI, { title: docTitle, source: "SCRIPT" });
        count += 1;
      }
    }
  }

  // 6) Embed iframes (including lazy data-src) + recursive same-origin frame scan
  for (const iframe of safeQueryAll(document, "iframe")) {
    const fs =
      iframe.getAttribute?.("src") ||
      iframe.getAttribute?.("data-src") ||
      iframe.getAttribute?.("data-lazy-src") ||
      iframe.src ||
      "";
    if (fs && EMBED_RE.test(fs) && !NOISE_RE.test(fs)) {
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

const MEDIA_MIME_RE = /^(?:video\/|application\/(?:vnd\.apple\.mpegurl|x-mpegurl|dash\+xml)|audio\/(?:x-)?mpegurl)/i;
const SKIP_SNIFF_MIME_RE = /^(?:text\/html|image\/|font\/|text\/css|application\/javascript|text\/javascript)/i;
const observedWindows = new WeakMap();

export function isMediaContentType(contentType) {
  const ct = String(contentType || "").split(";")[0].trim();
  return Boolean(ct && MEDIA_MIME_RE.test(ct));
}

export function sniffManifestType(text) {
  const head = String(text || "").slice(0, 160).replace(/^\uFEFF/, "").trim();
  if (head.startsWith("#EXTM3U")) return "HLS";
  if (head.includes("<MPD")) return "DASH";
  return "";
}

function inferTypeFromMimeOrUrl(url, contentType = "", manifestType = "") {
  if (manifestType) return manifestType;
  const ct = String(contentType || "").toLowerCase();
  if (ct.includes("mpegurl")) return "HLS";
  if (ct.includes("dash+xml")) return "DASH";
  if (ct.includes("video/webm")) return "WEBM";
  if (ct.includes("video/mp4")) return "MP4";
  return classifyMediaType(url);
}

function headFromArrayBuffer(buf) {
  try {
    const view = new Uint8Array(buf, 0, Math.min(buf.byteLength || 0, 160));
    if (typeof TextDecoder === "function") {
      return new TextDecoder("utf-8", { fatal: false }).decode(view);
    }
    let out = "";
    for (let i = 0; i < view.length; i += 1) out += String.fromCharCode(view[i]);
    return out;
  } catch {
    return "";
  }
}

function buildNetworkEntry(win, rawUrl, source, contentType = "", manifestType = "") {
  const baseURI = win?.location?.href || win?.document?.baseURI || "https://example.invalid/";
  const url = resolveHttpUrl(rawUrl, baseURI);
  if (!url || NON_MEDIA_PATH_RE.test(pathOnlyOf(url)) || NOISE_RE.test(url)) return null;
  const type = inferTypeFromMimeOrUrl(url, contentType, manifestType);
  const title = (
    extractQueryMediaTitle(url) ||
    String(win?.document?.title || "").trim() ||
    "Video"
  ).slice(0, 120);
  return {
    url,
    title,
    type,
    poster: "",
    width: 0,
    height: 0,
    duration: 0,
    source,
    contentType: String(contentType || "").split(";")[0].trim(),
  };
}

function extractPayloadEntries(win, text, source, emit) {
  if (!text || text.length > 120000) return;
  if (!/(?:\.(?:m3u8|mp4|mpd|webm|mkv|flv|mov)|get_video|\/embed[-/]|<iframe)/i.test(text)) return;
  const matches = text.match(INLINE_MEDIA_URL_RE) || [];
  let count = 0;
  for (const raw of matches) {
    if (count >= 12) break;
    const cand = raw.replace(/\\\//g, "/").replace(/\\u002f/gi, "/").replace(/\\u0026/gi, "&");
    if (isStreamCandidateUrl(cand)) {
      emit(buildNetworkEntry(win, cand, source));
      count += 1;
    }
  }
}

/**
 * Hooks fetch, XMLHttpRequest, and PerformanceObserver on an accessible
 * same-origin window to capture background HLS/M3U8, DASH, MP4, and PHP streams.
 * Returns a detach() cleanup function.
 */
export function attachNetworkMediaObserver(win, onMedia) {
  if (!win || typeof onMedia !== "function") return () => {};
  try {
    // Trigger cross-origin security check before touching properties.
    void win.location?.href;
  } catch {
    return () => {};
  }

  let state = observedWindows.get(win);
  if (!state) {
    const listeners = new Set();
    const emit = (entry) => {
      if (!entry) return;
      for (const cb of listeners) {
        try {
          cb(entry);
        } catch {
          // Listener errors must never break host page requests.
        }
      }
    };

    const origFetch = typeof win.fetch === "function" ? win.fetch : null;
    if (origFetch) {
      win.fetch = function syncoraFetchWrapper(...args) {
        let reqUrl = "";
        try {
          const r = args[0];
          reqUrl = typeof r === "string" ? r : r?.url || "";
          if (reqUrl && isStreamCandidateUrl(reqUrl)) {
            emit(buildNetworkEntry(win, reqUrl, "FETCH"));
          }
        } catch {
          // Ignore URL parse issues.
        }
        const promise = origFetch.apply(this, args);
        try {
          if (promise && typeof promise.then === "function") {
            promise
              .then((resp) => {
                try {
                  if (!resp) return;
                  const u = resp.url || reqUrl || "";
                  const ct = resp.headers?.get?.("content-type") || "";
                  if (u && isMediaContentType(ct)) {
                    emit(buildNetworkEntry(win, u, "FETCH", ct));
                    return;
                  }
                  const mimeBase = ct.split(";")[0].trim();
                  if (!u || (mimeBase && /^(?:font\/|text\/css|application\/javascript|text\/javascript)/i.test(mimeBase))) return;
                  const cl = Number.parseInt(resp.headers?.get?.("content-length") || "0", 10) || 0;
                  if ((cl === 0 || cl < 500000) && typeof resp.clone === "function") {
                    resp
                      .clone()
                      .text()
                      .then((txt) => {
                        const manifestType = sniffManifestType(txt);
                        if (manifestType) {
                          emit(buildNetworkEntry(win, u, "FETCH", ct, manifestType));
                        } else if (isStreamCandidateUrl(u) && !ct.toLowerCase().includes("text/html")) {
                          emit(buildNetworkEntry(win, u, "FETCH", ct));
                        }
                        if (txt && txt.length < 120000) extractPayloadEntries(win, txt, "FETCH", emit);
                      })
                      .catch(() => {});
                  } else if (isStreamCandidateUrl(u) && !ct.toLowerCase().includes("text/html")) {
                    emit(buildNetworkEntry(win, u, "FETCH", ct));
                  }
                } catch {
                  // Ignore response inspection errors.
                }
              })
              .catch(() => {});
          }
        } catch {
          // Ignore promise wrap errors.
        }
        return promise;
      };
    }

    const xhrProto = win.XMLHttpRequest?.prototype || null;
    const origOpen = typeof xhrProto?.open === "function" ? xhrProto.open : null;
    const origSend = typeof xhrProto?.send === "function" ? xhrProto.send : null;
    if (xhrProto && origOpen && origSend) {
      xhrProto.open = function syncoraXhrOpen(method, url, ...rest) {
        try {
          this.__syncoraUrl = url ? String(url) : "";
          if (this.__syncoraUrl && isStreamCandidateUrl(this.__syncoraUrl)) {
            emit(buildNetworkEntry(win, this.__syncoraUrl, "XHR"));
          }
        } catch {
          // Ignore URL errors.
        }
        return origOpen.call(this, method, url, ...rest);
      };
      xhrProto.send = function syncoraXhrSend(...args) {
        const xhr = this;
        try {
          if (typeof xhr.addEventListener === "function") {
            xhr.addEventListener("load", () => {
              try {
                const u = xhr.responseURL || xhr.__syncoraUrl || "";
                if (!u) return;
                const ct = typeof xhr.getResponseHeader === "function"
                  ? xhr.getResponseHeader("content-type") || ""
                  : "";
                if (isMediaContentType(ct)) {
                  emit(buildNetworkEntry(win, u, "XHR", ct));
                  return;
                }
                let head = "";
                if ((!xhr.responseType || xhr.responseType === "text") && typeof xhr.responseText === "string") {
                  head = xhr.responseText;
                } else if (xhr.responseType === "arraybuffer" && xhr.response) {
                  head = headFromArrayBuffer(xhr.response);
                }
                const manifestType = sniffManifestType(head);
                if (manifestType) {
                  emit(buildNetworkEntry(win, u, "XHR", ct, manifestType));
                } else if (isStreamCandidateUrl(u) && !ct.toLowerCase().includes("text/html")) {
                  emit(buildNetworkEntry(win, u, "XHR", ct));
                }
                if ((!xhr.responseType || xhr.responseType === "text") && typeof xhr.responseText === "string" && !ct.toLowerCase().includes("javascript")) {
                  extractPayloadEntries(win, xhr.responseText, "XHR", emit);
                }
              } catch {
                // Ignore XHR inspection errors.
              }
            });
          }
        } catch {
          // Ignore listener attachment errors.
        }
        return origSend.apply(this, args);
      };
    }

    let perfObserver = null;
    try {
      if (typeof win.PerformanceObserver === "function") {
        perfObserver = new win.PerformanceObserver((list) => {
          const entries = list?.getEntries?.() || [];
          for (const entry of entries) {
            const name = entry?.name || "";
            if (name && isStreamCandidateUrl(name)) {
              emit(buildNetworkEntry(win, name, "NET"));
            }
          }
        });
        try {
          perfObserver.observe({ type: "resource", buffered: true });
        } catch {
          perfObserver.observe({ entryTypes: ["resource"] });
        }
      }
    } catch {
      perfObserver = null;
    }

    state = {
      listeners,
      restore() {
        if (origFetch) win.fetch = origFetch;
        if (xhrProto && origOpen) xhrProto.open = origOpen;
        if (xhrProto && origSend) xhrProto.send = origSend;
        if (perfObserver) {
          try {
            perfObserver.disconnect();
          } catch {
            // Ignore disconnect errors.
          }
        }
        observedWindows.delete(win);
      },
    };
    observedWindows.set(win, state);
  }

  state.listeners.add(onMedia);
  return () => {
    state.listeners.delete(onMedia);
    if (state.listeners.size === 0) state.restore();
  };
}

const MULTIPART_TLDS = new Set([
  "co.uk", "org.uk", "ac.uk", "com.au", "net.au", "com.br", "co.jp", "co.in", "com.sa", "com.eg",
]);
const redirectGuardedWindows = new WeakMap();

export function registrableDomain(rawHost) {
  const host = String(rawHost || "").trim().toLowerCase().replace(/^\.+|\.+$/g, "");
  if (!host) return "";
  const parts = host.split(".").filter(Boolean);
  if (parts.length <= 2) return host;
  const tail2 = `${parts[parts.length - 2]}.${parts[parts.length - 1]}`;
  if (MULTIPART_TLDS.has(tail2) && parts.length >= 3) {
    return `${parts[parts.length - 3]}.${tail2}`;
  }
  return tail2;
}

/**
 * Prevents same-origin iframe pages from hijacking navigation via window.open
 * or target="_blank" external links. Returns a detach() cleanup function.
 */
export function attachRedirectGuard(win, onRedirectBlocked) {
  if (!win || typeof onRedirectBlocked !== "function") return () => {};
  try {
    void win.location?.href;
  } catch {
    return () => {};
  }

  let state = redirectGuardedWindows.get(win);
  if (!state) {
    const listeners = new Set();
    const notify = (url) => {
      for (const cb of listeners) {
        try {
          cb(String(url || ""));
        } catch {
          // Never throw into host page.
        }
      }
    };
    const isSameSite = (rawUrl) => {
      try {
        const base = win.location?.href || win.document?.baseURI || "";
        const cur = new URL(base);
        const dst = new URL(String(rawUrl || ""), base);
        return registrableDomain(cur.hostname) === registrableDomain(dst.hostname);
      } catch {
        return false;
      }
    };

    const origOpen = typeof win.open === "function" ? win.open : null;
    if (origOpen) {
      win.open = function syncoraGuardedOpen(url) {
        const target = String(url || "");
        if (!target || target === "about:blank" || !isSameSite(target)) {
          notify(target);
          return null;
        }
        try {
          if (win.location) win.location.href = new URL(target, win.location.href).href;
        } catch {
          notify(target);
        }
        return win;
      };
    }

    const anchorProto = win.HTMLAnchorElement?.prototype || null;
    const origAnchorClick = typeof anchorProto?.click === "function" ? anchorProto.click : null;
    if (anchorProto && origAnchorClick) {
      anchorProto.click = function syncoraGuardedAnchorClick(...args) {
        try {
          const href = this.getAttribute?.("href") || this.href || "";
          const targetAttr = String(this.getAttribute?.("target") || "").toLowerCase();
          if (href && targetAttr === "_blank" && !isSameSite(href)) {
            notify(href);
            return;
          }
        } catch {
          // Ignore malformed links.
        }
        return origAnchorClick.apply(this, args);
      };
    }

    const onClickCapture = (event) => {
      try {
        const anchor = event?.target?.closest?.("a[href]");
        if (!anchor) return;
        const href = anchor.getAttribute?.("href") || anchor.href || "";
        const targetAttr = String(anchor.getAttribute?.("target") || "").toLowerCase();
        if (!href || href.startsWith("#") || href.startsWith("javascript:")) return;
        if (targetAttr === "_blank" && !isSameSite(href)) {
          event.preventDefault?.();
          event.stopPropagation?.();
          event.stopImmediatePropagation?.();
          notify(href);
        }
      } catch {
        // Ignore click guard errors.
      }
    };
    try {
      win.document?.addEventListener?.("click", onClickCapture, true);
    } catch {
      // Ignore restricted documents.
    }

    state = {
      listeners,
      restore() {
        if (origOpen) win.open = origOpen;
        if (anchorProto && origAnchorClick) anchorProto.click = origAnchorClick;
        try {
          win.document?.removeEventListener?.("click", onClickCapture, true);
        } catch {
          // Ignore cleanup errors.
        }
        redirectGuardedWindows.delete(win);
      },
    };
    redirectGuardedWindows.set(win, state);
  }

  state.listeners.add(onRedirectBlocked);
  return () => {
    state.listeners.delete(onRedirectBlocked);
    if (state.listeners.size === 0) state.restore();
  };
}
