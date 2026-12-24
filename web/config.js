// PhaseSync Web Companion — Firebase Client Configuration
// Targets the exact same Firestore database as the Android app so rooms, chat,
// playback sync, queue, and WebRTC voice signals stay 100% compatible.
export const FIREBASE_CONFIG = {
  apiKey: "AIzaSyBJ8CISBdusjbUUw9oX3WvPQw_-7rmkJZM",
  authDomain: "gen-lang-client-0310754340.firebaseapp.com",
  projectId: "gen-lang-client-0310754340",
  storageBucket: "gen-lang-client-0310754340.firebasestorage.app",
  messagingSenderId: "239109554008",
  databaseId: "ai-studio-android-phasesyn-2c6335be-3af4-4c7d-b19b-0047fd5cd66c",
  appCheckSiteKey: "",
};

// Optional WebRTC TURN relay settings for calls across strict NATs / cellular networks.
// Leave turnUrls empty to use the default public Google STUN servers.
export const ICE_CONFIG = {
  turnUrls: [],
  turnUsername: "",
  turnCredential: "",
};

