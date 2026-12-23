# Google Play: payments and updates
Facts checked on 23 Dec 2026. Nothing here has been tried against the real Google Play yet, because there is no Play Console app.

## Set up in Play Console (owner)
1. Open a Play Console developer account and add a payments profile, so Google can pay you.
2. Create the app with the package name `com.rollychop.profiles`. Build it with `./gradlew :androidApp:bundlePlayRelease -PapiUrl=https://your-server` and upload it to the internal testing track.
3. Under one-time products, make one product per price you sell at: `profile_799` at ₹799, `profile_3499` at ₹3,499 and so on. Sell them in India only. The CMS lists the exact names on its Payments page. Check there that Google allows your highest price; we could not confirm its limit for rupees.
4. Add your own Google account under licence testing, so your test payments cost nothing.
5. In Google Cloud, make a service account, turn on the Android Publisher API and create a JSON key. In Play Console, invite that account with "view financial data" and "manage orders and subscriptions".
6. Put the JSON on the server as `PLAY_SERVICE_ACCOUNT` (see `backend/.env.example`). Never commit it.
7. In the CMS, Payments: turn Google Play on and list the prices. While testing, tick "Accept test purchases". Untick it before opening to the public.

Know before you decide
- Google keeps 15% of the first $1M a year and 30% above that. The CMS price is what the buyer pays, so raise prices if you want to cover it.
- Digital goods in a Play Store app must use Play Billing. UPI or a gateway beside it there needs Google's alternative billing programme for India, and saves only 4 points of the fee. The APK you share yourself is free to use UPI or a gateway. The CMS starts that way.
- Google signs the Play copy with its own key, so a phone cannot go from the shared APK to the Play copy without uninstalling first.
- Google allows about 1,000 products per app, so keep prices to a tidy set.

## How a purchase works
- One product per price. The order id and a scrambled user id travel with the purchase, so it always finds its order.
- The app checks that Google shows the same rupee price, opens Google's sheet and sends the token to `POST /orders/:id/play`. The server asks Google, checks product, order, buyer and money, marks the order paid and consumes the purchase. The phone never decides anything.
- Until it is consumed, the purchase stays with Google. The app sends everything it still finds there at start, on return and after a slow payment. The server also checks again by itself.
- Pending payments keep the profile held for up to 75 minutes. Late, wrong or double payments are refunded through Google. Refunds made at Google are noticed every 10 minutes.
- Without a key, a development server pretends to be the store and the app shows a test sheet: pay, pay slowly, fail.

## App updates
- Two builds of the same app: `direct` (shared APK) and `play`. Google Play forbids an app there to update itself, so the download code and the install permission are only in `direct`.
- `direct`: upload the APK in the CMS under App updates. The server reads its version. The app downloads it, checks size, SHA-256, package and version, then opens Android's installer. Android refuses a file signed with another key.
- `play`: set the newest version there after Google has released it. The app uses Google's own update sheet, or the store page if Google does not offer it yet.
- "Oldest version allowed" makes an update required. Older copies then open on the update page, with the way to orders still open. The server never asks for more than the newest version that copy can get.
