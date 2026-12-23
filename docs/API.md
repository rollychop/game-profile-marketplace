# API (`/v1`, JSON, times in epoch ms, money in whole rupees)
Errors: `{error, message, ...}`; `message` is ready to show. Auth: `Authorization: Bearer <token>`. The app sends `x-app: play/6` (or `direct`, `ios`, with its version code); without it the server assumes an old shared APK.

| Call | Notes |
|---|---|
| GET /config | appName, tabs, theme, screens, games (mode, ranks, filters), loginTypes, supportUrl, minAppVersion, update `{version,name,notes,url?,size?,sha256?}` or null, ads `{network,test,unit,personalised,browse:{first,every,max}?}` or null. Send `x-install` with a random id |
| GET /home | `{sections:[{id,type,...}]}`; skip unknown types |
| GET /listings | game, minPrice, maxPrice, minLevel, rank=a,b, login=a,b, q, ids, hideSold, f=key:value,… (game fields), sort, limit, offset → `{items,total,nextOffset}` |
| GET /listings/:id | card plus description, images, facts, groups, ownership, similar. `forSale` false means showcase, or a hidden game |
| GET /screens/:name?listing= | see SCREENS.md |
| GET /events, /events/:id | tournaments; `player` is set once you joined. A hidden game's tournament opens only for people who joined |
| POST /events/:id/join `{player}`, /leave | safe to repeat; errors: closed, full |
| POST /auth/code `{identifier}` | `devCode` only in development |
| POST /auth/verify `{identifier,code}` | `{token,user}` |
| POST /auth/sign-out, /devices | push token registration |
| POST /orders `{listingId,expectedPrice,acceptedRisk}` | errors: not_for_sale, reserved, sold, price_changed `{price}`, open_order `{orderId}`, payments_off, no_method (nothing accepted for this copy and price), store_busy (this buyer's earlier store payment of the same price is not finished), update (version too old) |
| GET /orders, /orders/:id | poll while paying |
| POST /orders/:id/utr `{utr}`, /cancel, /reveal, /finish `{works,problem}` | sending the same UTR again changes nothing |
| POST /orders/:id/play `{token}` | gives the server a Google Play purchase token. Safe to repeat. Returns the order, or `{ok:true}` when it belongs to another account |
| GET /notifications, POST /notifications/read `{upTo}` | marks ids up to `upTo` |

Order status: reserved → (submitted) → paid → ready → completed. Side: expired, cancelled, disputed, refund_due, refunded. `expiresIn` is the milliseconds left when the answer was made; count down from it, not from `expiresAt`. `canSubmitUtr` says when the UTR field may be shown, including after a late or cancelled payment.
`payment` is `{type:"open_url",url}` or `{type:"upi_qr",payeeName,vpa,amount,note,uri,qr[],reviewHours}`. `qr` rows are strings of 0 and 1. Google Play: `{type:"play",productId,accountId,profileId,amount,test}`. `paying` means the store has a payment that is not decided yet: show no way to pay or cancel.

Limits the app relies on: money up to 10,000,000, ids within 32 bits, no commas in ranks, options or login types, no two fields with the same label.
