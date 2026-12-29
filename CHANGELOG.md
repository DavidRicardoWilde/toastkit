# Changelog

This changelog follows the version tags in Git. See [all tags](https://github.com/DavidRicardoWilde/toastkit/tags) and [GitHub releases](https://github.com/DavidRicardoWilde/toastkit/releases) for the canonical release history.

## [v0.3.1](https://github.com/DavidRicardoWilde/toastkit/tree/v0.3.1)

- Swift: tapping a toast runs its tap action again on iOS 27. The long-press gesture kept the tap from firing, for a `tapAction` and for the stack's `onTap`.
- Swift Package Manager installs should now use `.upToNextMinor(from: "0.3.1")`; a range from 0.2.0 stops before 0.3 and misses this fix. No Android changes since v0.3.0.

## [v0.3.0](https://github.com/DavidRicardoWilde/toastkit/tree/v0.3.0)

- First stable Android release, on JitPack as `com.github.DavidRicardoWilde:toastkit:v0.3.0`. Same code as v0.3.0-beta.1. No Swift changes since v0.2.0.

## [v0.3.0-beta.1](https://github.com/DavidRicardoWilde/toastkit/tree/v0.3.0-beta.1)

- The Android library is now on JitPack as `com.github.DavidRicardoWilde:toastkit:v0.3.0-beta.1`, built from `android/` by the new `jitpack.yml`. No Swift changes since v0.2.0.

## [v0.2.0](https://github.com/DavidRicardoWilde/toastkit/tree/v0.2.0)

- The first stable 0.2 release: everything in v0.2.0-beta.1 and v0.2.1-beta.1, plus the changes below.
- Added an Agent Skill in `skills/toastkit/` for Claude Code, Codex, Cursor, GitHub Copilot, Gemini CLI and other agents, installable with `npx skills add DavidRicardoWilde/toastkit` or as a Claude Code plugin, plus `llms.txt`, `llms-full.txt` and an AI agents page in every docs language.
- Added an Android port in `android/`: a Kotlin and Jetpack Compose library module (`io.github.davidricardowilde:toastkit`) with the same card, stack, gestures, timing, removals and progress toasts, its unit tests, and a five-tab demo app.
- Renamed the repository from `swiftui-toastkit` to `toastkit`. The old URL redirects; Swift Package Manager users who switch to the new URL should change `package: "swiftui-toastkit"` to `package: "toastkit"`.

## [v0.2.1-beta.1](https://github.com/DavidRicardoWilde/toastkit/tree/v0.2.1-beta.1)

- Added compact, regular, and large `ToastMetrics` presets.
- Added progress toasts, async progress reporting, cancellation, completion, and retry.
- Added batch dismissal, dismissal scopes, and fade, slide, and trail removal options.
- Added `ToastTheme.statusTint` for mapping an app palette to toast statuses.
- Added the Xcode demo app, including sizing, dismissal, and progress examples.

## [v0.2.0-beta.1](https://github.com/DavidRicardoWilde/toastkit/tree/v0.2.0-beta.1)

- Added immediate swipe hints, vertical swipe actions, and mirrored top placement.
- Lifted the action track clear of the thumb during press-and-hold interaction.
- Added platform demo examples and multilingual documentation.

## [v0.1.0](https://github.com/DavidRicardoWilde/toastkit/tree/v0.1.0)

- First tagged release of ToastKit: stacked, swipeable SwiftUI toasts with timing, configurable styles and themes, placement, and accessibility support.
