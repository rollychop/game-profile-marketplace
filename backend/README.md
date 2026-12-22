# Backend and CMS

```
npm install
npm run seed     # dummy listings, first run only
npm run dev      # API http://localhost:8080/v1, CMS http://localhost:8080/admin (password: admin)
npm test
```
Production: `npm run build`, production is the default. Set `APP_SECRET`, `ADMIN_PASSWORD`, `PUBLIC_URL`, then `npm start`. Back up `DATA_DIR`. The test gateway and dummy data refuse to run in production.

**Add a payment gateway**: write a class that implements `PaymentProvider` in `src/payments/`, add it to the list in `src/app.ts`. It then shows up in the CMS with an A/B share. Point the gateway's webhook at `/v1/payments/webhooks/<id>`.

**Turn on push**: save the Firebase service account JSON outside the repo and set `FCM_SERVICE_ACCOUNT` to its path. Email, SMS and WhatsApp keys are in `.env.example`.
