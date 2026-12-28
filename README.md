# Tovvy for Android

**Money, sorted.** Tovvy notices the payments you make and receive from your bank SMS and UPI app alerts, keeps track of who owes whom after a shared bill, and gives you short, practical tips from your own spending. It stays quiet the rest of the time.

This repository is the **Android app**. We open-sourced it so anyone can read the code that decides what Tovvy reads on your phone and what leaves it. The Tovvy server is a separate, private service.

- What the app reads, drops, scrambles and uploads: **[PRIVACY.md](PRIVACY.md)**
- Reporting a security issue: **[SECURITY.md](SECURITY.md)**
- Contributing: **[CONTRIBUTING.md](CONTRIBUTING.md)** (issues welcome; no pull requests yet)
- Licence: **GPL-3.0** ([LICENSE](LICENSE)). The Tovvy name and logo aren't covered: **[TRADEMARKS.md](TRADEMARKS.md)**

## What's in here
| Area | Where |
|---|---|
| Which SMS and notifications are even looked at; OTP and personal-message drop | `app/src/main/java/app/tovvy/capture/Filter.kt` |
| Redaction before upload (accounts, references, UPI IDs, phone numbers, codes, your own name) | `app/src/main/java/app/tovvy/capture/Redactor.kt` |
| Capture entry points: SMS receiver, inbox scan, notification listener | `capture/Sms.kt`, `capture/PaymentNotificationListener.kt`, `capture/Capture.kt` |
| Offline queue and upload (Room + WorkManager) | `data/Db.kt`, `work/Workers.kt` |
| Location: one reading per payment, opt-in | `places/Places.kt` |
| Push: content-free messages; the app fetches details itself | `push/Push.kt` |
| Statement import (Paytm .xlsx), parsed and redacted on the phone | `imports/` |
| Screens (Jetpack Compose) | `ui/` |
| Tests for the privacy rules | `app/src/test/java/app/tovvy/capture/` (`CaptureTest`, `OtpTest`, `RedactionQaTest`) |

## Build
Requirements: JDK 25 and the Android SDK with platform `android-37.2`.

```bash
./gradlew testBetaDebugUnitTest testPlayDebugUnitTest   # privacy/redaction unit tests
./gradlew assembleBetaDebug                              # debug app (talks to a local dev server at 10.0.2.2:8800)
./gradlew assembleBetaRelease                            # release app with neutral defaults
```

**Flavors:**
- **beta** (sideloaded): reads bank SMS directly and payment-app notifications.
- **play**: notifications only.

**Public vs official builds:**
- Builds from this repository use neutral defaults: server `https://api.example.invalid`, no certificate pin, no Firebase project. They compile and pass the tests, but can't sign in or sync, because the Tovvy server is private.
- Official Tovvy builds add our server address, certificate pin and Firebase config from a private overlay at build time (see `app/build.gradle.kts`).
- The capture, filtering and redaction code is identical in both.

Point a build at your own compatible server with environment variables (release builds):
```bash
TOVVY_API_BASE=https://your.server TOVVY_API_PIN="sha256/..." ./gradlew assembleBetaRelease
```

## How it works, in one paragraph
When a payment alert arrives, `Filter` decides whether it's a payment alert from a bank or payment app at all. OTPs, codes and personal messages are dropped on the spot. `Redactor` then replaces account numbers, UPI references and UPI IDs with keyed codes that can't be reversed without a key that stays on your phone, removes phone numbers, emails, links and stray codes, and replaces your own name. The redacted event waits in a local queue until it's uploaded over HTTPS. The server turns events into your ledger, categories, splits and tips. Location, if you turn it on, is read once per payment and never in the background unless you enable automatic tagging.

## Verifying an official APK
Each official beta release lists the SHA-256 checksum of the APK we send to testers (see Releases). Check yours with `sha256sum tovvy-beta-*.apk` (or `shasum -a 256` on a Mac). Official builds add our private server settings, so the checksum confirms the file came from us; it won't match an APK you build from this repository. Reproducible builds may come later.
