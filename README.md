# CueCoach

An 8-ball practice app. Drag balls on its own table to see where to aim.
It does not read or draw over other apps.

## Build

Needs JDK 17 and the Android SDK (platform 36). Put the SDK path in `local.properties`.

```bash
export JAVA_HOME="$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home"
./gradlew :engine:test :app:assembleRelease
```

APK: `app/build/outputs/apk/release/app-release.apk` (signed with the debug key, for personal use).

## Use

- Drag the white ball or a numbered ball. Drop a numbered ball past the rail to remove it.
- White line: where to hit. Circle: where the white ball makes contact. Yellow: the ball's path.
  Dashed: roughly where the white ball goes next (red means it may drop in a pocket).
- Add tile (Android 13+) puts CueCoach in Quick Settings. On older phones, edit Quick Settings and drag it in.

Shots assume no spin. Bank shots are estimates.
