import { createHash } from 'node:crypto';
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

  /**
   * Picks the A/B variant. The first pick is stored, so a buyer keeps the same checkout for the whole experiment.
   * If their provider is switched off, this order uses another one and the stored pick stays.
   */
  assign(userId: string): { provider: PaymentProvider; experiment: string; variant: string } {
    const cfg = this.settings.get('payments');
    const result = (provider: PaymentProvider, variant: string) => ({ provider, experiment: cfg.experiment, variant });
    const usable = this.providers.filter((p) => cfg.providers[p.id]?.enabled && cfg.providers[p.id]!.weight > 0 && p.available());
    if (!usable.length) throw new ApiError(503, 'payments_off', 'Payments are paused right now. Please try again later.');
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
