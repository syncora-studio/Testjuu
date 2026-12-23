import test from "node:test";
import assert from "node:assert/strict";
import { parseRoomInvite } from "../scripts/invite-code.js";

test("accepts room codes and invitation links", () => {
  assert.equal(parseRoomInvite(" ab-c123 "), "ABC123");
  assert.equal(parseRoomInvite("https://syncora.example/?room=abc123"), "ABC123");
  assert.equal(parseRoomInvite("https://syncora.example/room/abc123"), "ABC123");
  assert.equal(parseRoomInvite("https://syncora.example/?room=bad"), "");
  assert.equal(parseRoomInvite("not a room link"), "");
});
