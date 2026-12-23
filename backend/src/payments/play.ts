import type { Config } from '../config.js';
import { sign } from '../crypto.js';
import type { Settings } from '../settings.js';
import type { StoreApi } from './play-api.js';
import type { PaymentContext, PaymentProvider } from './types.js';

/** Google Play Billing. Google holds the prices, so every price needs its own product there. */
export class PlayBilling implements PaymentProvider {
  readonly id = 'play';
  readonly label = 'Google Play';
  readonly kind = 'store';
  readonly holdMinutes = 15;
  readonly where = ['play'] as const;
  readonly only: readonly ['play'] | undefined;
  constructor(private cfg: Config, private settings: Settings, readonly api: StoreApi | null) {
    // The stand-in needs no Play Store, so a copy installed from a file can try it too.
    this.only = api?.pretend ? undefined : ['play'];
  }
  available() { return !!this.api; }
  accepts(amount: number) { return this.settings.get('payments').play.prices.includes(amount); }
  product(amount: number) { return `${this.settings.get('payments').play.prefix}${amount}`; }
  /** Says "same buyer" to Google without saying who. */
  account(userId: string) { return sign(this.cfg.secret, 'play-account', userId); }
  async create(ctx: PaymentContext) {
    return { ref: ctx.orderId, action: { type: 'play' as const, productId: this.product(ctx.amount), accountId: this.account(ctx.userId), profileId: ctx.orderId, amount: ctx.amount, test: !!this.api?.pretend } };
  }
}
