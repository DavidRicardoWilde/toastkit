# ToastKit API reference

Swift first; the Kotlin spelling follows the table at the end. Swift 0.2.1-beta.1 and
Android 0.3.0-beta.1 have the same features, except where the Android notes say otherwise.

## Presenting

`ToastMessage` properties:

| Property | Default | Meaning |
| --- | --- | --- |
| `id` | new `UUID` | Presenting an id already showing refreshes that card in place. |
| `status` | `.normal` | `.normal`, `.warning`, `.error`, `.notification`: colours, glyph and haptic. |
| `title` | — | First line (`String`). |
| `message` | `nil` | Second line, clamped to two lines by the default style. |
| `icon` | `nil` | `.system("sf.symbol")`, `.asset("name", bundle:)`. |
| `duration` | `.automatic` | The center's `defaultDuration` (4 s), a number of seconds, or `.indefinite`. |
| `tapAction` | `nil` | What a tap does. |
| `swipeActions` | `.standard` | Leading `.delete`, trailing `.later`. |
| `group` | `nil` | A `ToastGroup` such as `"upload"`, to dismiss related toasts together. |

```swift
let syncID = UUID()
toasts.present(ToastMessage(id: syncID, title: "Syncing 3 items…", duration: .indefinite))
toasts.present(ToastMessage(id: syncID, title: "Synced"))        // replaces it in place

let toasts = ToastCenter(defaultDuration: 6, visibleDepth: 2, capacity: 8)
```

Durations count time seen in front: only the front toast counts down, the one beneath
starts its full countdown when it surfaces, and the clock pauses while a finger is on the
stack or the app is in the background. Past `capacity` (5) the oldest timed toasts go
first, so `.indefinite` ones survive bursts.

## Dismissing

```swift
toasts.dismiss(id: savedID)                                   // showing or postponed
toasts.dismissTopmost()
toasts.dismiss(group: "upload")                               // returns how many
toasts.dismiss(group: "upload", removal: .slide(.trailing))
toasts.dismiss(removal: .trail()) { $0.status == .error }
toasts.dismissAll(removal: .trail(), scope: .everywhere)      // postponed too

ContentView().toasts(toasts).toastRemoval(.trail())           // default for every removal
```

Scopes: `.onScreen` (default for `dismissAll`), `.postponed`, `.everywhere` (default for
the others). Removals: `.fade` (default), `.slide(direction)`, `.trail(direction)`.
Directions: `.towardAnchor` (default), `.awayFromAnchor`, `.inPlace`, `.top`, `.bottom`,
`.leading`, `.trailing`, `.degrees(_:)`, `.vector(dx:dy:)`. Reduce Motion turns every
removal into a cross-fade. Dismissing a running progress toast hides it; the work goes on.

## Progress toasts

```swift
handle.update(.indeterminate)
handle.update(.fraction(0.4, subtitle: "Resizing"))
handle.update(.bytes(12_000_000, of: 30_000_000))   // "12 MB of 30 MB"
handle.update(.items(3, of: 10))                    // "3 of 10"

let handle = toasts.track(title: "Syncing", group: "sync")   // never times out
handle.update(fraction: 0.8)
handle.update(title: "Waiting for network…")
handle.succeed(ToastProgressResult(title: "Synced", message: "10 items"))
handle.fail(ToastProgressResult(message: "No connection")) { send(toasts, id: id) }

let url = try await toasts.withProgress(
    title: "Uploading video",
    group: "upload",
    success: { _ in ToastProgressResult(title: "Uploaded") },
    failure: { _ in ToastProgressResult(title: "Upload failed") },
    operation: { report in
        try await uploader.upload(file) { sent, total in report(.bytes(sent, of: total)) }
    }
)

toasts.track(task.progress, title: "Downloading")      // Foundation Progress, iOS only
handle.cancels(uploadTask)                              // Cancel cancels the Task
toasts.cancelProgress(group: "upload")
toasts.isTracking(id: handle.id)
```

`withProgress` returns the operation's value and rethrows its error; a `CancellationError`
cancels the card. With a bare `onCancel:` route, call `handle.finishCancelled()` once the
work has stopped; a cancel gives up after `cancellationGrace` (10 s). Retry reuses the card
when the new run uses the same id and starts synchronously inside the retry closure.

`ToastProgressOptions` (`var options = ToastProgressOptions()`, pass `options:`):
`successDuration` (`.automatic`), `failureDuration` (`.seconds(8)`), `resultWhenHidden`
(`.failureOnly`, `.always`, `.never`), `announcements`
(`.milestones(step: 0.25, minimumInterval: 5)`, `.startAndEnd`, `.none`),
`cancellationGrace` (10), `showsCancelledResult` (false), `confirmsCancel` (false),
`swipeActions` (`.progress`: hide both ways; `ToastSwipeActions(leading: .cancelProgress,
trailing: .hideProgress)` to cancel by swiping).

## Actions

```swift
ToastAction(
    id: "archive",                 // defaults to the title
    title: "Archive",
    subtitle: "Keeps a copy",      // on the press-and-hold track
    icon: .system("archivebox"),
    confirmation: "Archived",
    role: .subdued,                // .destructive, .standard, .subdued
    effect: .dismiss               // or .postpone
) { toast in store.archive(toast.id) }

ToastSwipeActions(leading: .delete(title: "Remove"), trailing: .later(title: "Snooze"))
ToastSwipeActions(leading: .delete, trailing: nil)         // one way only
ToastSwipeActions.vertical(up: pin, down: .delete)
ToastSwipeActions(leading: .delete, trailing: .later, up: pin, down: archive)
ToastSwipeActions.disabled

MyScreen().toasts(toasts) { toast in router.open(toast.id) }   // onTap for the stack
MyScreen().toasts(toasts).toastSwipeHints(.immediate)          // show actions as a swipe starts
MyScreen().toasts(toasts).onToastAction { toast, action in
    if action.id == ToastAction.deleteID { analytics.log("toast.deleted") }
}

toasts.postponed; toasts.restorePostponed(); toasts.discardPostponed()
```

Order when an action runs: its handler, then `onToastAction` observers, then its effect.
Built-in ids: `ToastAction.deleteID`, `.laterID`, `.tapID`. Holding the front card ~0.5 s
lifts it onto a track showing every swipe action; VoiceOver offers each by name.

## Styling

```swift
.toastStyle(.glass)            // default
.toastStyle(.plain)            // icon, title, message, nothing else
.toastTheme(ToastTheme(
    titleFont: .headline,
    tint: ToastTheme.statusTint(error: .brandDanger, notification: .brandAccent),
    cornerRadius: 16
))
```

Theme tokens: `material`, `surfaceFill`, `opaqueSurfaceFill`, `borderSubtle`,
`textPrimary`, `textSecondary`, `titleFont`, `messageFont`, `tint`, `cornerRadius`,
`contentPadding`, `shadow`, `edgeInset`, `stackMotion`, `flingMotion`, `snapBackMotion`,
`actionTint`, `actionFadeStart`, `liftedMaterial`, `feedback`. Map an app palette once
(`static let brand = ToastTheme(...)`) and apply it at the root.

Custom style: conform to `ToastStyle` and lay out `configuration.icon`, `.title`,
`.message`, using `.status`, `.isLifted`, `.isTappable`, `.metrics`, `.progress`, `.toast`.
Fill the given width; never handle gestures. Set `static var drawsProgress: Bool { true }`
only if the style draws `configuration.progress?.bar`, `.cancelButton` and `.retryButton`
itself; a style wrapping `.plain` or `.glass` must forward their `drawsProgress`.

## Placement and size

```swift
.toasts(toasts)                                   // bottom of the safe area
.toasts(toasts, placement: .top)
.toasts(toasts, width: .fraction(0.9))            // default 0.6; .points(320) too
.toastMetrics(.compact)                           // .compact, .regular (default), .large
MyTabBar().toastObstruction()                     // lift the stack clear of a custom bar
MiniPlayer().toastObstruction(isPlaying)
NavigationStack { … }.safeAreaInset(edge: .bottom) { MiniPlayer().toastObstruction() }
    .toastObstructionScope()
```

## Testing

```swift
@MainActor
final class FakeScheduler: ToastScheduling {
    var now = Date()
    private var pending: (@MainActor () -> Void)?
    func schedule(after seconds: TimeInterval, action: @escaping @MainActor () -> Void) { pending = action }
    func cancel() { pending = nil }
    func fire() { pending?() }
}
let toasts = ToastCenter(scheduler: FakeScheduler())
```

## Kotlin spelling

| SwiftUI | Jetpack Compose |
| --- | --- |
| `@State var toasts = ToastCenter()` | `val toasts = remember { ToastCenter() }` |
| `.toasts(toasts, placement: .top, width: .fraction(0.9))` | `Toasts(toasts, placement = ToastPlacement.Top, width = ToastWidth.Fraction(0.9f)) { … }` |
| `toasts.present(.warning, title:, message:)` | `toasts.present(ToastStatus.Warning, title =, message =)` |
| `ToastIcon.system("trash")` | `ToastIcon.Vector(Icons.Filled.Delete)`, `ToastIcon.Resource(R.drawable.…)` |
| `duration: 8`, `.indefinite` | `ToastDuration.seconds(8)`, `ToastDuration.Indefinite` |
| `.delete()`, `.later()`, `.hideProgress`, `.cancelProgress` | `ToastAction.delete()`, `ToastAction.later()`, `ToastAction.hideProgress`, `ToastAction.cancelProgress` |
| `ToastSwipeActions(leading:trailing:up:down:)`, `.vertical`, `.disabled` | `ToastSwipeActions(leading =, trailing =, up =, down =)`, `.vertical()`, `.disabled` |
| `group: "upload"` | `group = ToastGroup("upload")` |
| `dismiss(id:)`, `dismiss(group:removal:)`, `dismiss(where:)`, `dismissAll(removal:scope:)` | `dismiss(id)`, `dismiss(group =, removal =)`, `dismiss { … }`, `dismissAll(removal =, scope =)` |
| `.slide(.towardAnchor)`, `.trail(.degrees(-45))` | `ToastRemoval.slide(ToastRemovalDirection.TowardAnchor)`, `ToastRemoval.trail(ToastRemovalDirection.degrees(-45.0))` |
| `track(title:progress:onCancel:)` | `track(title =, progress =, onCancel =)` |
| `try await withProgress(title:) { report in … }` | `withProgress(title =) { report -> … }`, a suspend function |
| `handle.cancels(task)` | `handle.cancels(job)` |
| `.bytes(sent, of: total)`, `report(fraction:)` | `ToastProgress.bytes(sent, of = total)`, `report(fraction)` |
| `.toastStyle`, `.toastTheme`, `.toastMetrics`, `.toastSwipeHints`, `.toastRemoval`, `.onToastAction` | `ToastEnvironment(style =, theme =, metrics =, swipeHints =, removal =, onToastAction =) { … }` or the `LocalToast…` composition locals |
| `struct MyStyle: ToastStyle { func makeBody(configuration:) }` | `object MyStyle : ToastStyle { @Composable override fun Content(configuration) }` |
| `.toastObstruction()`, `toastObstructionScope()` | `Modifier.toastObstruction()`, `ToastObstructionScope { … }` |

Android notes: ids are `String`; sizes are dp; no Foundation `Progress` tracking; a
dropped handle is not tracked, so always call `succeed`, `fail` or `finishCancelled`;
blur behind buried cards needs Android 12+; the stack pauses below lifecycle `RESUMED`.
