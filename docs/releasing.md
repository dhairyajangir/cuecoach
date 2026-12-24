# Publishing a release

1. Set the version: `versionName` and `versionCode` in `app/build.gradle.kts`, and
   `MARKETING_VERSION` and `CURRENT_PROJECT_VERSION` in the Xcode project.
2. Add a section to `CHANGELOG.md`.
3. Run the tests and build (see the README).
4. Tag the commit `v<version>`, push it, and create a GitHub release with the APK attached:

   ```bash
   gh release create v<version> app/build/outputs/apk/release/cuecoach-<version>.apk \
     --title "CueCoach <version>" --notes-file <notes.md>
   ```

## Signing
The Android release APK is signed with the debug key of the machine that built it. That is fine for
installing on your own phone. A later APK built on another machine will not install over it
(uninstall first). Before publishing to other people or to a store, create your own release key and
point `signingConfig` at it, and keep the key and its passwords out of the repository.
