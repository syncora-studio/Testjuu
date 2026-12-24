// Unified Syncora playback synchronization specification (mirrors Android PlaybackSyncEngine.kt).
// Verified against /shared/sync-spec.json by both Node tests and JVM unit tests.

export const SYNC_SPEC = Object.freeze({
  LOCKED_THRESHOLD_MS: 350,
  PAUSED_SEEK_THRESHOLD_MS: 500,
  HARD_SEEK_THRESHOLD_MS: 1800,
  SOFT_NUDGE_SLOW_FACTOR: 0.97,
  SOFT_NUDGE_FAST_FACTOR: 1.03,
  SOFT_NUDGE_COOLDOWN_MS: 1200,
  HARD_SEEK_COOLDOWN_MS: 2400,
  MIN_PLAYBACK_RATE: 0.25,
  MAX_PLAYBACK_RATE: 4.0,
  MIN_NUDGE_RATE: 0.5,
  MAX_NUDGE_RATE: 2.0,
  MAX_POSITION_MS: 86_400_000,
});

export function clampPlaybackRate(rate) {
  const num = Number(rate);
  if (!Number.isFinite(num)) return 1.0;
  return Math.max(SYNC_SPEC.MIN_PLAYBACK_RATE, Math.min(SYNC_SPEC.MAX_PLAYBACK_RATE, num));
}

export function computeExpectedPositionMs({
  playing = false,
  positionMs = 0,
  playbackRate = 1.0,
  anchorServerMs = 0,
  nowLocalMs = Date.now(),
  serverClockOffsetMs = 0,
} = {}) {
  const basePos = Math.max(0, Math.min(SYNC_SPEC.MAX_POSITION_MS, Math.round(Number(positionMs) || 0)));
  if (!playing) return basePos;
  const estNowMs = Math.round(Number(nowLocalMs) || 0) + Math.round(Number(serverClockOffsetMs) || 0);
  const anchor = Number(anchorServerMs) > 0 ? Math.round(Number(anchorServerMs)) : estNowMs;
  const elapsedMs = Math.max(0, estNowMs - anchor);
  const rate = clampPlaybackRate(playbackRate);
  const scaled = Math.trunc(elapsedMs * rate);
  return Math.max(0, Math.min(SYNC_SPEC.MAX_POSITION_MS, basePos + scaled));
}

export function evaluateSyncTick({
  syncLockEnabled = true,
  mediaType = "NONE",
  roomPlaying = false,
  roomRate = 1.0,
  expectedPositionMs = 0,
  localPositionMs = 0,
  localPlaying = false,
  localReady = false,
  localBuffering = false,
  currentlyNudging = false,
  nowMs = Date.now(),
  lastAutoCorrectAtMs = 0,
} = {}) {
  const normalizedType = String(mediaType || "NONE").toUpperCase();
  const nominalRate = clampPlaybackRate(roomRate);
  const expectedPos = Math.max(0, Math.min(SYNC_SPEC.MAX_POSITION_MS, Math.round(Number(expectedPositionMs) || 0)));
  const localPos = Math.max(0, Math.round(Number(localPositionMs) || 0));

  if (normalizedType === "NONE") {
    return {
      status: "STANDBY",
      driftMs: 0,
      action: "NONE",
      targetPositionMs: 0,
      targetRate: nominalRate,
      nextNudging: false,
      nextLastAutoCorrectAtMs: lastAutoCorrectAtMs,
    };
  }

  const driftMs = localPos - expectedPos;

  if (!syncLockEnabled) {
    return {
      status: "DECOUPLED",
      driftMs,
      action: currentlyNudging ? "SET_RATE" : "NONE",
      targetPositionMs: expectedPos,
      targetRate: nominalRate,
      nextNudging: false,
      nextLastAutoCorrectAtMs: lastAutoCorrectAtMs,
    };
  }

  if (localBuffering) {
    return {
      status: "SYNCING",
      driftMs,
      action: "NONE",
      targetPositionMs: expectedPos,
      targetRate: nominalRate,
      nextNudging: false,
      nextLastAutoCorrectAtMs: lastAutoCorrectAtMs,
    };
  }

  const absDrift = Math.abs(driftMs);
  const playStateMismatch = Boolean(roomPlaying) !== Boolean(localPlaying);
  const pausedDrift = !roomPlaying && absDrift > SYNC_SPEC.PAUSED_SEEK_THRESHOLD_MS;

  if (playStateMismatch || pausedDrift || absDrift > SYNC_SPEC.HARD_SEEK_THRESHOLD_MS) {
    const canHardSeek = Boolean(localReady) && (nowMs - lastAutoCorrectAtMs > SYNC_SPEC.HARD_SEEK_COOLDOWN_MS);
    return {
      status: "DRIFT",
      driftMs,
      action: canHardSeek ? (roomPlaying ? "PLAY_AT" : "PAUSE_AT") : "NONE",
      targetPositionMs: expectedPos,
      targetRate: nominalRate,
      nextNudging: false,
      nextLastAutoCorrectAtMs: canHardSeek ? nowMs : lastAutoCorrectAtMs,
    };
  }

  if (roomPlaying && absDrift > SYNC_SPEC.LOCKED_THRESHOLD_MS) {
    const supportsSoftNudge = normalizedType !== "YOUTUBE" && normalizedType !== "NONE";
    const canNudge = Boolean(localReady) && supportsSoftNudge && (nowMs - lastAutoCorrectAtMs > SYNC_SPEC.SOFT_NUDGE_COOLDOWN_MS);
    if (canNudge) {
      const factor = driftMs < 0 ? SYNC_SPEC.SOFT_NUDGE_FAST_FACTOR : SYNC_SPEC.SOFT_NUDGE_SLOW_FACTOR;
      const rawNudge = Math.max(SYNC_SPEC.MIN_NUDGE_RATE, Math.min(SYNC_SPEC.MAX_NUDGE_RATE, nominalRate * factor));
      const nudgeRate = Math.round(rawNudge * 100) / 100;
      return {
        status: "NUDGING",
        driftMs,
        action: "SET_RATE",
        targetPositionMs: expectedPos,
        targetRate: nudgeRate,
        nextNudging: true,
        nextLastAutoCorrectAtMs: nowMs,
      };
    }
    return {
      status: "NUDGING",
      driftMs,
      action: "NONE",
      targetPositionMs: expectedPos,
      targetRate: nominalRate,
      nextNudging: Boolean(currentlyNudging) && supportsSoftNudge,
      nextLastAutoCorrectAtMs: lastAutoCorrectAtMs,
    };
  }

  return {
    status: "LOCKED",
    driftMs,
    action: currentlyNudging ? "SET_RATE" : "NONE",
    targetPositionMs: expectedPos,
    targetRate: nominalRate,
    nextNudging: false,
    nextLastAutoCorrectAtMs: lastAutoCorrectAtMs,
  };
}

export class SyncDiagnosticsTracker {
  constructor() {
    this.reset();
  }

  reset() {
    this.jumpCount = 0;
    this.nudgeCount = 0;
    this.stallCount = 0;
    this.totalStallMs = 0;
    this.lastJumpAtMs = 0;
    this.lastStallStartMs = 0;
    this.isStalled = false;
    this.maxAbsDriftMs = 0;
  }

  recordAction(action, nowMs = Date.now()) {
    if (action === "PLAY_AT" || action === "PAUSE_AT") {
      this.jumpCount += 1;
      this.lastJumpAtMs = nowMs;
    } else if (action === "SET_RATE") {
      this.nudgeCount += 1;
    }
  }

  recordJump(nowMs = Date.now()) {
    this.jumpCount += 1;
    this.lastJumpAtMs = nowMs;
  }

  recordTelemetry({ driftMs = 0, buffering = false, expectingPlayback = false, nowMs = Date.now() } = {}) {
    const absDrift = Math.abs(Math.round(Number(driftMs) || 0));
    if (absDrift > this.maxAbsDriftMs) this.maxAbsDriftMs = absDrift;
    const stalledNow = Boolean(buffering) && Boolean(expectingPlayback);
    if (stalledNow && !this.isStalled) {
      this.isStalled = true;
      this.stallCount += 1;
      this.lastStallStartMs = nowMs;
    } else if (!stalledNow && this.isStalled) {
      this.totalStallMs += Math.max(0, nowMs - this.lastStallStartMs);
      this.isStalled = false;
      this.lastStallStartMs = 0;
    }
  }

  snapshot({ driftMs = 0, status = "STANDBY", clockOffsetMs = 0, effectiveRate = 1.0, mediaType = "NONE", nowMs = Date.now() } = {}) {
    const activeStallMs = this.isStalled && this.lastStallStartMs > 0
      ? Math.max(0, nowMs - this.lastStallStartMs)
      : 0;
    return {
      status,
      driftMs: Math.round(Number(driftMs) || 0),
      maxAbsDriftMs: this.maxAbsDriftMs,
      jumpCount: this.jumpCount,
      nudgeCount: this.nudgeCount,
      stallCount: this.stallCount,
      totalStallMs: this.totalStallMs + activeStallMs,
      isStalled: this.isStalled,
      clockOffsetMs: Math.round(Number(clockOffsetMs) || 0),
      effectiveRate: Number(effectiveRate) || 1.0,
      mediaType,
      softCorrectionSupported: mediaType !== "YOUTUBE" && mediaType !== "NONE",
    };
  }
}
