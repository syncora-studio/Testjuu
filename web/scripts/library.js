import { store, actions, displayName } from "./state.js";
import { LIBRARY_CATEGORIES } from "./content.js";
import { $, el, SVG_ICONS, setBtnSvg, safeHttpUrl, resolvedPosterUrl, normalizeCode, showToast, showErrorBox } from "./dom.js";
import { t } from "./i18n.js";
import { extractYoutubeId, parseMediaUrl } from "./media-shield.js";
import { sendSystemMessage } from "./chat.js";

const PENDING_IMPORT_KEY = "syncora_pending_import";

export function captureInitialImportHash() {
  if (location.hash.startsWith("#syncora_import=")) {
    try {
      sessionStorage.setItem(PENDING_IMPORT_KEY, location.hash);
    } catch {}
  }
}

export function decodeSyncoraImportHash() {
  let hash = location.hash || "";
  if (!hash.startsWith("#syncora_import=")) {
    try {
      hash = sessionStorage.getItem(PENDING_IMPORT_KEY) || "";
    } catch {
      hash = "";
    }
  }
  if (!hash.startsWith("#syncora_import=")) return null;
  const encoded = hash.slice("#syncora_import=".length).trim();
  if (!encoded) return null;
  try {
    const b64 = encoded.replace(/-/g, "+").replace(/_/g, "/");
    const padded = b64 + "=".repeat((4 - (b64.length % 4)) % 4);
    const bin = atob(padded);
    const bytes = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
    const json = new TextDecoder().decode(bytes);
    const payload = JSON.parse(json);
    if (!payload || typeof payload !== "object") return null;
    const rawUrl = safeHttpUrl(String(payload.url || "").trim());
    if (!rawUrl || rawUrl.length > 2048) return null;
    const action = String(payload.action || "save").toLowerCase();
    return {
      action: action === "cast" || action === "watch" ? action : "save",
      url: rawUrl,
      title: String(payload.title || "").trim().slice(0, 120),
      poster: safeHttpUrl(String(payload.poster || "").trim()).slice(0, 1000),
      roomCode: normalizeCode(payload.roomCode || ""),
    };
  } catch (err) {
    console.warn("Invalid syncora_import payload:", err);
    return null;
  }
}

export async function handleSyncoraImportHash() {
  const payload = decodeSyncoraImportHash();
  if (!payload || !store.currentUser) return false;
  try { sessionStorage.removeItem(PENDING_IMPORT_KEY); } catch {}
  if (location.hash.startsWith("#syncora_import=")) {
    history.replaceState(null, "", location.pathname + location.search);
  }
  const { addDoc, collection, doc, getDoc, serverTimestamp, setDoc, updateDoc } = store.fsApi;
  try {
    const parsed = parseMediaUrl(payload.url, payload.title);
    const title = (payload.title || parsed.suggestedTitle || "Video").trim().slice(0, 120) || "Video";
    const posterUrl =
      payload.poster ||
      (parsed.youtubeId ? `https://img.youtube.com/vi/${parsed.youtubeId}/hqdefault.jpg` : "");

    if (payload.action === "save") {
      await addDoc(collection(store.db, "users", store.currentUser.uid, "library"), {
        ownerUid: store.currentUser.uid,
        title,
        mediaUrl: parsed.normalizedUrl,
        posterUrl,
        mediaType: parsed.type,
        youtubeId: parsed.youtubeId,
        category: "VIDEO",
        note: "Saved from browser extension",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
      actions.openLobby?.();
      document.querySelector('.lobby-tab[data-lobby-tab="library"]')?.click();
      showToast(`Saved "${title}" to Library`);
      return true;
    }

    if (payload.roomCode.length === 6) {
      await actions.joinAndOpenRoom?.(payload.roomCode);
      if (store.activeRoomCode !== payload.roomCode) return true;
      const roomRef = doc(store.db, "rooms", payload.roomCode);
      const snap = await getDoc(roomRef);
      if (snap.exists()) {
        const nextSeq = Math.min(100000000, Math.floor(Number(snap.data().syncSeq) || 0) + 1);
        await updateDoc(roomRef, {
          mediaUrl: parsed.normalizedUrl,
          mediaTitle: title,
          mediaType: parsed.type,
          youtubeId: parsed.youtubeId,
          posterUrl,
          playing: true,
          positionMs: 0,
          playbackRate: 1.0,
          syncSeq: nextSeq,
          stateUpdatedBy: store.currentUser.uid,
          stateUpdatedAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        });
        await sendSystemMessage(payload.roomCode, `Loaded [${parsed.type}] ${title}`);
        showToast(`Cast "${title}" to room ${payload.roomCode}`);
      }
      return true;
    }

    if (store.activeRoomCode && store.activeRoom) {
      await loadMediaLink(parsed.normalizedUrl, title, posterUrl);
      showToast(`Cast "${title}" to room ${store.activeRoomCode}`);
      return true;
    }

    const code = await actions.allocateRoomCode();
    await setDoc(doc(store.db, "rooms", code), {
      hostUid: store.currentUser.uid,
      title: title.slice(0, 80) || "Watch Room",
      memberUids: [store.currentUser.uid],
      mediaUrl: parsed.normalizedUrl,
      mediaTitle: title,
      mediaType: parsed.type,
      youtubeId: parsed.youtubeId,
      posterUrl,
      playing: true,
      positionMs: 0,
      playbackRate: 1.0,
      syncSeq: 1,
      stateUpdatedBy: store.currentUser.uid,
      stateUpdatedAt: serverTimestamp(),
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    await sendSystemMessage(code, `Created room ${code}`);
    await sendSystemMessage(code, `Loaded [${parsed.type}] ${title}`);
    await actions.upsertUserProfile?.(code);
    actions.enterRoom?.(code);
    showToast(`Started room ${code} with "${title}"`);
    return true;
  } catch (err) {
    actions.openLobby?.();
    showToast(err?.message || "Unable to import video from extension.");
    return true;
  }
}

export async function enqueueMediaLink(rawUrl, customTitle = "", customPoster = "") {
  if (!store.activeRoomCode || !store.currentUser) return;
  const { addDoc, collection, serverTimestamp } = store.fsApi;
  const parsed = parseMediaUrl(rawUrl, customTitle);
  const posterUrl = safeHttpUrl(customPoster) || (parsed.youtubeId ? `https://img.youtube.com/vi/${parsed.youtubeId}/hqdefault.jpg` : "");
  await addDoc(collection(store.db, "rooms", store.activeRoomCode, "queue"), {
    addedByUid: store.currentUser.uid,
    addedByName: displayName(),
    mediaUrl: parsed.normalizedUrl,
    mediaTitle: parsed.suggestedTitle,
    mediaType: parsed.type,
    youtubeId: parsed.youtubeId,
    posterUrl: posterUrl.slice(0, 1000),
    createdAt: serverTimestamp(),
  });
  showToast(`Queued ${parsed.suggestedTitle}`);
}

export async function loadMediaLink(rawUrl, customTitle = "", customPoster = "") {
  if (!store.activeRoomCode || !store.activeRoom || !store.currentUser) return;
  const { doc, serverTimestamp, updateDoc } = store.fsApi;
  const parsed = parseMediaUrl(rawUrl, customTitle);
  const posterUrl = safeHttpUrl(customPoster) || (parsed.youtubeId ? `https://img.youtube.com/vi/${parsed.youtubeId}/hqdefault.jpg` : "");
  const nextSeq = Math.floor(Number(store.activeRoom.syncSeq) || 0) + 1;
  store.lastAppliedSeq = nextSeq;
  const sendStartMs = Date.now();
  await updateDoc(doc(store.db, "rooms", store.activeRoomCode), {
    mediaUrl: parsed.normalizedUrl,
    mediaTitle: parsed.suggestedTitle,
    mediaType: parsed.type,
    youtubeId: parsed.youtubeId,
    posterUrl: posterUrl.slice(0, 1000),
    playing: true,
    positionMs: 0,
    playbackRate: 1.0,
    syncSeq: Math.min(100000000, nextSeq),
    stateUpdatedBy: store.currentUser.uid,
    stateUpdatedAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  const ackMs = Date.now();
  store.pendingWriteRttMs = ackMs - sendStartMs;
  store.pendingWriteMidpointMs = Math.round((sendStartMs + ackMs) / 2);
  await sendSystemMessage(store.activeRoomCode, `Loaded [${parsed.type}] ${parsed.suggestedTitle}`);
  actions.recordWatchHistory?.({
    roomCode: store.activeRoomCode,
    mediaUrl: parsed.normalizedUrl,
    mediaTitle: parsed.suggestedTitle,
    mediaType: parsed.type,
    youtubeId: parsed.youtubeId,
    posterUrl,
    positionMs: 0,
  });
  showToast(`Loaded ${parsed.suggestedTitle}`);
}

export function cleanupLibrary() {
  if (store.unsubLibrary) {
    store.unsubLibrary();
    store.unsubLibrary = null;
  }
  store.libraryItems = [];
  updateLibraryBadges();
}

export function startLibraryListener() {
  if (store.unsubLibrary) store.unsubLibrary();
  if (!store.currentUser) return;
  const { collection, onSnapshot, orderBy, query } = store.fsApi;
  const q = query(collection(store.db, "users", store.currentUser.uid, "library"), orderBy("createdAt", "desc"));
  store.unsubLibrary = onSnapshot(
    q,
    (snap) => {
      store.libraryItems = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      updateLibraryBadges();
      renderLobbyLibrary();
      renderRoomLibrary();
    },
    (err) => console.warn("Library listener error:", err)
  );
}

function updateLibraryBadges() {
  const badge = $("lobby-lib-badge");
  if (badge) {
    if (store.libraryItems.length > 0) {
      badge.textContent = String(store.libraryItems.length);
      badge.classList.remove("hidden");
    } else {
      badge.classList.add("hidden");
    }
  }
  if ($("lib-tab-btn")) {
    $("lib-tab-btn").textContent = store.libraryItems.length > 0
      ? t("room.tab.libraryCount", { n: store.libraryItems.length })
      : t("room.tab.library");
  }
}

function renderFilterChips(containerId, activeFilter, onSelect) {
  const host = $(containerId);
  if (!host) return;
  host.replaceChildren();
  for (const cat of LIBRARY_CATEGORIES) {
    const btn = el("button", `filter-chip ${activeFilter === cat ? "active" : ""}`, t(`cat.${cat}`));
    btn.addEventListener("click", () => onSelect(cat));
    host.appendChild(btn);
  }
}

function buildPosterCard(item, { mode }) {
  const card = el("article", "poster-card");
  const art = el("div", "poster-art");
  const poster = resolvedPosterUrl(item);
  if (poster) {
    const img = document.createElement("img");
    img.src = poster;
    img.alt = item.title || "Poster";
    img.loading = "lazy";
    img.onerror = () => {
      img.remove();
      const fb = el("div", "poster-fallback");
      fb.appendChild(el("span", "", "🎬"));
      art.prepend(fb);
    };
    art.appendChild(img);
  } else {
    const fb = el("div", "poster-fallback");
    fb.appendChild(el("span", "", "🎬"));
    fb.appendChild(el("span", "micro", item.mediaType || "LINK"));
    art.appendChild(fb);
  }

  art.appendChild(el("span", "poster-badge", t(`cat.${item.category || "VIDEO"}`)));
  const delBtn = el("button", "poster-delete-btn");
  delBtn.type = "button";
  delBtn.setAttribute("aria-label", t("lobby.removeFromLib"));
  delBtn.title = t("lobby.removeFromLib");
  setBtnSvg(delBtn, SVG_ICONS.close);
  delBtn.addEventListener("click", async (e) => {
    e.stopPropagation();
    await deleteLibraryItem(item.id);
  });
  art.appendChild(delBtn);
  card.appendChild(art);

  const body = el("div", "poster-body");
  body.appendChild(el("div", "poster-title", item.title || "Untitled"));
  if (item.note) body.appendChild(el("div", "poster-note", item.note));

  const actionsRow = el("div", "poster-actions");
  if (mode === "lobby") {
    const watchBtn = el("button", "btn-solid", t("lobby.watch"));
    watchBtn.addEventListener("click", () => launchRoomFromLibrary(item));
    actionsRow.appendChild(watchBtn);
  } else {
    const playBtn = el("button", "btn-solid", t("lobby.play"));
    playBtn.addEventListener("click", async () => {
      try {
        await loadMediaLink(item.mediaUrl, item.title, resolvedPosterUrl(item));
      } catch (err) {
        showToast(err?.message || "Failed to load media.");
      }
    });
    const qBtn = el("button", "btn-outline", t("lobby.addToQueueShort"));
    qBtn.title = t("modal.load.queue");
    qBtn.addEventListener("click", async () => {
      try {
        await enqueueMediaLink(item.mediaUrl, item.title, resolvedPosterUrl(item));
      } catch (err) {
        showToast(err?.message || "Failed to enqueue.");
      }
    });
    actionsRow.appendChild(playBtn);
    actionsRow.appendChild(qBtn);
  }
  body.appendChild(actionsRow);
  card.appendChild(body);
  return card;
}

export function renderLobbyLibrary() {
  renderFilterChips("lobby-lib-filters", store.lobbyLibFilter, (cat) => {
    store.lobbyLibFilter = cat;
    renderLobbyLibrary();
  });
  const grid = $("lobby-library-grid");
  if (!grid) return;
  grid.replaceChildren();
  const filtered =
    store.lobbyLibFilter === "ALL" ? store.libraryItems : store.libraryItems.filter((i) => i.category === store.lobbyLibFilter);
  if (filtered.length === 0) {
    const empty = el("div", "console-card");
    empty.style.gridColumn = "1 / -1";
    empty.style.alignItems = "center";
    empty.style.textAlign = "center";
    empty.appendChild(el("div", "micro", t("lobby.emptyLibTitle")));
    empty.appendChild(
      el("p", "auth-desc", t("lobby.emptyLibDesc"))
    );
    grid.appendChild(empty);
    return;
  }
  for (const item of filtered) {
    grid.appendChild(buildPosterCard(item, { mode: "lobby" }));
  }
}

export function renderRoomLibrary() {
  renderFilterChips("room-lib-filters", store.roomLibFilter, (cat) => {
    store.roomLibFilter = cat;
    renderRoomLibrary();
  });
  const grid = $("room-library-grid");
  if (!grid) return;
  grid.replaceChildren();
  const filtered =
    store.roomLibFilter === "ALL" ? store.libraryItems : store.libraryItems.filter((i) => i.category === store.roomLibFilter);
  if (filtered.length === 0) {
    const empty = el("div", "micro", t("lobby.emptyRoomLib"));
    empty.style.gridColumn = "1 / -1";
    empty.style.color = "var(--ink-muted)";
    empty.style.textAlign = "center";
    empty.style.padding = "24px 8px";
    grid.appendChild(empty);
    return;
  }
  for (const item of filtered) {
    grid.appendChild(buildPosterCard(item, { mode: "room" }));
  }
}

async function deleteLibraryItem(itemId) {
  if (!store.currentUser || !itemId) return;
  const { deleteDoc, doc } = store.fsApi;
  try {
    await deleteDoc(doc(store.db, "users", store.currentUser.uid, "library", itemId));
    showToast(t("toast.removedLib"));
  } catch (err) {
    showToast(err?.message || "Unable to remove item.");
  }
}

async function launchRoomFromLibrary(item) {
  if (!store.currentUser) return;
  const { doc, serverTimestamp, setDoc } = store.fsApi;
  try {
    const poster = resolvedPosterUrl(item);
    const parsed = parseMediaUrl(item.mediaUrl, item.title);
    const code = await actions.allocateRoomCode();
    await setDoc(doc(store.db, "rooms", code), {
      hostUid: store.currentUser.uid,
      title: (item.title || "Watch Room").slice(0, 80),
      memberUids: [store.currentUser.uid],
      mediaUrl: parsed.normalizedUrl,
      mediaTitle: (item.title || parsed.suggestedTitle).slice(0, 120),
      mediaType: parsed.type,
      youtubeId: parsed.youtubeId,
      posterUrl: poster.slice(0, 1000),
      playing: false,
      positionMs: 0,
      playbackRate: 1.0,
      syncSeq: 1,
      stateUpdatedBy: store.currentUser.uid,
      stateUpdatedAt: serverTimestamp(),
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    await sendSystemMessage(code, `Created room ${code}`);
    await sendSystemMessage(code, `Loaded ${item.title || parsed.suggestedTitle}`);
    await actions.upsertUserProfile?.(code);
    actions.enterRoom?.(code);
  } catch (err) {
    showToast(err?.message || "Could not launch room from library.");
  }
}

function updateLibPosterPreview() {
  const manual = safeHttpUrl($("lib-poster-input")?.value);
  const ytId = extractYoutubeId($("lib-url-input")?.value);
  const resolved = manual || (ytId ? `https://img.youtube.com/vi/${ytId}/hqdefault.jpg` : "");
  const img = $("lib-poster-preview");
  const placeholder = $("lib-poster-placeholder");
  if (!img || !placeholder) return;
  if (resolved) {
    img.src = resolved;
    img.classList.remove("hidden");
    placeholder.classList.add("hidden");
  } else {
    img.classList.add("hidden");
    placeholder.classList.remove("hidden");
  }
}

function openLibraryModal() {
  showErrorBox("lib-error", "");
  if ($("lib-title-input")) $("lib-title-input").value = "";
  if ($("lib-url-input")) $("lib-url-input").value = "";
  if ($("lib-poster-input")) $("lib-poster-input").value = "";
  if ($("lib-category-select")) $("lib-category-select").value = "MOVIE";
  if ($("lib-note-input")) $("lib-note-input").value = "";
  updateLibPosterPreview();
  $("library-modal")?.classList.remove("hidden");
}

export function initLibraryBindings() {
  window.addEventListener("syncora:langchange", () => {
    updateLibraryBadges();
    renderLobbyLibrary();
    renderRoomLibrary();
  });
  window.addEventListener("hashchange", () => {
    if (store.currentUser && location.hash.startsWith("#syncora_import=")) {
      handleSyncoraImportHash();
    }
  });

  $("open-add-library-btn")?.addEventListener("click", openLibraryModal);
  $("lobby-lib-add-inline")?.addEventListener("click", openLibraryModal);
  $("room-add-lib-btn")?.addEventListener("click", openLibraryModal);
  $("lib-cancel-btn")?.addEventListener("click", () => $("library-modal")?.classList.add("hidden"));
  $("lib-poster-input")?.addEventListener("input", updateLibPosterPreview);
  $("lib-url-input")?.addEventListener("input", () => {
    const ytId = extractYoutubeId($("lib-url-input")?.value);
    if (ytId && !$("lib-poster-input")?.value.trim()) {
      $("lib-poster-input").value = `https://img.youtube.com/vi/${ytId}/hqdefault.jpg`;
    }
    updateLibPosterPreview();
  });

  $("lib-save-btn")?.addEventListener("click", async () => {
    if (!store.currentUser) return;
    showErrorBox("lib-error", "");
    const { addDoc, collection, serverTimestamp } = store.fsApi;
    try {
      const rawUrl = ($("lib-url-input")?.value || "").trim();
      const rawTitle = ($("lib-title-input")?.value || "").trim();
      const parsed = parseMediaUrl(rawUrl, rawTitle);
      const title = (rawTitle || parsed.suggestedTitle).slice(0, 120);
      const manualPoster = ($("lib-poster-input")?.value || "").trim();
      let posterUrl = "";
      if (manualPoster) {
        const safeP = safeHttpUrl(manualPoster);
        if (!safeP) throw new Error("Poster URL must start with http:// or https://");
        posterUrl = safeP.slice(0, 1000);
      } else if (parsed.youtubeId) {
        posterUrl = `https://img.youtube.com/vi/${parsed.youtubeId}/hqdefault.jpg`;
      }
      const category = $("lib-category-select")?.value || "MOVIE";
      const note = ($("lib-note-input")?.value || "").trim().slice(0, 200);

      await addDoc(collection(store.db, "users", store.currentUser.uid, "library"), {
        ownerUid: store.currentUser.uid,
        title,
        mediaUrl: parsed.normalizedUrl,
        posterUrl,
        mediaType: parsed.type,
        youtubeId: parsed.youtubeId,
        category,
        note,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
      $("library-modal")?.classList.add("hidden");
      showToast(`Saved "${title}" to Library`);
    } catch (err) {
      showErrorBox("lib-error", err?.message || "Failed to save item.");
    }
  });
}
