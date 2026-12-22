# Handoff
Updated 2026-12-22. State: backend and CMS done and reviewed. App code is written but has never been compiled, because dl.google.com was blocked. Next: compile, screenshot tests (`./gradlew :shared:jvmTest -Pshots=/tmp/shots`), review, release APK.

## Decisions
- Buyers pay in the app. Fake hosted gateway and UPI QR + UTR now; Razorpay or PhonePe later through `PaymentProvider`. Sticky A/B per user, set in the CMS.
- Home is server-driven. Notification channels are adapters; the ones without keys only log.
- Direct APK first: publishers ban account sales and Google Play is a real risk (`research/`).
- The old BgMISellID app is a feature reference only. Its UI and ads are what to avoid. Do not reuse its keys.

## Environment
Google Maven redirects to dl.google.com, which needs allowing in the cloud environment before any Android or Compose build.
