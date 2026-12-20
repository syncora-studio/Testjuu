# PhaseSync — Android + Desktop Web Companion

Synchronized watch-party platform with a pure carbon-obsidian scientific aesthetic, shared Cloud Firestore backend, real-time drift telemetry, timestamped chat, media queue, and peer-to-peer WebRTC voice intercom.

## What is included

- **`/app`** — Native Android app (Kotlin, Jetpack Compose, Media3 ExoPlayer, YouTube IFrame Player API, Stream WebRTC, Firebase Auth & Firestore).
- **`/web`** — Zero-build Desktop Web companion (HTML/CSS/ES modules) connected to the **exact same Firebase project and Firestore database** (`ai-studio-android-phasesyn-2c6335be-3af4-4c7d-b19b-0047fd5cd66c`) for instant Android ⇄ Desktop sync.
- **`/.github/workflows/build-and-deploy.yml`** — GitHub Actions pipeline that:
  1. Builds the Android app and uploads **`PhaseSync-debug-apk`** under **Actions → Artifacts**.
  2. Publishes **`/web`** to **GitHub Pages**.

## One-time setup after pushing to GitHub

1. **Enable GitHub Pages**:
   - In your GitHub repo open **Settings → Pages → Build and deployment → Source: GitHub Actions**.
2. **Authorize your GitHub Pages domain in Firebase Auth**:
   - Open Firebase Console → Authentication → Settings → **Authorized domains** for project `gen-lang-client-0310754340`.
   - Add `<your-github-username>.github.io`.
3. **Download the Android APK**:
   - Open the **Actions** tab in your GitHub repo → click the latest **Build Android APK & Deploy Desktop Web** run → download **`PhaseSync-debug-apk`**.
