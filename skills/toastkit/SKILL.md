---
name: toastkit
description: Adds stacked, swipeable toast notifications and progress toasts to SwiftUI (iOS 17+) and Jetpack Compose (Android 8.0+) apps with ToastKit. Use when the user wants toasts, snackbars, in-app banners, "Saved"/"Undo" messages, swipe-to-dismiss notifications, or upload/sync progress that turns into a result, or mentions ToastKit, ToastCenter or .toasts(_:).
license: MIT
metadata:
  library-version: "0.2.1-beta.1 (Swift), 0.3.0-beta.1 (Android)"
  repository: https://github.com/DavidRicardoWilde/toastkit
---

# ToastKit

ToastKit shows toasts as a stack: the newest in front, older ones peeking behind. A
`ToastCenter` holds the toasts and their timing; `.toasts(center)` (SwiftUI) or
`Toasts(center) { … }` (Compose) draws the stack; every gesture runs a `ToastAction`;
a `ToastStyle` draws each card (frosted glass by default).

## Workflow

1. **Find the platform.** An Xcode project or `Package.swift` means SwiftUI; a Gradle
   build with Compose means Android. Do both if the app has both.
2. **Install** (skip if `ToastKit` / `io.github.davidricardowilde.toastkit` is already imported):
   - Swift Package Manager: `https://github.com/DavidRicardoWilde/toastkit.git`,
     `exact: "0.2.1-beta.1"`, product `ToastKit`, package `toastkit`. Use the exact
     pre-release: progress toasts, groups, removals and sizes are not in 0.1.x, and SwiftPM
     never picks a pre-release from a range. For an Xcode project with no `Package.swift`,
     tell the user to add it under **File › Add Package Dependencies…** unless you can edit
     the project safely.
   - Gradle: not on Maven Central yet. Clone the repository next to the app, add
     `includeBuild("../toastkit/android")` to the app's `settings.gradle.kts`, and depend on
     `implementation("io.github.davidricardowilde:toastkit:0.3.0-beta.1")`. It needs
     compileSdk 37, Kotlin 2.3 and Compose BOM 2026.09.00 or later; minSdk 26. If the app is
     older, tell the user instead of downgrading the library.
3. **Create one center** high in the app and share it.
4. **Attach the stack** once, to the screen whose bottom (or top) the toasts belong to.
5. **Present** from actions, and use progress toasts for work that takes a while.
6. **Build**, and say where the toasts appear.

## SwiftUI

```swift
import SwiftUI
import ToastKit

struct ContentView: View {
    @State private var toasts = ToastCenter()

    var body: some View {
        Button("Save") {
            toasts.present(.normal, title: "Saved")
        }
        .toasts(toasts)
    }
}
```

```swift
toasts.present(.warning, title: "Low storage", message: "Free up space to keep syncing.")

toasts.present(ToastMessage(
    status: .notification,                 // .normal, .warning, .error, .notification
    title: "Moved to Trash",
    message: "Tap to undo",
    icon: .system("trash"),
    duration: 6,                           // .automatic (4 s), seconds, or .indefinite
    tapAction: ToastAction(id: "undo", title: "Undo") { toast in store.undo() }
))

// Work that takes a while: a bar, Cancel, and the result in place.
let url = try await toasts.withProgress(title: "Uploading video", group: "upload") { report in
    try await uploader.upload(file) { sent, total in report(.bytes(sent, of: total)) }
}
```

## Jetpack Compose

```kotlin
import io.github.davidricardowilde.toastkit.*

@Composable
fun Screen() {
    val toasts = remember { ToastCenter() }

    Toasts(toasts) {
        Button(onClick = { toasts.present(ToastStatus.Normal, title = "Saved") }) {
            Text("Save")
        }
    }
}
```

```kotlin
toasts.present(ToastStatus.Warning, title = "Low storage", message = "Free up space to keep syncing.")

toasts.present(ToastMessage(
    status = ToastStatus.Notification,
    title = "Moved to Trash",
    message = "Tap to undo",
    icon = ToastIcon.Vector(Icons.Filled.Delete),
    duration = ToastDuration.seconds(6),
    tapAction = ToastAction(id = "undo", title = "Undo") { toast -> store.undo() },
))

// In a coroutine:
val url = toasts.withProgress(title = "Uploading video", group = ToastGroup("upload")) { report ->
    uploader.upload(file) { sent, total -> report(ToastProgress.bytes(sent, of = total)) }
}
```

## Rules that prevent the common mistakes

- **One center, one stack.** Create the center once (`@State private var toasts =
  ToastCenter()` at the root, then pass it down or with `.environment(toasts)`; Compose:
  `remember { ToastCenter() }` high up, passed down). Attach one stack per center: two
  stacks drawing the same center both draw every exit.
- **Attach inside a tab, not around the `TabView`**, so the stack sits above the tab bar
  through the safe area. Mark any other bar the safe area doesn't know about, such as a
  custom tab bar or mini player, with `.toastObstruction()` / `Modifier.toastObstruction()`;
  if that bar and the stack are siblings, add `.toastObstructionScope()` on a view that
  contains both.
- **Modifier order (SwiftUI):** `.toastStyle`, `.toastTheme`, `.toastMetrics`,
  `.toastSwipeHints`, `.toastRemoval` and `.onToastAction` are environment modifiers: put
  them after `.toasts(_:)`, or higher. Compose: wrap in `ToastEnvironment(style =, theme =,
  metrics =, swipeHints =, removal =, onToastAction =) { … }`.
- **Titles are plain strings, not localization keys.** Swift: `String(localized: "toast.saved")`;
  Compose: `stringResource(…)` or `context.getString(…)`. Built-in labels (Delete, Later,
  Retry, Cancel…) ship in en, zh-Hans, zh-Hant and ja.
- **Updating, not stacking:** present a `ToastMessage` with the same `id` to change a card
  in place. Ids are `UUID` in Swift and `String` in Kotlin.
- **Default gestures:** swipe toward leading deletes, toward trailing postpones ("Later":
  it returns the next time the stack appears). Taps pass through unless the toast has a
  `tapAction` or the stack has `onTap`. Change with `swipeActions:`
  (`ToastSwipeActions(leading:trailing:up:down:)`, `.disabled`).
- **Progress toasts:** prefer `withProgress`, which finishes the card from the operation's
  result or error. With `track(title:)`, keep the handle and end with exactly one of
  `succeed`, `fail` or (after `onCancel`) `finishCancelled`; Swift abandons a released
  handle, Android never finishes it. Dismissing a running card only hides it; cancel with
  `handle.cancel()` or `cancelProgress(group:)`. Retry: call `fail(_:retry:)` and start the
  new run with the **same id**, synchronously.
- **Swift concurrency:** the center and handles are `@MainActor`; the `withProgress`
  operation runs off the main actor, so capture only `Sendable` values. `report` may be
  called from any thread.
- **Don't** reference `toasts.dismiss` unapplied (overloaded); call `dismiss(id:)`,
  `dismiss(group:)`, `dismissTopmost()` or `dismissAll()`.
- **Platforms:** Apple support is iOS 17+ (iPadOS included) only; don't add macOS,
  watchOS, visionOS or tvOS targets for it. No dependencies beyond SwiftUI / Compose.

## More

Read [references/api.md](references/api.md) for presenting and durations, dismissing
(groups, scopes, removal animations), progress toasts (values, handle, `withProgress`,
Foundation `Progress`, retry, cancel, options), actions and the press-and-hold track,
styling and themes, placement, sizes, and testing with a fake scheduler, on both
platforms. Full guide: https://github.com/DavidRicardoWilde/toastkit#readme ·
Android differences: https://github.com/DavidRicardoWilde/toastkit/blob/main/android/README.md ·
docs: https://toastkit.studio.gluttongk.com
