# AGENTS.md

Agent instructions for every coding agent. `CLAUDE.md` is a one-line `@AGENTS.md` stub: edit this file.

The SolidPing Android app (`io.solidping.app`): the dashboard of `../solidping` in a web view, plus what a
web page cannot do on a phone: critical alerts and home screen widgets. Not to be confused with
`../solidping-android-agent`, which runs monitoring checks from a phone.

## Rules

- A screen that exists in the dashboard is never rebuilt here: change it in `../solidping`. Native code is for
  notifications, widgets, sign-in and the choice of a server.
- The web view owns the session. The native parts read it from the page's local storage (`Session.kt`), and
  renew their own access token with the refresh token, which does not rotate.
- The page reaches the app through `window.solidpingApp` alone, given to the server's own origin. It carries three
  messages about the menu (`MenuMessage.kt`, `wiki/features/native-app-bridge.md` in `../solidping`): never data, never
  another JavaScript interface. The app's settings open from the dashboard's menu, or from a button without it.
- The web view only shows the configured server: every other
  address opens in the browser. An address from a push or an intent goes through `ServerUrl.page`.
- Push is standard Web Push with the server's own VAPID key (UnifiedPush connector and its built-in distributor over
  Google's push service). No Firebase project, no `google-services.json`, no relay: it must work the same with a
  self-hosted server. The payload is `webpush.Message` in `../solidping/server/internal/webpush/sender.go`: a field
  added there is optional here, older servers do not send it.
- Provider sign-in opens in the browser and comes back with a code bound to a PKCE verifier. The contract is
  `../solidping/server/internal/handlers/auth/app_sign_in.go`: change both sides together.
- Session tokens stay in the app's private storage: never logged, never backed up.
- Kotlin with Android views; Compose only for the Glance widgets. No new dependency without a reason. minSdk 26.
- Logic without Android in it (parsing, addresses, levels) is a pure Kotlin file with JUnit tests.
- Every text is in `res/values/strings.xml` and, in the words of the dashboard, in each `res/values-*/strings.xml`.
- Never name a real company: use `acme`. PR titles are conventional commits.

## Commands

- `./gradlew assembleDebug testDebugUnitTest lintDebug`: what CI runs first. Needs JDK 21 or later and the Android SDK.
- `scripts/e2e.py app/build/outputs/apk/debug/app-debug.apk`: on a booted emulator, against a SolidPing server in
  test mode on `localhost:4000` (see the script's header). Screenshots go to `screenshots/`.
- Install and watch: `adb install -r app/build/outputs/apk/debug/app-debug.apk`, `adb logcat -s SolidPing`.
- Releasing: merge the `chore(release): vX.Y.Z` PR of release-please (`release-please.yml`, with `CI_PAT`). It bumps
  `appVersion` in `gradle.properties` and tags `vX.Y.Z`; the tag starts `release.yml`, which attaches the signed APK to
  the release and uploads the bundle to the Google Play tracks of the repository variable `PLAY_TRACKS` (unset: no
  upload). Own semver, not the SolidPing version: never set it by hand.
