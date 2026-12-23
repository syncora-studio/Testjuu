export const PRESENCE_TTL_MS = 12 * 60 * 1000;
export const PRESENCE_IDLE_MS = 5 * 60 * 1000;

export function presenceLabel(state, updatedAtMs, nowMs = Date.now()) {
  if (!Number.isFinite(updatedAtMs) || updatedAtMs <= 0) return "unknown";
  if (nowMs - updatedAtMs > PRESENCE_TTL_MS) return "offline";
  return ["online", "afk", "offline"].includes(state) ? state : "unknown";
}

export function desiredPresence({ visible, online, lastActivityMs, nowMs = Date.now() }) {
  if (!online) return "offline";
  if (!visible || nowMs - lastActivityMs >= PRESENCE_IDLE_MS) return "afk";
  return "online";
}
