# SolidPing for Android

The [SolidPing](https://www.solidping.io) dashboard on your phone, with what a web page cannot do:

- **Critical alerts.** An outage that pages you rings with the alarm sound, shows on the lock screen, and rings
  through Do Not Disturb once you allow it. Degraded checks and updates stay quieter: each level is its own
  Android notification channel. Acknowledge from the notification.
- **Widgets.** Checks up and down at a glance, and the names of the failing ones, with the open incidents. One sign-in serves the app and the widgets.
- **Status on the lock screen.** A silent notification that stays, off by default, with or without the names of the failing
  checks. For the phones that do not take the widgets of other apps on their lock screen.
- **Any server.** solidping.io or your own.
- **English and Dutch.** The dashboard itself speaks more languages.

## How alerts work

The app registers as a Web Push contact of your account, exactly like a browser does. The server encrypts each
alert for your phone and sends it through Google's push service, signed with the server's own key: there is no
relay of ours and nothing to configure on a self-hosted server. On a phone without Google Play services, the app
uses the [UnifiedPush](https://unifiedpush.org) app you installed, such as ntfy.

An alert reaches your phone when an escalation policy names you. A test button in the app's settings (**App settings** in the
dashboard's menu) checks the whole path.

## Server version

Alerts and widgets work with any recent SolidPing server. These need version 0.74.0, the first with the app
support of [solidping#1707](https://github.com/solidping/solidping/pull/1707):

- signing in with Google, GitHub or an SSO provider (email and password work everywhere; the app says so on an older server);
- the critical level and the Acknowledge button.

**App settings** is in the dashboard's menu from version 0.77.0. On an older server, and on the sign-in page, a button at
the bottom right opens the same screen.

## Known limits

- Passkeys are not available in the app: sign in with another method.
- Android 8 or later, with a web view (Android System WebView) of 2023 or later: Google Play keeps it up to date.
- Android refreshes widgets and the status notification every 15 minutes at most; they also refresh on each alert and when you leave the app.

## Build

JDK 21 or later and the Android SDK, then `./gradlew assembleDebug`. See [AGENTS.md](AGENTS.md) for the rest.
