# Syncora design system

Syncora uses a unified **Smoked Gray Liquid Glass** design language across Phone, Foldable, Tablet, Android TV, and Desktop/Web, informed by modern streaming ergonomics (Apple TV / tvOS Liquid Glass, Infuse, Netflix, and Material 3 Adaptive).

## Surfaces

- Base canvas: smoked charcoal gray (`#121418` web, `#16191F` Android) with subtle ambient depth — no stark white or crushed pure black backgrounds.
- Glass panels: translucent smoked gray (`rgba(38, 43, 52, 0.72)` web, `GlassDarkSurface` / `GlassDarkElevated` on Android) with `1px` specular top edge highlights and frosted blur on the web.
- Soft metallic gray alternative: Android's secondary light mode option uses calm metallic gray (`#D4D8E0` / `#E0E3EA`) instead of harsh white.
- Accents: brushed silver (`#D8DEE8`) for primary actions and TV/keyboard focus halos; emerald (`#34D399`) strictly for live sync/connection status; crimson (`#EF4444`) strictly for errors, destructive actions, and recording indicators.

## Adaptive navigation & controls

- **Phone (`< 680dp` Android / `<= 900px` Web)**: floating smoked-glass bottom navigation capsule within thumb reach, minimal top bar, and a single corner action button.
- **Foldable & Tablet (`>= 680dp` Android)**: adaptive frosted glass side `NavigationRail` (icon rail on medium, expanded labeled rail on large screens) and multi-column room grids.
- **Android TV (`UI_MODE_TYPE_TELEVISION`)**: expanded glass side rail, `48dp+` D-pad targets, high-contrast luminous silver `tvFocusHalo`, and clean auto-hiding player controls.
- **Desktop / Web (`>= 901px`)**: fixed translucent smoked-glass sidebar, blurred topbar, rounded glass room stage with consolidated player controls, and high-visibility `:focus-visible` outlines.
- **Settings**: grouped calm glass cards with collapsible advanced TURN relay configuration so everyday settings remain effortless to scan.

Web overrides live in `web/styles/reference-theme.css`. Android colors, glass modifiers, and adaptive navigation live in `app/src/main/java/com/example/ui/`.
