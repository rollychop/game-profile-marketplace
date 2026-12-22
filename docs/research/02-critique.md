# Critique of 01-ux-research.md (2026-12-22)

[V] = checked for this critique. [O] = critic opinion, untested.

## 0. Bigger problem than design
The app now takes money for something publishers ban.
- [V] Razorpay's [terms](https://razorpay.com/terms/) prohibit unauthorised copies of "software, video games and other licensed or protected materials", and virtual currency/credits that can be resold. No clause naming game accounts was found in the first 100k characters, but expect onboarding refusal or a frozen settlement [O]. PhonePe terms not checked.
- [V] Play [payments policy](https://support.google.com/googleplay/android-developer/answer/9858738?hl=en): own-inventory digital goods are unlikely to count as peer-to-peer [O]. A UPI/gateway checkout then breaches it unless an eligible-country alternative-billing programme applies. Ship as direct APK. Check Apple policy before iOS.
- Swapping gateways removes none of this.

## 1. Spot checks
| Claim | Result |
|---|---|
| Garena bans buying and selling accounts | Holds ([source](https://ffsupport.garena.com/hc/en-us/articles/4501218599066), stored copy) |
| Play billing quotes | Quotes hold, but **incomplete**: omits the eligible-country alternative-billing sections |
| Krafton bans advertising accounts "on any platform" | Holds in [InsideSport](https://www.insidesport.in/?p=925057); secondary only, official text still unread |
| igitems listing fields | **Partly fails.** [Listing](https://igitems.com/product/bgmi-premium-account-m416-glacier-level-5-og-snowflake-set-PJzDd2RYuF94W6dDsM) confirms Platform, Level, Skin, Gunlabs, Mythic, X Suit, Cars, UC, Rank, server, login. Email access, season history, seller rating, order count and 8-image gallery did not appear in my fetch |

## 2. Contrast [V] (script, WCAG formula)
| fg | bg #111412 | surface #1A1F1C | raised #242B26 |
|---|---|---|---|
| text | 16.13 | 14.53 | 12.61 |
| muted | 8.49 | 7.66 | 6.64 |
| accent | 10.46 | 9.43 | 8.18 |
| checked | 10.09 | 9.10 | 7.89 |
| danger | 7.26 | 6.55 | 5.68 |
| outline #6E7A70 | 4.13 | 3.72 | 3.23 |

On-accent on accent: 10.63. All pass AA (outline: 3:1). Real problems:
- Surface steps are 1.11 and 1.15: cards and pressed state vanish on cheap LCDs in sunlight. Use surface #1D231F, raised #2B332D, and a 1dp #3A443D card border; re-run the script.
- Accent vs checked is 1.04 and accent vs danger 1.44: indistinguishable by luminance. Every status needs icon plus word.
- Input borders: use #849186 (4.40 on raised).

## 3. Visual direction [O]
**Generic:** near-black, amber, condensed caps and a cut corner is the default "gaming" skin. Replace decoration with one ownable idea, the **inspection ticket**:
- Each listing has a mono ID (`BG-0412`), a stat strip of fixed columns (LVL | RANK | MYTHIC/EVO) with hairline dividers, and a perforated price stub. The order screen reuses the stub as a receipt.
- "Checked 20 Dec" is a mint stamp with icon. Drop the cut corner on cards; keep it on the price stub only.
- Buttons stay solid amber rectangles, one per screen.

**Small phones (360x640dp):** header, search, game tiles and budget chips use about 280dp; one full card (about 185dp image plus 140dp text) barely fits below. Fix: 56dp segmented game switch instead of large tiles; budget chips in one scrolling row; default list density is a 128dp-wide thumbnail row card (3 per screen), with large cards only in "Just added". At 200% text the stat strip wraps to two columns, chips collapse to "+3", and price never truncates.

**16:9 is wrong:** phone screenshots are often about 20:9 and stats sit at the edges. Store the original, letterbox on surface (fit, never crop) on detail; CMS picks a crop for thumbnails.

**Stacked bottom bars** eat the screen: put Filter/Sort as one bar above nav that hides on scroll; hide nav on detail and checkout. No ads in checkout or orders.

**Missing tokens:** pending/warning (#FFD66B plus clock icon), disabled, focus ring, scrim, text field, dialog, toast, progress, launcher icon, an icon set (2dp stroke, square caps), Devanagari font fallback, IME and system-inset behaviour.

## 4. Missing screens [O]
**Sign-in: required to buy, not to browse.** Ask at "Buy", keep the listing, return to checkout. Phone or email OTP behind an auth interface (fake code in dev). States: entry, code, resend timer, wrong code, expired, too many tries. Copy: "Sign in so your order and login details reach only you."
Nav becomes Home, Browse, Saved, Orders; bell in header. CTA: "Buy ₹4,499".

**Shared checkout step:** summary, total, delivery promise, refund rule, unchecked box "I understand the publisher can ban or reclaim this account." Server creates the order and reserves atomically (one buyer, one active reservation per user). Errors: already reserved ("Someone is paying for this right now. We can notify you if it frees up."), sold ("Bought by someone else. You were not charged." + similar), price changed (reconfirm), offline.

**Gateway variant** (10 min hold, visible timer): creating, hosted sheet, confirming, success. Only a server webhook/status check marks paid. Cancel: "Payment not completed. Held for 08:12." Failed: retry. Unknown: "Waiting for your bank. Don't pay again." Paid after expiry: give it to them if still free, else auto-refund: "Sold before your payment arrived. Refund of ₹4,499 started."

**QR + UTR variant** (15 min to pay and submit): amount (copy), payee name, UPI ID (copy), QR, "Open UPI app", "Save QR". Then UTR field: numeric, exactly 12 digits (configurable; confirm with the payee bank), help "Find UTR/RRN in your UPI app's transaction details", optional screenshot, "Submit for review". Then "Checking your payment. Usually within N hours", listing held.
- Short/non-numeric: inline "UTR is 12 digits."
- Duplicate (unique in database): "This UTR is already on another order. Check it or contact support." Flag to admin; never reveal whose.
- Not found or wrong amount: admin rejects with reason; one resubmit window, then release. Underpaid/overpaid: refund or top-up, manual.
- Timer expired: "Hold expired. Already paid? Submit your UTR" goes to review; refund if sold.
- Admin must match against the bank statement, never a screenshot, with approve/reject, reason, audit log.

**Status timeline:** Reserved, Payment submitted / Paid, Verified, Preparing handover, Ready, Completed. Side states: Expired, Rejected, Cancelled, Refund started, Refunded, Disputed. Each row has time, one sentence, next action.

**Paid, awaiting handover:** "Paid. We're preparing your login by <time>. Never share your own OTP." Past SLA: support button, refund request. Credentials are revealed only in-app after re-auth, never in push, email or logs; block screenshots; "Login works" / "Report problem" within a stated window.

**Orders list:** Active first, then Past; thumbnail, ID, amount, status with icon, next action. Empty: "No orders yet. Browse accounts." Loading, offline, error.

**Notifications inbox:** grouped Today/Earlier, unread dot, deep link to order, mark all read. Empty: "Nothing yet." Push permission asked after first order, not at launch; denial leaves inbox and email working.

**A/B:** server assigns a sticky variant per user; order stores variant and provider; never switch mid-order; kill switch per provider. Measure paid per checkout, verify time, disputes.

## 5. Attributes
- BGMI: level, rank, server, Platform/login [V], skins, upgradable guns, mythics, X-Suits, cars, UC [V, one listing], Royal Passes, account year, popularity.
- Free Fire: level, rank, Prime level, evo gun count and number maxed (seen in [igitems titles](https://igitems.com/product/free-fire-account-level-73-prime-8-13-evo-guns-PfMuZz85PQC7ihqNyX) from search; page itself is delisted). Bundles, gun skins, emotes appear in a [PlayerAuctions title/URL](https://www.playerauctions.com/freefire-account/291872092a!og-level-65-account--rare-bundles--gun-skins--huge/). Pets, characters, diamonds, Elite Pass count, V Badge: **unverified**, owner confirms.
- Login types: keep an editable list, not an enum.

## 6. Changes
1. MUST get owner acceptance of ban and gateway-refusal risk, and legal advice before real money.
2. MUST replace contact flow with the screens in section 4.
3. MUST enforce atomic reservation, server-side payment truth, unique UTR, idempotent webhooks, refunds.
4. MUST build the CMS UTR review queue and handover.
5. MUST keep credentials out of push, email, logs.
6. MUST ship direct APK.
7. MUST pair status icon with word; fix surface steps.
8. MUST pass 360x640dp and 200% text, no cropped screenshots.
9. SHOULD adopt inspection-ticket identity and row cards.
10. SHOULD add missing tokens.
11. SHOULD make attributes schema-driven per game.
12. SHOULD re-verify unconfirmed claims.
