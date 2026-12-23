# Game profiles: showcase and marketplace (no brand name yet)

Monorepo. Read `docs/HANDOFF.md` first, then only the doc you need. Never re-read the research unless design changes.

- `backend/` Node 22 + TypeScript + Fastify + SQLite. API under `/v1`, CMS at `/admin`.
- `app/` Kotlin Multiplatform + Compose Multiplatform. Android now, iOS source kept compiling later.
- `docs/DESIGN.md` design system and screens. `docs/API.md` contract. `docs/PLAY.md` Google Play and app updates. `docs/ADS.md` ads. `docs/TODO.md` status.

Rules
- No Material components or theme in the app. Use Compose Foundation plus our own `ui/kit`.
- Money is integer rupees. The server decides price, payment state and reservation; the app never marks paid.
- Payment providers and notification channels sit behind interfaces. Add one by adding a file and registering it.
- Account credentials: encrypted at rest, only returned by the reveal endpoint, never logged or sent in a notification.
- No brand names in the app or dummy data: not ours, not games', not payment companies'. Only Google Play is named, where a person pays or updates through it. All art is our own, drawn by `backend/src/art.ts`. No game screenshots.
- Games and profile fields are data, edited in the CMS. A game sells only in `sale` mode, which needs the publisher's permission noted. Everything else is showcase.
- Tournaments are free to enter. Do not add fees or cash prizes without legal advice.
- Offline: see `docs/PLAN.md` part 2 for what may be cached, queued or never guessed.
- Every piece of work goes through plan, checker, implementer, reviewer, tester, and loops until clean.
- The app has two builds, `direct` and `play`. Self-update code and the install permission stay out of `play`.
- Public repo: no secrets, keystores or Firebase files. See `backend/.env.example`.
- CI is manual (`workflow_dispatch`) to save Actions minutes.
- Update `docs/HANDOFF.md` and `docs/TODO.md` with every push.
