// Syncora Free Cloudflare Worker Helper
// Provides CORS-safe video metadata resolution (/meta), lightweight stream probing (/probe),
// health check (/health), and optional WebRTC TURN relay credentials (/turn) using secrets only.

const MAX_HTML_BYTES = 512 * 1024;
const FETCH_TIMEOUT_MS = 8000;
const USER_AGENT =
  "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

const PRIVATE_HOST_RE =
  /^(?:localhost|.*\.local|.*\.internal|0\.0\.0\.0|127\.\d+\.\d+\.\d+|10\.\d+\.\d+\.\d+|192\.168\.\d+\.\d+|169\.254\.\d+\.\d+|172\.(?:1[6-9]|2\d|3[01])\.\d+\.\d+|\[?::1\]?|\[?fc[0-9a-f]{2}:.*|\[?fd[0-9a-f]{2}:.*|\[?fe80:.*)$/i;

export function validatePublicHttpUrl(raw) {
  let u;
  try {
    u = new URL(String(raw || "").trim());
  } catch {
    return { ok: false, error: "Invalid URL." };
  }
  if (u.protocol !== "https:" && u.protocol !== "http:") {
    return { ok: false, error: "Only http:// and https:// URLs are allowed." };
  }
  const host = u.hostname.toLowerCase();
  if (!host || PRIVATE_HOST_RE.test(host)) {
    return { ok: false, error: "Private or local hosts are blocked." };
  }
  return { ok: true, url: u.href };
}

export function parseContentRangeTotal(headerValue) {
  const m = String(headerValue || "").match(/\/(\d+)\s*$/);
  return m ? Number.parseInt(m[1], 10) || 0 : 0;
}

function decodeHtmlEntities(input) {
  return String(input || "")
    .replace(/&amp;/gi, "&")
    .replace(/&quot;/gi, '"')
    .replace(/&#39;|&apos;/gi, "'")
    .replace(/&lt;/gi, "<")
    .replace(/&gt;/gi, ">")
    .replace(/&#(\d+);/g, (_m, n) => {
      const code = Number.parseInt(n, 10);
      return Number.isFinite(code) && code > 0 && code < 0x110000 ? String.fromCodePoint(code) : "";
    })
    .trim();
}

function pickMetaContent(html, attrName, attrValue) {
  const escaped = attrValue.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  const reA = new RegExp(
    `<meta[^>]+${attrName}\\s*=\\s*["']${escaped}["'][^>]+content\\s*=\\s*["']([^"']+)["']`,
    "i"
  );
  const reB = new RegExp(
    `<meta[^>]+content\\s*=\\s*["']([^"']+)["'][^>]+${attrName}\\s*=\\s*["']${escaped}["']`,
    "i"
  );
  const match = html.match(reA) || html.match(reB);
  return match ? decodeHtmlEntities(match[1]) : "";
}

function safeAbsUrl(raw, baseUrl) {
  if (!raw) return "";
  try {
    const u = new URL(decodeHtmlEntities(raw).replace(/\\\//g, "/"), baseUrl);
    return validatePublicHttpUrl(u.href).ok ? u.href : "";
  } catch {
    return "";
  }
}

export function extractVideoMetadata(html, pageUrl) {
  const text = String(html || "");
  const titleMatch = text.match(/<title[^>]*>([\s\S]*?)<\/title>/i);
  const title =
    pickMetaContent(text, "property", "og:title") ||
    pickMetaContent(text, "name", "twitter:title") ||
    (titleMatch ? decodeHtmlEntities(titleMatch[1].replace(/\s+/g, " ")) : "") ||
    "";

  const poster = safeAbsUrl(
    pickMetaContent(text, "property", "og:image:secure_url") ||
      pickMetaContent(text, "property", "og:image") ||
      pickMetaContent(text, "name", "twitter:image"),
    pageUrl
  );

  const candidates = new Set();
  const addCandidate = (raw) => {
    const abs = safeAbsUrl(raw, pageUrl);
    if (abs) candidates.add(abs);
  };

  addCandidate(pickMetaContent(text, "property", "og:video:secure_url"));
  addCandidate(pickMetaContent(text, "property", "og:video:url"));
  addCandidate(pickMetaContent(text, "property", "og:video"));
  addCandidate(pickMetaContent(text, "name", "twitter:player:stream"));
  addCandidate(pickMetaContent(text, "itemprop", "contentUrl"));

  const ldHits = text.match(/"(?:contentUrl|embedUrl)"\s*:\s*"(https?:[^"]+)"/gi) || [];
  for (const hit of ldHits) {
    const inner = hit.match(/"(https?:[^"]+)"/i);
    if (inner?.[1]) addCandidate(inner[1]);
  }

  const streamHits =
    text.match(/https?:(?:\\\/|\/){2}[^"'<>\s\\]+\.(?:m3u8|mpd|mp4|webm)(?:\?[^"'<>\s\\]*)?/gi) || [];
  for (const hit of streamHits.slice(0, 12)) {
    addCandidate(hit);
  }

  return {
    title: title.slice(0, 120),
    poster: poster.slice(0, 1000),
    videos: [...candidates].slice(0, 12),
  };
}

async function readBodyCapped(response, maxBytes) {
  if (!response.body) return "";
  const reader = response.body.getReader();
  const chunks = [];
  let total = 0;
  while (total < maxBytes) {
    const { done, value } = await reader.read();
    if (done) break;
    chunks.push(value);
    total += value.byteLength;
  }
  try {
    await reader.cancel();
  } catch {
    // Ignore cancel errors.
  }
  const merged = new Uint8Array(Math.min(total, maxBytes));
  let offset = 0;
  for (const chunk of chunks) {
    const room = merged.length - offset;
    if (room <= 0) break;
    const slice = chunk.byteLength > room ? chunk.subarray(0, room) : chunk;
    merged.set(slice, offset);
    offset += slice.byteLength;
  }
  return new TextDecoder("utf-8", { fatal: false }).decode(merged);
}

function getCorsHeaders(request, env, { strictOrigin = false } = {}) {
  const origin = request.headers.get("Origin") || "";
  const allowedList = String(env.ALLOWED_ORIGINS || "")
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);

  let allowOrigin = "";
  if (strictOrigin) {
    if (origin && allowedList.includes(origin)) allowOrigin = origin;
  } else {
    allowOrigin = allowedList.includes(origin) ? origin : "*";
  }

  const headers = {
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type",
    "Access-Control-Max-Age": "86400",
    Vary: "Origin",
  };
  if (allowOrigin) headers["Access-Control-Allow-Origin"] = allowOrigin;
  return headers;
}

function jsonResponse(data, status, corsHeaders) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      ...corsHeaders,
    },
  });
}

async function handleProbe(targetUrl, corsHeaders) {
  const check = validatePublicHttpUrl(targetUrl);
  if (!check.ok) return jsonResponse({ ok: false, error: check.error }, 400, corsHeaders);

  try {
    let res = await fetch(check.url, {
      method: "HEAD",
      redirect: "follow",
      headers: { "User-Agent": USER_AGENT },
      signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
    });

    // Some CDNs reject HEAD (403/405) — fall back to a tiny Range GET.
    if (res.status === 403 || res.status === 405 || res.status === 501) {
      res = await fetch(check.url, {
        method: "GET",
        redirect: "follow",
        headers: {
          "User-Agent": USER_AGENT,
          Range: "bytes=0-1023",
        },
        signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
      });
    }

    const finalCheck = validatePublicHttpUrl(res.url || check.url);
    const contentType = res.headers.get("content-type") || "";
    const contentLength = Number.parseInt(res.headers.get("content-length") || "0", 10) || 0;
    const totalRangeBytes = parseContentRangeTotal(res.headers.get("content-range"));
    const bytes = totalRangeBytes > 0 ? totalRangeBytes : contentLength;

    return jsonResponse(
      {
        ok: res.ok,
        status: res.status,
        finalUrl: finalCheck.ok ? finalCheck.url : check.url,
        contentType,
        bytes,
      },
      200,
      corsHeaders
    );
  } catch (err) {
    return jsonResponse({ ok: false, error: err?.message || "Probe failed." }, 502, corsHeaders);
  }
}

async function handleMeta(targetUrl, corsHeaders) {
  const check = validatePublicHttpUrl(targetUrl);
  if (!check.ok) return jsonResponse({ ok: false, error: check.error }, 400, corsHeaders);

  try {
    const res = await fetch(check.url, {
      method: "GET",
      redirect: "follow",
      headers: {
        "User-Agent": USER_AGENT,
        Accept: "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8",
      },
      signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
    });

    if (!res.ok) {
      return jsonResponse({ ok: false, status: res.status, error: "Upstream returned an error." }, 502, corsHeaders);
    }

    const ct = (res.headers.get("content-type") || "").toLowerCase();
    const finalUrl = validatePublicHttpUrl(res.url || check.url).ok ? res.url : check.url;

    if (ct.startsWith("video/") || ct.includes("mpegurl") || ct.includes("dash+xml")) {
      return jsonResponse(
        {
          ok: true,
          url: finalUrl,
          contentType: ct,
          title: "",
          poster: "",
          videos: [finalUrl],
        },
        200,
        corsHeaders
      );
    }

    const html = await readBodyCapped(res, MAX_HTML_BYTES);
    const meta = extractVideoMetadata(html, finalUrl);
    return jsonResponse({ ok: true, url: finalUrl, contentType: ct, ...meta }, 200, corsHeaders);
  } catch (err) {
    return jsonResponse({ ok: false, error: err?.message || "Metadata lookup failed." }, 502, corsHeaders);
  }
}

async function handleTurn(request, env) {
  const corsHeaders = getCorsHeaders(request, env, { strictOrigin: true });
  if (!corsHeaders["Access-Control-Allow-Origin"]) {
    return jsonResponse({ ok: false, error: "Origin not allowed for TURN credentials." }, 403, corsHeaders);
  }

  // Option A: Cloudflare Calls TURN
  if (env.CF_TURN_KEY_ID && env.CF_TURN_API_TOKEN) {
    const res = await fetch(
      `https://rtc.live.cloudflare.com/v1/turn/keys/${encodeURIComponent(env.CF_TURN_KEY_ID)}/credentials/generate`,
      {
        method: "POST",
        headers: {
          Authorization: `Bearer ${env.CF_TURN_API_TOKEN}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({ ttl: 86400 }),
        signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
      }
    );
    if (!res.ok) return jsonResponse({ ok: false, error: "Cloudflare TURN request failed." }, 502, corsHeaders);
    const data = await res.json();
    return jsonResponse({ ok: true, provider: "cloudflare", iceServers: data.iceServers || data }, 200, corsHeaders);
  }

  // Option B: Metered.ca Open Relay TURN
  if (env.METERED_DOMAIN && env.METERED_API_KEY) {
    const domain = String(env.METERED_DOMAIN).replace(/^https?:\/\//i, "").replace(/\/+$/, "");
    const res = await fetch(
      `https://${encodeURIComponent(domain)}/api/v1/turn/credentials?apiKey=${encodeURIComponent(env.METERED_API_KEY)}`,
      {
        method: "GET",
        signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
      }
    );
    if (!res.ok) return jsonResponse({ ok: false, error: "Metered TURN request failed." }, 502, corsHeaders);
    const iceServers = await res.json();
    return jsonResponse({ ok: true, provider: "metered", iceServers }, 200, corsHeaders);
  }

  return jsonResponse(
    { ok: false, error: "TURN secrets are not configured on this Worker yet." },
    501,
    corsHeaders
  );
}

export default {
  async fetch(request, env = {}) {
    const url = new URL(request.url);
    const isTurn = url.pathname === "/turn";
    const corsHeaders = getCorsHeaders(request, env, { strictOrigin: isTurn });

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders });
    }

    if (url.pathname === "/health") {
      const turnConfigured = Boolean(
        (env.CF_TURN_KEY_ID && env.CF_TURN_API_TOKEN) || (env.METERED_DOMAIN && env.METERED_API_KEY)
      );
      return jsonResponse({ ok: true, service: "syncora-worker", turnConfigured }, 200, corsHeaders);
    }

    if (url.pathname === "/probe") {
      return handleProbe(url.searchParams.get("url"), corsHeaders);
    }

    if (url.pathname === "/meta") {
      return handleMeta(url.searchParams.get("url"), corsHeaders);
    }

    if (isTurn) {
      return handleTurn(request, env);
    }

    return jsonResponse(
      { ok: false, error: "Not found. Available routes: /health, /meta?url=..., /probe?url=..., /turn" },
      404,
      corsHeaders
    );
  },
};
