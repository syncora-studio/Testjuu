<div align="center">
  <img src="./assets/brand/syncora-banner.svg" alt="Syncora — Watch together, in sync." width="100%" />

  <h3>Different places. Same moment.</h3>
  <p>A shared screening room for friends: synchronized video, live chat and voice, on the web and Android.</p>

  <p>
    <a href="https://syncora-studio.github.io/syncora/"><strong>Launch web app ↗</strong></a>
    &nbsp;·&nbsp;
    <a href="https://github.com/syncora-studio/syncora/releases/latest"><strong>Get Android</strong></a>
    &nbsp;·&nbsp;
    <a href="#-getting-started"><strong>Getting started</strong></a>
    &nbsp;·&nbsp;
    <a href="#-بالعربية"><strong>العربية</strong></a>
  </p>

  <p>
    <a href="https://github.com/syncora-studio/syncora/actions/workflows/build-and-deploy.yml"><img src="https://github.com/syncora-studio/syncora/actions/workflows/build-and-deploy.yml/badge.svg" alt="Build and deploy status" /></a>
    <a href="https://github.com/syncora-studio/syncora/releases/latest"><img src="https://img.shields.io/github/v/release/syncora-studio/syncora?label=release&color=9c9bff" alt="Latest release" /></a>
    <img src="https://img.shields.io/badge/Android-7.0%2B-74F0E0?logo=android&logoColor=white" alt="Android 7.0+" />
    <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-9C9BFF?logo=kotlin&logoColor=white" alt="Kotlin and Jetpack Compose" />
    <img src="https://img.shields.io/badge/Web-zero%20build-F2A2DE" alt="Zero-build web app" />
  </p>
</div>

---

## ✨ Features

| | Feature | What you get |
| :-: | --- | --- |
| 🎬 | **Synchronized playback** | One shared timeline with automatic drift correction |
| 🔐 | **Invite-code rooms** | Create a room and share its six-character code |
| 💬 | **Live conversation** | Text chat, stickers and voice notes |
| 🎙️ | **Voice room** (Android) | Audio-only WebRTC mesh, with optional TURN relay |
| 📚 | **Media library** | Save titles and organize the playback queue |
| 🔎 | **Video Explorer** | Find video links on web pages and send them to your library or room |
| ▶️ | **Flexible sources** | Supported YouTube, HLS, MP4 and WebM links |
| 📺 | **Android TV launcher** | The Android app can be launched from a TV home screen |
| 🌍 | **Four languages** | English, العربية, Français, Español |

## 🧭 How it works

```mermaid
flowchart LR
    W[Web app] <--> F[(Firebase / Firestore)]
    A[Android app] <--> F
    E[Browser extension] -->|save or cast| W
    A <-.WebRTC voice.-> A2[Other Android viewers]
    F -.signaling.-> A
    C[Cloudflare Worker<br/>optional] -.metadata · probe · TURN.-> A
```

1. Create or join a room with its invite code.
2. The client loads the room's media and subscribes to room state.
3. Play, pause and seek update the shared timeline.
4. Each client compares its position with the timeline and corrects drift.

More detail: [architecture guide](./docs/architecture.md) · [design system](./docs/design-system.md)

## 🚀 Getting started

### Web

No build step. From the repository root:

```bash
python3 -m http.server 8080 --directory web
```

Open <http://localhost:8080>. Configuration lives in `web/config.js`; shared features need an internet connection.

### Android

Requirements: Android Studio, the SDK version declared in `app/build.gradle.kts`, your `app/google-services.json` and a debug keystore.

```bash
./gradlew :app:assembleDebug
```

### Browser extension (Chrome · Edge · Brave)

1. Open `chrome://extensions` or `edge://extensions`.
2. Enable **Developer mode**.
3. Click **Load unpacked** and select `browser-extension/`.

See the [extension guide](./browser-extension/README.md).

### Cloudflare Worker (optional)

```bash
cd cloudflare-worker
npx wrangler login
npx wrangler deploy
```

Adds video metadata, stream probing and short-lived TURN credentials. Setup is in the [Worker guide](./cloudflare-worker/README.md).

<details>
<summary><strong>Deploying your own copy</strong></summary>

- Point the web and Android clients to the same Firebase project and named Firestore database (`web/config.js`, `firebase.json`, Android config).
- Deploy the rules in `firestore.rules`.
- Add your site to `ALLOWED_ORIGINS` in `cloudflare-worker/wrangler.toml`.
- Set up GitHub Pages and update the published links to your repository.
- Optional TURN build variables: `TURN_URLS`, `TURN_USERNAME`, `TURN_CREDENTIAL`.

</details>

## 🗂️ Project layout

```text
app/                 Android client (Kotlin, Compose, Media3)
web/                 Static web app: scripts, styles, assets, tests, video lab
browser-extension/   Manifest V3 video explorer
cloudflare-worker/   Optional metadata and TURN service
docs/                Architecture, design system, blueprint
assets/brand/        Logo and banner
.github/             CI/CD and contribution templates
```

## 🧪 Testing

```bash
./gradlew :app:testDebugUnitTest              # Android unit tests
node --test web/tests/*.test.mjs              # Web tests
node --test cloudflare-worker/worker.test.mjs # Worker tests
```

Firestore rules tests (`firestore.test.js`) run against the Firebase emulator in [CI](https://github.com/syncora-studio/syncora/actions).

## 🤝 Contributing

1. Open an [issue](https://github.com/syncora-studio/syncora/issues) for a bug or an idea.
2. Create a branch for your change.
3. Open a pull request with a clear summary, testing notes and screenshots for visual changes.

## 🇸🇦 بالعربية

<div dir="rtl">

**Syncora** مساحة مشاهدة مشتركة للأصدقاء من أماكن مختلفة: أنشئ غرفة، شارك رمزها، وشاهدوا الفيديو على توقيت واحد مع دردشة كتابية ورسائل صوتية. تتوفر غرفة صوت مباشرة في تطبيق أندرويد.

</div>

---

<div align="center">
  <img src="./assets/brand/syncora-mark.svg" width="56" height="56" alt="Syncora mark" />
  <br />
  <sub>Watch together, in sync.</sub>
</div>
