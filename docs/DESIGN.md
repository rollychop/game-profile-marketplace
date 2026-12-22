# Design: the inspection ticket

Every listing is an inspected item with a ticket: an ID, a fixed stat strip, a checked stamp and a price stub. The order screen reuses the stub as a receipt. Source: `research/01` as corrected by `research/02`.

## Tokens
| Token | Hex | Use |
|---|---|---|
| bg | #111412 | screen |
| surface | #1D231F | cards, bars |
| raised | #2B332D | pressed, chips, inputs |
| line | #3A443D | 1dp card borders, dividers |
| outline | #849186 | input borders, focus |
| text / muted | #F2EFE6 / #A9B2A8 | |
| accent / onAccent | #FFB43D / #161100 | price, the one primary action |
| checked | #5FD3B0 | verified facts, success |
| pending | #FFD66B | waiting |
| danger | #FF7A66 | errors, sold |

A status is always an icon plus a word. Type: Barlow Condensed 600/700 (titles, prices, stats), Manrope 400/600 (body). Body 15sp, label 12sp minimum. Spacing 4/8/12/16/24/32, screen margin 16. Corners 4dp; only the price stub has notches. No elevation, ripple, gradient or FAB.

## Motion (fluid, cheap)
Only transform and alpha animate. Press scales to 0.97 on a spring. The listing image travels from card to detail as a shared element. Sheets follow the finger. Tab indicator slides. Save icon pops once. Price stub tears on payment success. Honour the system reduce-motion setting.

## Navigation
Home, Browse, Saved, Orders. Bell and settings in the Home header. Bar hidden on detail and checkout.

## Screens
- **Home**: server-driven. Sections `hero`, `game_switch`, `budget_chips`, `listing_rail`, `listing_list`, `notice`, `ad_slot`. Unknown types are skipped so old apps survive new sections.
- **Browse**: search, applied filters as removable chips, row cards (128dp thumb, 3 per 360x640 screen), Filter/Sort bar that hides on scroll. Sheet has price, rank, level, login type, hide sold, and a live "Show N".
- **Detail**: uncropped gallery (fit on surface), full-screen zoom, ticket, stat strip, "Login and ownership", inventory groups, risk note, similar. Sticky stub: price and "Buy".
- **Sign in**: only at Buy or Orders. OTP. Returns to the same listing.
- **Checkout**: summary, risk box, then the variant the server assigned. Hosted: open page, wait for the server. UPI: QR, copy amount and ID, UTR field, submitted state. Visible hold timer.
- **Order**: receipt stub, timeline, next action, reveal login, works / report a problem.
- **Orders, Saved, Notifications, Settings**: each has loading, empty, offline and error states.

## Ads (off until the end)
Slots come from the server. Fixed height reserved, labelled "Ad", never next to a buy button, never on detail's sticky area, checkout, orders or sign-in. No interstitial on open or back. Collapsed when off.
