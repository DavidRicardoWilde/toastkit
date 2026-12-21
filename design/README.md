# ToastKit design files

An [Elyx](https://elyx.design) project that redraws ToastKit, both demo apps and the docs site from the code. The code stays the source of truth: when a default, colour or metric changes in `Sources/ToastKit` or `android/toastkit`, update the matching token or component here in the same pull request.

Open the repository root in Elyx (`elyx.json` lives there), or use the CLI:

```bash
npx @elyx-design/cli diagnostics            # errors and warnings for every file
npx @elyx-design/cli render design/ios/iOS.elyx -o ios.png --max-size 4000
```

## Layout

| Path | What it holds |
| --- | --- |
| `Components.elyx` | Canvas: every shared component, light and dark, with iOS and Android type. |
| `ios/iOS.elyx` | Canvas: every iOS demo screen and state, light row then dark row, then the watch app. |
| `android/Android.elyx` | Canvas: every Android demo screen and state, light and dark. |
| `docs/Docs.elyx` | Canvas: the docs site (home light, dark and mobile, and the Sizes page). |
| `tokens/` | Shared tokens. `colors.elyx` is `ToastTheme.standard` as the glass style draws it (light), `colors-dark.elyx` the dark values, plus the Brand theme and the demo's banner style. `metrics.elyx` holds the three `ToastMetrics` presets, the stack and track geometry. `fonts*.elyx` and `widths*.elyx` switch between SF Pro on a 402 pt iPhone and Roboto on a 412 dp phone. |
| `components/` | The toast itself: `type` (title, message, percent, detail, track labels), `glyph` (the status chip), `card` (glass, plain, brand and banner styles in every status, size and state), `progress` (bar, Cancel/Retry, every progress phase), `track` (the press-and-hold action track, horizontal and vertical), `stack` (depth, peek, lifted), `removal` (fade, slide, trail and the fling). |
| `ios/`, `android/` | Platform chrome (`components/chrome.elyx`: forms, toggles, segmented controls, tab and navigation bars), platform colours (`tokens/`) and the demo screens (`screens/`). |
| `docs/` | Docs site tokens from `docs/src/styles/global.css`, its building blocks and pages. |
| `assets/` | Icons and fonts (Roboto, DM Sans, DM Mono and Playfair Display, all under the OFL). |

Every top-level layer has a `doc` that says which state it shows, and `meta.code` points at the file it was drawn from.

## Contexts

- `appearance="dark"` swaps every colour token for its dark value.
- `platform="android"` swaps fonts and widths for Android. Shared components render as iOS by default; Android screens set the context for their whole file.

## Known gaps

- SF Symbols can't ship in the repository, so icons are Material Symbols stand-ins (the same paths `ToastSymbols.kt` draws on Android).
- Install SF Pro on your Mac to see iOS text at its real width. Without it Elyx falls back to another face and some single-line titles wrap.
- Glass is drawn as a translucent fill with a sheen and gradient edge; a canvas has no live backdrop to blur.
- Motion (removal, track, stack) is shown as key frames side by side.
