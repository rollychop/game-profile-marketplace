# Ads
Facts checked on 23 Dec 2026. No ad has been seen on a screen yet: on slow cloud emulators (Android 9 and 13) Google's library loaded, then gave up with "Internal error". Try a real phone first. The card's layout was checked with stand-in text, Hindi included. No real account, Meta bid or consent form has been tried.

Test builds show "Last ad" in Settings, with the reason when none came.

## Choice
AdMob runs the auction (mediation with bidding). Meta Audience Network only sells through bidding, so it always needs such a platform. AppLovin MAX (Meta support in open beta) and Unity LevelPlay also work with Meta. To change, write another `AdSource` (`app/shared/.../data/Ads.kt`) and give it its own `network` name.

## Set up (owner)
Meta cannot register an app without a live store listing, and AdMob limits ads until the app is linked to a store and reviewed. So publish first, with ads off or on test.
1. AdMob: create an account, add the Android app and link it to its store page. Create one **native** ad unit.
2. Build with the app number: `./gradlew :androidApp:bundlePlayRelease -PapiUrl=https://… -PadmobAppId=ca-app-pub-…~…`. A build without it can only show Google's sample ads, whatever the CMS says.
3. CMS, Ads: paste the ad unit (`ca-app-pub-…/…`), keep test ads on, and try it.
4. Meta: in Monetization Manager add the app, choose AdMob as the mediation platform and create a native placement. In AdMob make a mediation group for the native unit, add Meta as a bidding source, accept its agreement and enter the placement. No app change is needed.
5. Put both networks' lines in `app-ads.txt` on the website named in the store listing.
6. Play Console: say that the app contains ads and uses the advertising ID, and fill in Data safety for both networks. The ad libraries add the permissions `AD_ID` and `READ_BASIC_PHONE_STATE`.
7. AdMob, Privacy & messaging: publish a consent message if the app is offered in Europe or the UK. The app shows it by itself and adds "Ad choices" to Settings.
8. Turn off test ads in the CMS. Never tap your own real ads.

More bidders (Liftoff, Mintegral, InMobi and so on): add the adapter in `libs.versions.toml` and the AdMob group. Each one makes the app bigger; Google and Meta together added about 1.7 MB.

## Open questions
- **Players under 18.** Personalised ads are off by default and ads are limited to a "Teen" rating. Indian law on children's data needs a lawyer's answer before personalised ads are turned on. We do not know if Meta follows our "not personalised" setting.
- **Accounts for sale.** Neither network's rules name them, but a review may refuse the app. Showcase only is safer.

## Rules in the app
- Places: `ad_slot` on the home page and every few profiles in Browse. Never on a profile, checkout, payment, orders or sign-in. No full-screen ads.
- A place has a fixed height before, during and after loading. It disappears only while out of sight. Offline it takes no room.
- One ad is kept ready and one request runs at a time. After no ad: 30 s, 2 min, then 10 min of rest. An ad is replaced after 20 minutes, when its place is seen again.
- Nothing starts in the first 1.5 s. Meta's own start-with-the-app part is removed in the manifest.
- The consent form opens only over Home or Browse. No ad is asked for before it is answered.
- The Filter bar hides while an ad is behind it.
- Version 7 is the first with ads. Older copies get none.
