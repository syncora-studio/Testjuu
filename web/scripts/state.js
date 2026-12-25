import { SyncDiagnosticsTracker } from "./sync-core.js";

// Shared client state across Syncora web ES modules (avoids circular imports).
export const store = {
  // Lazy-loaded Firebase instances & functions
  app: null,
  auth: null,
  db: null,
  backendReady: false,
  backendBootError: "",
  backendBootPromise: null,
  authApi: {},
  fsApi: {},

  // Authenticated session & synced profile
  currentUser: null,
  userProfile: null,

  // Active subscriptions
  unsubRooms: null,
  unsubLibrary: null,
  unsubFriends: null,
  unsubHistory: null,
  roomUnsubs: [],

  // Lobby & library state
  libraryItems: [],
  friendsList: [],
  historyList: [],
  lastRecordedHistoryKey: "",
  lobbyTab: "labs",
  lobbyLibFilter: "ALL",
  roomLibFilter: "ALL",

  // Active room & playback sync state
  activeRoomCode: null,
  activeRoom: null,
  currentMessages: [],
  currentParticipants: [],
  currentMoments: [],
  cachedRooms: [],
  tvPairCode: "",
  unsubTvPair: null,
  tvPairApproveCode: "",
  lastAppliedSeq: -1,
  lastAutoCorrectMs: 0,
  syncLockEnabled: true,
  syncDiagnostics: new SyncDiagnosticsTracker(),

  // Composer flags
  attachTimestamp: false,
  fsAttachTimestamp: false,
  isSendingChat: false,
  isSendingSticker: false,
  isSendingReaction: false,
  isSendingVoiceNote: false,

  // Local player telemetry
  localPosMs: 0,
  localDurMs: 0,
  localPlaying: false,
  localBuffering: false,
  localRate: 1.0,
  localDriftMs: 0,
  isNudgingRate: false,
  syncStatus: "STANDBY",
  suppressEventsUntilMs: 0,

  // Clean Shield (ad/tracker blocker)
  shieldEnabled: (() => {
    try {
      return localStorage.getItem("ps_shield_enabled") !== "false";
    } catch {
      return true;
    }
  })(),
  shieldBlockedCount: 0,

  // Unified media volume, ducking & scrubber drag state
  mediaMuted: false,
  mediaVolume: 100,
  audioDuckFactor: 1.0,
  audioDuckRestoreTimer: null,
  isSeekingInline: false,
  isSeekingFs: false,

  // RTT-aware clock calibration
  serverClockOffsetMs: 0,
  bestRttMs: Number.POSITIVE_INFINITY,
  pendingWriteMidpointMs: null,
  pendingWriteRttMs: 0,

  // Fullscreen & floating chat state
  isFullscreenActive: false,
  fsChatVisible: true,
  fsHistoryMode: false,
  fsComposerOpen: false,
  fsHoveringChrome: false,
  fsHudTimer: null,
  fsSeenTimes: new Map(),
  fsFadeTickTimer: null,

  // Voice notes recording / playback state
  isRecordingVoiceNote: false,
  playingVoiceMsgId: null,

  // Live WebRTC voice room state
  voiceManager: null,
  voiceUiState: {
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
  },
  isRemoteVoiceSpeaking: false,

  // Video player handles
  ytApiReady: false,
  ytPlayer: null,
  loadedMediaKey: "",
  hlsInstance: null,
  telemetryTimer: null,
  phaseAnimPhase: 0,
};

// Cross-module action hooks registered at boot
export const actions = {};

export function registerActions(map) {
  Object.assign(actions, map);
}

export function displayName() {
  if (!store.currentUser) return "Observer";
  return (store.currentUser.displayName || store.currentUser.email?.split("@")[0] || "Observer").slice(0, 60);
}

export function photoUrl() {
  const raw = String(store.currentUser?.photoURL || "").trim();
  try {
    const u = new URL(raw);
    return (u.protocol === "https:" || u.protocol === "http:" ? u.href : "").slice(0, 500);
  } catch {
    return "";
  }
}
