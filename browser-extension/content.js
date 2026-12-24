// Syncora Video Explorer — Content Script
// Discovers direct MP4/HLS/DASH/WebM streams, Mega.nz, VK Video/OK.ru/Rutube/etc.,
// blob MSE active player duration/resolution metadata, meta tags, JSON-LD, inline scripts, and iframes.

(function () {
  if (window.__syncoraExtLoaded) return;
  window.__syncoraExtLoaded = true;

  const EXT_RE = /\.(?:m3u8|m3u|mpd|mp4|webm|m4v|mov|mkv|flv|ogv)(?:[?&#]|%3f|%26|%23|$)/i;
  const QUERY_EXT_RE = /[?&][^=&#]+=[^&#]*\.(?:m3u8|m3u|mpd|mp4|webm|m4v|mov|mkv|flv|ogv)(?:[&#]|%3f|%26|%23|$)/i;
  const HLS_RE = /\.m3u8(?:[?&#]|%3f|%26|%23|$)|\.m3u(?:[?&#]|%3f|%26|%23|$)|format=m3u8|type=m3u8|mime=application(?:%2f|\/)(?:x-mpegurl|vnd\.apple\.mpegurl)|master\.json/i;
  const DASH_RE = /\.mpd(?:[?&#]|%3f|%26|%23|$)|dash\+xml/i;
  const WEBM_RE = /\.webm(?:[?&#]|%3f|%26|%23|$)|mime=video(?:%2f|\/)webm/i;
  const NON_MEDIA_PATH_RE = /\.(?:vtt|srt|ass|jpg|jpeg|png|webp|gif|svg|ico|css|js|woff|woff2|ttf|ts|m4s|mp3|m4a|aac|wav|opus)$/i;
  const NOISE_RE = /(?:doubleclick|googlesyndication|popads|popcash|propeller|adsterra|exoclick|clickadu|juicyads|trafficjunky|hilltopads|monetag|\/ads?\/|\/ad[-_]|preroll|vpaid|storyboard|sprite|(?:^|[/?&_=-])vast(?:[/?&._=-]|$))/i;
  const EMBED_RE = /(?:mega\.(?:nz|co\.nz)\/(?:file|embed)\/[^#?\s]+|youtube\.com\/embed|youtube-nocookie\.com\/embed|vkvideo\.(?:ru|com)\/(?:video|clip)-?\d+_\d+|vkvideo\.(?:ru|com)\/(?:video|clip|playlist)\/|vk\.(?:com|ru)\/(?:video_ext\.php|(?:video|clip)-?\d+_\d+|video\/|clip\/|playlist\/-?\d+_\d+)|vk\.(?:com|ru)\/[^#]*[?&]z=(?:video|clip)-?\d+_\d+|ok\.ru\/(?:video|videoembed|live)\/\d+|odnoklassniki\.ru\/video\/\d+|(?:my|video)\.mail\.ru\/[^#]*\/(?:video|videoembed)(?:\/|$)|rutube\.ru\/(?:video|play\/embed|shorts)\/|sibnet\.ru\/(?:shell\.php|video\d+)|myvi\.(?:ru|top|tv)\/(?:watch|embed|video)\/|player\.vimeo\.com|vimeo\.com\/(?:video\/)?\d{6,}|dailymotion\.com\/(?:embed\/)?video\/|dai\.ly\/[a-z0-9]{5,}|streamable\.com\/(?:e\/)?(?!login|signup|signin|pricing|about|privacy|terms|contact|support|blog|careers|features|enterprise|help|status|settings|dashboard|account|profile|explore|home|search|cookies|dmca|tos|upgrade|videos|discover)[a-z0-9]{4,16}(?:[?#/]|$)|player\.twitch\.tv|clips\.twitch\.tv\/[a-z0-9_-]+|twitch\.tv\/(?:videos\/\d+|[^/?#]+\/clip\/)|kick\.com\/(?:videos?\/|[^/?#]+\/clips\/)|archive\.org\/(?:embed|details)\/|rumble\.com\/(?:embed\/)?v[a-z0-9]{4,}|bitchute\.com\/(?:video|embed)\/|player\.bilibili\.com|bilibili\.com\/video\/(?:bv|av)[a-z0-9]+|b23\.tv\/[a-z0-9]{4,}|embed\.nicovideo\.jp|nicovideo\.jp\/watch\/(?:sm|nm|so)\d+|nico\.ms\/(?:sm|nm|so)\d+|odysee\.com\/(?:@[^/?#]+\/[^/?#]+|\$\/embed\/)|loom\.com\/(?:share|embed)\/|coub\.com\/(?:view|embed)\/|wistia\.(?:com|net)\/(?:medias|embed)\/|drive\.google\.com\/file\/d\/|fb\.watch\/[a-z0-9_-]+|facebook\.com\/(?:reel\/\d+|[^/?#]+\/videos\/\d+|videos\/\d+|share\/v\/|watch\/?\?[^#]*v=\d+)|tiktok\.com\/(?:@[^/?#]+\/)?video\/\d+|v[mt]\.tiktok\.com\/[a-z0-9]+|instagram\.com\/(?:reel|reels|tv|p)\/|pixeldrain\.com\/[ul]\/|gofile\.io\/d\/|krakenfiles\.com\/view\/|mediafire\.com\/(?:file|watch)\/|dood\.|ds2play\.|filemoon\.|streamwish\.|strwish\.|wishembed\.|vidmoly\.|mixdrop\.|voe\.sx|streamtape\.|lulustream\.|luluvdo\.|vidsrc\.|2embed\.|superembed\.|autoembed\.|mp4upload\.|uqload\.|vidoza\.|upstream\.|sendvid\.|fembed\.|streamsb\.|sbplay\.|vidhide\.|vidhidevip\.|filelions\.|emturbovid\.|streamhub\.|hgcloud\.|goodstream\.|myvidplay\.|vidtube\.|strcloud\.|vembed\.|mivalyo\.|cybervynx\.|vidguard\.|streamlare\.|bunkr\.|\/embed[-/])/i;
  const INLINE_URL_RE = /(?:https?:(?:\\\/|\\u002f|\/){2}(?:\\\/|\\u002f|\\u0026|[^"'\s<>\\])+|\/\/[A-Za-z0-9.-]+\.[A-Za-z]{2,}(?:\\\/|\\u002f|\/)(?:\\\/|\\u002f|\\u0026|[^"'\s<>\\])+)/gi;

  function absUrl(raw) {
    if (!raw || typeof raw !== "string") return "";
    let trimmed = raw.trim();
    // Unwrap pasted or inline <iframe src="..."> / <video src="..."> tags
    if (trimmed.includes("<")) {
      const m = trimmed.match(/\bsrc\s*=\s*["']([^"']+)["']/i);
      if (m?.[1]) trimmed = m[1].trim();
    }
    if (!trimmed || /^(?:blob|data|javascript):/i.test(trimmed)) return "";
    try {
      const u = new URL(trimmed, location.href);
      if (u.protocol !== "http:" && u.protocol !== "https:") return "";
      const host = u.hostname.toLowerCase();
      if ((host === "mega.nz" || host.endsWith(".mega.nz") || host === "mega.co.nz") && u.pathname.startsWith("/file/")) {
        u.pathname = "/embed/" + u.pathname.slice("/file/".length);
      }
      return u.href;
    } catch {
      return "";
    }
  }

  function isCandidate(url) {
    if (!url) return false;
    const p = url.split("#")[0].split("?")[0].toLowerCase();
    if (NON_MEDIA_PATH_RE.test(p) || NOISE_RE.test(url) || /googlevideo\.com/i.test(url)) return false;
    return EXT_RE.test(url) || QUERY_EXT_RE.test(url) || HLS_RE.test(url) || DASH_RE.test(url) || EMBED_RE.test(url);
  }

  function formatOf(url) {
    if (HLS_RE.test(url)) return "HLS";
    if (DASH_RE.test(url)) return "DASH";
    if (WEBM_RE.test(url)) return "WEBM";
    if (EXT_RE.test(url) || QUERY_EXT_RE.test(url)) return "MP4";
    if (EMBED_RE.test(url)) return "EMBED";
    return "VIDEO";
  }

  function readBestActiveVideoMeta() {
    let best = null;
    for (const v of document.querySelectorAll("video")) {
      const dur = Number.isFinite(v.duration) && v.duration > 0 ? Math.round(v.duration) : 0;
      const w = v.videoWidth || 0;
      const h = v.videoHeight || 0;
      const score = (h > 0 ? 10 : 0) + (dur > 0 ? 10 : 0) + h;
      if (!best || score > best._score) {
        best = {
          canonicalPageUrl: isCandidate(location.href) ? absUrl(location.href) : "",
          title: String(v.getAttribute("title") || v.getAttribute("aria-label") || document.title || "").trim().slice(0, 120),
          poster: absUrl(v.getAttribute("poster") || v.poster || ""),
          width: w,
          height: h,
          duration: dur,
          _score: score,
        };
      }
    }
    if (best) delete best._score;
    return best;
  }

  function scanPage() {
    const map = new Map();
    const docTitle = String(document.title || "").trim().slice(0, 120);

    const push = (raw, meta = {}) => {
      const url = absUrl(raw);
      if (!isCandidate(url)) return;
      const prev = map.get(url);
      map.set(url, {
        url,
        title: String(meta.title || prev?.title || docTitle || "").trim().slice(0, 120),
        format: meta.format || prev?.format || formatOf(url),
        poster: absUrl(meta.poster) || prev?.poster || "",
        width: Math.max(prev?.width || 0, Number(meta.width) || 0),
        height: Math.max(prev?.height || 0, Number(meta.height) || 0),
        duration: Math.max(prev?.duration || 0, Number.isFinite(meta.duration) ? Math.round(meta.duration) : 0),
        source: meta.source || prev?.source || "DOM",
      });
    };

    const activeMeta = readBestActiveVideoMeta();

    // 0) Current watch/embed page itself (e.g., mega.nz/file/..., mega.nz/embed/..., vkvideo.ru/video...)
    if (isCandidate(location.href)) {
      push(location.href, {
        title: activeMeta?.title || docTitle,
        poster: activeMeta?.poster || "",
        width: activeMeta?.width || 0,
        height: activeMeta?.height || 0,
        duration: activeMeta?.duration || 0,
        source: "PAGE",
      });
    }

    // 1) <video> and <source> (extract metadata even when src is blob:/MSE so known players & HLS streams get real duration/resolution)
    for (const v of document.querySelectorAll("video")) {
      const meta = {
        title: v.getAttribute("title") || v.getAttribute("aria-label") || docTitle,
        poster: v.getAttribute("poster") || v.poster || "",
        width: v.videoWidth || 0,
        height: v.videoHeight || 0,
        duration: v.duration || 0,
        source: "VIDEO",
      };
      const src = v.currentSrc || v.getAttribute("src") || v.src || "";
      if (src) {
        if (/^blob:/i.test(src) && isCandidate(location.href)) {
          push(location.href, { ...meta, format: formatOf(location.href), source: "MSE" });
        } else {
          push(src, meta);
        }
      }
      for (const s of v.querySelectorAll("source[src]")) {
        push(s.getAttribute("src") || s.src, meta);
      }
    }

    // 2) <iframe> embeds (including lazy data-src)
    for (const fr of document.querySelectorAll("iframe")) {
      const src = fr.getAttribute("src") || fr.getAttribute("data-src") || fr.getAttribute("data-lazy-src") || fr.src || "";
      if (src && EMBED_RE.test(src) && !NOISE_RE.test(src)) {
        push(src, { title: fr.getAttribute("title") || docTitle, format: "EMBED", source: "IFRAME" });
      }
    }

    // 3) Links & multi-server data-* attributes
    const attrs = ["href", "data-src", "data-url", "data-video", "data-file", "data-stream", "data-hls", "data-mp4", "data-embed", "data-server", "data-player", "data-iframe"];
    const selector = "a[href]," + attrs.slice(1).map((a) => `[${a}]`).join(",");
    const nodes = document.querySelectorAll(selector);
    for (let i = 0; i < nodes.length && i < 250; i += 1) {
      const node = nodes[i];
      for (const a of attrs) {
        const val = node.getAttribute(a);
        if (val && isCandidate(absUrl(val))) {
          push(val, { title: (node.getAttribute("title") || node.textContent || docTitle).trim(), source: "LINK" });
        }
      }
    }

    // 4) Meta tags & JSON-LD
    for (const m of document.querySelectorAll('meta[property="og:video:secure_url"],meta[property="og:video:url"],meta[property="og:video"],meta[name="twitter:player:stream"],meta[itemprop="contentUrl"]')) {
      if (m.content) push(m.content, { source: "META" });
    }
    for (const ld of document.querySelectorAll('script[type="application/ld+json"]')) {
      const txt = ld.textContent || "";
      const hits = txt.match(/"(?:contentUrl|embedUrl)"\s*:\s*"(https?:[^"]+)"/gi) || [];
      for (const h of hits) {
        const inner = h.match(/"(https?:[^"]+)"/i);
        if (inner?.[1]) push(inner[1].replace(/\\\//g, "/"), { source: "JSONLD" });
      }
    }

    // 5) Inline scripts (escaped URLs too)
    const scripts = document.querySelectorAll("script:not([src])");
    for (let i = 0; i < scripts.length && i < 40; i += 1) {
      const body = scripts[i].textContent || "";
      if (!body || body.length > 220000) continue;
      if (!/\.(?:m3u8|mp4|mpd|webm|mkv|flv|mov)|\/embed[-/]|mega\.nz\/|vkvideo|ok\.ru\/video/i.test(body)) continue;
      const matches = body.match(INLINE_URL_RE) || [];
      let count = 0;
      for (const raw of matches) {
        if (count >= 16) break;
        const clean = raw.replace(/\\\//g, "/").replace(/\\u002f/gi, "/").replace(/\\u0026/gi, "&");
        if (isCandidate(clean)) {
          push(clean, { source: "SCRIPT" });
          count += 1;
        }
      }
    }

    // 6) Performance Resource Timing
    try {
      const entries = performance.getEntriesByType("resource") || [];
      for (let i = 0; i < entries.length && i < 400; i += 1) {
        const name = entries[i]?.name || "";
        if (isCandidate(name)) push(name, { source: "NET" });
      }
    } catch {
      // Ignore restricted performance APIs.
    }

    const items = [...map.values()];
    if (items.length > 0 || activeMeta) {
      try {
        chrome.runtime.sendMessage({ type: "SYNCORA_MEDIA_BATCH", items, activeMeta }).catch(() => {});
      } catch {
        // Extension context may have reloaded.
      }
    }
    return items.length;
  }

  function pushVideoMetadataEvent(videoEl) {
    if (!videoEl || videoEl.tagName !== "VIDEO") return;
    const dur = Number.isFinite(videoEl.duration) && videoEl.duration > 0 ? Math.round(videoEl.duration) : 0;
    const w = videoEl.videoWidth || 0;
    const h = videoEl.videoHeight || 0;
    if (!dur && !h) return;
    const docTitle = String(document.title || "").trim().slice(0, 120);
    const meta = {
      canonicalPageUrl: isCandidate(location.href) ? absUrl(location.href) : "",
      title: String(videoEl.getAttribute("title") || videoEl.getAttribute("aria-label") || docTitle).slice(0, 120),
      poster: absUrl(videoEl.getAttribute("poster") || videoEl.poster || ""),
      width: w,
      height: h,
      duration: dur,
    };
    const rawSrc = videoEl.currentSrc || videoEl.getAttribute("src") || videoEl.src || "";
    const resolvedSrc = /^blob:/i.test(rawSrc)
      ? (isCandidate(location.href) ? absUrl(location.href) : "")
      : absUrl(rawSrc);
    const canonicalItem = resolvedSrc && isCandidate(resolvedSrc)
      ? {
          url: resolvedSrc,
          title: meta.title,
          format: formatOf(resolvedSrc),
          poster: meta.poster,
          width: w,
          height: h,
          duration: dur,
          source: /^blob:/i.test(rawSrc) ? "MSE" : "VIDEO",
        }
      : null;
    try {
      chrome.runtime.sendMessage({ type: "SYNCORA_VIDEO_META", canonicalItem, meta }).catch(() => {});
    } catch {}
  }

  let lastPlayScanMs = 0;
  scanPage();
  setTimeout(scanPage, 1800);
  setTimeout(scanPage, 4200);

  document.addEventListener("loadedmetadata", (e) => {
    if (e?.target?.tagName === "VIDEO") pushVideoMetadataEvent(e.target);
  }, true);

  document.addEventListener("play", (e) => {
    if (e?.target?.tagName === "VIDEO") pushVideoMetadataEvent(e.target);
    const now = Date.now();
    if (now - lastPlayScanMs < 2500) return;
    lastPlayScanMs = now;
    scanPage();
  }, true);

  chrome.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
    if (msg?.type === "SYNCORA_FORCE_SCAN") {
      const count = scanPage();
      sendResponse({ ok: true, count });
    }
    return false;
  });
})();
