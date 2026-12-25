import { store, actions } from "./state.js";
import { $, el, SVG_ICONS, setBtnSvg, setSliderPct, safeHttpUrl, formatTimecode, formatDrift, formatShortSec, showToast } from "./dom.js";
import { t } from "./i18n.js";
import { computeExpectedPositionMs, evaluateSyncTick, clampPlaybackRate } from "./sync-core.js";
import { isEmbedFrameUrl } from "./video-explorer.js";

let ytOverlayHideTimer = null;
let ytCleanCropEnabled = false;
let nativeFitCoverEnabled = false;
let ytDesiredQuality = "default";
let lastSyncWriteAtMs = 0;
let lastSyncWritePlaying = null;
let lastSyncWriteRate = 1.0;
let lastSyncWritePosMs = -1;
let lastPhaseWaveMs = 0;
let nativeIsBuffering = false;

export function expectedRoomPositionMs(room) {
  if (!room) return 0;
  const anchorMs = room.stateUpdatedAt?.toMillis ? room.stateUpdatedAt.toMillis() : 0;
  return computeExpectedPositionMs({
    playing: Boolean(room.playing),
    positionMs: Number(room.positionMs) || 0,
    playbackRate: Number(room.playbackRate) || 1.0,
    anchorServerMs: anchorMs,
    nowLocalMs: Date.now(),
    serverClockOffsetMs: store.serverClockOffsetMs,
  });
}

export function recordServerAckIfSelfWrite(snap, room) {
  if (snap.metadata?.hasPendingWrites || !room || room.stateUpdatedBy !== store.currentUser?.uid) return;
  const serverMs = room.stateUpdatedAt?.toMillis?.();
  if (!serverMs || !store.pendingWriteMidpointMs) return;
  const sampleRtt = Math.max(0, store.pendingWriteRttMs || 0);
  const delta = serverMs - store.pendingWriteMidpointMs;
  store.pendingWriteMidpointMs = null;
  store.pendingWriteRttMs = 0;
  if (Math.abs(delta) < 600000) {
    if (sampleRtt <= store.bestRttMs * 1.15 || !Number.isFinite(store.bestRttMs)) {
      store.bestRttMs = Math.min(store.bestRttMs, sampleRtt > 0 ? sampleRtt : store.bestRttMs);
      store.serverClockOffsetMs = delta;
    } else {
      store.serverClockOffsetMs = Math.round(store.serverClockOffsetMs * 0.85 + delta * 0.15);
    }
  }
}

export function destroyPlayers() {
  store.loadedMediaKey = "";
  nativeIsBuffering = false;
  store.localBuffering = false;
  if (store.hlsInstance) {
    store.hlsInstance.destroy();
    store.hlsInstance = null;
  }
  const vid = $("native-video");
  if (vid) {
    vid.pause();
    vid.removeAttribute("src");
    vid.load();
    vid.classList.add("hidden");
  }
  if (store.ytPlayer) {
    try {
      store.ytPlayer.destroy();
    } catch {}
    store.ytPlayer = null;
  }
  $("yt-player-host")?.replaceChildren();
  $("yt-player-host")?.classList.add("hidden");
  $("embed-player-host")?.replaceChildren();
  $("embed-player-host")?.classList.add("hidden");
  $("stage-hit-layer")?.classList.add("hidden");
  $("stage-pause-overlay")?.classList.add("hidden");
  $("stage-pane")?.classList.remove("is-yt-paused");
  $("quality-select")?.classList.add("hidden");
  clearTimeout(ytOverlayHideTimer);
  $("empty-stage")?.classList.remove("hidden");
}

export function updatePauseOverlayUi(show, titleOverride) {
  const overlay = $("stage-pause-overlay");
  const pane = $("stage-pane");
  if (!overlay || !pane) return;
  if (show) {
    clearTimeout(ytOverlayHideTimer);
    pane.classList.add("is-yt-paused");
    overlay.classList.remove("hidden");
    const titleEl = $("stage-pause-title");
    const subEl = $("stage-pause-sub");
    if (titleEl) titleEl.textContent = titleOverride || store.activeRoom?.mediaTitle || t("room.paused");
    if (subEl) subEl.textContent = t("room.clickResume");
  } else {
    overlay.classList.add("hidden");
    clearTimeout(ytOverlayHideTimer);
    ytOverlayHideTimer = setTimeout(() => {
      if (store.localPlaying) pane.classList.remove("is-yt-paused");
    }, 260);
  }
}

function applyPreferredYtQuality() {
  if (!store.ytPlayer) return;
  try {
    if (ytDesiredQuality === "default") {
      store.ytPlayer.setPlaybackQualityRange?.("default");
    } else {
      store.ytPlayer.setPlaybackQualityRange?.(ytDesiredQuality);
      store.ytPlayer.setPlaybackQuality?.(ytDesiredQuality);
    }
  } catch {}
}

function applyFitModeUi() {
  const pane = $("stage-pane");
  const vid = $("native-video");
  const btn = $("fit-mode-btn");
  const isYt = store.activeRoom?.mediaType === "YOUTUBE";
  pane?.classList.toggle("is-yt-clean-crop", Boolean(isYt && ytCleanCropEnabled));
  vid?.classList.toggle("video-fit-cover", Boolean(!isYt && nativeFitCoverEnabled));
  if (btn) {
    const active = isYt ? ytCleanCropEnabled : nativeFitCoverEnabled;
    btn.textContent = active ? t("room.crop") : t("room.fit");
    btn.classList.toggle("active-accent", active);
  }
}

export function ensureMediaLoaded(room) {
  const type = room.mediaType || "NONE";
  if (type === "NONE") {
    destroyPlayers();
    return;
  }

  const key = type === "YOUTUBE" ? `YT:${room.youtubeId}` : `${type}:${room.mediaUrl}`;
  if (key === store.loadedMediaKey) return;
  store.loadedMediaKey = key;
  nativeIsBuffering = false;
  $("empty-stage")?.classList.add("hidden");
  $("stage-hit-layer")?.classList.remove("hidden");

  if (type === "YOUTUBE" && room.youtubeId) {
    if (store.hlsInstance) {
      store.hlsInstance.destroy();
      store.hlsInstance = null;
    }
    const vid = $("native-video");
    if (vid) {
      vid.pause();
      vid.classList.add("hidden");
    }
    $("embed-player-host")?.replaceChildren();
    $("embed-player-host")?.classList.add("hidden");
    const host = $("yt-player-host");
    host?.classList.remove("hidden");
    $("quality-select")?.classList.remove("hidden");
    applyFitModeUi();
    updatePauseOverlayUi(true, room.mediaTitle || "Ready to play");
    host?.replaceChildren();
    const mount = el("div");
    mount.id = "yt-inner-frame";
    host?.appendChild(mount);

    if (store.ytApiReady && window.YT?.Player) {
      store.suppressEventsUntilMs = Date.now() + 2000;
      store.ytPlayer = new window.YT.Player("yt-inner-frame", {
        host: "https://www.youtube-nocookie.com",
        videoId: room.youtubeId,
        playerVars: {
          autoplay: 0, controls: 0, playsinline: 1, rel: 0,
          modestbranding: 1, fs: 0, iv_load_policy: 3, disablekb: 1,
          cc_load_policy: 0, enablejsapi: 1, origin: location.origin,
        },
        events: {
          onReady: () => {
            applyMediaVolume();
            applyPreferredYtQuality();
            if (store.activeRoom) {
              applyTargetState(store.activeRoom);
              updatePauseOverlayUi(!store.activeRoom.playing, store.activeRoom.mediaTitle);
            }
          },
          onStateChange: (ev) => {
            if (ev.data === 1) {
              applyPreferredYtQuality();
              updatePauseOverlayUi(false);
            } else if (ev.data === 0 || ev.data === 2 || ev.data === 5 || ev.data === -1) {
              updatePauseOverlayUi(true, store.activeRoom?.mediaTitle);
            }
            if (Date.now() < store.suppressEventsUntilMs || !store.activeRoom || !store.syncLockEnabled) return;
            if (ev.data === 1 || ev.data === 2) {
              const playing = ev.data === 1;
              const posMs = Math.round((store.ytPlayer?.getCurrentTime?.() || 0) * 1000);
              const rate = Number(store.activeRoom.playbackRate) || 1.0;
              pushPlaybackState(playing, posMs, rate);
            }
          },
          onError: (ev) => {
            const messages = {
              2: "Invalid YouTube video ID.",
              5: "HTML5 playback error for this video.",
              100: "YouTube video not found or private.",
              101: "Video owner disabled embedded playback.",
              150: "Video owner disabled embedded playback.",
            };
            showToast(messages[ev?.data] || `YouTube playback error (${ev?.data}).`);
          },
        },
      });
    } else {
      store.loadedMediaKey = "";
    }
  } else if (room.mediaUrl) {
    if (store.ytPlayer) {
      try {
        store.ytPlayer.destroy();
      } catch {}
      store.ytPlayer = null;
    }
    $("yt-player-host")?.classList.add("hidden");
    $("stage-pause-overlay")?.classList.add("hidden");
    $("stage-pane")?.classList.remove("is-yt-paused", "is-yt-clean-crop");
    $("quality-select")?.classList.add("hidden");
    applyFitModeUi();

    const safeUrl = safeHttpUrl(room.mediaUrl);
    if (!safeUrl) {
      store.loadedMediaKey = "";
      showToast("Unsupported or invalid media URL.");
      return;
    }

    if (type === "DIRECT" && isEmbedFrameUrl(safeUrl)) {
      if (store.hlsInstance) {
        store.hlsInstance.destroy();
        store.hlsInstance = null;
      }
      const vid = $("native-video");
      if (vid) {
        vid.pause();
        vid.removeAttribute("src");
        vid.classList.add("hidden");
      }
      $("stage-hit-layer")?.classList.add("hidden");
      $("stage-pause-overlay")?.classList.add("hidden");
      const embedHost = $("embed-player-host");
      if (embedHost) {
        embedHost.classList.remove("hidden");
        embedHost.replaceChildren();
        const frame = document.createElement("iframe");
        frame.src = safeUrl;
        frame.setAttribute("allowfullscreen", "");
        frame.setAttribute("allow", "autoplay; fullscreen; picture-in-picture; encrypted-media");
        frame.setAttribute("referrerpolicy", "no-referrer");
        frame.setAttribute("title", room.mediaTitle || "Embedded Video");
        embedHost.appendChild(frame);
      }
      return;
    }

    $("embed-player-host")?.replaceChildren();
    $("embed-player-host")?.classList.add("hidden");

    const vid = $("native-video");
    if (!vid) return;
    vid.classList.remove("hidden");
    if (store.hlsInstance) {
      store.hlsInstance.destroy();
      store.hlsInstance = null;
    }
    store.suppressEventsUntilMs = Date.now() + 1800;

    if (type === "HLS" && window.Hls?.isSupported()) {
      store.hlsInstance = new window.Hls();
      store.hlsInstance.on(window.Hls.Events.ERROR, (_event, data) => {
        if (!data?.fatal) return;
        if (data.type === window.Hls.ErrorTypes.NETWORK_ERROR) {
          showToast("HLS network error (CORS, offline, or expired link). Retrying...");
          try { store.hlsInstance.startLoad(); } catch {}
        } else if (data.type === window.Hls.ErrorTypes.MEDIA_ERROR) {
          showToast("HLS media decoding error. Recovering...");
          try { store.hlsInstance.recoverMediaError(); } catch {}
        } else {
          showToast("Unable to play this HLS stream.");
          store.hlsInstance.destroy();
          store.hlsInstance = null;
        }
      });
      store.hlsInstance.loadSource(safeUrl);
      store.hlsInstance.attachMedia(vid);
    } else {
      vid.src = safeUrl;
    }
    vid.onloadedmetadata = () => {
      nativeIsBuffering = false;
      applyMediaVolume();
      if (store.activeRoom) applyTargetState(store.activeRoom);
    };
  }
}

export function setLocalPlaybackRate(rate) {
  if (store.activeRoom?.mediaType === "YOUTUBE" && store.ytPlayer?.setPlaybackRate) {
    try {
      store.ytPlayer.setPlaybackRate(rate);
    } catch {}
  } else {
    const vid = $("native-video");
    if (vid && !vid.classList.contains("hidden")) {
      vid.playbackRate = rate;
    }
  }
}

export function handleRoomStateUpdate(room) {
  ensureMediaLoaded(room);
  if (room.mediaType === "NONE") {
    store.syncStatus = "STANDBY";
    store.localDriftMs = 0;
    store.isNudgingRate = false;
    updateTelemetryUi();
    return;
  }
  actions.recordWatchHistory?.(room);
  if (!store.syncLockEnabled) {
    store.syncStatus = "DECOUPLED";
    store.isNudgingRate = false;
    updateTelemetryUi();
    return;
  }
  const seq = Number(room.syncSeq) || 0;
  const isInitial = store.lastAppliedSeq < 0;
  const fromPeer = room.stateUpdatedBy !== store.currentUser?.uid;
  if (isInitial || (seq > store.lastAppliedSeq && fromPeer)) {
    store.lastAppliedSeq = seq;
    applyTargetState(room);
  } else if (seq > store.lastAppliedSeq) {
    store.lastAppliedSeq = seq;
  }
}

export function applyTargetState(room, { countJump = false } = {}) {
  const targetMs = expectedRoomPositionMs(room);
  const targetSec = targetMs / 1000;
  const rate = clampPlaybackRate(room.playbackRate);
  store.suppressEventsUntilMs = Date.now() + 1800;
  store.isNudgingRate = false;
  store.syncStatus = "SYNCING";

  if (room.mediaType === "YOUTUBE" && store.ytPlayer?.seekTo) {
    store.ytPlayer.setPlaybackRate?.(rate);
    const cur = store.ytPlayer.getCurrentTime?.() || 0;
    if (Math.abs(cur - targetSec) > 0.65) {
      store.ytPlayer.seekTo(targetSec, true);
      if (countJump) store.syncDiagnostics.recordJump();
    }
    if (room.playing) store.ytPlayer.playVideo?.();
    else store.ytPlayer.pauseVideo?.();
  } else if (room.mediaType !== "NONE") {
    const vid = $("native-video");
    if (vid) {
      vid.playbackRate = rate;
      if (Math.abs((vid.currentTime || 0) - targetSec) > 0.65) {
        try {
          vid.currentTime = targetSec;
          if (countJump) store.syncDiagnostics.recordJump();
        } catch {}
      }
      if (room.playing) vid.play().catch(() => {});
      else vid.pause();
    }
  }
  updateTelemetryUi();
}

export async function pushPlaybackState(playing, positionMs, rate) {
  if (!store.activeRoomCode || !store.activeRoom || !store.currentUser) return;
  const { doc, serverTimestamp, updateDoc } = store.fsApi;
  const safePlaying = Boolean(playing);
  const safePos = Math.max(0, Math.min(86400000, Math.round(positionMs || 0)));
  const safeRate = clampPlaybackRate(rate);
  const nowMs = Date.now();
  const elapsed = nowMs - lastSyncWriteAtMs;
  const sameMode = lastSyncWritePlaying === safePlaying && Math.abs(lastSyncWriteRate - safeRate) < 0.01;
  const expectedPrev = safePlaying && lastSyncWritePosMs >= 0 ? lastSyncWritePosMs + elapsed * safeRate : lastSyncWritePosMs;
  const posDelta = expectedPrev >= 0 ? Math.abs(safePos - expectedPrev) : Infinity;
  if (sameMode && elapsed < 1200 && posDelta < 450) return;

  lastSyncWriteAtMs = nowMs;
  lastSyncWritePlaying = safePlaying;
  lastSyncWriteRate = safeRate;
  lastSyncWritePosMs = safePos;

  const prevSeq = store.lastAppliedSeq;
  const nextSeq = Math.floor(Number(store.activeRoom.syncSeq) || 0) + 1;
  store.lastAppliedSeq = nextSeq;
  const sendStartMs = Date.now();
  try {
    await updateDoc(doc(store.db, "rooms", store.activeRoomCode), {
      playing: safePlaying,
      positionMs: safePos,
      playbackRate: safeRate,
      syncSeq: Math.min(100000000, nextSeq),
      stateUpdatedBy: store.currentUser.uid,
      stateUpdatedAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    const ackMs = Date.now();
    store.pendingWriteRttMs = ackMs - sendStartMs;
    store.pendingWriteMidpointMs = Math.round((sendStartMs + ackMs) / 2);
  } catch (err) {
    if (store.lastAppliedSeq === nextSeq) store.lastAppliedSeq = prevSeq;
    console.warn("Playback sync write failed:", err);
  }
}

export function togglePlayPause() {
  if (!store.activeRoom || store.activeRoom.mediaType === "NONE") return;
  const targetPlaying = !store.localPlaying;
  store.suppressEventsUntilMs = Date.now() + 1200;
  if (store.activeRoom.mediaType === "YOUTUBE" && store.ytPlayer) {
    if (targetPlaying) store.ytPlayer.playVideo?.();
    else store.ytPlayer.pauseVideo?.();
  } else {
    const vid = $("native-video");
    if (vid) {
      if (targetPlaying) vid.play().catch(() => {});
      else vid.pause();
    }
  }
  store.localPlaying = targetPlaying;
  if (store.activeRoom.mediaType === "YOUTUBE") {
    updatePauseOverlayUi(!targetPlaying, store.activeRoom.mediaTitle);
  }
  if (store.syncLockEnabled) {
    pushPlaybackState(targetPlaying, store.localPosMs, Number(store.activeRoom.playbackRate) || 1.0);
  }
  updateTelemetryUi();
}

export function seekRelative(deltaMs) {
  if (!store.activeRoom || store.activeRoom.mediaType === "NONE") return;
  const maxPos = store.localDurMs > 0 ? store.localDurMs : 86400000;
  const targetMs = Math.max(0, Math.min(maxPos, store.localPosMs + deltaMs));
  seekToPositionMs(targetMs);
}

export function seekToPositionMs(targetMs) {
  if (!store.activeRoom || store.activeRoom.mediaType === "NONE") return;
  const maxPos = store.localDurMs > 0 ? store.localDurMs : 86400000;
  const clamped = Math.max(0, Math.min(maxPos, Math.round(targetMs)));
  store.suppressEventsUntilMs = Date.now() + 1200;
  if (store.activeRoom.mediaType === "YOUTUBE" && store.ytPlayer?.seekTo) {
    store.ytPlayer.seekTo(clamped / 1000, true);
  } else {
    const vid = $("native-video");
    if (vid) {
      try { vid.currentTime = clamped / 1000; } catch {}
    }
  }
  store.localPosMs = clamped;
  if (store.syncLockEnabled) {
    pushPlaybackState(store.localPlaying, clamped, Number(store.activeRoom.playbackRate) || 1.0);
  }
  updateTelemetryUi();
}

export function jumpToTimestamp(ms) {
  seekToPositionMs(Math.max(0, Number(ms) || 0));
}

function updateAudioDuckPill() {
  const ducking = store.audioDuckFactor < 0.99 && !store.mediaMuted && store.mediaVolume > 0;
  $("audio-duck-pill")?.classList.toggle("hidden", !ducking);
  $("fs-duck-pill")?.classList.toggle("hidden", !ducking);
}

export function recomputeAudioDucking() {
  let target = 1.0;
  if (store.isRecordingVoiceNote || Boolean(store.playingVoiceMsgId)) {
    target = 0.15;
  } else if (store.isRemoteVoiceSpeaking) {
    target = 0.28;
  }

  if (target < store.audioDuckFactor - 0.01) {
    clearTimeout(store.audioDuckRestoreTimer);
    store.audioDuckRestoreTimer = null;
    store.audioDuckFactor = target;
    applyMediaVolume();
    updateAudioDuckPill();
  } else if (target > store.audioDuckFactor + 0.01) {
    if (!store.audioDuckRestoreTimer) {
      store.audioDuckRestoreTimer = setTimeout(() => {
        store.audioDuckRestoreTimer = null;
        store.audioDuckFactor = target;
        applyMediaVolume();
        updateAudioDuckPill();
      }, 650);
    }
  } else {
    updateAudioDuckPill();
  }
}

export function applyMediaVolume() {
  const userVol = Math.max(0, Math.min(100, Math.round(store.mediaVolume)));
  const effectiveVol = store.mediaMuted || userVol === 0
    ? 0
    : Math.max(2, Math.min(100, Math.round(userVol * store.audioDuckFactor)));
  const iconSvg = store.mediaMuted || userVol === 0 ? SVG_ICONS.volMute : userVol < 50 ? SVG_ICONS.volLow : SVG_ICONS.volHigh;
  setBtnSvg($("mute-media-btn"), iconSvg);
  setBtnSvg($("fs-mute-btn"), iconSvg);
  const inlineVol = $("inline-vol-slider");
  const fsVol = $("fs-vol-slider");
  if (inlineVol) {
    inlineVol.value = String(store.mediaMuted ? 0 : userVol);
    setSliderPct(inlineVol);
  }
  if (fsVol) {
    fsVol.value = String(store.mediaMuted ? 0 : userVol);
    setSliderPct(fsVol);
  }

  const vid = $("native-video");
  if (vid) {
    vid.volume = effectiveVol / 100;
    vid.muted = store.mediaMuted || userVol === 0;
  }
  if (store.ytPlayer) {
    try {
      if (store.mediaMuted || userVol === 0) store.ytPlayer.mute?.();
      else {
        store.ytPlayer.unMute?.();
        store.ytPlayer.setVolume?.(effectiveVol);
      }
    } catch {}
  }
  updateAudioDuckPill();
}

export function manualResync() {
  if (!store.activeRoom || store.activeRoom.mediaType === "NONE") return;
  store.syncLockEnabled = true;
  if ($("synclock-btn")) {
    $("synclock-btn").textContent = t("room.auto");
    $("synclock-btn").classList.add("active-accent");
  }
  applyTargetState(store.activeRoom, { countJump: true });
  showToast(t("toast.synced"));
}

function renderDiagnosticsPanel() {
  const panel = $("sync-diag-panel");
  if (!panel || panel.classList.contains("hidden")) return;
  const mediaType = store.activeRoom?.mediaType || "NONE";
  const snap = store.syncDiagnostics.snapshot({
    driftMs: store.localDriftMs,
    status: store.syncStatus,
    clockOffsetMs: store.serverClockOffsetMs,
    effectiveRate: store.localRate,
    mediaType,
  });
  if ($("diag-drift-val")) $("diag-drift-val").textContent = formatDrift(snap.driftMs);
  if ($("diag-peak-val")) $("diag-peak-val").textContent = formatDrift(snap.maxAbsDriftMs);
  if ($("diag-jumps-val")) $("diag-jumps-val").textContent = String(snap.jumpCount);
  if ($("diag-nudges-val")) $("diag-nudges-val").textContent = String(snap.nudgeCount);
  if ($("diag-stalls-val")) {
    $("diag-stalls-val").textContent = `${snap.stallCount} (${formatShortSec(snap.totalStallMs)})`;
  }
  if ($("diag-clock-val")) {
    const sign = snap.clockOffsetMs > 0 ? "+" : "";
    $("diag-clock-val").textContent = `${sign}${snap.clockOffsetMs}ms · ${snap.effectiveRate.toFixed(2)}×`;
  }
  if ($("diag-mode-note")) {
    $("diag-mode-note").textContent = snap.softCorrectionSupported
      ? "Soft speed (0.97×/1.03×) + Seek"
      : "Hard Seek only (YouTube embeds snap playback rate)";
  }
}

export function startTelemetryLoop() {
  if (store.telemetryTimer) clearInterval(store.telemetryTimer);
  store.telemetryTimer = setInterval(() => {
    const room = store.activeRoom;
    const vid = $("native-video");
    let localReady = false;
    let localBuffering = false;

    if (!room || room.mediaType === "NONE") {
      store.syncStatus = "STANDBY";
      store.localDriftMs = 0;
      store.localBuffering = false;
      store.isNudgingRate = false;
      updateTelemetryUi();
      return;
    }

    if (room.mediaType === "YOUTUBE" && store.ytPlayer?.getCurrentTime) {
      const ytState = store.ytPlayer.getPlayerState?.();
      store.localPosMs = Math.round((store.ytPlayer.getCurrentTime() || 0) * 1000);
      store.localDurMs = Math.round((store.ytPlayer.getDuration() || 0) * 1000);
      store.localPlaying = ytState === 1;
      store.localRate = store.ytPlayer.getPlaybackRate?.() || 1;
      localBuffering = ytState === 3;
      localReady = typeof ytState === "number";
    } else if (vid && !vid.classList.contains("hidden")) {
      store.localPosMs = Math.round((vid.currentTime || 0) * 1000);
      store.localDurMs = Number.isFinite(vid.duration) ? Math.round(vid.duration * 1000) : 0;
      store.localPlaying = !vid.paused;
      store.localRate = vid.playbackRate || 1;
      localBuffering = nativeIsBuffering || (vid.readyState > 0 && vid.readyState < 3 && !vid.paused);
      localReady = vid.readyState >= 1;
    }

    store.localBuffering = localBuffering;
    const nowMs = Date.now();
    const expected = expectedRoomPositionMs(room);
    const decision = evaluateSyncTick({
      syncLockEnabled: store.syncLockEnabled,
      mediaType: room.mediaType || "NONE",
      roomPlaying: Boolean(room.playing),
      roomRate: Number(room.playbackRate) || 1.0,
      expectedPositionMs: expected,
      localPositionMs: store.localPosMs,
      localPlaying: store.localPlaying,
      localReady,
      localBuffering,
      currentlyNudging: store.isNudgingRate,
      nowMs,
      lastAutoCorrectAtMs: store.lastAutoCorrectMs,
    });

    store.localDriftMs = decision.driftMs;
    store.syncStatus = decision.status;
    store.isNudgingRate = decision.nextNudging;
    store.lastAutoCorrectMs = decision.nextLastAutoCorrectAtMs;

    store.syncDiagnostics.recordTelemetry({
      driftMs: decision.driftMs,
      buffering: localBuffering,
      expectingPlayback: Boolean(room.playing),
      nowMs,
    });

    if (decision.action === "PLAY_AT" || decision.action === "PAUSE_AT") {
      store.syncDiagnostics.recordAction(decision.action, nowMs);
      applyTargetState(room);
    } else if (decision.action === "SET_RATE") {
      if (decision.nextNudging) store.syncDiagnostics.recordAction("SET_RATE", nowMs);
      setLocalPlaybackRate(decision.targetRate);
    }

    updateTelemetryUi();
  }, 280);
}

export function updateTelemetryUi() {
  const s = store.syncStatus;
  const colorClass =
    s === "LOCKED" ? "emerald"
      : s === "NUDGING" || s === "SYNCING" ? "cyan"
      : s === "DRIFT" ? "amber"
      : "";
  const label =
    s === "STANDBY" ? t("room.status.idle")
      : s === "LOCKED" ? t("room.status.synced")
      : s === "NUDGING" ? t("room.status.adjusting")
      : s === "DRIFT" ? t("room.status.drift")
      : s === "SYNCING" ? t("room.status.syncing")
      : s === "DECOUPLED" ? t("room.status.free")
      : s;
  if ($("synclock-btn")) {
    $("synclock-btn").textContent = store.syncLockEnabled ? t("room.auto") : t("room.free");
  }
  applyFitModeUi();

  const pill = $("sync-status-pill");
  if (pill) {
    pill.className = `sync-badge ${colorClass}`;
    pill.replaceChildren(el("span", "dot"), document.createTextNode(label));
  }
  const fsPill = $("fs-sync-pill");
  if (fsPill) {
    fsPill.className = `sync-badge ${colorClass}`;
    fsPill.replaceChildren(el("span", "dot"), document.createTextNode(label));
  }

  const driftText = formatDrift(store.localDriftMs);
  const driftColor = s === "LOCKED" ? "var(--green)" : s === "DRIFT" ? "var(--amber)" : "var(--ink-secondary)";
  if ($("drift-readout")) {
    $("drift-readout").textContent = driftText;
    $("drift-readout").style.color = driftColor;
  }
  if ($("fs-drift-readout")) {
    $("fs-drift-readout").textContent = driftText;
    $("fs-drift-readout").style.color = driftColor;
  }
  if ($("timecode-readout")) {
    $("timecode-readout").textContent = `${formatTimecode(store.localPosMs, true)} / ${formatTimecode(store.localDurMs)}`;
  }
  if ($("fs-time-cur")) $("fs-time-cur").textContent = formatTimecode(store.localPosMs);
  if ($("fs-time-dur")) $("fs-time-dur").textContent = formatTimecode(store.localDurMs);
  const progress = store.localDurMs > 0 ? Math.max(0, Math.min(1000, Math.round((store.localPosMs / store.localDurMs) * 1000))) : 0;
  const inlineSeek = $("inline-seek-slider");
  const fsSeek = $("fs-seek-slider");
  if (!store.isSeekingInline && inlineSeek) {
    inlineSeek.value = String(progress);
    setSliderPct(inlineSeek);
  }
  if (!store.isSeekingFs && fsSeek) {
    fsSeek.value = String(progress);
    setSliderPct(fsSeek);
  }
  const playSvg = store.localPlaying ? SVG_ICONS.pause : SVG_ICONS.play;
  setBtnSvg($("play-pause-btn"), playSvg);
  setBtnSvg($("fs-play-btn"), playSvg);
  actions.renderMoments?.();
  renderDiagnosticsPanel();
}

function drawPhaseWave(now = 0) {
  const inRoom = !$("room-view")?.classList.contains("hidden");
  const isLowPower = document.body.classList.contains("low-power-mode") || (navigator.deviceMemory && navigator.deviceMemory <= 4);
  const frameGap = isLowPower ? 55 : 22;
  const canvas = $("phase-wave-canvas");
  if (canvas && inRoom && !document.hidden && !store.isFullscreenActive && now - lastPhaseWaveMs >= frameGap) {
    lastPhaseWaveMs = now;
    const dpr = Math.min(window.devicePixelRatio || 1, isLowPower ? 1.5 : 2);
    const w = canvas.clientWidth || 160;
    const h = canvas.clientHeight || 28;
    if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) {
      canvas.width = Math.round(w * dpr);
      canvas.height = Math.round(h * dpr);
    }
    const ctx = canvas.getContext("2d");
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, w, h);

    const midY = h / 2;
    const amp = h * 0.34;
    ctx.strokeStyle = "#2a2a30";
    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.moveTo(0, midY);
    ctx.lineTo(w, midY);
    ctx.stroke();

    store.phaseAnimPhase += (store.localPlaying ? 0.08 : 0.025) * (isLowPower ? 1.5 : 1);
    const phaseShift = Math.max(-1, Math.min(1, store.localDriftMs / 1800)) * Math.PI * 0.85;
    const freq = 2.6 * Math.PI * 2;
    const steps = isLowPower ? 32 : 48;

    const strokeWave = (color, shift, alpha) => {
      ctx.strokeStyle = color;
      ctx.globalAlpha = alpha;
      ctx.lineWidth = 1.5;
      ctx.beginPath();
      for (let i = 0; i <= steps; i++) {
        const t = i / steps;
        const env = Math.sin(t * Math.PI);
        const x = t * w;
        const y = midY - Math.sin(t * freq - store.phaseAnimPhase + shift) * amp * env;
        if (i === 0) ctx.moveTo(x, y);
        else ctx.lineTo(x, y);
      }
      ctx.stroke();
      ctx.globalAlpha = 1;
    };

    strokeWave("#c9d2df", 0, Math.abs(store.localDriftMs) < 120 ? 0.35 : 0.72);
    const peerColor =
      store.syncStatus === "LOCKED" ? "#34b26c"
        : store.syncStatus === "DRIFT" ? "#dca53c"
        : store.syncStatus === "NUDGING" || store.syncStatus === "SYNCING" ? "#c9d2df"
        : "#6e6c73";
    strokeWave(peerColor, phaseShift, 1);
  }
  requestAnimationFrame(drawPhaseWave);
}

export function toggleMediaMute() {
  store.mediaMuted = !store.mediaMuted;
  if (!store.mediaMuted && store.mediaVolume === 0) store.mediaVolume = 80;
  applyMediaVolume();
  actions.bumpFsHudActivity?.();
}

function wireSeekSlider(id, setDragging) {
  const slider = $(id);
  if (!slider) return;
  slider.addEventListener("pointerdown", () => {
    setDragging(true);
    actions.bumpFsHudActivity?.();
  });
  setSliderPct(slider);
  slider.addEventListener("input", () => {
    setSliderPct(slider);
    if (store.localDurMs > 0) {
      const previewMs = Math.round((Number(slider.value) / 1000) * store.localDurMs);
      if ($("fs-time-cur")) $("fs-time-cur").textContent = formatTimecode(previewMs);
      if ($("timecode-readout")) {
        $("timecode-readout").textContent = `${formatTimecode(previewMs, true)} / ${formatTimecode(store.localDurMs)}`;
      }
    }
    actions.bumpFsHudActivity?.();
  });
  slider.addEventListener("change", () => {
    setDragging(false);
    if (store.localDurMs > 0) {
      seekToPositionMs((Number(slider.value) / 1000) * store.localDurMs);
    }
    actions.bumpFsHudActivity?.();
  });
  slider.addEventListener("pointerup", () => setDragging(false));
  slider.addEventListener("pointercancel", () => setDragging(false));
}

function wireVolumeSlider(id) {
  const slider = $(id);
  if (!slider) return;
  setSliderPct(slider);
  slider.addEventListener("input", () => {
    store.mediaVolume = Number(slider.value) || 0;
    store.mediaMuted = store.mediaVolume === 0;
    setSliderPct(slider);
    applyMediaVolume();
    actions.bumpFsHudActivity?.();
  });
}

export function initSyncEngineBindings() {
  if (window.YT?.Player) store.ytApiReady = true;
  window.onYouTubeIframeAPIReady = () => {
    store.ytApiReady = true;
    if (store.activeRoom && store.activeRoom.mediaType === "YOUTUBE" && store.activeRoom.youtubeId) {
      ensureMediaLoaded(store.activeRoom);
    }
  };

  const nativeVideo = $("native-video");
  if (nativeVideo) {
    nativeVideo.addEventListener("waiting", () => { nativeIsBuffering = true; });
    nativeVideo.addEventListener("stalled", () => { nativeIsBuffering = true; });
    nativeVideo.addEventListener("playing", () => { nativeIsBuffering = false; });
    nativeVideo.addEventListener("canplay", () => { nativeIsBuffering = false; });
    nativeVideo.addEventListener("error", () => {
      nativeIsBuffering = false;
      const err = nativeVideo.error;
      if (!err || !store.activeRoom || store.activeRoom.mediaType === "NONE") return;
      const reasons = {
        1: "Playback aborted.",
        2: "Network error while streaming video (check connection or CORS).",
        3: "Video decoding failed (unsupported codec).",
        4: "Stream format not supported, link expired, or blocked by CORS.",
      };
      showToast(reasons[err.code] || "Unable to play this video link.");
    });
    nativeVideo.addEventListener("play", () => {
      nativeIsBuffering = false;
      if (Date.now() < store.suppressEventsUntilMs || !store.activeRoom || !store.syncLockEnabled) return;
      pushPlaybackState(true, Math.round(nativeVideo.currentTime * 1000), Number(store.activeRoom.playbackRate) || 1);
    });
    nativeVideo.addEventListener("pause", () => {
      if (Date.now() < store.suppressEventsUntilMs || !store.activeRoom || !store.syncLockEnabled) return;
      pushPlaybackState(false, Math.round(nativeVideo.currentTime * 1000), Number(store.activeRoom.playbackRate) || 1);
    });
    nativeVideo.addEventListener("seeked", () => {
      if (Date.now() < store.suppressEventsUntilMs || !store.activeRoom || !store.syncLockEnabled) return;
      pushPlaybackState(!nativeVideo.paused, Math.round(nativeVideo.currentTime * 1000), Number(store.activeRoom.playbackRate) || 1);
    });
  }

  wireSeekSlider("inline-seek-slider", (v) => { store.isSeekingInline = v; });
  wireSeekSlider("fs-seek-slider", (v) => { store.isSeekingFs = v; });
  wireVolumeSlider("inline-vol-slider");
  wireVolumeSlider("fs-vol-slider");

  $("mute-media-btn")?.addEventListener("click", toggleMediaMute);
  $("fs-mute-btn")?.addEventListener("click", toggleMediaMute);
  $("play-pause-btn")?.addEventListener("click", togglePlayPause);
  $("fs-play-btn")?.addEventListener("click", togglePlayPause);
  $("stage-pause-overlay")?.addEventListener("click", (e) => {
    e.preventDefault();
    e.stopPropagation();
    togglePlayPause();
    actions.bumpFsHudActivity?.();
  });
  $("quality-select")?.addEventListener("change", (e) => {
    ytDesiredQuality = e.target.value || "default";
    applyPreferredYtQuality();
    showToast(
      ytDesiredQuality === "default"
        ? t("toast.qualityAuto")
        : t("toast.qualitySet", { q: e.target.selectedOptions?.[0]?.textContent || ytDesiredQuality })
    );
  });
  $("fit-mode-btn")?.addEventListener("click", () => {
    if (store.activeRoom?.mediaType === "YOUTUBE") {
      ytCleanCropEnabled = !ytCleanCropEnabled;
      showToast(ytCleanCropEnabled ? t("toast.cleanCropOn") : t("toast.cleanCropOff"));
    } else {
      nativeFitCoverEnabled = !nativeFitCoverEnabled;
      showToast(nativeFitCoverEnabled ? t("toast.fillOn") : t("toast.fitOn"));
    }
    applyFitModeUi();
  });
  $("rew-btn")?.addEventListener("click", () => seekRelative(-10000));
  $("fs-rew-btn")?.addEventListener("click", () => seekRelative(-10000));
  $("fwd-btn")?.addEventListener("click", () => seekRelative(10000));
  $("fs-fwd-btn")?.addEventListener("click", () => seekRelative(10000));

  $("rate-select")?.addEventListener("change", (e) => {
    const rate = Number(e.target.value) || 1;
    store.isNudgingRate = false;
    setLocalPlaybackRate(rate);
    if (store.syncLockEnabled) pushPlaybackState(store.localPlaying, store.localPosMs, rate);
  });
  $("resync-btn")?.addEventListener("click", manualResync);
  $("fs-resync-btn")?.addEventListener("click", manualResync);
  $("synclock-btn")?.addEventListener("click", () => {
    store.syncLockEnabled = !store.syncLockEnabled;
    if ($("synclock-btn")) {
      $("synclock-btn").textContent = store.syncLockEnabled ? t("room.auto") : t("room.free");
      $("synclock-btn").classList.toggle("active-accent", store.syncLockEnabled);
    }
    if (store.syncLockEnabled && store.activeRoom) applyTargetState(store.activeRoom);
  });

  $("sync-diag-btn")?.addEventListener("click", () => {
    const panel = $("sync-diag-panel");
    if (!panel) return;
    const isHidden = panel.classList.toggle("hidden");
    $("sync-diag-btn")?.classList.toggle("active-accent", !isHidden);
    if (!isHidden) renderDiagnosticsPanel();
  });
  $("diag-reset-btn")?.addEventListener("click", () => {
    store.syncDiagnostics.reset();
    renderDiagnosticsPanel();
    showToast("Sync stats reset");
  });

  applyMediaVolume();
  updateTelemetryUi();
  requestAnimationFrame(drawPhaseWave);
}
