<div align="center">
  <img src="./assets/brand/syncora-banner.svg" alt="Syncora — Watch together, in sync." width="100%" />

  <p>
    <a href="https://vedir12.github.io/Testjuu/"><strong>Launch web app ↗</strong></a>
    &nbsp; · &nbsp;
    <a href="https://github.com/vedir12/Testjuu/releases/latest"><strong>Get Android</strong></a>
    &nbsp; · &nbsp;
    <a href="#getting-started"><strong>Getting started</strong></a>
  </p>

  <p>
    <a href="https://github.com/vedir12/Testjuu/actions/workflows/build-and-deploy.yml"><img src="https://github.com/vedir12/Testjuu/actions/workflows/build-and-deploy.yml/badge.svg" alt="Build and deploy status" /></a>
    <a href="https://github.com/vedir12/Testjuu/releases/latest"><img src="https://img.shields.io/github/v/release/vedir12/Testjuu?label=release&amp;color=9c9bff" alt="Latest release" /></a>
  </p>
</div>

## Meet Syncora

Syncora is a shared screening space for friends watching from different places. Create a room, share its code, and watch supported videos on a synchronized timeline with live conversation.

The project includes a responsive, zero-build web companion and a native Android app. Both use the same Firebase backend for rooms and shared activity.

## Experience

| Feature | What you can do |
| --- | --- |
| **Synchronized playback** | Keep viewers on a shared timeline with automatic drift correction. |
| **Private rooms** | Create a screening room and invite friends using a six-character code. |
| **Live conversation** | Send chat messages and voice notes, or join a voice room. |
| **Media library** | Save titles and organize the room's playback queue. |
| **Flexible playback** | Open supported YouTube, HLS, MP4 and WebM links. |
| **Across devices** | Use the web companion or the native Android experience. |

## Getting started

### Web

The web app uses HTML, CSS and JavaScript modules. From the repository root, start a local server:

```bash
python3 -m http.server 8080 --directory web
```

Open [http://localhost:8080](http://localhost:8080). The app loads its Firebase configuration from `web/config.js` and requires an internet connection for shared features.

### Android

Open the project in Android Studio, or build the debug app with the Gradle wrapper:

```bash
./gradlew :app:assembleDebug
```

Use the Android SDK version declared in `app/build.gradle.kts`. The Android project expects its matching `app/google-services.json` and the debug signing configuration used by the project.

### Project setup

For a separate deployment, configure the Android and web clients to use the same Firebase project and named Firestore database. See `web/config.js`, `firebase.json` and the Android project configuration. Configure your own GitHub Pages deployment and update the published app links to match your repository.

## Project layout

```text
app/                         Native Android app · Kotlin / Compose
web/                         Web companion · HTML / CSS / JavaScript
  assets/                    Web artwork and brand mark
assets/brand/                Syncora logo and README banner
gradle/                      Gradle wrapper and dependency catalog
.github/workflows/           Build and deployment automation
```

## Development

Run Android unit tests with:

```bash
./gradlew :app:testDebugUnitTest
```

Check JavaScript syntax locally with:

```bash
node --check web/app.js
node --check web/motion.js
node --check web/mobile.js
```

GitHub Actions builds Android artifacts and publishes the web companion from the main branch. The latest results are available in [Actions](https://github.com/vedir12/Testjuu/actions).

## Brand assets

<img src="./assets/brand/syncora-mark.svg" width="56" height="56" alt="Syncora mark" />

The Syncora mark uses a flowing S in mint, violet and pink. The vector artwork lives in [assets/brand](./assets/brand).

## Contributing

Open an issue to describe a bug or propose an improvement. For changes, create a branch and open a pull request with a clear summary and testing notes. Screenshots are welcome for visual changes.

---

<div align="center">
  <strong>Syncora</strong><br />
  <sub>Watch together, in sync.</sub>
</div>
