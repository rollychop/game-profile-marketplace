# Plan: showcase, flexible everything, server-driven screens, offline

Status: checked (14 findings, all taken except cutting the server-driven profile page, which is the experiment itself). Built.

## Decisions from the owner (2026-12-22)
- No brand names in the app, ours or anyone's. All artwork is ours. No screenshots of games.
- Nothing ships until the legal questions are settled.
- Payments stay. A game can be sold only if the backend says its publisher allows it; every other game is showcase only.
- Profile fields, colours, sizes and corners come from the backend. Experiment with full server-driven screens.
- The backend decides everything, and the app still works offline, with an optimistic cache.
- Every piece loops through plan, checker, implementer, reviewer, tester.

## 1. Backend (source of truth)
- `games` table edited in the CMS: name, prefix, active, mode `sale|showcase` (default showcase; sale needs a written note of where the publisher allows it), ranks, up to 40 fields.
- Field: key, label, kind number/text/list/choice/yesno, place stat/chip/award/fact, options, filter.
- `forSale` on every card. Order creation refuses showcase games, whatever the app shows. Existing paid orders continue if a game leaves sale mode.
- Theme (12 colours with contrast checks, corners, text scale, spacing, ticket style), app name and tab order in `/config`.
- Tournaments: free entry only, join/leave, results. No fee field exists.
- `/screens/:name`: tree of blocks with data filled in by the server; 204 means "use the native screen". Percentage rollout by a random install id. Size and depth limits.
- Turning sale mode off cancels unpaid orders and sends late money back. Payments already sent for checking are honoured, but payment never reopens.
- Later: ETag, so an unchanged answer costs no data.

## 2. Offline and optimistic cache (app)
**Reading.** One `Store` on disk, one file per key, no database: `config, home, browse:<filters>, listing:<id>, screen:<name>:<id>, events, event:<id>, orders, order:<id>, inbox`.
- Stale-while-revalidate: show the saved answer at once, fetch in the background, swap it in. A failed fetch never clears what is on screen.
- An "Offline. Showing what was saved 2 h ago" bar appears after a failed fetch and goes away after a success. The app retries when it returns to the foreground, when the user pulls to refresh, and when the network returns (Android ConnectivityManager, iOS NWPathMonitor, behind `Platform.online: Flow<Boolean>`).
- Images: Coil disk cache, 150 MB. Pictures are immutable by id, so they never go stale.
- First launch with no network: the bundled theme plus a clear "connect once" screen. Fresh cache after an app update: entries carry a schema version and are dropped on mismatch.
- Bounds: newest 100 listings and 20 browse queries, trimmed by last use. 8 MB in all. Private keys (`me-*`) are deleted on sign-out, on 401 and on account change. A session number makes late answers from an older account count for nothing. Android backup is off.
- Logins and payment instructions are never written to disk. A payment page needs a fresh answer.
- Browse offline: with an exact saved query show it; otherwise filter the listings saved on the phone, labelled as saved ones only.

**Writing.** Three classes, by what a wrong guess costs:
1. *Instant and queued* (safe to repeat): mark notifications read (up to the newest one seen), join/leave a free tournament. The screen changes at once. The action goes to an outbox on disk, is sent in order, and retried with backoff. A refusal from the server (full, closed) rolls the screen back and says why. Join then leave cancels out only if nothing was ever sent. The outbox is kept apart from the cache, belongs to one user id and waits while someone else is signed in. Saving a profile lives only on the phone.
2. *Never lost, never assumed*: UTR submission. The typed UTR is kept on disk and sent again when the network returns, but the order shows "Not sent yet" until the server accepts it. The server ignores a repeat of the same UTR. A refused UTR stays visible with a way to reach support.
3. *Online only*: reserve, pay, reveal a login, confirm or dispute an order, sign in. Buttons explain that they need internet. Price, hold and payment state are never guessed.

**Truth.** Every server answer overwrites the saved copy, with pending outbox actions re-applied on top. Each screen counts its requests, so an answer that started before a newer change is dropped. Buying re-checks price and availability on the server (already built). Cached prices older than 10 minutes show their age on the profile page when offline.

## 3. App
- Theme from config, cached, applied before the first frame. Bad or missing values fall back to the built-in Night theme.
- Showcase mode: "Worth", no buy bar, no ownership or risk text. Awards, ranking, tournaments.
- `Blocks` renderer for screens, home blocks and pages. Unknown block: skipped. Broken tree: native screen. Payment, sign-in and login reveal are always native.
- The 18 review fixes.

Google Play payments and app updates: see `PLAY.md`.

## 4. Tests
- Backend: game modes, field changes with old values, filters, theme contrast, screens fill and limits, tournaments, ETag.
- App unit: store trimming and private wipe, outbox order, rollback, cancel-out, account change, restart in the middle of sending.
- App screens: three sizes, showcase and sale, two themes, offline with and without cache, server-driven page.
- Emulator if one can be had; otherwise say so.
