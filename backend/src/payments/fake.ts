import type { Config } from '../config.js';
import { safeEqual, sign, token } from '../crypto.js';
import { ApiError } from '../errors.js';
import type { PaymentProvider } from './types.js';

/** Stands in for a real gateway: a hosted page plus a signed webhook. Never available in production. */
export class FakeGateway implements PaymentProvider {
  readonly id = 'fake';
  readonly label = 'Test gateway';
  readonly kind = 'hosted';
  readonly holdMinutes = 10;
  readonly where = ['direct'] as const;
  constructor(private cfg: Config) {}
  available() { return !this.cfg.production; }
  async create() {
    const ref = token();
    return { ref, action: { type: 'open_url' as const, url: `${this.cfg.publicUrl}/fake-gateway/${ref}` } };
  }
  signBody(body: string) { return sign(this.cfg.secret, 'fake-webhook', body); }
  parseWebhook(headers: Record<string, unknown>, raw: string) {
    if (!this.available() || !safeEqual(String(headers['x-signature'] ?? ''), this.signBody(raw))) throw new ApiError(401, 'bad_signature', 'Bad signature.');
    const e = JSON.parse(raw) as { id: string; ref: string; status: 'paid' | 'failed'; amount: number };
    return { eventId: e.id, ref: e.ref, status: e.status, amount: e.amount };
  }
}
