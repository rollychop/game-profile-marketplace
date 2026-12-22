# UX research: game profile marketplace (BGMI, Free Fire)

Researched 2026-12-22. **[E]** = evidence (sourced; some via stored page copies). **[O]** = researcher opinion or design proposal, untested with users.

## 0. Read first: the launch risk
- **[E]** Free Fire: "Accounts are personal, non-transferable and free. Both selling and buying an account is strictly prohibited." [Garena support](https://ffsupport.garena.com/hc/en-us/articles/4501218599066)
- **[O]** The core product trades what the publisher bans. Buyers can lose the account. Design cannot fix this; the owner should decide knowingly (section 5).

## 1. Marketplaces
**[E]**
- igitems cards: title, rank, seller rating, delivery time, price, level, skin count, upgradable guns, X-Suits, mythics, cars, UC. Rank and budget filters; "Top Picks" default, price sort. Claims escrow and refunds. [igitems](https://igitems.com/pubgindia-account)
- Its detail page adds an 8-image gallery, login type (Twitter/Gmail), email access, season history, seller rating and order count. [listing](https://igitems.com/product/bgmi-premium-account-m416-glacier-level-5-og-snowflake-set-PJzDd2RYuF94W6dDsM)
- PlayerAuctions: offer ID, delivery time, after-sale protection, seller level, member-since, order count, rating; filters for delivery, protection, price, server; payment held until delivery is confirmed; states it is not affiliated with the game. [PlayerAuctions](https://www.playerauctions.com/bgmi-account/)
- Complaints: seller recovered a PUBG Mobile account months after sale [complaint](https://www.sikayetvar.com/en/pubg-pubgmobilecom-us/i-lost-access-to-my-pubg-mobile-account-after-the-seller-recovered-it). Tamil Nadu cyber police warned of fake BGMI ID ads that take payment and vanish [Digit](https://www.digit.in/news/general/bgmi-id-scam-govt-authorities-warn-players-of-gaming-credentials-fraud-on-instagram-details-inside.html). Trustpilot's AI summary for PlayerAuctions mentions slow ID checks and hard security disputes [Trustpilot](https://www.trustpilot.com/review/playerauctions.com?page=2).
- A buying guide advises against WhatsApp/Telegram sellers and paying sellers directly [Cashify](https://www.cashify.in/how-to-buy-sell-bgmi-account?amp=1). **That is exactly our contact model.**

Not verified: Eldorado.gg, G2G, FunPay, GameFlip, ZeusX interfaces; no Indian WhatsApp-only seller storefront was examined.

**[O]** We have no escrow, so never imply protection. Earn trust with facts: listing ID, "checked on <date>", real screenshots, stated bind status, visible Sold history, one official contact number, scam warning before contact.

## 2. Attributes
**[E]** Value drivers named: rank, rare skins/outfits/emotes, Royal Passes, inventory size, account age ([Cashify](https://www.cashify.in/how-to-buy-sell-bgmi-account?amp=1)); level, skins, upgradable guns, X-Suits, mythics, cars, UC, rank, login type, old Royal Pass seasons ([igitems listing](https://igitems.com/product/bgmi-premium-account-m416-glacier-level-5-og-snowflake-set-PJzDd2RYuF94W6dDsM)).

**[O]** CMS schema. The Free Fire set is from domain knowledge; **no source was retrieved**, so the owner must confirm it.

| Field | BGMI | Free Fire |
|---|---|---|
| Card headline | rank, level | rank, level |
| Card chips (max 3) | X-Suits, upgraded guns (max level), mythics | evo guns (max level), bundles, Elite Pass count |
| Detail | outfits, gun skins, vehicles, Royal Pass seasons, UC, emotes, account year | gun skins, rare bundles, emotes, pets, characters, diamonds, V Badge |
| Required trust fields | login/bind type, linked count, email included, server, checked date | same |

Named items (for example "M416 Glacier Lv 5") should be searchable tags.

## 3. Mobile UX
**[E]**
- Baymard (retail, not game accounts): allow multi-select filters, show applied filters in a top row on mobile, offer price/rating/popular/newest sorts, show at least 3 thumbnails per item; 78% of mobile sites are mediocre or worse on list UX. [Baymard](https://baymard.com/blog/current-state-product-list-and-filtering)
- 49% hold phones one-handed; about 75% of interactions are thumb-driven (older studies, as cited). [Smashing](https://www.smashingmagazine.com/2016/09/the-thumb-zone-designing-for-mobile-users/)
- Minimum touch target 48dp. [Android](https://developer.android.com/develop/ui/compose/accessibility/api-defaults)

**[O]**
- Primary actions at the bottom; bottom sheets for filter and sort.
- Full-width cards with a 16:9 image; game screenshots are landscape. Three-thumb strip under the hero image.
- Low-end Android: CMS produces 360/720/1440 px WebP; disk cache; lists never load full size; no live blur or heavy shadows; skip shimmer on low-RAM devices.
- Static skeletons; offline shows cached list with "Updated 2 h ago"; empty results offer removing the most restrictive filter.

## 4. Visual direction
**[O]** Three options:
- **A. Field Dossier:** warm paper, ink, signal orange. Readable and distinctive; weak for dark screenshots.
- **B. Loadout (chosen):** graphite-olive dark, bone text, marigold accent, mint for checked facts. Game screenshots stand out; reads as gaming without neon purple.
- **C. Match Poster:** flat red/cream blocks, huge type. Bold but tiring in lists and competes with images.

| Token | Hex | Contrast on bg / surface / raised |
|---|---|---|
| bg | #111412 | |
| surface | #1A1F1C | |
| raised | #242B26 | |
| text | #F2EFE6 | 16.1 / 14.5 / 12.6 |
| muted | #A9B2A8 | 8.5 / 7.7 / 6.6 |
| accent | #FFB43D | 10.5 / 9.4 / 8.2 |
| checked | #5FD3B0 | 10.1 / 9.1 / 7.9 |
| danger | #FF7A66 | 7.3 / 6.6 / 5.7 |
| on-accent | #161100 | 10.6 on accent |
| outline | #6E7A70 | 4.1 / 3.7 (borders only, not text) |

Ratios computed with the WCAG luminance formula.

- **Type:** Barlow Condensed 600/700 for titles, prices, stats ([OFL](https://raw.githubusercontent.com/google/fonts/main/ofl/barlowcondensed/OFL.txt)); Manrope 400/600 for body ([OFL](https://raw.githubusercontent.com/google/fonts/main/ofl/manrope/OFL.txt)). Bundle the files; tabular numerals; body 15sp, label 12sp minimum. Test the rupee glyph in both (unverified).
- **Spacing:** 4dp base; 8/12/16/24/32; screen margin 16.
- **Shape:** one cut corner (10dp, top-right) on cards and primary button; other corners 4dp. 1dp outlines, no elevation shadows, no ripple (press = 0.98 scale and raised fill), no FAB or Material app bar.
- **Motion:** press 90ms, sheet 220ms ease-out, image crossfade 150ms; honour reduced motion.
- Compose Foundation with own tokens and components.

## 5. Legal and policy

**Garena.** Support text above, and "account sharing, buying, exchanging or selling your Free Fire Game account is a direct violation of our Terms of Service" [Garena support](https://ffsupport.garena.com/hc/en-us/articles/4501218599066). Secondhand quote of ToS 6.2: "Your Account is non-transferable and only for your personal use." [Sportskeeda](https://sportskeeda.com/free-fire/fact-check-can-buying-selling-free-fire-accounts-get-banned). Full ToS not read.

**Krafton. NOT VERIFIED verbatim.** The official [Terms](https://terms.krafton.com/en/terms_of_service/bgmi) and [Rules of Conduct](https://terms.krafton.com/en/rules_of_conduct/bgmi) pages returned headings only. Secondary sources: Krafton acts against trading or selling accounts or game data without written approval, and profiting from the service without approval [Sportskeeda](https://sportskeeda.com/esports/can-buying-selling-bgmi-id-get-banned); it prohibits advertising accounts for sale on any platform [InsideSport](https://www.insidesport.in/?p=925057). One source says IDs are not explicitly mentioned [PlatoAi](https://platoai.gbaglobal.org/platowire/understanding-the-rules-of-conduct-is-selling-bgmi-id-legal). Owner should read the official text in a browser.

**Google Play.**
- Deception: "We don't allow apps that help users to mislead others or are functionally deceptive in any way." and "Don't impersonate other apps, brands, or government entities." [Deceptive Behavior](https://support.google.com/googleplay/android-developer/answer/9888077)
- Payments: billing covers "Play-distributed apps requiring or accepting payment for access to in-app features or services"; peer-to-peer payments and physical goods are excluded; otherwise "apps may not lead users to a payment method other than Google Play's billing system." [Payments](https://support.google.com/googleplay/android-developer/answer/9858738?hl=en)
- "We don't allow apps that facilitate or promote illegal activities." [Illegal Activities](https://support.google.com/googleplay/android-developer/answer/9878877)
- "We don't allow apps that infringe on others' trademarks." [Developer Program Policy](https://support.google.com/googleplay/android-developer/answer/18977446?hl=en_mt)
- **Not found:** a clause naming third-party ToS violations or game account sales. The policy page was only partly readable, so absence is not established.

**Trademarks. [O]** No game logos, key art or fonts; neutral name and icon; game names only as text labels; footer "Not affiliated with or endorsed by Krafton or Garena." A disclaimer does not license anything. Screenshots contain publisher art and remain a takedown risk. Publisher trademark guidelines were not reviewed. Dummy data should use original placeholder art.

**Launch. [O]** Expect Play rejection or later removal as a real risk (deception, IP, and whether the seller's own account sales count as peer-to-peer are judgement calls). Plan **direct signed APK first**, with in-app version check. Do not disguise the app to pass review. Direct APK removes Play review, not the publisher ToS or trademark exposure. Unverified: Android developer-verification rules for sideloaded apps in India; check before release. Get legal advice before public launch.

## 6. Screen specs [O]
Bottom nav (custom): Home, Browse, Saved. Settings via header icon.

**Home.** Wordmark and settings; search field; two large game tiles with live counts; budget chips (under ₹1k, 1–5k, 5–15k, 15k+); "Just added" cards; "Recently viewed". One reserved ad slot after the fourth card (fixed height, collapsed while ads are off). Pull to refresh. States: skeleton, offline cache, retry.

**Card.** 16:9 image with game label and Sold/New state; price (largest); title, 2 lines; rank and level; 3 chips; login type; save button (48dp).

**Browse + filter.** Sticky game switch, result count, Filter and Sort buttons placed in a bottom bar; applied chips removable at top. Sheet: price range, rank (multi), level minimum, login type (multi), game-specific items (multi), hide sold; footer "Show N results". Sorts: newest, price low, price high, level. Filters survive back navigation. Ad slot every 8 cards.

**Detail.** Swipe gallery with counter and thumbnails; tap for zoomable full screen. Price, title, listing ID, posted and checked dates. 2x3 stat grid. "Login and ownership" block in plain words, including what is unknown. Collapsible inventory groups. Persistent risk note: "Game publishers forbid account sales. Accounts can be banned or recovered." Similar listings; one ad slot below them, never near the CTA. Sticky bar: save and "Contact seller"; if sold: "See similar".

**Saved.** Local storage, no login. Cards with "price dropped" and "sold" markers; compare is deferred. Empty: explanation and "Browse" button.

**Contact flow.** Sheet: listing summary; three safety lines (verify the number matches this app; ask for a live screen recording; never share your own OTP or password); buttons WhatsApp and Telegram with prefilled "Hi, is listing #ID (₹price) available?"; "Copy message" fallback if the app is missing. No ads here. Number comes from server config.

**Settings / About.** Data saver (low-res images), clear cache, reduce motion, how buying works, safety guide, report a listing, privacy policy, non-affiliation notice, licences (OFL), version and update check.

**Accessibility.** 48dp targets, image descriptions, text scaling to 200% without clipping, state never by colour alone.
