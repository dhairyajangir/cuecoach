# Changelog

## [Unreleased]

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
