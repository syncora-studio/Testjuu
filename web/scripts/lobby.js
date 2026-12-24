import { store, actions, displayName, photoUrl } from "./state.js";
import { parseRoomInvite } from "./invite-code.js";
import { QUICK_PRESETS } from "./content.js";
import { $, el, resolvedPosterUrl, normalizeCode, generateRoomCode, safeHttpUrl, showToast, showErrorBox } from "./dom.js";
import { t } from "./i18n.js";
import { parseMediaUrl } from "./media-shield.js";
import { clearVoiceBlobCache, cancelVoiceNoteRecording, stopVoiceNotePlayback } from "./voice-notes.js";
import {
  clearFriendPresence,
  syncFriendPresence,
  renderFriendsList,
  renderHistoryList,
  upsertUserProfile,
} from "./friends-profile.js";
import {
  destroyPlayers,
  handleRoomStateUpdate,
  recordServerAckIfSelfWrite,
  startTelemetryLoop,
} from "./sync-engine.js";
import { exitFullscreenMode, renderMessages, renderFullscreenMessages, renderQueue, sendSystemMessage } from "./chat.js";
import { initVoiceForRoom, renderVoiceUi, renderVoicePeers } from "./voice-room-ui.js";
import { renderLobbyLibrary, renderRoomLibrary, enqueueMediaLink, loadMediaLink } from "./library.js";

let authTutStep = 0;
let cachedRooms = [];
function getTutorialSteps() {
  return [
    { title: t("tut.step1Title"), body: t("lobby.roomsSubAlt") },
    { title: t("tut.step2Title"), body: t("showcase.voice.body") },
    { title: t("tut.step3Title"), body: t("bento.fs.body") },
  ];
}

export function showView(view) {
  if (view !== "lobby") clearFriendPresence();
  else syncFriendPresence();
  $("auth-view")?.classList.toggle("hidden", view !== "auth");
  $("lobby-view")?.classList.toggle("hidden", view !== "lobby");
  $("room-view")?.classList.toggle("hidden", view !== "room");
  document.body.classList.toggle("in-room-view", view === "room");
  window.dispatchEvent(new CustomEvent("phasesync:viewchange", { detail: { view } }));
}

function initSectionReveals() {
  const nodes = document.querySelectorAll("[data-reveal]");
  if (!("IntersectionObserver" in window)) {
    nodes.forEach((node) => node.classList.add("is-visible"));
    return;
  }
  const observer = new IntersectionObserver((entries) => {
    for (const entry of entries) {
      if (!entry.isIntersecting) continue;
      entry.target.classList.add("is-visible");
      observer.unobserve(entry.target);
    }
  }, { threshold: 0.14 });
  nodes.forEach((node) => observer.observe(node));
}

function renderAuthTutorial() {
  const steps = getTutorialSteps();
  const step = steps[authTutStep] || steps[0];
  const isLast = authTutStep === steps.length - 1;
  if ($("tut-kicker")) $("tut-kicker").textContent = `${authTutStep + 1} / ${steps.length}`;
  if ($("tut-title")) $("tut-title").textContent = step.title;
  if ($("tut-body")) $("tut-body").textContent = step.body;
  if ($("tut-prev-btn")) $("tut-prev-btn").disabled = authTutStep === 0;
  $("tut-skip-btn")?.classList.toggle("hidden", isLast);
  if ($("tut-next-btn")) $("tut-next-btn").textContent = isLast ? t("hero.getStarted") : t("guide.next");
  document.querySelectorAll(".tut-dot").forEach((dot) => {
    dot.classList.toggle("active", Number(dot.dataset.tutStep) === authTutStep);
  });
}

function renderPresets() {
  const host = $("presets-list");
  if (!host) return;
  host.replaceChildren();
  for (const preset of QUICK_PRESETS) {
    const row = el("div", "preset-row");
    const left = el("div");
    left.appendChild(el("div", "", preset.title)).style.fontWeight = "600";
    left.appendChild(el("div", "micro", preset.subtitle)).style.color = "var(--ink-muted)";
    row.appendChild(left);
    row.appendChild(el("span", "sync-badge", preset.type));
    row.addEventListener("click", async () => {
      try {
        await loadMediaLink(preset.url, preset.title, preset.posterUrl || "");
        $("load-modal")?.classList.add("hidden");
      } catch (err) {
        showErrorBox("load-error", err.message || "Unable to load preset.");
      }
    });
    host.appendChild(row);
  }
}

export function cleanupLobby() {
  if (store.unsubRooms) {
    store.unsubRooms();
    store.unsubRooms = null;
  }
}

export function openLobby() {
  showView("lobby");
  cleanupLobby();
  renderLobbyLibrary();
  if (!store.currentUser) return;
  const { collection, onSnapshot, query, where } = store.fsApi;
  const q = query(collection(store.db, "rooms"), where("memberUids", "array-contains", store.currentUser.uid));
  store.unsubRooms = onSnapshot(
    q,
    (snap) => {
      const rooms = snap.docs
        .map((d) => ({ roomCode: d.id, ...d.data() }))
        .sort((a, b) => (b.updatedAt?.toMillis?.() || 0) - (a.updatedAt?.toMillis?.() || 0));
      renderRoomsGrid(rooms);
    },
    (err) => showErrorBox("lobby-error", err.message)
  );
}

function renderRoomsGrid(rooms) {
  cachedRooms = Array.isArray(rooms) ? rooms : [];
  if ($("rooms-count")) $("rooms-count").textContent = String(cachedRooms.length);
  const grid = $("rooms-grid");
  if (!grid) return;
  grid.replaceChildren();
  if (cachedRooms.length === 0) {
    const empty = el("div", "empty-workspace");
    const copy = el("div", "empty-workspace-copy");
    copy.appendChild(el("h3", "", t("lobby.emptyRoomsTitle")));
    copy.appendChild(el("p", "", t("lobby.emptyRoomsDesc")));
    const create = el("button", "studio-primary", t("lobby.newRoom"));
    create.type = "button";
    create.addEventListener("click", () => $("open-create-btn")?.click());
    copy.appendChild(create);
    empty.appendChild(copy);
    const art = el("img", "empty-workspace-art");
    art.src = "./assets/syncora-ribbon.webp";
    art.alt = "";
    art.loading = "lazy";
    empty.appendChild(art);
    grid.appendChild(empty);
    return;
  }

  for (const room of cachedRooms) {
    const card = el("article", "room-card");
    const posterUrl = resolvedPosterUrl(room);
    if (posterUrl) {
      const cover = el("div", "room-card-poster");
      const img = document.createElement("img");
      img.src = posterUrl;
      img.alt = room.mediaTitle || room.title;
      img.loading = "lazy";
      img.decoding = "async";
      cover.appendChild(img);
      const overlay = el("div", "room-card-poster-overlay");
      const livePill = el("span", `sync-badge ${room.playing ? "emerald" : ""}`);
      livePill.appendChild(el("span", "dot"));
      livePill.appendChild(document.createTextNode(room.playing ? t("lobby.playing") : t("lobby.paused")));
      overlay.appendChild(livePill);
      cover.appendChild(overlay);
      card.appendChild(cover);
    } else {
      const cover = el("div", "room-card-placeholder");
      const mark = el("img", "");
      mark.src = "./assets/syncora-mark.svg";
      mark.alt = "";
      cover.appendChild(mark);
      card.appendChild(cover);
    }
    const body = el("div", "room-card-body");
    const top = el("div");
    top.style.display = "flex";
    top.style.justifyContent = "space-between";
    top.style.alignItems = "center";
    top.style.gap = "8px";
    top.appendChild(el("h3", "room-card-title", room.title || "Syncora Room"));
    if (!posterUrl) {
      const livePill = el("span", `sync-badge ${room.playing ? "emerald" : ""}`);
      livePill.appendChild(el("span", "dot"));
      livePill.appendChild(document.createTextNode(room.playing ? t("lobby.playing") : t("lobby.paused")));
      top.appendChild(livePill);
    }
    body.appendChild(top);
    body.appendChild(el("p", "room-card-media", room.mediaTitle || t("room.noVideo")));
    const codeRow = el("div");
    codeRow.style.display = "flex";
    codeRow.style.justifyContent = "space-between";
    codeRow.style.alignItems = "center";
    const codeSpan = el("span", "meta-mono", room.roomCode);
    codeSpan.style.color = "var(--accent)";
    codeSpan.style.fontSize = "12.5px";
    codeSpan.style.fontWeight = "600";
    codeRow.appendChild(codeSpan);
    codeRow.appendChild(el("span", "sync-badge", room.mediaType === "NONE" ? t("lobby.empty") : room.mediaType));
    body.appendChild(codeRow);
    card.appendChild(body);

    const foot = el("div", "room-card-foot");
    const membersCount = Array.isArray(room.memberUids) ? room.memberUids.length : 1;
    foot.appendChild(el("span", "meta-label", membersCount === 1 ? t("lobby.viewerOne") : t("lobby.viewerMany", { n: membersCount })));
    foot.appendChild(el("span", "meta-label", room.hostUid === store.currentUser?.uid ? t("lobby.host") : t("lobby.guest")));
    card.appendChild(foot);

    card.tabIndex = 0;
    card.setAttribute("role", "button");
    card.setAttribute("aria-label", `Open room ${room.title || room.roomCode}`);
    card.addEventListener("click", () => enterRoom(room.roomCode));
    card.addEventListener("keydown", (event) => {
      if (event.key === "Enter" || event.key === " ") {
        event.preventDefault();
        enterRoom(room.roomCode);
      }
    });
    grid.appendChild(card);
  }
}

export async function allocateRoomCode() {
  const { doc, getDoc } = store.fsApi;
  let code = generateRoomCode();
  for (let i = 0; i < 4; i++) {
    const check = await getDoc(doc(store.db, "rooms", code));
    if (!check.exists()) break;
    code = generateRoomCode();
  }
  return code;
}

export async function joinAndOpenRoom(rawCode) {
  if (!store.currentUser) return;
  const { arrayUnion, doc, getDoc, serverTimestamp, updateDoc } = store.fsApi;
  showErrorBox("lobby-error", "");
  const code = normalizeCode(rawCode);
  try {
    const ref = doc(store.db, "rooms", code);
    const snap = await getDoc(ref);
    if (!snap.exists()) {
      showErrorBox("lobby-error", t("err.roomNotFound", { code }));
      openLobby();
      return;
    }
    const members = Array.isArray(snap.data().memberUids) ? snap.data().memberUids : [];
    if (!members.includes(store.currentUser.uid)) {
      if (members.length >= 20) {
        showErrorBox("lobby-error", t("err.roomFull", { code }));
        openLobby();
        return;
      }
      await updateDoc(ref, {
        memberUids: arrayUnion(store.currentUser.uid),
        updatedAt: serverTimestamp(),
      });
      await sendSystemMessage(code, `${displayName()} joined from desktop web`);
    }
    await upsertUserProfile(code);
    enterRoom(code);
  } catch (err) {
    showErrorBox("lobby-error", err.message || `Failed to join room ${code}.`);
    openLobby();
  }
}

export function enterRoom(roomCode) {
  const { collection, doc, limitToLast, onSnapshot, orderBy, query, serverTimestamp, setDoc } = store.fsApi;
  cleanupLobby();
  teardownRoomListeners();
  store.activeRoomCode = roomCode;
  store.activeRoom = null;
  store.currentMessages = [];
  store.lastAppliedSeq = -1;
  store.loadedMediaKey = "";
  store.localPosMs = 0;
  store.localDurMs = 0;
  store.localDriftMs = 0;
  store.localBuffering = false;
  store.isNudgingRate = false;
  store.syncStatus = "STANDBY";
  store.syncDiagnostics.reset();
  store.fsChatVisible = true;
  store.fsHistoryMode = false;
  store.fsComposerOpen = false;
  store.fsHoveringChrome = false;
  store.fsSeenTimes.clear();

  $("messages-list")?.replaceChildren();
  $("fs-messages-list")?.replaceChildren();
  $("stage-pane")?.classList.remove("fs-chat-hidden", "fs-history-mode", "fs-hud-idle", "fs-composer-open");
  $("fs-quick-bar")?.classList.add("hidden");
  $("fs-chat-head")?.classList.add("hidden");
  if ($("fs-history-toggle-btn")) {
    $("fs-history-toggle-btn").textContent = "Live";
    $("fs-history-toggle-btn").classList.remove("active");
  }

  history.replaceState(null, "", `?room=${roomCode}`);
  if ($("room-subtitle")) $("room-subtitle").textContent = roomCode;
  showView("room");
  renderRoomLibrary();

  setDoc(doc(store.db, "rooms", roomCode, "participants", store.currentUser.uid), {
    userId: store.currentUser.uid,
    displayName: displayName(),
    photoUrl: photoUrl(),
    inVoice: false,
    micMuted: false,
    deafened: false,
    speaking: false,
    lastSeenAt: serverTimestamp(),
  }).catch((err) => console.warn("Room presence update:", err));

  initVoiceForRoom(roomCode);

  store.roomUnsubs.push(
    onSnapshot(
      collection(store.db, "rooms", roomCode, "participants"),
      (snap) => {
        store.currentParticipants = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
        store.voiceManager?.onParticipantsUpdated(store.currentParticipants);
        renderVoicePeers();
      },
      (err) => console.warn("Participants listener error:", err)
    )
  );

  store.roomUnsubs.push(
    onSnapshot(
      doc(store.db, "rooms", roomCode),
      (snap) => {
        if (!snap.exists()) {
          showToast(t("toast.roomMissing"));
          exitRoom().then(openLobby);
          return;
        }
        store.activeRoom = { roomCode: snap.id, ...snap.data() };
        recordServerAckIfSelfWrite(snap, store.activeRoom);
        if ($("room-title")) $("room-title").textContent = store.activeRoom.title || "Syncora Room";
        if ($("fs-room-title")) $("fs-room-title").textContent = store.activeRoom.title || "Syncora Room";
        if ($("media-title-readout")) $("media-title-readout").textContent = store.activeRoom.mediaTitle || t("room.awaiting");
        if ($("rate-select")) $("rate-select").value = String(store.activeRoom.playbackRate || 1);
        handleRoomStateUpdate(store.activeRoom);
      },
      (err) => showToast(err?.message || "Unable to sync room state.")
    )
  );

  const msgQ = query(
    collection(store.db, "rooms", roomCode, "messages"),
    orderBy("createdAt", "asc"),
    limitToLast(150)
  );
  store.roomUnsubs.push(
    onSnapshot(
      msgQ,
      (snap) => {
        store.currentMessages = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
        renderMessages(store.currentMessages);
        renderFullscreenMessages(store.currentMessages);
      },
      (err) => showToast(err?.message || "Unable to load chat messages.")
    )
  );

  const queueQ = query(collection(store.db, "rooms", roomCode, "queue"), orderBy("createdAt", "asc"));
  store.roomUnsubs.push(
    onSnapshot(
      queueQ,
      (snap) => {
        const items = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
        if ($("queue-tab-btn")) {
          $("queue-tab-btn").textContent = items.length > 0
            ? t("room.tab.queueCount", { n: items.length })
            : t("room.tab.queue");
        }
        renderQueue(items);
      },
      (err) => console.warn("Queue listener error:", err)
    )
  );

  startTelemetryLoop();
}

function teardownRoomListeners() {
  for (const fn of store.roomUnsubs) fn();
  store.roomUnsubs = [];
  if (store.telemetryTimer) {
    clearInterval(store.telemetryTimer);
    store.telemetryTimer = null;
  }
  if (store.fsFadeTickTimer) {
    clearInterval(store.fsFadeTickTimer);
    store.fsFadeTickTimer = null;
  }
  clearTimeout(store.fsHudTimer);
  cancelVoiceNoteRecording();
  stopVoiceNotePlayback();
  if (store.voiceManager) {
    store.voiceManager.destroy();
    store.voiceManager = null;
  }
  store.isRemoteVoiceSpeaking = false;
  store.currentParticipants = [];
  store.voiceUiState = {
    connected: false,
    connecting: false,
    micMuted: false,
    deafened: false,
    localSpeaking: false,
    localLevel: 0,
    remoteSpeaking: false,
    remoteSpeakingUids: new Set(),
    connectedPeerUids: new Set(),
    audioBlocked: false,
    statusText: "Standby",
    errorMessage: "",
  };
  renderVoiceUi();
  renderVoicePeers();
}

export async function exitRoom() {
  if (store.isFullscreenActive) {
    await exitFullscreenMode();
  }
  teardownRoomListeners();
  clearVoiceBlobCache();
  destroyPlayers();
  store.activeRoomCode = null;
  store.activeRoom = null;
  history.replaceState(null, "", location.pathname);
}

export function initLobbyAndRoomBindings() {
  initSectionReveals();
  renderAuthTutorial();
  renderPresets();
  window.addEventListener("syncora:langchange", () => {
    renderAuthTutorial();
    if (!$("lobby-view")?.classList.contains("hidden")) {
      renderRoomsGrid(cachedRooms);
    }
  });

  $("tut-prev-btn")?.addEventListener("click", () => {
    if (authTutStep > 0) {
      authTutStep -= 1;
      renderAuthTutorial();
    }
  });
  $("tut-skip-btn")?.addEventListener("click", () => {
    authTutStep = getTutorialSteps().length - 1;
    renderAuthTutorial();
  });
  $("tut-next-btn")?.addEventListener("click", () => {
    if (authTutStep < getTutorialSteps().length - 1) {
      authTutStep += 1;
      renderAuthTutorial();
    } else {
      $("google-signin-btn")?.click();
    }
  });
  document.querySelectorAll(".tut-dot").forEach((dot) => {
    dot.addEventListener("click", () => {
      authTutStep = Number(dot.dataset.tutStep) || 0;
      renderAuthTutorial();
    });
  });

  document.querySelectorAll(".lobby-tab").forEach((btn) => {
    btn.addEventListener("click", () => {
      store.lobbyTab = btn.dataset.lobbyTab;
      document.querySelectorAll(".lobby-tab").forEach((b) => {
        b.classList.toggle("active", b === btn);
        b.setAttribute("aria-selected", String(b === btn));
        b.tabIndex = b === btn ? 0 : -1;
      });
      $("lobby-labs-pane")?.classList.toggle("hidden", store.lobbyTab !== "labs");
      $("lobby-library-pane")?.classList.toggle("hidden", store.lobbyTab !== "library");
      $("lobby-friends-pane")?.classList.toggle("hidden", store.lobbyTab !== "friends");
      $("lobby-history-pane")?.classList.toggle("hidden", store.lobbyTab !== "history");
      $("open-add-library-btn")?.classList.toggle("hidden", store.lobbyTab !== "library");
      if (store.lobbyTab === "friends") renderFriendsList();
      syncFriendPresence();
      if (store.lobbyTab === "history") renderHistoryList();
    });
  });

  document.querySelector(".nav-seg")?.addEventListener("keydown", (event) => {
    const tabs = [...document.querySelectorAll(".lobby-tab")];
    const index = tabs.indexOf(document.activeElement);
    if (index < 0 || !["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) return;
    event.preventDefault();
    const next = event.key === "Home" ? 0 : event.key === "End" ? tabs.length - 1
      : (index + (event.key === "ArrowRight" ? 1 : -1) + tabs.length) % tabs.length;
    tabs[next].focus();
    tabs[next].click();
  });

  $("join-code-input")?.addEventListener("paste", (event) => {
    const code = parseRoomInvite(event.clipboardData?.getData("text"));
    if (!code) return;
    event.preventDefault();
    $("join-code-input").value = code;
    $("join-code-input").dispatchEvent(new Event("input", { bubbles: true }));
  });
  $("join-code-input")?.addEventListener("input", (e) => {
    e.target.value = normalizeCode(e.target.value);
  });
  $("join-code-input")?.addEventListener("keydown", (e) => {
    if (e.key === "Enter") {
      e.preventDefault();
      $("join-room-btn")?.click();
    }
  });
  $("join-room-btn")?.addEventListener("click", () => {
    const code = normalizeCode($("join-code-input")?.value);
    if (code.length !== 6) {
      showErrorBox("lobby-error", t("err.codeLen"));
      return;
    }
    joinAndOpenRoom(code);
  });

  $("open-create-btn")?.addEventListener("click", () => {
    showErrorBox("create-error", "");
    if ($("create-title-input")) $("create-title-input").value = "";
    if ($("create-url-input")) $("create-url-input").value = "";
    if ($("create-poster-input")) $("create-poster-input").value = "";
    $("create-modal")?.classList.remove("hidden");
  });
  $("create-cancel-btn")?.addEventListener("click", () => $("create-modal")?.classList.add("hidden"));
  $("create-confirm-btn")?.addEventListener("click", async () => {
    if (!store.currentUser) return;
    const { doc, serverTimestamp, setDoc } = store.fsApi;
    showErrorBox("create-error", "");
    try {
      const title = ($("create-title-input")?.value.trim() || "Watch Room").slice(0, 80);
      const rawUrl = ($("create-url-input")?.value || "").trim();
      const rawPoster = ($("create-poster-input")?.value || "").trim();
      const parsed = rawUrl ? parseMediaUrl(rawUrl) : null;
      const posterUrl = safeHttpUrl(rawPoster) || (parsed?.youtubeId ? `https://img.youtube.com/vi/${parsed.youtubeId}/hqdefault.jpg` : "");
      const code = await allocateRoomCode();

      await setDoc(doc(store.db, "rooms", code), {
        hostUid: store.currentUser.uid,
        title,
        memberUids: [store.currentUser.uid],
        mediaUrl: parsed ? parsed.normalizedUrl : "",
        mediaTitle: parsed ? parsed.suggestedTitle : "",
        mediaType: parsed ? parsed.type : "NONE",
        youtubeId: parsed ? parsed.youtubeId : "",
        posterUrl: posterUrl.slice(0, 1000),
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
      if (parsed) await sendSystemMessage(code, `Loaded ${parsed.suggestedTitle}`);
      await upsertUserProfile(code);
      $("create-modal")?.classList.add("hidden");
      enterRoom(code);
    } catch (err) {
      showErrorBox("create-error", err.message || "Unable to create watch room.");
    }
  });

  $("room-back-btn")?.addEventListener("click", async () => {
    await exitRoom();
    openLobby();
  });
  $("copy-code-btn")?.addEventListener("click", async () => {
    if (!store.activeRoomCode) return;
    try {
      await navigator.clipboard.writeText(store.activeRoomCode);
      showToast(t("toast.copiedCode", { code: store.activeRoomCode }));
    } catch {
      showToast(`Room code: ${store.activeRoomCode}`);
    }
  });
  $("copy-link-btn")?.addEventListener("click", async () => {
    if (!store.activeRoomCode) return;
    const invite = `${location.origin}${location.pathname}?room=${store.activeRoomCode}`;
    try {
      await navigator.clipboard.writeText(invite);
      showToast(t("toast.copiedInvite"));
    } catch {
      showToast(t("toast.copyFail"));
    }
  });

  document.querySelectorAll(".tab-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      const target = btn.dataset.tab;
      document.querySelectorAll(".tab-btn").forEach((b) => b.classList.toggle("active", b === btn));
      $("tab-chat")?.classList.toggle("hidden", target !== "chat");
      $("tab-voice")?.classList.toggle("hidden", target !== "voice");
      $("tab-queue")?.classList.toggle("hidden", target !== "queue");
      $("tab-library")?.classList.toggle("hidden", target !== "library");
    });
  });

  const openLoadModal = () => {
    showErrorBox("load-error", "");
    if ($("load-url-input")) $("load-url-input").value = "";
    if ($("load-title-input")) $("load-title-input").value = "";
    if ($("load-poster-input")) $("load-poster-input").value = "";
    $("load-modal")?.classList.remove("hidden");
  };
  $("open-load-btn")?.addEventListener("click", openLoadModal);
  $("empty-load-btn")?.addEventListener("click", openLoadModal);
  $("queue-open-load-btn")?.addEventListener("click", openLoadModal);
  $("load-close-btn")?.addEventListener("click", () => $("load-modal")?.classList.add("hidden"));

  $("load-now-btn")?.addEventListener("click", async () => {
    try {
      await loadMediaLink(
        $("load-url-input")?.value,
        $("load-title-input")?.value,
        $("load-poster-input")?.value
      );
      $("load-modal")?.classList.add("hidden");
    } catch (err) {
      showErrorBox("load-error", err.message);
    }
  });
  $("load-queue-btn")?.addEventListener("click", async () => {
    try {
      await enqueueMediaLink(
        $("load-url-input")?.value,
        $("load-title-input")?.value,
        $("load-poster-input")?.value
      );
      $("load-modal")?.classList.add("hidden");
    } catch (err) {
      showErrorBox("load-error", err.message);
    }
  });
}
