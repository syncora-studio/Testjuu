import { loadFirebaseServices, isMobileOrEmbeddedBrowser, isPopupFallbackError } from "./firebase-bridge.js";
import { store, registerActions, displayName, photoUrl } from "./state.js";
import { $, normalizeCode, showToast, showErrorBox } from "./dom.js";
import { initShieldBindings } from "./media-shield.js";
import { initVersionFeed, pollVersionFeed } from "./version-feed.js";
import { initWebSettings } from "./settings-ui.js";
import { t } from "./i18n.js";
import {
  initFriendsProfileBindings,
  upsertUserProfile,
  publishPresence,
  stopPresence,
  cleanupFriends,
  startFriendsListener,
  cleanupHistory,
  startHistoryListener,
  recordWatchHistory,
} from "./friends-profile.js";
import {
  initLibraryBindings,
  captureInitialImportHash,
  handleSyncoraImportHash,
  cleanupLibrary,
  startLibraryListener,
  loadMediaLink,
} from "./library.js";
import {
  initSyncEngineBindings,
  togglePlayPause,
  seekRelative,
  toggleMediaMute,
  jumpToTimestamp,
  recomputeAudioDucking,
  manualResync,
} from "./sync-engine.js";
import {
  initChatAndFullscreenBindings,
  bumpFsHudActivity,
  updateFsDockHeight,
  renderMoments,
} from "./chat.js";
import { initVoiceUiBindings } from "./voice-room-ui.js";
import {
  initLobbyAndRoomBindings,
  showView,
  cleanupLobby,
  openLobby,
  openTvPairApproveModal,
  allocateRoomCode,
  joinAndOpenRoom,
  enterRoom,
  exitRoom,
} from "./lobby.js";

let authObserverAttached = false;
let isAuthenticating = false;

captureInitialImportHash();

registerActions({
  openLobby,
  enterRoom,
  joinAndOpenRoom,
  allocateRoomCode,
  upsertUserProfile,
  recordWatchHistory,
  loadMediaLink,
  togglePlayPause,
  seekRelative,
  toggleMediaMute,
  jumpToTimestamp,
  recomputeAudioDucking,
  bumpFsHudActivity,
  updateFsDockHeight,
  renderMoments,
  openTvPairApproveModal,
});

function updateNetworkBanner(offline, customMessage = "") {
  const banner = $("network-banner");
  const text = $("network-banner-text");
  if (!banner) return;
  if (!offline) {
    banner.classList.add("hidden");
    return;
  }
  if (text) {
    text.textContent = customMessage || "Connection interrupted — offline mode";
  }
  banner.classList.remove("hidden");
}

function setAuthButtonsBusy(busy) {
  const btns = [$("google-signin-btn"), $("nav-signin-btn"), $("download-signin-btn")];
  for (const b of btns) {
    if (!b) continue;
    b.disabled = busy;
    b.setAttribute("aria-busy", busy ? "true" : "false");
  }
}

async function handleAuthUserChanged(user) {
  if (!user) {
    publishPresence("offline");
    stopPresence();
  }
  store.currentUser = user;
  const navBtn = $("nav-signin-btn");
  if (navBtn) navBtn.textContent = user ? t("nav.openApp") : t("nav.signin");
  const heroBtn = $("google-signin-btn");
  if (heroBtn) {
    const label = user ? t("hero.openRooms") : t("hero.getStarted");
    const span = heroBtn.querySelector("span");
    if (heroBtn.childNodes.length && heroBtn.firstChild?.nodeType === Node.TEXT_NODE) {
      heroBtn.firstChild.textContent = `${label} `;
    } else if (span && !heroBtn.textContent.includes(label)) {
      span.textContent = label;
    }
  }
  if (!user) {
    cleanupLobby();
    cleanupLibrary();
    cleanupFriends();
    cleanupHistory();
    store.userProfile = null;
    await exitRoom();
    showView("auth");
    return;
  }

  if ($("lobby-user-name")) $("lobby-user-name").textContent = displayName();
  const p = photoUrl();
  if (p) {
    if ($("lobby-avatar")) {
      $("lobby-avatar").src = p;
      $("lobby-avatar").classList.remove("hidden");
    }
    $("lobby-avatar-fallback")?.classList.add("hidden");
  } else {
    $("lobby-avatar")?.classList.add("hidden");
    if ($("lobby-avatar-fallback")) {
      $("lobby-avatar-fallback").textContent = displayName().charAt(0).toUpperCase();
      $("lobby-avatar-fallback").classList.remove("hidden");
    }
  }

  await upsertUserProfile();
  startLibraryListener();
  startFriendsListener();
  startHistoryListener();
  if (await handleSyncoraImportHash()) return;

  const params = new URLSearchParams(location.search);
  const tvPairRaw = String(params.get("tv_pair") || "").toUpperCase().replace(/[^A-Z0-9]/g, "");
  if (tvPairRaw.length === 8) {
    openLobby();
    await openTvPairApproveModal(tvPairRaw);
    return;
  }

  const urlRoom = normalizeCode(params.get("room"));
  if (urlRoom.length === 6) {
    await joinAndOpenRoom(urlRoom);
  } else {
    openLobby();
  }
}

async function initBackend({ retry = false } = {}) {
  if (store.backendReady) return true;
  if (store.backendBootPromise && !retry) return store.backendBootPromise;

  store.backendBootPromise = (async () => {
    try {
      const services = await loadFirebaseServices();
      store.app = services.app;
      store.auth = services.auth;
      store.db = services.db;
      store.authApi = services.authApi;
      store.fsApi = services.fsApi;

      store.backendReady = true;
      store.backendBootError = "";
      if (navigator.onLine !== false) {
        updateNetworkBanner(false);
      }

      try {
        await store.authApi.getRedirectResult(store.auth);
        try { sessionStorage.removeItem("ps_auth_redirect_pending"); } catch {}
      } catch (redirectErr) {
        try { sessionStorage.removeItem("ps_auth_redirect_pending"); } catch {}
        showErrorBox("auth-error", redirectErr?.message || "Google Sign-In redirect failed.");
      }

      if (!authObserverAttached) {
        authObserverAttached = true;
        store.authApi.onAuthStateChanged(store.auth, handleAuthUserChanged);
      }
      return true;
    } catch (err) {
      store.backendReady = false;
      store.backendBootError = err?.message || "Unable to connect to Syncora services.";
      updateNetworkBanner(true, navigator.onLine === false ? "Connection interrupted — offline mode" : store.backendBootError);
      return false;
    } finally {
      store.backendBootPromise = null;
    }
  })();

  return store.backendBootPromise;
}

async function handleStartAuthOrLobby() {
  showErrorBox("auth-error", "");
  if (store.currentUser) {
    openLobby();
    return;
  }
  if (isAuthenticating) return;
  if (navigator.onLine === false) {
    updateNetworkBanner(true, "You are offline. Reconnect to sign in.");
    showErrorBox("auth-error", "No internet connection. Reconnect and tap Retry.");
    return;
  }

  isAuthenticating = true;
  setAuthButtonsBusy(true);
  try {
    const ready = await initBackend({ retry: true });
    const { GoogleAuthProvider, signInWithPopup, signInWithRedirect } = store.authApi;
    if (!ready || !store.auth || !GoogleAuthProvider) {
      showErrorBox("auth-error", store.backendBootError || "Could not load sign-in service. Check your connection and retry.");
      return;
    }

    const provider = new GoogleAuthProvider();
    provider.setCustomParameters({ prompt: "select_account" });
    const browserEnv = isMobileOrEmbeddedBrowser();

    if (browserEnv.preferRedirect) {
      try { sessionStorage.setItem("ps_auth_redirect_pending", "1"); } catch {}
      await signInWithRedirect(store.auth, provider);
      return;
    }

    try {
      await signInWithPopup(store.auth, provider);
    } catch (popupErr) {
      const code = String(popupErr?.code || "").toLowerCase();
      if (isPopupFallbackError(popupErr) || (browserEnv.isMobile && code === "auth/popup-closed-by-user")) {
        try { sessionStorage.setItem("ps_auth_redirect_pending", "1"); } catch {}
        await signInWithRedirect(store.auth, provider);
        return;
      }
      if (code === "auth/popup-closed-by-user") {
        showToast("Sign-in cancelled");
        return;
      }
      throw popupErr;
    }
  } catch (err) {
    showErrorBox("auth-error", err?.message || "Google Sign-In failed.");
  } finally {
    isAuthenticating = false;
    setAuthButtonsBusy(false);
  }
}

initShieldBindings();
initLobbyAndRoomBindings();
initFriendsProfileBindings();
initLibraryBindings();
initSyncEngineBindings();
initChatAndFullscreenBindings();
initVoiceUiBindings();
initVersionFeed();
initWebSettings();

$("google-signin-btn")?.addEventListener("click", handleStartAuthOrLobby);
$("nav-signin-btn")?.addEventListener("click", handleStartAuthOrLobby);
$("download-signin-btn")?.addEventListener("click", handleStartAuthOrLobby);
$("brand-overview-btn")?.addEventListener("click", () => {
  showView("auth");
  window.scrollTo({ top: 0, behavior: "smooth" });
});

$("signout-btn")?.addEventListener("click", async () => {
  await exitRoom();
  cleanupLibrary();
  cleanupFriends();
  cleanupHistory();
  cleanupLobby();
  store.userProfile = null;
  if (store.auth && store.authApi.signOut) {
    await store.authApi.signOut(store.auth);
  }
});

$("network-retry-btn")?.addEventListener("click", async () => {
  const btn = $("network-retry-btn");
  if (btn) btn.disabled = true;
  try {
    const ok = await initBackend({ retry: true });
    await pollVersionFeed(false);
    if (ok && navigator.onLine !== false) {
      updateNetworkBanner(false);
      if (store.activeRoomCode && store.activeRoom) manualResync();
      showToast("Reconnected");
    } else if (navigator.onLine === false) {
      updateNetworkBanner(true, "Still offline — check internet connection");
    }
  } finally {
    if (btn) btn.disabled = false;
  }
});

window.addEventListener("offline", () => {
  updateNetworkBanner(true, "Connection interrupted — offline mode");
});
window.addEventListener("online", () => {
  updateNetworkBanner(false);
  initBackend({ retry: true }).then((ok) => {
    if (ok && store.activeRoomCode && store.activeRoom) manualResync();
  });
  pollVersionFeed(false);
});

if (navigator.onLine === false) {
  updateNetworkBanner(true, "Offline mode — cached overview loaded");
}
initBackend();
