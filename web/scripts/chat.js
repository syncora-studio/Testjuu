import { store, actions, displayName, photoUrl } from "./state.js";
import { STICKERS } from "./content.js";
import { $, el, SVG_ICONS, setBtnSvg, findSticker, resolvedPosterUrl, formatTimecode, isAudioControlMessage, showToast } from "./dom.js";
import { createVoiceNoteBubble, startVoiceNoteRecording, cancelVoiceNoteRecording, stopAndSendVoiceNote, syncVoiceBubbleStates } from "./voice-notes.js";
import { t } from "./i18n.js";

const LIVE_MSG_TTL_MS = 8000;
const FS_IDLE_HIDE_MS = 2200;
const QUICK_REACTIONS = ["🔥", "😂", "🤯", "❤️", "👏", "Pause?", "10/10", "Wait up"];
const QUICK_MOMENT_REACTIONS = [
  { emoji: "😂", label: "LOL" },
  { emoji: "🔥", label: "HYPE" },
  { emoji: "🤯", label: "WHOA" },
  { emoji: "❤️", label: "LOVE" },
  { emoji: "👏", label: "GG" },
];
let lastMomentsRenderKey = "";
let stageClickTimer = null;

function isFsChromePinned() {
  return (
    store.fsComposerOpen ||
    store.isRecordingVoiceNote ||
    document.activeElement === $("fs-chat-input")
  );
}

export function scheduleFsHudHide() {
  clearTimeout(store.fsHudTimer);
  const pane = $("stage-pane");
  if (!pane || !store.isFullscreenActive || isFsChromePinned()) return;
  store.fsHudTimer = setTimeout(() => {
    if (store.isFullscreenActive && !isFsChromePinned()) {
      store.fsHoveringChrome = false;
      pane.classList.add("fs-hud-idle");
    }
  }, FS_IDLE_HIDE_MS);
}

export function bumpFsHudActivity() {
  const pane = $("stage-pane");
  if (!pane || !store.isFullscreenActive) return;
  pane.classList.remove("fs-hud-idle");
  scheduleFsHudHide();
}

export function updateFsDockHeight() {
  const pane = $("stage-pane");
  const bar = $("fs-quick-bar");
  if (!pane || !bar) return;
  if (!store.fsComposerOpen || bar.classList.contains("hidden")) {
    pane.style.setProperty("--fs-dock-height", "0px");
    return;
  }
  requestAnimationFrame(() => {
    pane.style.setProperty("--fs-dock-height", `${bar.offsetHeight || 260}px`);
  });
}

export function openFsComposer(focusInput = true) {
  const pane = $("stage-pane");
  store.fsComposerOpen = true;
  pane?.classList.add("fs-composer-open");
  pane?.classList.remove("fs-hud-idle");
  $("fs-quick-bar")?.classList.remove("hidden");
  clearTimeout(store.fsHudTimer);
  updateFsDockHeight();
  if (focusInput) $("fs-chat-input")?.focus({ preventScroll: true });
}

export function closeFsComposer() {
  const pane = $("stage-pane");
  store.fsComposerOpen = false;
  pane?.classList.remove("fs-composer-open");
  $("fs-quick-bar")?.classList.add("hidden");
  $("fs-sticker-strip")?.classList.add("hidden");
  $("fs-sticker-btn")?.classList.remove("active");
  if (document.activeElement === $("fs-chat-input")) $("fs-chat-input").blur();
  updateFsDockHeight();
  scheduleFsHudHide();
}

function renderQuickReactions() {
  const host = $("fs-quick-reactions");
  if (!host) return;
  host.replaceChildren();
  for (const label of QUICK_REACTIONS) {
    const chip = el("button", "quick-chip", label);
    chip.type = "button";
    chip.addEventListener("click", async () => {
      if (!store.activeRoomCode || !store.currentUser || store.isSendingReaction) return;
      const { addDoc, collection, serverTimestamp } = store.fsApi;
      store.isSendingReaction = true;
      try {
        await addDoc(collection(store.db, "rooms", store.activeRoomCode, "messages"), {
          senderUid: store.currentUser.uid,
          senderName: displayName(),
          senderPhotoUrl: photoUrl(),
          text: label,
          kind: "CHAT",
          hasTimestamp: false,
          videoPositionMs: 0,
          createdAt: serverTimestamp(),
        });
      } catch (err) {
        showToast(err?.message || "Failed to send reaction.");
      } finally {
        store.isSendingReaction = false;
      }
      bumpFsHudActivity();
    });
    host.appendChild(chip);
  }
}

export async function sendMoment(emoji, label, positionMs = null) {
  if (!store.activeRoomCode || !store.currentUser || !emoji) return;
  const { addDoc, collection, serverTimestamp } = store.fsApi;
  if (!addDoc || !collection) return;
  const posMs = Math.max(0, Math.min(86400000, Math.round(positionMs ?? store.localPosMs ?? 0)));
  const mediaUrl = String(store.activeRoom?.mediaUrl || "").trim().slice(0, 2048);
  try {
    await addDoc(collection(store.db, "rooms", store.activeRoomCode, "moments"), {
      senderUid: store.currentUser.uid,
      senderName: displayName(),
      emoji: String(emoji).slice(0, 16),
      label: String(label || "").slice(0, 24),
      mediaUrl: /^https?:\/\//i.test(mediaUrl) ? mediaUrl : "",
      videoPositionMs: posMs,
      createdAt: serverTimestamp(),
    });
  } catch (err) {
    showToast(err?.message || "Failed to save moment.");
  }
}

function activeMediaMoments() {
  const currentUrl = String(store.activeRoom?.mediaUrl || "").trim();
  const list = Array.isArray(store.currentMoments) ? store.currentMoments : [];
  if (!currentUrl) return list;
  return list.filter((m) => !m.mediaUrl || m.mediaUrl === currentUrl);
}

export function clusterTimelineMoments(moments, durationMs, bucketCount = 24) {
  const valid = (moments || []).filter((m) => m && m.emoji && Number.isFinite(Number(m.videoPositionMs)));
  if (!valid.length || !durationMs || durationMs <= 0) return [];
  const buckets = new Map();
  for (const m of valid) {
    const pos = Math.max(0, Math.min(durationMs, Number(m.videoPositionMs)));
    const idx = Math.max(0, Math.min(bucketCount - 1, Math.floor((pos / durationMs) * bucketCount)));
    if (!buckets.has(idx)) buckets.set(idx, []);
    buckets.get(idx).push(m);
  }
  const clusters = [];
  for (const [, items] of [...buckets.entries()].sort((a, b) => a[0] - b[0])) {
    const counts = new Map();
    for (const it of items) {
      counts.set(it.emoji, (counts.get(it.emoji) || 0) + 1);
    }
    let dominantEmoji = items[0].emoji;
    let bestCount = 0;
    for (const [emo, cnt] of counts.entries()) {
      if (cnt > bestCount) {
        bestCount = cnt;
        dominantEmoji = emo;
      }
    }
    const anchorMs = items.reduce((acc, it) => acc + Math.max(0, Number(it.videoPositionMs) || 0), 0) / items.length;
    clusters.push({
      anchorMs: Math.round(anchorMs),
      fraction: Math.max(0.02, Math.min(0.98, anchorMs / durationMs)),
      emoji: dominantEmoji,
      count: items.length,
    });
  }
  return clusters;
}

function renderQuickMomentBars() {
  ["inline-quick-reactions", "fs-moment-reactions"].forEach((id) => {
    const host = $(id);
    if (!host) return;
    host.replaceChildren();
    for (const item of QUICK_MOMENT_REACTIONS) {
      const btn = el("button", "quick-moment-btn", item.emoji);
      btn.type = "button";
      btn.title = `${t("moments.reactNow")} · ${item.label}`;
      btn.setAttribute("aria-label", `${item.label} ${item.emoji}`);
      btn.addEventListener("click", async () => {
        await sendMoment(item.emoji, item.label);
        showToast(`${item.emoji} ${formatTimecode(store.localPosMs)}`);
        bumpFsHudActivity();
      });
      host.appendChild(btn);
    }
  });
}

export function renderMoments(force = false) {
  const moments = activeMediaMoments();
  const durMs = Math.max(0, Math.round(store.localDurMs || 0));
  const key = `${durMs}|${moments.length}|${moments[moments.length - 1]?.id || ""}`;
  if (!force && key === lastMomentsRenderKey) return;
  lastMomentsRenderKey = key;

  const clusters = durMs > 0 ? clusterTimelineMoments(moments, durMs) : [];
  ["inline-moments-track", "fs-moments-track"].forEach((id) => {
    const track = $(id);
    if (!track) return;
    track.replaceChildren();
    for (const c of clusters) {
      const btn = el("button", "moment-marker-btn");
      btn.type = "button";
      btn.style.left = `${(c.fraction * 100).toFixed(2)}%`;
      const tc = formatTimecode(c.anchorMs);
      btn.title = `${c.emoji} ${c.count > 1 ? `×${c.count} ` : ""}${tc}`;
      btn.setAttribute("aria-label", `${c.emoji} ${c.count} ${tc}`);
      btn.appendChild(el("span", "", c.emoji));
      if (c.count > 1) btn.appendChild(el("span", "moment-marker-count", String(c.count)));
      btn.addEventListener("click", (e) => {
        e.stopPropagation();
        actions.jumpToTimestamp?.(c.anchorMs);
        bumpFsHudActivity();
      });
      track.appendChild(btn);
    }
  });

  // Fallback chip strip when duration is unknown or few moments exist
  ["inline-moments-strip", "fs-moments-strip"].forEach((id) => {
    const strip = $(id);
    if (!strip) return;
    const showStrip = moments.length > 0 && durMs <= 0;
    strip.classList.toggle("hidden", !showStrip);
    strip.replaceChildren();
    if (!showStrip) return;
    for (const m of moments.slice(-8)) {
      const tc = formatTimecode(m.videoPositionMs || 0);
      const chip = el("button", "moment-chip-btn", `${m.emoji} ${tc}`);
      chip.type = "button";
      chip.title = `${m.senderName || ""} ${m.label || ""} · ${tc}`.trim();
      chip.addEventListener("click", () => {
        actions.jumpToTimestamp?.(m.videoPositionMs || 0);
        bumpFsHudActivity();
      });
      strip.appendChild(chip);
    }
  });
}

function setFsHistoryMode(enabled) {
  store.fsHistoryMode = enabled;
  $("stage-pane")?.classList.toggle("fs-history-mode", enabled);
  $("fs-chat-head")?.classList.toggle("hidden", !enabled);
  if ($("fs-history-toggle-btn")) {
    $("fs-history-toggle-btn").textContent = enabled ? "All" : "Live";
    $("fs-history-toggle-btn").classList.toggle("active", enabled);
  }
  bumpFsHudActivity();
  renderFullscreenMessages(store.currentMessages);
}

function startFsFadeTicker() {
  if (store.fsFadeTickTimer) clearInterval(store.fsFadeTickTimer);
  store.fsFadeTickTimer = setInterval(() => {
    if (store.isFullscreenActive && store.fsChatVisible && !store.fsHistoryMode) {
      renderFullscreenMessages(store.currentMessages);
    }
  }, 900);
}

export async function enterFullscreenMode() {
  const pane = $("stage-pane");
  pane?.classList.add("is-fullscreen");
  store.isFullscreenActive = true;
  closeFsComposer();
  if (pane?.requestFullscreen) {
    try { await pane.requestFullscreen(); } catch {}
  }
  startFsFadeTicker();
  bumpFsHudActivity();
  renderFullscreenMessages(store.currentMessages);
}

export async function exitFullscreenMode() {
  closeFsComposer();
  const pane = $("stage-pane");
  pane?.classList.remove("is-fullscreen", "fs-hud-idle", "fs-composer-open");
  store.isFullscreenActive = false;
  store.fsHoveringChrome = false;
  clearTimeout(store.fsHudTimer);
  if (store.fsFadeTickTimer) {
    clearInterval(store.fsFadeTickTimer);
    store.fsFadeTickTimer = null;
  }
  if (document.fullscreenElement) {
    try { await document.exitFullscreen(); } catch {}
  }
}

function handleFullscreenChange() {
  const fsEl = document.fullscreenElement || document.webkitFullscreenElement;
  const active = Boolean(fsEl);
  store.isFullscreenActive = active;
  $("stage-pane")?.classList.toggle("is-fullscreen", active);
  if (active) {
    startFsFadeTicker();
    bumpFsHudActivity();
    renderFullscreenMessages(store.currentMessages);
  } else {
    closeFsComposer();
    store.fsHoveringChrome = false;
    clearTimeout(store.fsHudTimer);
    if (store.fsFadeTickTimer) {
      clearInterval(store.fsFadeTickTimer);
      store.fsFadeTickTimer = null;
    }
    $("stage-pane")?.classList.remove("fs-hud-idle", "fs-composer-open");
  }
}

function setFsChatVisible(visible) {
  store.fsChatVisible = visible;
  $("stage-pane")?.classList.toggle("fs-chat-hidden", !visible);
  $("fs-chat-toggle-btn")?.classList.toggle("active", visible);
  bumpFsHudActivity();
}

function createStickerBubble(sticker, compact = false) {
  const bubble = el("div", `sticker-bubble ${compact ? "compact" : ""}`);
  bubble.style.setProperty("--sticker-color", sticker.accent);
  bubble.appendChild(el("span", "sticker-glyph", sticker.glyph));
  bubble.appendChild(el("span", "sticker-label", sticker.label));
  return bubble;
}

function buildStickerStrip(containerId, onPick) {
  const host = $(containerId);
  if (!host) return;
  host.replaceChildren();
  for (const s of STICKERS) {
    const btn = el("button", "sticker-tile");
    btn.style.setProperty("--sticker-color", s.accent);
    btn.title = s.label;
    btn.appendChild(el("span", "g", s.glyph));
    btn.appendChild(el("span", "l", s.label));
    btn.addEventListener("click", () => onPick(s));
    host.appendChild(btn);
  }
}

function msgKey(msg, fallbackIdx = 0) {
  return msg.id || `${msg.senderUid || "sys"}:${msg.kind || "C"}:${fallbackIdx}:${(msg.text || "").slice(0, 18)}`;
}

function buildChatRow(msg) {
  const timeStr = msg.createdAt?.toDate
    ? msg.createdAt.toDate().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })
    : "";
  if (msg.kind === "SYSTEM") {
    const row = el("div", "sys-msg");
    row.appendChild(el("span", "", msg.text));
    row.appendChild(el("span", "msg-time", timeStr));
    return row;
  }
  const isSelf = msg.senderUid === store.currentUser?.uid;
  const box = el("div", `chat-msg ${isSelf ? "self" : ""}`);
  const head = el("div", "chat-msg-head");
  const nameEl = el("span", "", isSelf ? "You" : msg.senderName);
  nameEl.style.color = isSelf ? "var(--ink)" : "var(--green)";
  head.appendChild(nameEl);
  const tEl = el("span", "msg-time", timeStr);
  tEl.style.color = "var(--ink-muted)";
  head.appendChild(tEl);
  box.appendChild(head);

  const sticker = msg.kind === "STICKER" ? findSticker(msg.stickerId) : null;
  if (sticker) {
    box.appendChild(createStickerBubble(sticker, false));
  } else if (msg.kind === "VOICE" && msg.audioData) {
    box.appendChild(createVoiceNoteBubble(msg, false));
  } else {
    box.appendChild(el("p", "chat-msg-text", msg.text));
  }

  if (msg.hasTimestamp) {
    const chip = el("button", "ts-chip");
    chip.type = "button";
    const ico = el("span", "");
    ico.style.display = "inline-flex";
    setBtnSvg(ico, SVG_ICONS.clock);
    chip.appendChild(ico);
    chip.appendChild(document.createTextNode(` ${formatTimecode(msg.videoPositionMs)}`));
    chip.addEventListener("click", () => actions.jumpToTimestamp?.(msg.videoPositionMs));
    box.appendChild(chip);
  }
  return box;
}

export function renderMessages(messages) {
  const list = $("messages-list");
  if (!list) return;
  const visible = messages.filter((m) => !isAudioControlMessage(m));
  const nearBottom = list.scrollHeight - list.scrollTop - list.clientHeight < 96;

  if (visible.length === 0) {
    if (!list.querySelector(".chat-empty-state")) {
      list.replaceChildren();
      const empty = el("div", "meta-label chat-empty-state", "No messages yet");
      empty.style.color = "var(--ink-muted)";
      empty.style.textAlign = "center";
      empty.style.padding = "28px 0";
      list.appendChild(empty);
    }
    return;
  }

  list.querySelector(".chat-empty-state")?.remove();
  const existing = new Map();
  list.querySelectorAll("[data-msg-id]").forEach((n) => existing.set(n.dataset.msgId, n));

  const wanted = new Set();
  let addedAny = false;
  visible.forEach((msg, idx) => {
    const key = msgKey(msg, idx);
    wanted.add(key);
    let node = existing.get(key);
    if (!node) {
      node = buildChatRow(msg);
      node.dataset.msgId = key;
      list.appendChild(node);
      addedAny = true;
    } else {
      const timeEl = node.querySelector(".msg-time");
      if (timeEl && !timeEl.textContent && msg.createdAt?.toDate) {
        timeEl.textContent = msg.createdAt.toDate().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
      }
    }
  });
  for (const [key, node] of existing.entries()) {
    if (!wanted.has(key)) node.remove();
  }
  syncVoiceBubbleStates();
  if (addedAny || nearBottom) list.scrollTop = list.scrollHeight;
}

function buildFsChatRow(msg) {
  if (msg.kind === "SYSTEM") {
    return el("div", "fs-sys-msg", msg.text);
  }
  const isSelf = msg.senderUid === store.currentUser?.uid;
  const row = el("div", "fs-msg");
  const author = el("span", "fs-msg-author", `${isSelf ? "You" : msg.senderName || "Guest"}`);
  author.style.color = isSelf ? "var(--ink)" : "var(--green)";
  row.appendChild(author);

  const sticker = msg.kind === "STICKER" ? findSticker(msg.stickerId) : null;
  if (sticker) {
    row.appendChild(document.createElement("br"));
    row.appendChild(createStickerBubble(sticker, true));
  } else if (msg.kind === "VOICE" && msg.audioData) {
    row.appendChild(document.createElement("br"));
    row.appendChild(createVoiceNoteBubble(msg, true));
  } else {
    row.appendChild(document.createTextNode(msg.text || ""));
  }
  if (msg.hasTimestamp) {
    const chip = el("button", "ts-chip");
    chip.type = "button";
    chip.style.marginLeft = "6px";
    const ico = el("span", "");
    ico.style.display = "inline-flex";
    setBtnSvg(ico, SVG_ICONS.clock);
    chip.appendChild(ico);
    chip.appendChild(document.createTextNode(` ${formatTimecode(msg.videoPositionMs)}`));
    chip.addEventListener("click", () => actions.jumpToTimestamp?.(msg.videoPositionMs));
    row.appendChild(chip);
  }
  return row;
}

export function renderFullscreenMessages(messages) {
  const list = $("fs-messages-list");
  if (!list) return;
  const visible = messages.filter((m) => !isAudioControlMessage(m));
  const now = Date.now();
  const activeKeys = new Set();
  visible.forEach((msg, idx) => {
    const k = msgKey(msg, idx);
    activeKeys.add(k);
    if (!store.fsSeenTimes.has(k)) store.fsSeenTimes.set(k, now);
  });
  for (const k of store.fsSeenTimes.keys()) {
    if (!activeKeys.has(k)) store.fsSeenTimes.delete(k);
  }
  const displayed = store.fsHistoryMode
    ? visible.slice(-50)
    : visible.filter((msg, idx) => {
        const k = msgKey(msg, idx);
        return now - (store.fsSeenTimes.get(k) || now) < LIVE_MSG_TTL_MS;
      }).slice(-6);

  const existing = new Map();
  list.querySelectorAll("[data-msg-id]").forEach((n) => existing.set(n.dataset.msgId, n));

  const wanted = new Set();
  let addedAny = false;
  displayed.forEach((msg, idx) => {
    const k = msgKey(msg, idx);
    wanted.add(k);
    let node = existing.get(k);
    if (!node) {
      node = buildFsChatRow(msg);
      node.dataset.msgId = k;
      list.appendChild(node);
      addedAny = true;
    }
    if (msg.kind !== "SYSTEM") {
      const age = now - (store.fsSeenTimes.get(k) || now);
      node.classList.toggle("fading", !store.fsHistoryMode && age > LIVE_MSG_TTL_MS - 1400);
    }
  });
  for (const [k, node] of existing.entries()) {
    if (!wanted.has(k)) node.remove();
  }
  syncVoiceBubbleStates();
  if (addedAny) list.scrollTop = list.scrollHeight;
}

export async function sendSystemMessage(roomCode, text) {
  if (!store.currentUser) return;
  const { addDoc, collection, serverTimestamp } = store.fsApi;
  await addDoc(collection(store.db, "rooms", roomCode, "messages"), {
    senderUid: store.currentUser.uid,
    senderName: displayName(),
    senderPhotoUrl: photoUrl(),
    text: text.slice(0, 500),
    kind: "SYSTEM",
    hasTimestamp: false,
    videoPositionMs: 0,
    createdAt: serverTimestamp(),
  });
}

async function sendSticker(sticker) {
  if (!store.activeRoomCode || !store.currentUser || !sticker || store.isSendingSticker) return;
  const { addDoc, collection, serverTimestamp } = store.fsApi;
  store.isSendingSticker = true;
  try {
    await addDoc(collection(store.db, "rooms", store.activeRoomCode, "messages"), {
      senderUid: store.currentUser.uid,
      senderName: displayName(),
      senderPhotoUrl: photoUrl(),
      text: `[Sticker: ${sticker.label}]`,
      kind: "STICKER",
      stickerId: sticker.id,
      hasTimestamp: false,
      videoPositionMs: 0,
      createdAt: serverTimestamp(),
    });
    if (store.localPosMs > 0 || store.activeRoom?.mediaUrl) {
      sendMoment(sticker.glyph, sticker.label, store.localPosMs);
    }
  } catch (err) {
    showToast(err?.message || "Failed to send sticker.");
  } finally {
    store.isSendingSticker = false;
  }
}

function syncComposerButtons(fromFullscreen) {
  const input = $(fromFullscreen ? "fs-chat-input" : "chat-input");
  const hasText = (input?.value || "").trim().length > 0;
  $(fromFullscreen ? "fs-voice-btn" : "chat-voice-btn")?.classList.toggle("hidden", hasText);
  $(fromFullscreen ? "fs-chat-send-btn" : "chat-send-btn")?.classList.toggle("hidden", !hasText);
}

async function sendChat(fromFullscreen = false) {
  const input = $(fromFullscreen ? "fs-chat-input" : "chat-input");
  const text = (input?.value || "").trim();
  if (!text || !store.activeRoomCode || !store.currentUser || store.isSendingChat) return;
  const { addDoc, collection, serverTimestamp } = store.fsApi;
  store.isSendingChat = true;
  input.value = "";
  syncComposerButtons(fromFullscreen);
  const attach = fromFullscreen ? store.fsAttachTimestamp : store.attachTimestamp;
  if (fromFullscreen) {
    store.fsAttachTimestamp = false;
    $("fs-ts-btn")?.classList.remove("active");
  } else {
    store.attachTimestamp = false;
    $("attach-ts-btn")?.classList.remove("active");
  }
  try {
    await addDoc(collection(store.db, "rooms", store.activeRoomCode, "messages"), {
      senderUid: store.currentUser.uid,
      senderName: displayName(),
      senderPhotoUrl: photoUrl(),
      text: text.slice(0, 500),
      kind: "CHAT",
      hasTimestamp: attach,
      videoPositionMs: attach ? Math.max(0, Math.round(store.localPosMs)) : 0,
      createdAt: serverTimestamp(),
    });
  } catch (err) {
    input.value = text;
    syncComposerButtons(fromFullscreen);
    showToast(err?.message || "Failed to send message.");
  } finally {
    store.isSendingChat = false;
  }
}

export function renderQueue(items) {
  const list = $("queue-list");
  if (!list) return;
  const { deleteDoc, doc } = store.fsApi;
  list.replaceChildren();
  if (items.length === 0) {
    const empty = el("div", "micro", "QUEUE EMPTY · ADD YOUTUBE, HLS, OR MP4 LINKS");
    empty.style.color = "var(--ink-muted)";
    empty.style.textAlign = "center";
    empty.style.padding = "28px 0";
    list.appendChild(empty);
    return;
  }
  for (const item of items) {
    const row = el("div", "queue-item");
    const poster = resolvedPosterUrl(item);
    if (poster) {
      const img = el("img", "queue-thumb");
      img.src = poster;
      img.alt = item.mediaTitle;
      row.appendChild(img);
    }
    const meta = el("div");
    meta.style.flex = "1";
    meta.style.minWidth = "0";
    const t = el("div", "", item.mediaTitle);
    t.style.fontWeight = "600";
    t.style.fontSize = "13px";
    t.style.whiteSpace = "nowrap";
    t.style.overflow = "hidden";
    t.style.textOverflow = "ellipsis";
    meta.appendChild(t);
    meta.appendChild(el("div", "micro", `${item.mediaType} · ${item.addedByName}`)).style.color = "var(--ink-muted)";
    row.appendChild(meta);

    const canRemove = item.addedByUid === store.currentUser?.uid || store.activeRoom?.hostUid === store.currentUser?.uid;
    const playBtn = el("button", "btn-outline", "Play");
    playBtn.addEventListener("click", async () => {
      try {
        await actions.loadMediaLink?.(item.mediaUrl, item.mediaTitle, poster);
        if (canRemove) {
          await deleteDoc(doc(store.db, "rooms", store.activeRoomCode, "queue", item.id));
        }
      } catch (err) {
        showToast(err?.message || "Failed to play queued video.");
      }
    });
    row.appendChild(playBtn);
    if (canRemove) {
      const rmBtn = el("button", "btn-icon");
      rmBtn.type = "button";
      rmBtn.setAttribute("aria-label", "Remove from queue");
      rmBtn.title = "Remove from queue";
      setBtnSvg(rmBtn, SVG_ICONS.close);
      rmBtn.addEventListener("click", async () => {
        try {
          await deleteDoc(doc(store.db, "rooms", store.activeRoomCode, "queue", item.id));
        } catch (err) {
          showToast(err?.message || "Unable to remove queue item.");
        }
      });
      row.appendChild(rmBtn);
    }
    list.appendChild(row);
  }
}

export function initChatAndFullscreenBindings() {
  renderQuickReactions();
  renderQuickMomentBars();
  window.addEventListener("syncora:langchange", () => {
    renderQuickMomentBars();
    renderMoments(true);
  });

  $("stage-pane")?.addEventListener("pointermove", bumpFsHudActivity);
  $("stage-pane")?.addEventListener("pointerdown", bumpFsHudActivity);

  const stageHitLayer = $("stage-hit-layer");
  if (stageHitLayer) {
    stageHitLayer.addEventListener("pointermove", bumpFsHudActivity);
    stageHitLayer.addEventListener("click", (e) => {
      e.stopPropagation();
      bumpFsHudActivity();
      if (store.fsComposerOpen) {
        closeFsComposer();
        return;
      }
      clearTimeout(stageClickTimer);
      stageClickTimer = setTimeout(() => {
        actions.togglePlayPause?.();
      }, 210);
    });
    stageHitLayer.addEventListener("dblclick", (e) => {
      e.stopPropagation();
      clearTimeout(stageClickTimer);
      if (store.isFullscreenActive) exitFullscreenMode();
      else enterFullscreenMode();
    });
  }

  ["fs-hud-top", "fs-hud-bottom", "fs-wake-dock", "fs-quick-bar"].forEach((id) => {
    const node = $(id);
    if (!node) return;
    node.addEventListener("pointermove", (e) => {
      if (e.pointerType === "mouse") bumpFsHudActivity();
    });
    node.addEventListener("pointerleave", (e) => {
      if (e.pointerType === "mouse") {
        store.fsHoveringChrome = false;
        scheduleFsHudHide();
      }
    });
    node.addEventListener("click", (e) => {
      const btn = e.target?.closest?.("button");
      if (btn && btn !== $("fs-chat-input")) {
        setTimeout(() => {
          try { btn.blur(); } catch {}
        }, 0);
      }
      store.fsHoveringChrome = false;
      scheduleFsHudHide();
    });
  });

  window.addEventListener("blur", () => {
    if (store.isFullscreenActive && !isFsChromePinned()) {
      store.fsHoveringChrome = false;
      scheduleFsHudHide();
    }
  });
  document.addEventListener("mouseleave", () => {
    if (store.isFullscreenActive && !isFsChromePinned()) {
      store.fsHoveringChrome = false;
      scheduleFsHudHide();
    }
  });
  document.addEventListener("fullscreenchange", handleFullscreenChange);
  document.addEventListener("webkitfullscreenchange", handleFullscreenChange);

  document.addEventListener("keydown", (e) => {
    const tag = (document.activeElement?.tagName || "").toLowerCase();
    const typing = tag === "input" || tag === "textarea" || tag === "select";

    if (e.key === "Escape") {
      if (store.fsComposerOpen) {
        e.preventDefault();
        closeFsComposer();
        return;
      }
      if (store.isFullscreenActive && !document.fullscreenElement) {
        exitFullscreenMode();
      }
      return;
    }

    if (typing || $("room-view")?.classList.contains("hidden")) return;

    if (e.key === "f" || e.key === "F") {
      e.preventDefault();
      if (store.isFullscreenActive) exitFullscreenMode();
      else enterFullscreenMode();
    } else if (e.key === "m" || e.key === "M") {
      e.preventDefault();
      actions.toggleMediaMute?.();
    } else if (e.key === "ArrowLeft" || e.key === "MediaRewind") {
      e.preventDefault();
      actions.seekRelative?.(-10000);
      bumpFsHudActivity();
    } else if (e.key === "ArrowRight" || e.key === "MediaFastForward") {
      e.preventDefault();
      actions.seekRelative?.(10000);
      bumpFsHudActivity();
    } else if ((e.key === "ArrowUp" || e.key === "ArrowDown") && store.isFullscreenActive) {
      bumpFsHudActivity();
    } else if (e.key === "MediaPlayPause" || e.key === "MediaPlay" || e.key === "MediaPause") {
      e.preventDefault();
      actions.togglePlayPause?.();
      bumpFsHudActivity();
    } else if (store.isFullscreenActive && (e.key === "k" || e.key === "K" || e.key === "Enter")) {
      e.preventDefault();
      openFsComposer(true);
    } else if (store.isFullscreenActive && (e.key === "c" || e.key === "C")) {
      e.preventDefault();
      setFsChatVisible(!store.fsChatVisible);
    } else if (store.isFullscreenActive && (e.key === "h" || e.key === "H")) {
      e.preventDefault();
      setFsHistoryMode(!store.fsHistoryMode);
    } else if (e.key === " ") {
      e.preventDefault();
      actions.togglePlayPause?.();
      bumpFsHudActivity();
    }
  });

  $("fullscreen-btn")?.addEventListener("click", () => {
    if (store.isFullscreenActive) exitFullscreenMode();
    else enterFullscreenMode();
  });
  $("fs-exit-btn")?.addEventListener("click", exitFullscreenMode);
  $("fs-open-composer-btn")?.addEventListener("click", () => openFsComposer(true));
  $("fs-quick-mic-btn")?.addEventListener("click", () => {
    openFsComposer(false);
    startVoiceNoteRecording();
  });
  $("fs-close-composer-btn")?.addEventListener("click", closeFsComposer);
  $("fs-chat-toggle-btn")?.addEventListener("click", () => setFsChatVisible(!store.fsChatVisible));
  $("fs-history-toggle-btn")?.addEventListener("click", () => setFsHistoryMode(!store.fsHistoryMode));
  $("fs-chat-hide-btn")?.addEventListener("click", () => setFsHistoryMode(false));

  buildStickerStrip("chat-sticker-strip", async (s) => {
    $("chat-sticker-strip")?.classList.add("hidden");
    $("chat-sticker-btn")?.classList.remove("active");
    await sendSticker(s);
  });
  buildStickerStrip("fs-sticker-strip", async (s) => {
    $("fs-sticker-strip")?.classList.add("hidden");
    $("fs-sticker-btn")?.classList.remove("active");
    await sendSticker(s);
  });
  $("chat-sticker-btn")?.addEventListener("click", () => {
    const hidden = $("chat-sticker-strip")?.classList.toggle("hidden");
    $("chat-sticker-btn")?.classList.toggle("active", !hidden);
  });
  $("fs-sticker-btn")?.addEventListener("click", () => {
    const hidden = $("fs-sticker-strip")?.classList.toggle("hidden");
    $("fs-sticker-btn")?.classList.toggle("active", !hidden);
    updateFsDockHeight();
    bumpFsHudActivity();
  });

  $("chat-input")?.addEventListener("input", () => syncComposerButtons(false));
  $("fs-chat-input")?.addEventListener("input", () => {
    syncComposerButtons(true);
    bumpFsHudActivity();
  });
  $("chat-voice-btn")?.addEventListener("click", startVoiceNoteRecording);
  $("fs-voice-btn")?.addEventListener("click", startVoiceNoteRecording);
  $("chat-rec-cancel-btn")?.addEventListener("click", cancelVoiceNoteRecording);
  $("fs-rec-cancel-btn")?.addEventListener("click", cancelVoiceNoteRecording);
  $("chat-rec-send-btn")?.addEventListener("click", stopAndSendVoiceNote);
  $("fs-rec-send-btn")?.addEventListener("click", stopAndSendVoiceNote);

  $("attach-ts-btn")?.addEventListener("click", () => {
    store.attachTimestamp = !store.attachTimestamp;
    $("attach-ts-btn")?.classList.toggle("active", store.attachTimestamp);
    if ($("chat-input")) {
      $("chat-input").placeholder = store.attachTimestamp ? `Note at ${formatTimecode(store.localPosMs)}...` : "Message room...";
    }
  });
  $("fs-ts-btn")?.addEventListener("click", () => {
    store.fsAttachTimestamp = !store.fsAttachTimestamp;
    $("fs-ts-btn")?.classList.toggle("active", store.fsAttachTimestamp);
    if ($("fs-chat-input")) {
      $("fs-chat-input").placeholder = store.fsAttachTimestamp ? `Note at ${formatTimecode(store.localPosMs)}...` : "Quick reply...";
    }
  });
  $("chat-send-btn")?.addEventListener("click", () => sendChat(false));
  $("chat-input")?.addEventListener("keydown", (e) => {
    if (e.key === "Enter") sendChat(false);
  });
  $("fs-chat-send-btn")?.addEventListener("click", () => sendChat(true));
  $("fs-chat-input")?.addEventListener("keydown", (e) => {
    if (e.key === "Enter") {
      e.preventDefault();
      sendChat(true);
    } else if (e.key === "Escape") {
      e.preventDefault();
      closeFsComposer();
    }
  });
}
