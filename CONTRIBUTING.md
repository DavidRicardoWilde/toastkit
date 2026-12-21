# Contributing to ToastKit

Thanks for your interest in improving ToastKit. Bug reports, documentation fixes, examples, and focused pull requests are welcome.

## Start a conversation

- Use [GitHub Discussions](https://github.com/DavidRicardoWilde/toastkit/discussions) for questions, design ideas, and general feedback.
- Use [GitHub Issues](https://github.com/DavidRicardoWilde/toastkit/issues/new/choose) for reproducible bugs and specific feature requests.
- For a bug, include a minimal Swift example, reproduction steps, actual and expected behavior, screenshots when useful, and your iOS/iPadOS, device or simulator, Xcode, Swift, and ToastKit versions. The example may intentionally be incorrect or fail to compile if that helps explain the problem.

## Before opening a pull request

- Keep changes focused and describe the behavior they change.
- Follow the existing Swift style and document public APIs with DocC comments.
- Update README or documentation examples when public API usage changes.
- Run `swift test` and `swiftlint` when available; include the results in the pull request.
- For visible SwiftUI changes, include a screenshot or recording.

ToastKit currently supports iOS 17 and later, including iPadOS. Other platforms are not supported while testing is limited to iOS.

## Recording ToastKitDemo

Install FFmpeg with `brew install ffmpeg`. The script uses gifski when it is installed
(`brew install gifski`) and FFmpeg's palette encoder otherwise.

1. Open `Examples/ToastKitDemo/ToastKitDemo.xcodeproj` and run the **ToastKitDemo**
   scheme on an iPhone simulator. Open Playground and clear any visible toasts.
2. From the repository root, run `scripts/record-demo.sh stack-take-1 8 360`.
3. When Simulator reports “Recording started”, tap **Burst of 4**. Let the stack
   settle or press Ctrl-C to finish early. The simulator can omit idle frames
   at the end of a recording.

The arguments are the asset name, seconds, width in pixels and an optional simulator
UDID. Use `xcrun simctl list devices booted` to choose a UDID if several devices are
running. The script records only the simulator display.

Raw clips stay in `.build/recordings/`. GIFs go to `docs/public/images/demos/` with
the exact name used by `SimulatorCapture`. Choose a new name for each take. For a
preview outside the site, set `DEMO_DIR`. To make a smaller GIF from the same clip,
or convert a window recording made with Shift-Command-5 on macOS, run:

```sh
FPS=6 DEMO_DIR=/tmp/toastkit-preview scripts/record-demo.sh --convert stack-small .build/recordings/stack-take-1.mov 320
```

Conversion defaults to 720 pixels wide and recording to 360. Both use 15 fps by
default. Review the result before committing a GIF or replacing an existing asset.
Run `scripts/test-record-demo.sh` to check the encoder without launching Xcode.
