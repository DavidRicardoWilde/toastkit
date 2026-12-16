# ToastKit for Android

Stacked, swipeable toast notifications for Jetpack Compose: the same design, behaviour and
API shape as the SwiftUI package at the root of this repository.

This folder is a self-contained Gradle build:

| Module | What it is |
| --- | --- |
| `toastkit` | The library: an Android library module published as `io.github.davidricardowilde:toastkit`. |
| `demo` | A Compose app with the same five tabs as the iOS demo: Playground, Styles, Sizes, Dismissal and Progress. |

Android 8.0 (API 26) and later. Kotlin 2.3, Jetpack Compose (BOM 2026.09.00 or later),
compile SDK 37. No dependencies beyond Compose Foundation, AndroidX Lifecycle and
AndroidX Startup.

## Installation

The library is not on Maven Central yet. JitPack builds it from this repository's tags.

**From JitPack.**

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io") {
            content { includeGroup("com.github.DavidRicardoWilde") }
        }
    }
}

// app/build.gradle.kts
dependencies {
    implementation("com.github.DavidRicardoWilde:toastkit:v0.3.0-beta.1")
}
```

**As a local Maven artifact.** From `android/`, run
`./gradlew :toastkit:publishReleasePublicationToMavenLocal`, add `mavenLocal()` to your
repositories and depend on `io.github.davidricardowilde:toastkit:0.3.0-beta.1`.

**As an included build.** Check this repository out next to your app and add
`includeBuild("../toastkit/android")` to your `settings.gradle.kts`; Gradle then
substitutes the same coordinates with the source module.

## Quick start

Keep a `ToastCenter`, wrap your content in `Toasts`, and present.

```kotlin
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

The toast appears at the bottom of the safe drawing area, stays four seconds, and can be
swiped away: left to delete it, right to bring it back the next time `Toasts` enters
composition.

## Running the demo

Open the `android` folder in Android Studio and run the **demo** configuration, or from
the command line:

```sh
./gradlew :demo:installDebug
```

The demo uses the library module directly, so library changes appear on the next build.

## The API, side by side

The Kotlin API follows the Swift one name for name where the languages allow. The full
guide in the [root README](../README.md) applies to both; this table is the translation.

| SwiftUI | Jetpack Compose |
| --- | --- |
| `@State var toasts = ToastCenter()` | `val toasts = remember { ToastCenter() }` |
| `.toasts(toasts, placement: .top, width: .fraction(0.9))` | `Toasts(toasts, placement = ToastPlacement.Top, width = ToastWidth.Fraction(0.9f)) { … }` |
| `toasts.present(.warning, title:, message:)` | `toasts.present(ToastStatus.Warning, title =, message =)` |
| `ToastMessage(…)`, `ToastIcon.system("trash")` | `ToastMessage(…)`, `ToastIcon.Vector(Icons.Filled.Delete)` or `ToastIcon.Resource(R.drawable.…)` |
| `duration: 8`, `.indefinite` | `ToastDuration.seconds(8)`, `ToastDuration.Indefinite` |
| `ToastAction`, `.delete()`, `.later()`, `.hideProgress`, `.cancelProgress` | `ToastAction`, `ToastAction.delete()`, `ToastAction.later()`, `ToastAction.hideProgress`, `ToastAction.cancelProgress` |
| `ToastSwipeActions(leading:trailing:up:down:)`, `.vertical`, `.disabled` | `ToastSwipeActions(leading =, trailing =, up =, down =)`, `.vertical()`, `.disabled` |
| `group: "upload"` | `group = ToastGroup("upload")` |
| `dismiss(id:)`, `dismissTopmost()`, `dismiss(group:removal:)`, `dismiss(where:)`, `dismissAll(removal:scope:)` | `dismiss(id)`, `dismissTopmost()`, `dismiss(group =, removal =)`, `dismiss { … }`, `dismissAll(removal =, scope =)` |
| `.fade`, `.slide(.towardAnchor)`, `.trail(.degrees(-45))` | `ToastRemoval.Fade`, `ToastRemoval.slide(ToastRemovalDirection.TowardAnchor)`, `ToastRemoval.trail(ToastRemovalDirection.degrees(-45.0))` |
| `postpone(id:)`, `restorePostponed()`, `postponed` | `postpone(id)`, `restorePostponed()`, `postponed` |
| `track(title:progress:onCancel:)` → `ToastProgressHandle` | `track(title =, progress =, onCancel =)` → `ToastProgressHandle` |
| `try await withProgress(title:) { report in … }` | `withProgress(title =) { report -> … }`, a suspend function |
| `handle.cancels(task)` | `handle.cancels(job)` |
| `.bytes(sent, of: total)`, `.items(…)`, `report(fraction:)` | `ToastProgress.bytes(sent, of = total)`, `ToastProgress.items(…)`, `report(fraction)` |
| `.toastStyle(.glass)`, `.toastTheme(…)`, `.toastMetrics(.compact)`, `.toastSwipeHints(.immediate)`, `.toastRemoval(…)`, `.onToastAction { … }` | `ToastEnvironment(style =, theme =, metrics =, swipeHints =, removal =, onToastAction =) { … }`, or the matching `LocalToast…` composition locals |
| `struct MyStyle: ToastStyle { func makeBody(configuration:) }` | `object MyStyle : ToastStyle { @Composable override fun Content(configuration) }` |
| `ToastTheme.statusTint(normal:warning:error:notification:)` | `ToastTheme.statusTint(normal =, warning =, error =, notification =)` |
| `.toastObstruction()`, `ToastObstructionScope` | `Modifier.toastObstruction()`, `ToastObstructionScope { … }` |
| `ToastScheduling` | `ToastScheduling`, with `kotlin.time.Duration` |

Sizes are in dp where Swift uses points, and ids are `String`s where Swift uses `UUID`.

## Parity

The card, the glass surface, the stack's depth and peek, the press-and-hold track and its
geometry, the timing rules, removals and progress toasts are ported from the Swift sources
with the same constants, and the model's unit tests are ported with them (`./gradlew
:toastkit:testDebugUnitTest`). Where Android has no direct equivalent, ToastKit does this:

| Area | SwiftUI | Android |
| --- | --- | --- |
| Screen reader | VoiceOver: one element per card, actions in the rotor, hint text | TalkBack: one node per card, actions as custom actions; no separate hint text |
| Reduce Motion | The system setting | **Remove animations** (animator duration scale 0) |
| Increase Contrast | The system setting | **Contrast** above medium, on Android 14 and later |
| Reduce Transparency | The system setting | No system setting; the glass stays translucent |
| Text size | Dynamic Type, capped at `accessibility1` | Font scale, capped at 1.6× (`ToastMetrics.maximumFontScale`) |
| Blur behind buried cards | Always | Android 12 and later; earlier versions fade only |
| Haptics | `sensoryFeedback` | `HapticFeedbackType`, set per status with `ToastTheme.feedback` |
| Background pause | Scene phase | Lifecycle below `RESUMED` |
| Foundation `Progress` tracking | `track(_ progress: Progress)` | Not available; use `track` or `withProgress` |
| Abandoned handles | A dropped handle finishes its card | Not tracked; call `succeed`, `fail` or `finishCancelled` |
| Flick projection | SwiftUI's predicted end translation | A velocity tracker projected 0.25 s ahead |
| Built-in text | English, Simplified and Traditional Chinese, Japanese | The same four, as string resources |
