# Handoff
Updated 2026-12-23. Backend, CMS and app are built and tested; the owner tried 0.5.0 on a phone and likes the Harbour look best (it is not the default). 0.6.0 adds Google Play Billing, accepted payment modes and app updates: read `PLAY.md`. 0.7.0 adds ads, off by default in the backend and on (samples) in the dummy-data app: read `ADS.md`.

## Decisions
- No brand names, only our own art, and no release until the legal questions are settled.
- Payments stay. A game sells only when the backend has it in `sale` mode with the publisher's permission noted. Others are showcase: worth, rank, awards, tournaments.
- Turning selling off cancels unpaid orders, returns late money and honours payments already sent for checking.
- Fake hosted gateway and UPI QR + UTR now; real gateways later through `PaymentProvider`. Sticky A/B per user, set in the CMS. Both payment types worked from the emulator against this backend, including failed payments and a late UTR.
- Fields, look, tabs, home and server-driven screens come from the backend. `SCREENS.md` lists the blocks.
- The app shows saved data first and works offline (`PLAN.md`). Joining and reading are queued, a UTR is never lost, buying needs internet.
- Payment modes are chosen in the CMS per copy of the app (`play`, `direct`, `ios`) and per price range. `where` in a provider is its default, `only` a hard limit.
- Real Google purchases and Google's update sheet are untested until the owner sets up Play Console.
- The old app is a feature reference only. Do not reuse its keys.
- Reviewed twice in the backend and CMS. Limits that keep the app from crashing are in `backend/src/limits.ts`, `catalog.ts` and `screens.ts`.

## Run
- Backend: `cd backend && npm i && npm run seed && npm run dev`, CMS at `/admin` (password `admin` in development).
- App builds: `:androidApp:assembleDirectRelease` (test APK), `:androidApp:bundlePlayRelease`. Raise `versionCode` for each APK you publish.
- App tests: `./gradlew :shared:jvmTest -Pshots=/tmp/shots`. Two run at a time; three ran out of memory on 15 GB.
- Dummy data in the app: seed, then `npm run export-demo`. Titles edited by hand must match in `seed.ts` and the app's demo file.
- Release key: outside the repo, in the project's files under `signing/`. Copy `keystore.properties` to `app/`.
- Cloud environment needs dl.google.com allowed. Maven Central limits requests there: use Google's mirror through an init script.

## Settings for testers
The test build has switches for offline, server-drawn profile pages and three looks.
- App pages: start a page's `Load` with `g.primed(key)` so it is full height on the first frame, or it loses its scroll place on return. Full pages use `navigationBarsPadding()` on the outer column, for phones with three navigation buttons.
- Payment page: while a UTR waits in the outbox, no way to pay is shown. It trusts the order list's status over its own, so call `g.keep(order)` before opening it with a newer answer.
