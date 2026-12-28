# Contributing

Thanks for helping make Tovvy trustworthy.

**Issues are welcome. We aren't accepting pull requests yet** while the beta settles; please open an issue instead, and we'll credit ideas we use.

**Most useful right now:**
- New bank or payment-app alert formats that Tovvy misses, or OTP wordings that slip through. Please send **synthetic or fully anonymised** text only, never real messages with your numbers.
- Redaction improvements, each with a test in `app/src/test/java/app/tovvy/capture/`.

**Ground rules:**
- **Privacy first:** any change that sends more data off the phone needs a clear reason, an update to [PRIVACY.md](PRIVACY.md), and tests.
- **Money:** amounts are integer paise. No floating point in money paths.
- **Checks:** `./gradlew testBetaDebugUnitTest testPlayDebugUnitTest`. CI runs the same.
- **No secrets** (keys, `google-services.json`, keystores) in commits; `.gitignore` covers the usual ones.
- **Licence:** contributions, when we open them, are licensed under GPL-3.0. The Tovvy name and logo are not (see [TRADEMARKS.md](TRADEMARKS.md)).

The server is private, so app features that need new server endpoints are best discussed in an issue first.
