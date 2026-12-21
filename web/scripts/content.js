// Shared presentation data and sample media for the web experience.

// --- Shared Sticker Pack (exact 1:1 parity with Android Stickers.kt) ---
export const STICKERS = [
  { id: "fire", glyph: "🔥", label: "HYPE", accent: "#f97316" },
  { id: "heart", glyph: "❤️", label: "LOVE", accent: "#ef4444" },
  { id: "laugh", glyph: "😂", label: "LOL", accent: "#f59e0b" },
  { id: "mindblown", glyph: "🤯", label: "WHOA", accent: "#a855f7" },
  { id: "clap", glyph: "👏", label: "GG", accent: "#10b981" },
  { id: "cry", glyph: "😭", label: "FEELS", accent: "#38bdf8" },
  { id: "popcorn", glyph: "🍿", label: "MOVIE", accent: "#eab308" },
  { id: "eyes", glyph: "👀", label: "WATCH", accent: "#00d4ff" },
  { id: "rocket", glyph: "🚀", label: "LAUNCH", accent: "#06b6d4" },
  { id: "star", glyph: "⭐", label: "10/10", accent: "#fbbf24" },
  { id: "skull", glyph: "💀", label: "DEAD", accent: "#94a3b8" },
  { id: "party", glyph: "🎉", label: "VIBE", accent: "#ec4899" },
  { id: "sync", glyph: "🔒", label: "LOCKED", accent: "#10b981" },
  { id: "alien", glyph: "🛸", label: "SCI-FI", accent: "#22d3ee" },
  { id: "warning", glyph: "⚠️", label: "SPOILER", accent: "#f59e0b" },
  { id: "coffee", glyph: "☕", label: "CHILL", accent: "#d97706" },
];

export const LIBRARY_CATEGORIES = ["ALL", "MOVIE", "SERIES", "VIDEO", "STREAM"];

export const QUICK_PRESETS = [
  {
    title: "NASA ISS Earth View",
    subtitle: "YouTube · Orbital telemetry feed",
    url: "https://www.youtube.com/watch?v=fO9e9jnhYK8",
    type: "YOUTUBE",
    posterUrl: "https://img.youtube.com/vi/fO9e9jnhYK8/hqdefault.jpg",
  },
  {
    title: "Sintel Open Film",
    subtitle: "Direct MP4 · Blender Foundation",
    url: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
    type: "DIRECT",
    posterUrl: "",
  },
  {
    title: "Big Buck Bunny",
    subtitle: "Direct MP4 · Reference 1080p stream",
    url: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
    type: "DIRECT",
    posterUrl: "",
  },
  {
    title: "Tears of Steel",
    subtitle: "Direct MP4 · Sci-Fi VFX benchmark",
    url: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
    type: "DIRECT",
    posterUrl: "",
  },
];

export const SHOWCASE_CONTENT = {
  sync: {
    eyebrow: "Shared playback",
    heading: "One moment, on every screen.",
    body: "Keep everyone on the same scene with automatic playback adjustments across web and Android.",
    stats: [
      { val: "Auto", lbl: "Sync" },
      { val: "Web", lbl: "Browser" },
      { val: "Android", lbl: "Mobile" },
    ],
  },
  voice: {
    eyebrow: "Live Voice & Chat",
    heading: "The conversation stays close.",
    body: "Share a reaction, send a voice note, or join the room call while the film keeps playing.",
    stats: [
      { val: "25s", lbl: "Voice notes" },
      { val: "EN/AR", lbl: "Popup keyboard" },
      { val: "8s", lbl: "Auto-fade chat" },
    ],
  },
  mobile: {
    eyebrow: "Native Android",
    heading: "One screening room in your pocket.",
    body: "Join rooms on your Android phone and find your saved library alongside the web experience.",
    stats: [
      { val: "HLS", lbl: "Native playback" },
      { val: "100%", lbl: "Room parity" },
      { val: "APK", lbl: "Direct download" },
    ],
  },
};
