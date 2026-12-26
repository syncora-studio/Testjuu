# Syncora Design System

Direction synthesized from **VoltAgent/awesome-design-md** (**Linear** software precision × **Runway** cinema-first darkness × **Apple** gallery clarity & light mode × **Spotify** tactile media transport ergonomics) and disciplined by **heydamir/unslop** craft rules.

## Visual Character

Syncora is a private screening room shared across phones, foldables, tablets, desktops, and Android TV. The chrome stays quiet and nearly invisible so the video frame, room thumbnails, and people's voices carry the color and warmth.

- **Surfaces**: Tinted neutral obsidian-graphite ladder — zero purple casts, zero neon glows, zero hue gradients on UI surfaces.
- **Depth**: Achieved through surface steps and `1px` quiet hairlines (`rgba(244, 242, 238, 0.08)` dark / `rgba(20, 21, 23, 0.09)` light). Soft neutral elevation is reserved strictly for floating overlays (modals, dropdowns, floating fullscreen HUD).
- **Primary Action**: Crisp warm ivory pill (`#F4F2EE`) with deep obsidian ink (`#0B0C0E`) in dark mode, and deep graphite (`#141517`) with pure white ink (`#FFFFFF`) in light mode (>14:1 contrast).
- **Brand Accent**: Restrained cinema vermilion (`#E85D3F` dark / `#C84326` light), used sparingly for the brand mark, active playback scrubber fill, selected indicator bars, and active tab underlines.
- **Semantic Colors**:
  - Live / In sync: `#2EC282` (dark) / `#16794F` (light)
  - Warning / Drift / Ducking: `#E5A43B` (dark) / `#9A630A` (light)
  - Error / Destructive / Recording: `#E05252` (dark) / `#B83232` (light)

## Color Tokens

| Role | Dark | Light | Usage |
| --- | --- | --- | --- |
| `canvas` | `#0B0C0E` | `#F6F6F4` | App background, TV overscan safe canvas |
| `surface` | `#121417` | `#FFFFFF` | Cards, panels, sidebar, header |
| `surface-raised` | `#181B20` | `#ECECE8` | Inputs, secondary buttons, controls |
| `surface-hover` | `#21252C` | `#E2E2DC` | Hover / active states |
| `hairline` | `rgba(244,242,238,0.08)` | `rgba(20,21,23,0.09)` | Card borders, dividers |
| `hairline-strong` | `rgba(244,242,238,0.16)` | `rgba(20,21,23,0.18)` | Focused/active borders, inputs |
| `ink` | `#F4F2EE` | `#141517` | Primary headlines, labels, body |
| `ink-2` | `#B0B3BA` | `#52565E` | Secondary copy, inactive nav |
| `ink-3` | `#7A7F8A` | `#6E737D` | Metadata, hints, timestamps |
| `cta-bg` / `cta-ink` | `#F4F2EE` / `#0B0C0E` | `#141517` / `#FFFFFF` | Primary button |
| `accent` | `#E85D3F` | `#C84326` | Scrubber fill, active indicator, brand mark |
| `sync` | `#2EC282` | `#16794F` | Live sync & speaking state only |
| `amber` | `#E5A43B` | `#9A630A` | Drift & audio ducking state only |
| `danger` | `#E05252` | `#B83232` | Errors, destructive actions, recording |

## Typography

- **UI Family (Latin / Global)**: `Plus Jakarta Sans`, `system-ui`, `-apple-system`, sans-serif, with multi-script fallbacks (`Noto Sans`, `PingFang SC`, `Hiragino Sans`, `Apple SD Gothic Neo`, `Noto Sans Devanagari`).
- **UI Family (Arabic / RTL)**: `IBM Plex Sans Arabic`, `Plus Jakarta Sans`, system-ui, sans-serif.
- **Mono Family**: `JetBrains Mono` strictly for 6-character room codes, friend codes, timecodes (`00:42 / 02:32`), and drift diagnostics (`+12ms`), always with `font-variant-numeric: tabular-nums`.
- **Weights**: `400` (regular), `500` (medium), `600` (semibold). Avoid heavy `700–900` shouty display weights.
- **Casing & Tracking**: Sentence case everywhere. Tight tracking (`-0.02em` to `-0.03em`) only on large Latin display headlines (`>= 28px`). Strictly `letter-spacing: 0` on Arabic (`[dir="rtl"]`, `[lang="ar"]`). No italic emphasis.
- **Spacing Scale**: 4px grid (`4, 8, 12, 16, 20, 24, 32, 40, 48, 64, 80, 96`).

## Multi-Device & Adaptive Layout

| Form Factor | Breakpoint / Detection | Layout Behavior |
| --- | --- | --- |
| Compact Phone | `<= 480px` (`320px+` safe) | Single-column, `44px` min tap targets, floating bottom-safe controls, zero horizontal overflow |
| Large Phone / Cover | `481px – 679px` | Compact top bar, stacked hero preview, 1–2 column grids |
| Foldable Tabletop | `vertical-viewport-segments: 2` / Android `FOLDABLE_TABLETOP` | Video stage locked cleanly in top pane above the hinge; chat/transport docked below |
| Foldable Book | `horizontal-viewport-segments: 2` / Android `FOLDABLE_BOOK` | Two-pane split respecting the physical hinge gap |
| Tablet | `680px – 1279px` / Android `TABLET_EXPANDED` | Adaptive 2–3 column grids, side rail on Android, comfortable touch spacing |
| Desktop | `1280px – 1919px` | Asymmetric split hero (55/45), 1440px max-width shell, keyboard shortcut keycaps |
| 4K / TV (10-foot) | `>= 1920px` / `data-tv-mode="true"` / `UI_MODE_TYPE_TELEVISION` | Overscan-safe padding, `48–56px` D-pad targets, crisp high-contrast `#F4F2EE` focus ring with subtle `1.02` lift |

## Motion Rules (Web GSAP + Android Compose)

- **Single curve**: `power3.out` (`cubic-bezier(0.22, 1, 0.36, 1)`) on Web; `FastOutSlowInEasing` on Android.
- **No slop motion**: No infinite pulsing splash rings, no glowing blobs, no bouncing springs on buttons, no magnetic cursor sheen gradients.
- **GPU only**: Animate `transform` and `opacity` only; never animate layout width/height/margin.
- **Reduced motion**: Immediate bypass when `prefers-reduced-motion: reduce` is active.
- **Duration discipline**: Micro-interactions `140–180ms`, entrances `260–420ms`, modals `220ms`.

## Unslop Copy Guardrails

- Sentence case across all supported languages (`en`, `ar`, `fr`, `es`).
- No exclamation marks in interface chrome.
- No trailing periods on headlines, buttons, labels, badges, or single-line captions.
- No hype words (`effortlessly`, `unreal`, `magic`, `seamless`, `revolutionize`).
- Zero emoji in UI chrome — use uniform `1.5–1.8px` line icons from one set.
- Every visible string, placeholder, `title`, and `aria-label` is bound to `i18n.js` (`data-i18n*`).

## Do's and Don'ts

- **Do** keep chrome achromatic so video frames and posters stand out.
- **Do** use logical CSS properties (`margin-inline`, `padding-inline`, `inset-inline`) for seamless RTL mirroring.
- **Do** preserve `tabular-nums` for every code, timer, counter, and latency readout.
- **Don't** add nested `backdrop-filter` blur layers (cap at header, modal scrim, and fullscreen HUD).
- **Don't** add colored box-shadows, neon borders, or radial color washes behind content.
- **Don't** hardcode untranslated English strings in HTML or JS templates.
