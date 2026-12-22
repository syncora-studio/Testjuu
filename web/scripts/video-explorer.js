// Read only media elements exposed by the current, accessible document.
// Cross-origin pages and in-memory blob URLs cannot be shared as room URLs.
export function collectPageVideos(document) {
  if (!document?.querySelectorAll) return [];
  const found = new Map();
  for (const video of document.querySelectorAll("video")) {
    const raw = video.currentSrc || video.getAttribute("src") ||
      video.querySelector("source[src]")?.getAttribute("src");
    if (!raw) continue;
    try {
      const url = new URL(raw, document.baseURI);
      if (!["https:", "http:"].includes(url.protocol) || found.has(url.href)) continue;
      const title = video.getAttribute("title") || video.getAttribute("aria-label") ||
        document.title || "Video";
      found.set(url.href, { url: url.href, title: title.trim().slice(0, 120) || "Video" });
    } catch {
      // Ignore malformed media addresses.
    }
  }
  return [...found.values()];
}
