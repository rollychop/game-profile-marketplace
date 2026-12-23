import { createHash } from 'node:crypto';
import type { AppChannel } from '../client.js';
import type { DB } from '../db.js';
import { ApiError } from '../errors.js';
import type { Settings } from '../settings.js';
import type { PaymentProvider } from './types.js';

export class Payments {
  constructor(private db: DB, private settings: Settings, readonly providers: PaymentProvider[]) {}

  get(id: string): PaymentProvider {
    const p = this.providers.find((x) => x.id === id);
    if (!p) throw new ApiError(404, 'not_found', 'Unknown payment provider.');
    return p;
  }

  /** Is this way to pay open to this copy of the app, for this amount? The CMS decides, within what the provider can do. */
  accepted(p: PaymentProvider, channel: AppChannel, amount: number): boolean {
    const c = this.settings.get('payments').providers[p.id];
    return !!c?.enabled && (c.channels ?? p.where).includes(channel) && (!p.only || p.only.includes(channel))
      && amount >= (c.min ?? 0) && amount <= (c.max ?? Infinity) && (p.accepts?.(amount) ?? true);
  }

  /**
   * Picks the A/B variant. The first pick is stored, so a buyer keeps the same checkout for the whole experiment.
   * If their provider is switched off, this order uses another one and the stored pick stays.
   */
  assign(userId: string, to: { channel: AppChannel; amount: number; storeBusy?: boolean }): { provider: PaymentProvider; experiment: string; variant: string } {
    const cfg = this.settings.get('payments');
    const result = (provider: PaymentProvider, variant: string) => ({ provider, experiment: cfg.experiment, variant });
    const on = this.providers.filter((p) => cfg.providers[p.id]?.enabled && cfg.providers[p.id]!.weight > 0 && p.available());
    if (!on.length) throw new ApiError(503, 'payments_off', 'Payments are paused right now. Please try again later.');
    const fits = on.filter((p) => this.accepted(p, to.channel, to.amount));
    const usable = fits.filter((p) => p.kind !== 'store' || !to.storeBusy);
    if (!usable.length && fits.length) throw new ApiError(409, 'store_busy', 'Google Play is still finishing your last payment of this amount. Try again in a few minutes.');
    if (!usable.length) throw new ApiError(409, 'no_method', 'This profile cannot be paid for in this copy of the app right now. You were not charged.');
    const saved = this.db.prepare('SELECT variant FROM assignments WHERE user_id = ? AND experiment = ?').get(userId, cfg.experiment) as { variant: string } | undefined;
    const kept = usable.find((p) => p.id === saved?.variant);
    if (kept) return result(kept, kept.id);
    const total = usable.reduce((n, p) => n + cfg.providers[p.id]!.weight, 0);
    let at = createHash('sha256').update(`${cfg.experiment}:${userId}`).digest().readUInt32BE(0) % total;
    const pick = usable.find((p) => (at -= cfg.providers[p.id]!.weight) < 0)!;
    this.db.prepare('INSERT OR IGNORE INTO assignments VALUES (?, ?, ?)').run(userId, cfg.experiment, pick.id);
    return result(pick, saved?.variant ?? pick.id);
  }
}
