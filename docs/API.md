# API (`/v1`, JSON, times in epoch ms, money in whole rupees)
Errors: `{error, message, ...}`; `message` is ready to show. Auth: `Authorization: Bearer <token>`.

| Call | Notes |
|---|---|
| GET /config | games and ranks, loginTypes, supportUrl, minAppVersion, adsEnabled |
| GET /home | `{sections:[{id,type,...}]}`; skip unknown types |
| GET /listings | game, minPrice, maxPrice, minLevel, rank=a,b, login=a,b, q, ids, hideSold, sort, limit, offset → `{items,total,nextOffset}` |
| GET /listings/:id | card plus description, images, facts, groups, ownership, similar |
| POST /auth/code `{identifier}` | `devCode` only in development |
| POST /auth/verify `{identifier,code}` | `{token,user}` |
| POST /auth/sign-out, /devices | push token registration |
| POST /orders `{listingId,expectedPrice,acceptedRisk}` | errors: reserved, sold, price_changed `{price}`, open_order `{orderId}` |
| GET /orders, /orders/:id | poll while paying |
| POST /orders/:id/utr `{utr}`, /cancel, /reveal, /finish `{works,problem}` | |
| GET /notifications, POST /notifications/read | |

Order status: reserved → (submitted) → paid → ready → completed. Side: expired, cancelled, disputed, refund_due, refunded. `canSubmitUtr` says when the UTR field may be shown, including after a late or cancelled payment.
`payment` is `{type:"open_url",url}` or `{type:"upi_qr",payeeName,vpa,amount,note,uri,qr[],reviewHours}`. `qr` rows are strings of 0 and 1.
