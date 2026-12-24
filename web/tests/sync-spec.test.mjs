import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import {
  SYNC_SPEC,
  computeExpectedPositionMs,
  evaluateSyncTick,
  SyncDiagnosticsTracker,
} from "../scripts/sync-core.js";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const specPath = path.resolve(__dirname, "../../shared/sync-spec.json");
const sharedSpec = JSON.parse(fs.readFileSync(specPath, "utf8"));

test("SYNC_SPEC constants match shared/sync-spec.json", () => {
  assert.equal(SYNC_SPEC.LOCKED_THRESHOLD_MS, sharedSpec.constants.lockedThresholdMs);
  assert.equal(SYNC_SPEC.PAUSED_SEEK_THRESHOLD_MS, sharedSpec.constants.pausedSeekThresholdMs);
  assert.equal(SYNC_SPEC.HARD_SEEK_THRESHOLD_MS, sharedSpec.constants.hardSeekThresholdMs);
  assert.equal(SYNC_SPEC.SOFT_NUDGE_SLOW_FACTOR, sharedSpec.constants.softNudgeSlowFactor);
  assert.equal(SYNC_SPEC.SOFT_NUDGE_FAST_FACTOR, sharedSpec.constants.softNudgeFastFactor);
  assert.equal(SYNC_SPEC.SOFT_NUDGE_COOLDOWN_MS, sharedSpec.constants.softNudgeCooldownMs);
  assert.equal(SYNC_SPEC.HARD_SEEK_COOLDOWN_MS, sharedSpec.constants.hardSeekCooldownMs);
});

for (const tc of sharedSpec.expectedPositionCases) {
  test(`expectedPosition: ${tc.name}`, () => {
    const actual = computeExpectedPositionMs(tc.input);
    assert.equal(actual, tc.expectedMs);
  });
}

for (const tc of sharedSpec.evaluateTickCases) {
  test(`evaluateSyncTick: ${tc.name}`, () => {
    const actual = evaluateSyncTick(tc.input);
    assert.deepEqual(actual, tc.expected);
  });
}

test("SyncDiagnosticsTracker counts jumps, nudges, max drift, and stall duration", () => {
  const tracker = new SyncDiagnosticsTracker();
  tracker.recordAction("SET_RATE", 1000);
  tracker.recordAction("PLAY_AT", 2000);
  tracker.recordTelemetry({ driftMs: -420, buffering: true, expectingPlayback: true, nowMs: 2000 });
  tracker.recordTelemetry({ driftMs: -120, buffering: false, expectingPlayback: true, nowMs: 3600 });

  const snap = tracker.snapshot({
    driftMs: -120,
    status: "LOCKED",
    clockOffsetMs: 45,
    effectiveRate: 1.0,
    mediaType: "DIRECT",
    nowMs: 4000,
  });

  assert.equal(snap.nudgeCount, 1);
  assert.equal(snap.jumpCount, 1);
  assert.equal(snap.stallCount, 1);
  assert.equal(snap.totalStallMs, 1600);
  assert.equal(snap.maxAbsDriftMs, 420);
  assert.equal(snap.clockOffsetMs, 45);
  assert.equal(snap.softCorrectionSupported, true);
});
