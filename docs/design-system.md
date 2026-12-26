# Syncora design system

Syncora uses a unified cinema-neutral design language synthesized from **Linear**, **Runway**, **Apple**, and **Spotify** patterns (`awesome-design-md`) and refined with **unslop** craft rules across Phone, Foldable, Tablet, Android TV, and Desktop/Web.

The full specification lives in [`DESIGN.md`](../DESIGN.md).

## Surfaces & accents

- **Dark canvas (default)**: obsidian-graphite ladder (`#0B0C0E` canvas → `#121417` surface → `#181B20` raised → `#21252C` hover) with `1px` quiet hairlines (`rgba(244, 242, 238, 0.08)`).
- **Light canvas**: calm warm paper (`#F6F6F4` canvas → `#FFFFFF` surface → `#ECECE8` raised → `#141517` ink).
- **Primary action**: high-contrast warm ivory (`#F4F2EE` / `#0B0C0E` ink) in dark mode and deep graphite (`#141517` / `#FFFFFF` ink) in light mode.
- **Accent**: restrained cinema vermilion (`#E85D3F` dark / `#C84326` light) reserved strictly for the brand mark, progress scrubber fill, active tab indicator, and selected states.
- **Semantic colors**: emerald (`#2EC282`) strictly for live sync/connection status; amber (`#E5A43B`) strictly for drift/ducking; crimson (`#E05252`) strictly for errors, destructive actions, and recording indicators.

## Adaptive navigation & controls

- **Phone (`< 680dp` Android / `<= 679px` Web)**: single-column layout, `44px+` touch targets, minimal top bar, and safe-area-aware bottom controls.
- **Foldable (Book & Tabletop)**: Jetpack WindowManager (`FOLDABLE_TABLETOP` / `FOLDABLE_BOOK`) on Android and CSS viewport-segment media queries on Web respect the physical hinge gap.
- **Tablet (`>= 680dp` Android / `680px – 1279px` Web)**: adaptive side `NavigationRail` on Android and multi-column room grids.
- **Android TV / 10-foot (`UI_MODE_TYPE_TELEVISION` / `>= 1920px` / `data-tv-mode="true"`)**: expanded rail, `48dp+` D-pad targets, crisp `#F4F2EE` focus halo, overscan-safe padding, and auto-hiding player controls.
- **Desktop / Web (`>= 1280px`)**: asymmetric split hero, `1440px` max-width workspace shell, clean keyboard shortcut keycaps, and restrained GSAP motion (`web/scripts/motion-gsap.js`).

Web tokens, responsive breakpoints, and component overrides live in `web/styles/design-system.css`. Android colors, typography, motion, and adaptive navigation live in `app/src/main/java/com/syncora/app/ui/`.
