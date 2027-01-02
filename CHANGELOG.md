# Changelog

## [0.4.0](https://github.com/solidping/android/compare/v0.3.0...v0.4.0) (2027-01-02)


### Features

* the status can now stay on the lock screen, as a silent notification with the checks up and down and the names of the failing ones. It is for the phones that do not take the widgets of other apps there. Turn it on in **App settings**, **Status on the lock screen**; a second setting hides the names. ([#19](https://github.com/solidping/android/issues/19)) ([f85f240](https://github.com/solidping/android/commit/f85f2400001834100a7e0da47b86de9a9782f48d))
* the app's own texts (setup, settings, alerts, widgets, notifications) are now in Dutch on a phone set to Dutch. On Android 13 and later, the language can also be chosen for this app alone in the phone's settings. ([#17](https://github.com/solidping/android/issues/17)) ([3c7d203](https://github.com/solidping/android/commit/3c7d2036c4542e8174842337636aec830aad6ca3))

## [0.3.0](https://github.com/solidping/android/compare/v0.2.0...v0.3.0) (2026-12-29)


### Features

* the app's settings (alerts, widgets, server) now open from **App settings** in the dashboard's menu, instead of only from a long press on the app icon. On the sign-in page, and on servers older than SolidPing 0.77.0, a button at the bottom right opens them. The dashboard also hides its links to the paid plans in the app. ([#15](https://github.com/solidping/android/issues/15)) ([c355f8a](https://github.com/solidping/android/commit/c355f8af6a938970d6d6d45ec8b1f0e35f571274))

## [0.2.0](https://github.com/solidping/android/compare/v0.1.1...v0.2.0) (2026-12-23)


### Features

* **widget:** the widgets now name the failing checks instead of only counting them. The incidents widget also lists the checks that are down, degraded or in warning without an incident, and a tap on the status widget opens the failing check, or the filtered list when there are several. ([#11](https://github.com/solidping/android/issues/11)) ([c4a09b6](https://github.com/solidping/android/commit/c4a09b6a6ec31a162ca12ba9480c601805a85a1b))


### Bug Fixes

* **widget:** a tap on a widget now opens the page it points to, instead of only bringing the app to the front. The one-cell status widget shows its status word again where it fits. ([#11](https://github.com/solidping/android/issues/11)) ([c4a09b6](https://github.com/solidping/android/commit/c4a09b6a6ec31a162ca12ba9480c601805a85a1b))

## [0.1.1](https://github.com/solidping/android/compare/v0.1.0...v0.1.1) (2026-12-22)


### Bug Fixes

* **widget:** the status widget no longer cuts its text in one or two cells: it shows a color, the number of checks at the worst status and, where it fits, a word. It can now be resized down to a single cell. ([#7](https://github.com/solidping/android/issues/7)) ([d6390ca](https://github.com/solidping/android/commit/d6390caf06987dc2cbbd49ca01a801a20a355951))

## 0.1.0 (2026-12-22)


### Features

* signed releases, and provider sign-ins that finish in the app ([#2](https://github.com/solidping/android/issues/2)) ([4ed6599](https://github.com/solidping/android/commit/4ed6599f092a2c2c23da37e64e585b0f2497e807))
* the SolidPing Android app ([#1](https://github.com/solidping/android/issues/1)) ([9cb6a2b](https://github.com/solidping/android/commit/9cb6a2b2e0ca1bf56d36043f1b46a9b51834f53a))
