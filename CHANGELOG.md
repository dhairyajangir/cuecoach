# Changelog

## [Unreleased]

## [1.3.0] - 2026-12-25

Live camera mode on iOS (no screenshots) and refined material-grounded design.

### Added
- iOS `LiveCameraView` (**Live** button): real-time `AVCaptureSession` table detection and auto-best aim overlay with hysteresis smoothing, **Overlay** toggle, **Opacity** slider, and **Alt** shot override.
- `NSCameraUsageDescription` configured in the Xcode project.

### Fixed
- Fixed Android `TableView` shader fills inheriting stale stroke alpha so the walnut-slate rails and tournament emerald cloth render at full brightness.

### Changed
- Updated `docs/images/android-best-shot.png` from the `cuecoach` Android emulator alongside `docs/images/ios-best-shot.png`.
- Redesigned Android (`GlassUi`, `MainActivity`, `TableView`, `OverlayService`) and iOS (`ContentView`, `TableModel`, `TableView`, `LiveCameraView`, `ScreenshotAnalyzerView`) with calm, material-grounded styling: matte slate-charcoal background, walnut-slate rails, tournament emerald cloth, warm brass accent, chalk-white aim line, and plain-language HUD hierarchy (no neon glow overload).
- Updated `README.md` and `docs/how-it-works.md` covering live modes and OS sandbox limits (why silent cross-app pixel reading without user-consented capture is blocked on both Android and iOS).
- Updated `docs/images/ios-best-shot.png` and release APK `cuecoach-1.3.0.apk`.

## [1.2.0] - 2026-12-25

2027 glassmorphic redesign and automatic best-shot coaching.

### Added
- Auto-best coaching metadata on every `Shot` (Kotlin & Swift): `confidence` (`8..99%`), `tier` badge (`EASY`, `CLEAN`, `TRICKY`, `BANK`, `RISKY`), concise hit `advice`, and rail-clearance leave penalty.
- Subtle dashed runner-up shot preview behind the auto-picked best shot across Android, iOS, and live overlay.
- Smart hysteresis smoothing in `OverlayService` to reduce frame-to-frame shot flicker.
- Floating frosted-glass coaching pill above the detected table in the Android live overlay.
- Reusable `GlassUi` styling helpers on Android and `.ultraThinMaterial` glassmorphic HUD cards/pills on iOS.

### Changed
- Redesigned Android `MainActivity`, `TableView`, and `OverlayService` and iOS `ContentView`, `TableView`, and `ScreenshotAnalyzerView` with deep obsidian ambient backdrops, carbon rails, glowing trajectory lines, ghost-ball crosshair reticles, and pocket lock rings.
- Release APK updated to `cuecoach-1.2.0.apk`.

## [1.1.0] - 2026-12-24

Live Android pass-through overlay and iOS screenshot analyzer.

### Added
- Shared zero-dependency `FrameDetector` in Kotlin and Swift for blue, red, green, and teal felt tables, with unit tests.
- Android live transparent touch-pass-through overlay (`OverlayService` with `MediaProjection`, `TYPE_APPLICATION_OVERLAY`, and `FLAG_NOT_TOUCHABLE`).
- Android foreground detection (`GameDetector` via `UsageStatsManager`) to auto-hide outside `com.miniclip.eightballpool`.
- Android overlay controls: **Start/Stop overlay**, **Toggle** on/off switch, **Opacity** slider (`10%`–`100%`), draggable mini **Bubble** (**ON/OFF + NEXT**), and Quick Settings tile toggle.
- iOS `ScreenshotAnalyzerView` (**Scan shot**) using `PhotosPicker` with adjustable-opacity aim overlay, on/off toggle, and **Next shot**.
- Signed release APK asset `cuecoach-1.1.0.apk` (`51 KB`, R8-minified).
- MIT license.

### Changed
- Updated `README.md`, `docs/how-it-works.md`, and `docs/releasing.md` for live detection, overlay controls, and iOS limitations.

## [1.0.0] - 2026-12-24

First release.

### Added
- Practice table on Android 8+ and iOS 18+, with draggable balls, add, remove and reset.
- Shot suggestions ranked easiest first: direct and one-cushion bank shots.
- Aim line, contact point, ball path, rough white ball path and scratch warning.
- Android Quick Settings tile and iOS Control Center button that open the app.
