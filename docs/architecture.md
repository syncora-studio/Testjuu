# Syncora architecture

Syncora has two clients and a shared backend. The web client is served as static files. Android uses Kotlin, Jetpack Compose and Media3.

## Components

| Component | Responsibility |
| --- | --- |
| Web application | Room, library, playback and conversation UI orchestration |
| Web content catalog | Showcase copy, sample media and sticker definitions |
| Web voice component | Voice-room lifecycle and audio presentation |
| Web Firebase bridge | Lazy loading of the Firebase SDK |
| Web presentation | Responsive layout, artwork and navigation |
| Android UI | Compose screens for the lobby, room and player controls |
| Android data layer | Room state, media parsing, voice and update checks |
| Shared backend | Room documents, messages and library state |

## Playback flow

1. A participant creates or joins a room using its invite code.
2. The client loads the room's media and subscribes to room state.
3. Playback actions update the shared timeline.
4. Each client compares its local playback position with the room timeline and adjusts playback when needed.
5. Chat and voice are presented alongside the player.

## Web entry points

`web/index.html` loads the application module from `web/scripts/app.js`. The application imports the content, voice and Firebase modules. The public home page uses the separate cinema and mobile scripts. Styles are grouped under `web/styles/`.

## Development checks

Run JavaScript syntax checks for every module and Android unit tests using the Gradle wrapper. GitHub Actions runs the project checks and deploys the web directory to GitHub Pages.
