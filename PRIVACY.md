# What the Tovvy app reads, drops, scrambles and uploads

This document describes the code in this repository. Every claim links to the code and the tests that enforce it, so you can check it yourself.

## 1. What the app can see
- **Bank SMS** (beta flavor only, with your SMS permission), from commercial senders only: Indian sender IDs like `AX-HDFCBK-S` or upper-case short codes. Messages from phone numbers and contact names are never read. See `Filter.isCommercialSender`.
- **Notifications** (with notification access), only from an allow-list of payment and bank apps (Google Pay, PhonePe, Paytm, BHIM, Amazon, iMobile, HDFC, SBI, Axis, Kotak, CRED, Freecharge, MobiKwik) plus SMS apps when direct SMS reading isn't available. See `Filter.NOTIFICATION_APPS`.
- **A Paytm statement file**, only when you pick one yourself (Activity → Import).
- **Location**, only if you turn on "Save where you pay". See section 5.

## 2. What is dropped on the phone and never uploaded
`Filter.acceptSms` / `Filter.acceptNotification`:
- Anything without money wording (₹/Rs/INR, debited/credited/paid…).
- **OTPs and one-time codes.** Strong cues (OTP, verification code, passcode, CVV, PIN…) and weaker cues ("enter … to approve", "key", "never share"…) combined with a code-like number. Tested in `OtpTest`, including messages that never say "code".
- Personal conversations from people, and messages over 2,000 characters.
- While capture is paused or consent is withdrawn: everything. Messages from that period are never picked up later.

## 3. What is scrambled or removed before upload
`Redactor.redact`, applied to every title and body:

| Found in the text | Becomes |
|---|---|
| Your own full name (from Google sign-in) | `[ACCOUNT_HOLDER]` |
| Account or card numbers (`A/c XX1234`, `••1234`, `*1234`) | `[ACCT:acct_<keyed code of the last 3 digits>]` |
| UPI / bank reference numbers, long digit runs | `[REF:ref_<keyed code>]` / `[ID:ref_<keyed code>]` |
| UPI IDs (`name@bank`) | `[VPA:payee_<keyed code>]` |
| Phone numbers | `[PHONE]` |
| Emails, links | `[EMAIL]`, `[URL]` |
| PAN | `[PAN]` |
| Any other standalone 4–8 digit number that isn't an amount, date or time | `[CODE]` |

**Keyed codes** are an HMAC using a key generated inside this phone's Android Keystore. The key never leaves the phone, so codes can't be reversed without it, and we never have it. The same reference gives the same code on the same phone, which is how two alerts about one payment are matched without revealing the number.

Amounts, dates, and merchant or payee names are kept: they're what Tovvy needs. Tests: `CaptureTest`, `OtpTest`, `RedactionQaTest`.

## 4. What is uploaded
After filtering and redaction, one event per alert (`data/Api.kt`, `EventIn`):
- an event ID derived with that same key, so it can't be used to guess what was redacted
- how it was captured (SMS / notification)
- the source app's package name or the bank sender ID
- the redacted title and body
- the time

Also sent:
- **A heartbeat:** whether permissions are on, and the queue size.
- **The push token**, for content-free notifications.

All traffic is HTTPS. Official builds also pin the server's key.

## 5. Location (optional, off by default)
`places/Places.kt`:
- **Default:** after a fresh payment alert, Tovvy shows "₹X paid. Tap to save where you are." Your location is read **once**, only when you tap it or open the app within 10 minutes of the payment. This uses the "While using the app" permission.
- **Optional "Tag automatically":** uses Android's "Allow all the time" permission, but still reads the location only when a payment alert arrives. It never tracks you in between.
- **What's uploaded:** coordinates, accuracy and time, linked to that payment. The server rounds them to about 11 m and never sends them to the AI. Turning location off deletes saved locations.
- **Naming places:** names come only from what you type. "Open in Maps" hands the spot to your own maps app, only when you tap it.

## 6. Push notifications
Push messages contain only a type and a count (`push/Push.kt`). The app then fetches the details over Tovvy's own API, so Google's push service never sees amounts or names. On the lock screen, notifications show only "Something needs your attention".

## 7. On the server (private, summarised here for completeness)
- **AI processing:** an AI service (OpenAI) reads the redacted text to work out each payment. It isn't used to train their models.
- **Alert text:** the redacted alert text is blanked 30 days after the alert. Your payments, categories and splits stay.
- **Ask Tovvy chats:** your questions and Tovvy's answers are kept for 30 days so you can scroll back; the Tovvy team may read them to fix wrong answers. Clear them any time in the app.
- **Beta invites:** the beta is invite-only. The server checks your Google account's email against the invite list on each request; it isn't stored with your account. If you're not invited, nothing is created for you and nothing is uploaded. Tapping "Join the waitlist" stores that email until you're invited (then it's removed from the waitlist) or you ask us to remove it. Deleting your account keeps only your email on the invite list, so you can sign in again; ask us and we remove that too.
- **Your controls:** you can export everything or delete your account from Home → Account. Deletion is immediate; encrypted backups age out within about a month.

## 8. Verify it yourself
- Run the tests: `./gradlew testBetaDebugUnitTest`.
- Read `Filter.kt` and `Redactor.kt`: they're short.
- Build from source. The capture and redaction code is identical in public and official builds; only the server address, pin and Firebase config differ (`app/build.gradle.kts`).
