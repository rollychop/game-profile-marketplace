import { GoogleAuth, type ServiceAccount } from '../google-auth.js';

export interface StorePurchase {
  state: 'paid' | 'pending' | 'cancelled';
  productId: string; quantity: number; accountId: string; profileId: string;
  /** Google's own order number, which refunds need. */
  orderId: string | null;
  /** Bought by a licensed tester. No money moves. */
  test: boolean;
  /** Google already has our confirmation. */
  consumed?: boolean;
}
/** In paise, so nothing is rounded away. `listed` is before Google's own discounts. */
export interface StoreMoney { currency: string; paid: number; listed: number; tax: number; refunded: boolean }

/** What the shop needs from Google. Tests and development use a stand-in. */
export interface StoreApi {
  readonly pretend: boolean;
  /** Null when Google does not know the token. */
  purchase(token: string): Promise<StorePurchase | null>;
  money(orderId: string): Promise<StoreMoney>;
  /** Tells Google the buyer got what they paid for. Without it Google refunds after three days. */
  consume(productId: string, token: string): Promise<void>;
  refund(orderId: string): Promise<void>;
  /** Tokens of purchases that were refunded or charged back since then. */
  voided(since: number): Promise<string[]>;
}

type Money = { currencyCode?: string; units?: string; nanos?: number } | undefined;
const paise = (m: Money) => Number(m?.units ?? 0) * 100 + Math.round((m?.nanos ?? 0) / 10_000_000);

export class GooglePlay implements StoreApi {
  readonly pretend = false;
  private auth: GoogleAuth;
  constructor(account: ServiceAccount, private appId: string) { this.auth = new GoogleAuth(account, 'https://www.googleapis.com/auth/androidpublisher'); }

  private async call(method: 'GET' | 'POST', path: string) {
    const res = await fetch(`https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${this.appId}/${path}`, { method, headers: { authorization: `Bearer ${await this.auth.bearer()}` }, signal: AbortSignal.timeout(10_000) });
    const text = await res.text();
    return { status: res.status, ok: res.ok, body: (text ? JSON.parse(text) : {}) as any };
  }
  private async must(method: 'GET' | 'POST', path: string) {
    const r = await this.call(method, path);
    if (!r.ok) throw new Error(`Google Play ${r.status}: ${String(r.body?.error?.message ?? '').slice(0, 200)}`);
    return r.body;
  }

  async purchase(token: string): Promise<StorePurchase | null> {
    const r = await this.call('GET', `purchases/productsv2/tokens/${encodeURIComponent(token)}`);
    if ([400, 404, 410].includes(r.status)) return null;
    if (!r.ok) throw new Error(`Google Play ${r.status}`);
    const p = r.body, item = p.productLineItem?.[0];
    const state = ({ PURCHASED: 'paid', PENDING: 'pending', CANCELLED: 'cancelled' } as const)[p.purchaseStateContext?.purchaseState as 'PURCHASED'];
    if (!state) throw new Error('Google Play sent an unknown purchase state');
    return {
      state, productId: item?.productId ?? '', quantity: p.productLineItem?.length === 1 ? (item.productOfferDetails?.quantity ?? 1) : 0,
      accountId: p.obfuscatedExternalAccountId ?? '', profileId: p.obfuscatedExternalProfileId ?? '', orderId: p.orderId || null, test: !!p.testPurchaseContext,
      consumed: item?.productOfferDetails?.consumptionState === 'CONSUMPTION_STATE_CONSUMED',
    };
  }
  async money(orderId: string): Promise<StoreMoney> {
    const o = await this.must('GET', `orders/${encodeURIComponent(orderId)}`), item = o.lineItems?.[0];
    return { currency: o.total?.currencyCode ?? '', paid: paise(o.total), listed: paise(item?.listingPrice), tax: paise(item?.tax ?? o.tax), refunded: ['REFUNDED', 'PENDING_REFUND', 'CANCELED'].includes(o.state) };
  }
  async consume(productId: string, token: string) { await this.must('POST', `purchases/products/${encodeURIComponent(productId)}/tokens/${encodeURIComponent(token)}:consume`); }
  async refund(orderId: string) { await this.must('POST', `orders/${encodeURIComponent(orderId)}:refund?revoke=true`); }
  async voided(since: number) {
    const found: string[] = [];
    let page = '';
    do {
      const r = await this.must('GET', `purchases/voidedpurchases?startTime=${since}&maxResults=1000${page && `&token=${encodeURIComponent(page)}`}`);
      for (const v of r.voidedPurchases ?? []) found.push(v.purchaseToken);
      page = r.tokenPagination?.nextPageToken ?? '';
    } while (page);
    return found;
  }
}

/**
 * Development only. The app's test sheet makes the token itself: `test:paid:<profile>:<account>:<product>:<any>`.
 * `later` stays pending for 20 seconds and is then paid.
 */
export class PretendStore implements StoreApi {
  readonly pretend = true;
  private seen = new Map<string, number>();
  async purchase(token: string): Promise<StorePurchase | null> {
    const [mark, kind, profileId, accountId, productId, nonce] = token.split(':');
    if (mark !== 'test' || !nonce) return null;
    if (!this.seen.has(token)) this.seen.set(token, Date.now());
    const state = kind === 'fail' ? 'cancelled' : kind === 'later' && Date.now() - this.seen.get(token)! < 20_000 ? 'pending' : 'paid';
    return { state, productId: productId!, quantity: 1, accountId: accountId!, profileId: profileId!, orderId: null, test: true };
  }
  async money(): Promise<StoreMoney> { return { currency: 'INR', paid: 0, listed: 0, tax: 0, refunded: false }; }
  async consume() {}
  async refund() {}
  async voided() { return []; }
}
