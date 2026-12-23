/** Accept a six-character room code or a Syncora room invitation URL. */
export function parseRoomInvite(raw) {
  const text = String(raw || "").trim();
  if (!text) return "";
  if (/^https?:\/\//i.test(text)) {
    try {
      const url = new URL(text);
      const candidate = url.searchParams.get("room") || url.searchParams.get("code") ||
        url.pathname.match(/\/room\/([a-z0-9]{6})\/?$/i)?.[1] || "";
      return /^[a-z0-9]{6}$/i.test(candidate) ? candidate.toUpperCase() : "";
    } catch {
      return "";
    }
  }
  const compact = text.replace(/[\s-]/g, "");
  return /^[a-z0-9]{6}$/i.test(compact) ? compact.toUpperCase() : "";
}
