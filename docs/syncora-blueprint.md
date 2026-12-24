# Syncora Applet & Ecosystem Blueprint
**Version:** 2.0.0-PROD
**Cloudflare Worker Proxy:** `https://<your-worker>.workers.dev` (optional, configured privately)
**Web App Production URL:** `https://ais-pre-ggt474epqv6is4p3l5jdhp-760198579229.europe-west3.run.app`

---

## 1. Executive Summary & Vision
**Syncora** is a high-performance cross-platform synchronized video watch party and media explorer ecosystem. It unifies Android mobile, Android TV, Chrome/Edge desktop browser extensions, and a responsive web application into a seamless real-time collaborative media viewing experience with advanced ad-shielding, deep stream extraction, and private voice/audio routing.

---

## 2. Core Features & Architecture
- **Real-Time Watch Synchronization (`Firebase Firestore + WebRTC`)**: Millisecond-accurate playback sync (play, pause, seek, playback rate) across mobile, web, and TV with NTP-inspired clock offset correction and sync locks.
- **Deep Video Explorer & Ad Shield**: Automatically sniffs HLS (`.m3u8`), DASH (`.mpd`), MP4, WebM, and 50+ mirror embed platforms (VK Video, OK.ru, Rutube, Mail.ru, etc.), filtering out short clips, tiny files, and ad noise.
- **Cross-Device Library & Import Bridge**: Save videos to a personal Firestore library from any browser extension or web app via `#syncora_import=` base64url hash bridges, allowing instant casting or room creation.
- **TV Quiet Chat & Private Audio Mode**: Designed for Android TV (`UI_MODE_TYPE_TELEVISION`) with D-pad navigation shortcuts (`Menu`/`Bookmark` for Explorer, `PlayPause` media control), suppressed chat overlay popups, and split private audio listening (audio on phone, video on TV).
- **Cloudflare Worker Edge Proxy (Optional)**: Zero-cost serverless edge helper providing SSRF-safe URL probing, CORS metadata extraction, and WebRTC TURN credential relay.

---

## 3. UI/UX Design System
- **Smoked Gray Liquid Glass Theme**: Deep dark charcoal backgrounds (`#101014`, `#18181B`) with frosted glass transluscency, Discord green accents (`#23a55a`), drift amber indicators (`#f59e0b`), and accessibility-compliant touch targets (`min 48.dp`).
- **Canonical Adaptive Layouts**: Adapts dynamically between compact handheld vertical layouts, foldable supporting panes, and side-by-side TV D-pad focus halos.

---

## 4. Prompt for AI Website Designers / Builders
> *"Build a breathtaking, modern landing page and web client dashboard for **Syncora**—a real-time synchronized watch party and video explorer platform. The design should feature a smoked gray liquid glass aesthetic (dark mode charcoal with translucent frosted panels, green and amber glowing status pills), feature showcase sections (Cross-Device Watch Sync, Deep Video Explorer, TV Quiet Chat & Private Audio, and Cloudflare Edge Proxy Integration), live stats, and a 'Launch Web App' CTA linking directly to `https://ais-pre-ggt474epqv6is4p3l5jdhp-760198579229.europe-west3.run.app`. The layout must be fully responsive, mobile-first, and polished with smooth card hovers and glassmorphism."*
