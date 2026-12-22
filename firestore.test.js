const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE = "alice_uid_001";
const BOB = "bob_uid_002";
const EVE = "eve_uid_003";
const ROOM = "SYN42A";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 2000) {
  return new Date(Date.now() - offsetMs);
}

function validRoomPayload(hostUid = ALICE, overrides = {}) {
  const ts = pastDate(5000);
  return {
    hostUid,
    title: "Quantum Optics Lab",
    memberUids: [hostUid],
    mediaUrl: "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
    mediaTitle: "Interferometry Lecture",
    mediaType: "YOUTUBE",
    youtubeId: "dQw4w9WgXcQ",
    playing: false,
    positionMs: 0,
    playbackRate: 1.0,
    syncSeq: 1,
    stateUpdatedBy: hostUid,
    stateUpdatedAt: ts,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("User profiles are strictly owner-isolated", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = pastDate();

  await assertFails(unauthDb.collection("users").doc(ALICE).get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).set({
      userId: ALICE,
      displayName: "Dr. Alice",
      photoUrl: "",
      lastRoomCode: ROOM,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE).update({ displayName: "Spoof", updatedAt: pastDate(500) })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).update({ displayName: "Alice K.", updatedAt: pastDate(500) })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE).update({
      displayName: "Bad Time",
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Room creation, joining, playback sync, and security boundaries", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const eveDb = testEnv.authenticatedContext(EVE).firestore();

  // Unauthenticated denied
  await assertFails(unauthDb.collection("rooms").doc(ROOM).get());
  await assertFails(unauthDb.collection("rooms").doc(ROOM).set(validRoomPayload(ALICE)));

  // Invalid room code denied
  await assertFails(aliceDb.collection("rooms").doc("bad").set(validRoomPayload(ALICE)));

  // Ghost field / @DocumentId id field denied
  await assertFails(
    aliceDb.collection("rooms").doc(ROOM).set(validRoomPayload(ALICE, { id: ROOM }))
  );

  // Alice creates valid room
  await assertSucceeds(aliceDb.collection("rooms").doc(ROOM).set(validRoomPayload(ALICE)));

  // Unfiltered list query denied; memberUids filtered query allowed
  await assertFails(aliceDb.collection("rooms").get());
  await assertSucceeds(
    aliceDb.collection("rooms").where("memberUids", "array-contains", ALICE).get()
  );

  // Bob can fetch by exact 6-char room code
  await assertSucceeds(bobDb.collection("rooms").doc(ROOM).get());

  // Non-member Bob cannot sync playback before joining
  await assertFails(
    bobDb.collection("rooms").doc(ROOM).update({
      playing: true,
      positionMs: 12000,
      syncSeq: 2,
      stateUpdatedBy: BOB,
      stateUpdatedAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Bob joins by appending only himself to memberUids
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM).update({
      memberUids: [ALICE, BOB],
      updatedAt: pastDate(400),
    })
  );

  // Eve cannot remove Alice or spoof join with Eve + random UID
  await assertFails(
    eveDb.collection("rooms").doc(ROOM).update({
      memberUids: [EVE, BOB],
      updatedAt: pastDate(300),
    })
  );

  // Now Bob can sync playback
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM).update({
      playing: true,
      positionMs: 14500,
      syncSeq: 2,
      stateUpdatedBy: BOB,
      stateUpdatedAt: pastDate(200),
      updatedAt: pastDate(200),
    })
  );

  // Bob cannot rename room (host only) or delete room
  await assertFails(
    bobDb.collection("rooms").doc(ROOM).update({
      title: "Hijacked",
      updatedAt: pastDate(100),
    })
  );
  await assertFails(bobDb.collection("rooms").doc(ROOM).delete());

  // Host can rename room
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM).update({
      title: "Optical Lab II",
      updatedAt: pastDate(100),
    })
  );
});

test("Room subcollections: participants, messages, queue, and private WebRTC signals", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const eveDb = testEnv.authenticatedContext(EVE).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("rooms").doc(ROOM).set(
      validRoomPayload(ALICE, { memberUids: [ALICE, BOB] })
    );
  });

  const ts = pastDate(500);

  // Participant presence
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM).collection("participants").doc(ALICE).set({
      userId: ALICE,
      displayName: "Alice",
      photoUrl: "",
      inVoice: true,
      micMuted: false,
      deafened: false,
      speaking: true,
      lastSeenAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("rooms").doc(ROOM).collection("participants").doc(ALICE).update({
      micMuted: true,
      lastSeenAt: ts,
    })
  );
  await assertFails(
    eveDb.collection("rooms").doc(ROOM).collection("participants").get()
  );

  // Chat messages (immutable)
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM).collection("messages").doc("msg_1").set({
      senderUid: BOB,
      senderName: "Bob",
      senderPhotoUrl: "",
      text: "Phase locked on frame 412.",
      kind: "CHAT",
      hasTimestamp: true,
      videoPositionMs: 14200,
      createdAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("rooms").doc(ROOM).collection("messages").doc("msg_1").update({
      text: "Edited",
    })
  );
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM).collection("messages").get()
  );
  await assertFails(
    eveDb.collection("rooms").doc(ROOM).collection("messages").get()
  );

  // Queue items
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM).collection("queue").doc("q_1").set({
      addedByUid: BOB,
      addedByName: "Bob",
      mediaUrl: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
      mediaTitle: "Sample Stream",
      mediaType: "DIRECT",
      youtubeId: "",
      createdAt: ts,
    })
  );
  await assertFails(
    eveDb.collection("rooms").doc(ROOM).collection("queue").get()
  );

  // WebRTC signals strictly peer-scoped
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM).collection("signals").doc("sig_1").set({
      fromUid: ALICE,
      toUid: BOB,
      signalType: "offer",
      sdp: "v=0\r\no=- 123 2 IN IP4 127.0.0.1\r\n",
      candidate: "",
      candidateMid: "",
      candidateIndex: -1,
      createdAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM).collection("signals").where("toUid", "==", BOB).get()
  );
  // Unfiltered list on signals denied
  await assertFails(
    bobDb.collection("rooms").doc(ROOM).collection("signals").get()
  );
  // Self-signal denied
  await assertFails(
    aliceDb.collection("rooms").doc(ROOM).collection("signals").doc("sig_self").set({
      fromUid: ALICE,
      toUid: ALICE,
      signalType: "ice",
      sdp: "",
      candidate: "candidate:1",
      candidateMid: "0",
      candidateIndex: 0,
      createdAt: ts,
    })
  );

  // Sticker message allowed
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM).collection("messages").doc("msg_stk").set({
      senderUid: ALICE,
      senderName: "Alice",
      senderPhotoUrl: "",
      text: "[Sticker: HYPE]",
      kind: "STICKER",
      stickerId: "fire",
      hasTimestamp: false,
      videoPositionMs: 0,
      createdAt: ts,
    })
  );

  // Voice message allowed; excessive duration denied
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM).collection("messages").doc("msg_voice").set({
      senderUid: BOB,
      senderName: "Bob",
      senderPhotoUrl: "",
      text: "[Voice note · 0:04]",
      kind: "VOICE",
      audioData: "data:audio/mp4;base64,AAAA",
      audioDurationMs: 4200,
      hasTimestamp: false,
      videoPositionMs: 0,
      createdAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("rooms").doc(ROOM).collection("messages").doc("msg_voice_bad").set({
      senderUid: BOB,
      senderName: "Bob",
      senderPhotoUrl: "",
      text: "[Voice note · too long]",
      kind: "VOICE",
      audioData: "data:audio/mp4;base64,AAAA",
      audioDurationMs: 99000,
      hasTimestamp: false,
      videoPositionMs: 0,
      createdAt: ts,
    })
  );

  // Queue item with optional posterUrl allowed
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM).collection("queue").doc("q_poster").set({
      addedByUid: ALICE,
      addedByName: "Alice",
      mediaUrl: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
      mediaTitle: "Sintel",
      mediaType: "DIRECT",
      youtubeId: "",
      posterUrl: "https://example.com/sintel-poster.jpg",
      createdAt: ts,
    })
  );
});

test("Personal movie/video library is strictly owner-isolated", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = pastDate(500);

  const validItem = {
    ownerUid: ALICE,
    title: "Interstellar",
    mediaUrl: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
    posterUrl: "https://example.com/poster.jpg",
    mediaType: "DIRECT",
    youtubeId: "",
    category: "MOVIE",
    note: "2014 Sci-Fi",
    createdAt: ts,
    updatedAt: ts,
  };

  await assertFails(unauthDb.collection("users").doc(ALICE).collection("library").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE).collection("library").doc("lib_1").set(validItem));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE).collection("library").get());
  await assertFails(bobDb.collection("users").doc(ALICE).collection("library").get());
  await assertFails(bobDb.collection("users").doc(ALICE).collection("library").doc("lib_1").delete());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).collection("library").doc("lib_1").update({
      title: "Interstellar (4K)",
      updatedAt: pastDate(200),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE).collection("library").doc("lib_bad").set({
      ...validItem,
      category: "INVALID",
    })
  );
  // Reject dangerous URL schemes in library
  await assertFails(
    aliceDb.collection("users").doc(ALICE).collection("library").doc("lib_xss").set({
      ...validItem,
      mediaUrl: "javascript:alert(1)",
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE).collection("library").doc("lib_xss_poster").set({
      ...validItem,
      posterUrl: "javascript:alert(1)",
    })
  );
});

test("Hardened rules: leave room, URL schemes, message payload bounds, signal targets, deletes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const eveDb = testEnv.authenticatedContext(EVE).firestore();
  const ts = pastDate(500);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("rooms").doc(ROOM).set(
      validRoomPayload(ALICE, { memberUids: [ALICE, BOB] })
    );
  });

  // Host cannot leave their own room
  await assertFails(
    aliceDb.collection("rooms").doc(ROOM).update({
      memberUids: [BOB],
      updatedAt: pastDate(300),
    })
  );

  // Reject javascript: URL in room media update
  await assertFails(
    aliceDb.collection("rooms").doc(ROOM).update({
      mediaUrl: "javascript:alert(1)",
      syncSeq: 2,
      stateUpdatedBy: ALICE,
      stateUpdatedAt: pastDate(200),
      updatedAt: pastDate(200),
    })
  );

  // Reject non-audio data URI or audioData attached to CHAT message
  await assertFails(
    bobDb.collection("rooms").doc(ROOM).collection("messages").doc("msg_bad_audio").set({
      senderUid: BOB,
      senderName: "Bob",
      senderPhotoUrl: "",
      text: "Spoof",
      kind: "CHAT",
      audioData: "data:audio/mp4;base64,AAAA",
      hasTimestamp: false,
      videoPositionMs: 0,
      createdAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("rooms").doc(ROOM).collection("messages").doc("msg_bad_mime").set({
      senderUid: BOB,
      senderName: "Bob",
      senderPhotoUrl: "",
      text: "Voice",
      kind: "VOICE",
      audioData: "data:text/html;base64,PGh0bWw+",
      audioDurationMs: 1200,
      hasTimestamp: false,
      videoPositionMs: 0,
      createdAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("rooms").doc(ROOM).collection("messages").doc("msg_bad_stk").set({
      senderUid: BOB,
      senderName: "Bob",
      senderPhotoUrl: "",
      text: "Chat",
      kind: "CHAT",
      stickerId: "fire",
      hasTimestamp: false,
      videoPositionMs: 0,
      createdAt: ts,
    })
  );

  // Reject WebRTC signal targeting an outsider who is not a room member
  await assertFails(
    aliceDb.collection("rooms").doc(ROOM).collection("signals").doc("sig_outsider").set({
      fromUid: ALICE,
      toUid: EVE,
      signalType: "offer",
      sdp: "v=0\r\n",
      candidate: "",
      candidateMid: "",
      candidateIndex: -1,
      createdAt: ts,
    })
  );

  // Message delete: non-sender non-host denied; sender allowed; host allowed
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM).collection("messages").doc("msg_alice").set({
      senderUid: ALICE,
      senderName: "Alice",
      senderPhotoUrl: "",
      text: "Host note",
      kind: "CHAT",
      hasTimestamp: false,
      videoPositionMs: 0,
      createdAt: ts,
    })
  );
  await assertFails(bobDb.collection("rooms").doc(ROOM).collection("messages").doc("msg_alice").delete());
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM).collection("messages").doc("msg_bob").set({
      senderUid: BOB,
      senderName: "Bob",
      senderPhotoUrl: "",
      text: "Bob note",
      kind: "CHAT",
      hasTimestamp: false,
      videoPositionMs: 0,
      createdAt: ts,
    })
  );
  await assertSucceeds(aliceDb.collection("rooms").doc(ROOM).collection("messages").doc("msg_bob").delete());

  // Queue item with javascript: URL denied
  await assertFails(
    bobDb.collection("rooms").doc(ROOM).collection("queue").doc("q_bad").set({
      addedByUid: BOB,
      addedByName: "Bob",
      mediaUrl: "javascript:alert(1)",
      mediaTitle: "Bad",
      mediaType: "DIRECT",
      youtubeId: "",
      createdAt: ts,
    })
  );

  // Bob (guest) can leave room by removing only himself
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM).update({
      memberUids: [ALICE],
      updatedAt: pastDate(100),
    })
  );
});

test("WebRTC renegotiate signal, profile bio/friendCode, friendCodes, friends, and watch history", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const ts = pastDate(500);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("rooms").doc(ROOM).set(
      validRoomPayload(ALICE, { memberUids: [ALICE, BOB] })
    );
  });

  // WebRTC renegotiate signal allowed for room members
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM).collection("signals").doc("sig_reneg").set({
      fromUid: BOB,
      toUid: ALICE,
      signalType: "renegotiate",
      sdp: "",
      candidate: "",
      candidateMid: "",
      candidateIndex: -1,
      createdAt: ts,
    })
  );

  // Extended UserProfile with bio and friendCode (still owner-private)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).set({
      userId: ALICE,
      displayName: "Alice",
      photoUrl: "",
      bio: "Sci-Fi & documentaries.",
      friendCode: "SYN7742",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE).get());

  // FriendCode index: owner create/update, signed-in exact get allowed, collection list denied, cross-user tamper denied
  await assertSucceeds(
    aliceDb.collection("friendCodes").doc("SYN7742").set({
      userId: ALICE,
      code: "SYN7742",
      displayName: "Alice",
      photoUrl: "",
      bio: "Sci-Fi & documentaries.",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(bobDb.collection("friendCodes").doc("SYN7742").get());
  await assertFails(unauthDb.collection("friendCodes").doc("SYN7742").get());
  await assertFails(bobDb.collection("friendCodes").get());
  await assertFails(
    bobDb.collection("friendCodes").doc("SYN7742").update({
      displayName: "Hijack",
      updatedAt: pastDate(100),
    })
  );

  // Owner-only Friends CRUD (cannot add self)
  await assertFails(
    bobDb.collection("users").doc(BOB).collection("friends").doc(BOB).set({
      friendUid: BOB,
      friendCode: "BOB1122",
      displayName: "Self",
      photoUrl: "",
      bio: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("users").doc(BOB).collection("friends").doc(ALICE).set({
      friendUid: ALICE,
      friendCode: "SYN7742",
      displayName: "Alice",
      photoUrl: "",
      bio: "Sci-Fi & documentaries.",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(aliceDb.collection("users").doc(BOB).collection("friends").get());
  await assertSucceeds(bobDb.collection("users").doc(BOB).collection("friends").get());
  await assertSucceeds(bobDb.collection("users").doc(BOB).collection("friends").doc(ALICE).delete());

  // Owner-only Watch History CRUD
  const histPayload = {
    ownerUid: ALICE,
    title: "Big Buck Bunny",
    mediaUrl: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
    posterUrl: "",
    mediaType: "DIRECT",
    youtubeId: "",
    roomCode: ROOM,
    positionMs: 45000,
    createdAt: ts,
    updatedAt: ts,
  };
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).collection("history").doc("hist_1").set(histPayload)
  );
  await assertFails(bobDb.collection("users").doc(ALICE).collection("history").get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).collection("history").doc("hist_1").update({
      positionMs: 90000,
      updatedAt: pastDate(100),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE).collection("history").doc("hist_bad").set({
      ...histPayload,
      mediaUrl: "javascript:alert(1)",
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE).collection("history").doc("hist_1").delete());
});


