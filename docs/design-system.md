# Syncora design system

Syncora combines the restrained, image-led presentation of [DJI](https://github.com/kwakseongjae/oh-my-design/tree/main/design-md/dji) with the neutral interface hierarchy of [Expo](https://github.com/kwakseongjae/oh-my-design/tree/main/design-md/expo).

## Surfaces

- Use a cinematic dark canvas and full-bleed photography for the web introduction and video playback.
- Use off-white `#f0f0f3` backgrounds, white panels, and fine gray borders in the workspace.
- Keep the silver Syncora mark on a dark backing where the background is light.
- Use near-black for primary actions and blue for links and keyboard focus.

## Typography and controls

- Use the platform sans-serif stack, compact navigation, and clear heading levels.
- Use rounded primary actions and moderately rounded cards.
- Keep layouts spacious and adapt navigation to a bottom bar on small screens.
- Preserve the user's selected Android theme. New installations start in light mode.

## Motion and accessibility

- Use short, restrained transitions on imagery and interactive controls.
- Honor reduced-motion preferences on the web.
- Keep text legible over imagery with a dark gradient and visible focus states.

Web overrides live in `web/styles/reference-theme.css`. Android colors and shapes live in `app/src/main/java/com/example/ui/theme`.
