import test from "node:test";
import assert from "node:assert/strict";
import {
  DEFAULT_STUN_SERVERS,
  parseTurnUrls,
  buildIceServers,
  shouldInitiateOffer,
  buildSignalPayload,
  validateSignalDoc,
  tuneOpusForLowBandwidth,
} from "../scripts/voice-rtc.js";

test("parseTurnUrls accepts only valid unique turn/turns URLs", () => {
  const urls = parseTurnUrls(
    "turn:a.example.com:3478, https://bad.example, turns:b.example.com:5349, TURN:a.example.com:3478, , turn:a.example.com:3478"
  );
  assert.deepEqual(urls, [
    "turn:a.example.com:3478",
    "turns:b.example.com:5349",
    "TURN:a.example.com:3478",
  ]);
});

test("buildIceServers always includes default STUN servers and appends TURN when configured", () => {
  const base = buildIceServers();
  assert.equal(base.length, DEFAULT_STUN_SERVERS.length);
  const withTurn = buildIceServers({
    turnUrls: "turn:relay.example.com:3478",
    turnUsername: "alice",
    turnCredential: "secret",
  });
  assert.equal(withTurn.length, DEFAULT_STUN_SERVERS.length + 1);
  assert.deepEqual(withTurn.at(-1), {
    urls: ["turn:relay.example.com:3478"],
    username: "alice",
    credential: "secret",
  });
});

test("shouldInitiateOffer matches Android lexicographical UID election", () => {
  assert.equal(shouldInitiateOffer("abc", "xyz"), true);
  assert.equal(shouldInitiateOffer("xyz", "abc"), false);
  assert.equal(shouldInitiateOffer("abc", "abc"), false);
  assert.equal(shouldInitiateOffer("", "abc"), false);
});

test("buildSignalPayload and validateSignalDoc satisfy firestore.rules constraints", () => {
  const payload = buildSignalPayload({
    fromUid: "userA",
    toUid: "userB",
    signalType: "ice",
    candidate: "candidate:1 1 UDP 2122260223 192.0.2.1 54400 typ host",
    candidateMid: "0",
    candidateIndex: 0,
  });
  assert.ok(payload);
  assert.equal(Object.keys(payload).sort().join(","), "candidate,candidateIndex,candidateMid,fromUid,sdp,signalType,toUid");
  assert.equal(validateSignalDoc(payload), true);

  assert.equal(buildSignalPayload({ fromUid: "same", toUid: "same", signalType: "bye" }), null);
  assert.equal(buildSignalPayload({ fromUid: "a", toUid: "b", signalType: "invalid" }), null);
  assert.equal(buildSignalPayload({ fromUid: "a", toUid: "b", signalType: "offer", sdp: "x".repeat(20001) }), null);

  const clamped = buildSignalPayload({
    fromUid: "a",
    toUid: "b",
    signalType: "ice",
    candidate: "cand",
    candidateIndex: 999,
    candidateMid: "m".repeat(120),
  });
  assert.equal(clamped.candidateIndex, 100);
  assert.equal(clamped.candidateMid.length, 64);
  assert.equal(validateSignalDoc(clamped), true);
});

test("tuneOpusForLowBandwidth injects bitrate, DTX, FEC, mono, and bandwidth line", () => {
  const sdp = [
    "v=0",
    "m=audio 9 UDP/TLS/RTP/SAVPF 111",
    "a=rtpmap:111 opus/48000/2",
    "a=fmtp:111 minptime=10",
  ].join("\r\n");
  const tuned = tuneOpusForLowBandwidth(sdp);
  assert.match(tuned, /b=AS:24/);
  assert.match(tuned, /maxaveragebitrate=24000/);
  assert.match(tuned, /usedtx=1/);
  assert.match(tuned, /useinbandfec=1/);
  assert.match(tuned, /stereo=0/);
});
