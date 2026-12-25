# CueCoach

A lightweight live 8-ball pool helper and practice app for Android and iPhone — no screenshots
required.

- **Android:** live transparent, touch-pass-through aim overlay over the game (uses
  `MediaProjection` for screen capture, `SYSTEM_ALERT_WINDOW` for overlay, and optional
  `UsageStatsManager` auto-pause).
- **iOS:** live real-time camera analyzer (**Live**, powered by `AVCaptureSession`) for reading a
  pool table live without screenshots or screen sharing. *(iOS does not allow apps to read another
  app's screen silently or draw persistent pass-through overlays over third-party apps.)*

| Android | iPhone |
| --- | --- |
| ![Best shot on Android](docs/images/android-best-shot.png) | ![Best shot on iPhone](docs/images/ios-best-shot.png) |

## How it works

### Practice table
1. **Set the position.** Drag the white ball and the numbered balls. **Add ball** puts another on
   the table; drop a ball past the rail to remove it.
2. **Read the shot.**

   | On screen | Meaning |
   | --- | --- |
   | Brown stick and white line | Where to aim and hit |
   | White circle | Where the white ball is at contact |
   | Yellow line and ring | The ball's path and the target pocket |
   | Dashed blue line | Roughly where the white ball goes next |
   | Dashed red line | The white ball may drop in a pocket |

3. **Auto-best guidance.** CueCoach automatically highlights the highest-scoring shot with a
   confidence `%`, tier badge (`EASY` / `CLEAN` / `TRICKY` / `BANK` / `RISKY`), hit advice, glowing
   ghost-ball crosshair, and a faint dashed preview of the runner-up option. Tap **Alt shot** only
   if you want to override it.

### Live overlay (Android)
1. Tap **Start overlay** in CueCoach. Grant **Display over other apps** and approve the
   per-session screen capture prompt.
2. Optionally grant **Usage access** so CueCoach hides automatically when you leave
   `com.miniclip.eightballpool`.
3. Controls in the bottom frosted-glass dock:
   - **Start overlay / Stop overlay** — launches or stops the live `MediaProjection` overlay.
   - **Toggle** switch — turn the overlay layer on or off without stopping capture.
   - **Bubble** switch — show or hide a small draggable **ON/OFF + NEXT** pill over the game.
   - **Opacity** slider — adjust transparency from `10%` to `100%`.
   - **Usage access** button — jump straight to Android's Usage Access settings.
   - The main guideline canvas uses `FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE`, so all touches pass
     straight through to the game.
4. When the overlay is running, tapping the Quick Settings tile toggles it on/off.

### Live camera mode (iOS)
1. Tap **Live** and allow camera access.
2. Point the camera at a pool table (real or on another screen). CueCoach detects the table and
   balls in real time (~7 FPS) and draws the best-shot guide with hysteresis smoothing.
3. Toggle **Overlay**, drag **Opacity** (`10%`–`100%`), or tap **Alt** for another option.

> **Why can't an app read another app's screen silently without permission?**
> Both Android and iOS sandbox apps from reading another app's pixels without explicit user consent
> (`MediaProjection` on Android, `ReplayKit` on iOS). On Android, granting the one-time per-session
> `MediaProjection` prompt enables the live pass-through overlay directly on the game. On iOS,
> **Live** uses the camera so there are no screenshots or screen-share prompts needed.

| Bank shot, Android | Bank shot, iPhone |
| --- | --- |
| ![Bank shot on Android](docs/images/android-bank-shot.png) | ![Bank shot on iPhone](docs/images/ios-bank-shot.png) |

The maths is described in [docs/how-it-works.md](docs/how-it-works.md).

## Open it from the quick panel

**Android:** tap **Add tile** (Android 13 or later) to add CueCoach to Quick Settings. On older
versions, edit Quick Settings and drag the tile in.

| Add the tile | Tile in Quick Settings |
| --- | --- |
| ![Android add tile prompt](docs/images/android-add-tile.png) | ![CueCoach Quick Settings tile](docs/images/android-quick-settings.png) |

**iPhone (iOS 18 or later):** open Control Center, tap **+**, then **Add a Control**, and pick
**CueCoach**.

| Pick the control | Button in Control Center |
| --- | --- |
| <img src="docs/images/ios-add-control.png" width="300" alt="CueCoach in the iOS control list"> | <img src="docs/images/ios-control-center.png" width="300" alt="CueCoach button in Control Center"> |

## Install

**Android 8 or later:** download `cuecoach-<version>.apk` from the repository's Releases page, open
it on the phone and allow installs from that source.

**iPhone:** there is no downloadable build for real devices, because iOS apps must be signed with
your own Apple ID. Open `ios/CueCoach.xcodeproj` in Xcode, choose your team under
Signing & Capabilities for both targets, pick your iPhone and press Run. If Xcode says a bundle
identifier is taken, change `com.cuecoach.ios` and `com.cuecoach.ios.control` to your own (the
second must start with the first).

## Build and test

Android needs JDK 17 and the Android SDK (platform 36), with the SDK path in `local.properties`
(`sdk.dir=/path/to/sdk`).

```bash
export JAVA_HOME="$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home"
./gradlew :engine:test :app:assembleRelease
```

The APK is written to `app/build/outputs/apk/release/`.

iOS needs Xcode 16 or later.

```bash
swift test --package-path ios
xcodebuild -project ios/CueCoach.xcodeproj -scheme CueCoach -destination 'generic/platform=iOS Simulator' build
```

## Layout

| Path | What is there |
| --- | --- |
| `engine/` | Shot solver and zero-dependency `FrameDetector` in Kotlin, with tests |
| `app/` | Android practice table, `OverlayService`, `GameDetector`, `OverlayPrefs`, and Quick Settings tile |
| `ios/Engine/` | The same shot solver and `FrameDetector` in Swift, with tests in `ios/EngineTests/` |
| `ios/App/`, `ios/Control/` | iPhone practice table, `ScreenshotAnalyzerView`, and Control Center button |

## Limits

- No spin. The white ball's path assumes a stun shot, so follow and draw will differ.
- Bank shots use ideal mirror angles and are estimates.
- Every detected/numbered ball is treated as a candidate; it does not track solids, stripes or turn order.
- `FrameDetector` expects a solid/gradient felt theme (blue, red, green, teal) with clear ball contrast; heavy UI popups, hands, or extreme brightness shifts can temporarily hide detections.
- iOS blocks persistent transparent overlays over third-party apps; live overlay is Android-only.
- Using live overlays in competitive online games may violate those games' Terms of Service.
- The practice table layout is not saved after the app is closed.

See [CHANGELOG.md](CHANGELOG.md) for what changed in each version and
[docs/releasing.md](docs/releasing.md) for how to publish one.

## License

[MIT](LICENSE).
