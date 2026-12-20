# Repository Guidelines

## Project Structure & Module Organization

ToastKit is a Swift Package that exposes one `ToastKit` library product. Production code is in `Sources/ToastKit/`; keep each public type in a focused file (for example, `ToastCenter.swift` or `ToastStyle.swift`). Package-owned localized strings live in `Sources/ToastKit/Resources/<locale>.lproj/Localizable.strings`. API documentation is in `Sources/ToastKit/ToastKit.docc/`. Tests mirror features in `Tests/ToastKitTests/`, while `DocumentationExamples.swift` compiles README snippets against the public API. `Examples/ToastKitDemo/` holds the demo app: a hand-maintained, committed Xcode project with one multiplatform target (`ToastKitDemo`: iOS, macOS, visionOS) and a standalone watch app (`ToastKitDemoWatch`). Edit the project by hand; do not regenerate it.

`android/` is a separate Gradle build that ports the package to Kotlin and Jetpack Compose: the `toastkit` library module (`android/toastkit/src/main/kotlin/io/github/davidricardowilde/toastkit/`, tests in `android/toastkit/src/test/`) and the `demo` app. Keep its public API and behaviour in step with the Swift sources, and record any deliberate difference in the parity table in `android/README.md`.

The package supports iOS 17+ (iPadOS included) with Swift 5.10; `Package.swift` declares no other Apple platform while testing is limited to iOS. It deliberately has no dependencies beyond SwiftUI.

`skills/toastkit/` is an Agent Skill (`SKILL.md` and `references/api.md`) that teaches coding agents in *other* projects to use the library; `.claude-plugin/marketplace.json` publishes the same folder as a Claude Code plugin, and the docs site builds `llms.txt` and `llms-full.txt` from the skill and both READMEs (`docs/src/llms.ts`).

`design/` is an Elyx project (`elyx.json` at the root) that redraws the library, both demo apps and the docs site: shared tokens and toast components, iOS and Android chrome and demo screens, and one canvas per platform. See `design/README.md`. When a default, colour, metric or demo screen changes, update the matching design file in the same pull request and run `npx @elyx-design/cli diagnostics`.

## Build, Test, and Development Commands

- `swift build` — compile the library and catch public-API build errors.
- `swift test` — run the XCTest suite, including README example compilation.
- `swiftlint` — check `Sources/` and `Tests/` using `.swiftlint.yml`; install SwiftLint locally if the command is unavailable.
- `cd android && ./gradlew :toastkit:testDebugUnitTest :demo:assembleDebug` — test the Android library and build its demo.
- Open `Examples/ToastKitDemo/ToastKitDemo.xcodeproj` and build or run the `ToastKitDemo` or `ToastKitDemoWatch` scheme.

Run `swift test` before opening a pull request. Use an Xcode scheme derived from `Package.swift` when manually exercising gestures or accessibility on a supported simulator or device.

## Keeping the agent docs accurate

When a public API, default, version or install step changes, update the README, `skills/toastkit/SKILL.md`, `skills/toastkit/references/api.md`, and the `version` in `.claude-plugin/marketplace.json` in the same pull request. Every snippet in the skill must compile against the current sources on both platforms. Keep `SKILL.md` under 500 lines and its `name` equal to its folder name. `claude plugin validate .` checks the plugin manifest.

## Coding Style & Naming Conventions

Follow the existing Swift style: four-space indentation, braces on the declaration line, and one focused responsibility per type. Use `UpperCamelCase` for types and `lowerCamelCase` for functions, properties, and enum cases. Prefer descriptive API labels, such as `dismissTopmost()` and `visibleDepth`.

Keep model logic independent of rendering where possible: Foundation/Observation types define behavior, while SwiftUI views compose the interaction and appearance layers. Add DocC-style `///` documentation to public APIs and preserve accessibility-aware behavior. Do not introduce force casts or force tries; SwiftLint enforces both.

## Testing Guidelines

Use XCTest with `@testable import ToastKit`. Name tests `test<ExpectedBehavior>()`, e.g. `testNewestToastBecomesTopmost`. Cover behavior changes with deterministic tests; inject a `ToastScheduling` fake for timing rather than sleeping. Update `DocumentationExamples.swift` or README snippets when a public API changes. Keep the demo in `Examples/ToastKitDemo/` building too: they use the public API the same way an app would.

## Commit & Pull Request Guidelines

Use short, imperative commit subjects consistent with history, such as `Add MIT License`. Keep each commit narrowly scoped. Pull requests should explain the behavioral change, list validation performed (normally `swift test` and `swiftlint`), link related issues when present, and include screenshots or recordings for visible SwiftUI interaction changes.
