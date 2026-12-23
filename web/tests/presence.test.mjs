import test from "node:test";
import assert from "node:assert/strict";
import { desiredPresence, presenceLabel, PRESENCE_IDLE_MS, PRESENCE_TTL_MS } from "../scripts/presence.js";

test("presence expires and missing data stays unknown", () => {
  assert.equal(presenceLabel("online", 0, 100), "unknown");
  assert.equal(presenceLabel("afk", 100, 200), "afk");
  assert.equal(presenceLabel("online", 100, 101 + PRESENCE_TTL_MS), "offline");
});

test("visibility, connectivity and idle time determine presence", () => {
  assert.equal(desiredPresence({ visible: true, online: true, lastActivityMs: 10, nowMs: 20 }), "online");
  assert.equal(desiredPresence({ visible: true, online: true, lastActivityMs: 10, nowMs: 10 + PRESENCE_IDLE_MS }), "afk");
  assert.equal(desiredPresence({ visible: false, online: true, lastActivityMs: 10, nowMs: 20 }), "afk");
  assert.equal(desiredPresence({ visible: true, online: false, lastActivityMs: 10, nowMs: 20 }), "offline");
});
