import { randomUUID } from 'node:crypto';
import type { DB } from './db.js';
import { ApiError } from './errors.js';
import type { Order, Orders } from './orders.js';
import type { StoreMoney, StorePurchase } from './payments/play-api.js';
import type { PlayBilling } from './payments/play.js';
import type { Settings } from './settings.js';

interface Row { id: string; order_id: string; amount: number; status: string; action: string; token: string; store_order: string | null; test: number; task: 'check' | 'consume' | 'refund' | null; tries: number; created_at: number }

const MINUTE = 60_000, DAY = 86_400_000;
/** A slow payment, such as cash, keeps the profile for this long after the order was made. If it lands later, late money rules apply. */
const PENDING_HOLD = 75 * MINUTE;
const VOIDS = 'play_voids_at';

/**
 * Everything between us and Google Play for one purchase: is it true, is the money right, tell Google it was delivered, send it back.
 * The phone only passes on a token. Google is asked each time, outside a database transaction, and every step can run twice safely.
 */
export class StoreDesk {
  private working = false;
  private voidsAt = 0;
  constructor(private db: DB, private orders: Orders, private play: PlayBilling, private settings: Settings, private production: boolean) {}

  private get api() {
    if (!this.play.api) throw new ApiError(503, 'payments_off', 'Google Play payments are not set up.');
    return this.play.api;
  }
  private row(token: string) { return this.db.prepare("SELECT * FROM payments WHERE provider = 'play' AND token = ?").get(token) as Row | undefined; }
  private set(id: string, status: string, task: Row['task'], wait = 0) {
    this.db.prepare('UPDATE payments SET status = ?, task = ?, task_at = ?, tries = 0, problem = NULL, updated_at = ? WHERE id = ?').run(status, task, task ? Date.now() + wait : null, Date.now(), id);
  }

  /** Called with what the phone has. The proof is Google's answer, so it does not matter who is signed in. */
  async claim(orderId: string, token: string) {
    try {
      if (!(await this.check(orderId, token))) throw new ApiError(409, 'bad_purchase', 'Google Play does not know this purchase yet. If you paid, it shows here soon or Google returns the money.');
    } catch (e) {
      if (e instanceof ApiError) throw e;
      throw new ApiError(502, 'store_down', 'We could not reach Google Play. Your payment is safe, and we will check it again.', { cause: String(e) });
    }
  }

  /** False when Google does not know the token. */
  private async check(orderId: string, token: string): Promise<boolean> {
    const o = this.orders.byId(orderId);
    if (o.provider !== 'play') throw new ApiError(409, 'bad_state', 'This order is not paid through Google Play.');
    const known = this.row(token);
    if (known && ['paid', 'refunded', 'extra'].includes(known.status)) return true;
    const p = await this.api.purchase(token);
    if (!p) {
      // Google knew it before, so a no now is more likely a wrong setting on our side. By the fourth day Google has returned the money.
      if (known && Date.now() - known.created_at < 4 * DAY) throw new Error('Google Play does not know a purchase it knew before. Check the package name and the key.');
      if (known) this.set(known.id, 'failed', null);
      return false;
    }
    const first = this.orders.payment(orderId);
    const wanted = JSON.parse(first.action) as { productId: string };
    if (p.profileId !== o.id || p.accountId !== this.play.account(o.user_id) || p.productId !== wanted.productId || p.quantity !== 1) throw new ApiError(409, 'bad_purchase', 'This Google Play purchase belongs to something else.');

    // Remembered before anything else can fail, so a crash or a silent phone cannot lose it.
    const open = this.db.transaction(() => this.remember(orderId, token, p))();
    if (!open || p.state !== 'paid') return true;
    const money = p.test || !p.orderId ? null : await this.api.money(p.orderId);
    this.db.transaction(() => this.accept(orderId, token, p, money))();
    return true;
  }

  /** Returns false when there is nothing left to decide. */
  private remember(orderId: string, token: string, p: StorePurchase): boolean {
    const now = Date.now();
    let row = this.row(token);
    if (!row) {
      const first = this.orders.payment(orderId) as unknown as Row;
      const free = this.db.prepare("SELECT id FROM payments WHERE order_id = ? AND token IS NULL").get(orderId) as { id: string } | undefined;
      // A second purchase for the same order gets its own row. Its money must go back on its own.
      if (free) this.db.prepare('UPDATE payments SET token = ? WHERE id = ?').run(token, free.id);
      else this.db.prepare('INSERT INTO payments (id,order_id,provider,ref,amount,status,action,token,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?,?,?)').run(randomUUID(), orderId, 'play', token, first.amount, 'created', first.action, token, now, now);
      row = this.row(token)!;
    }
    if (['paid', 'refunded', 'extra', 'failed'].includes(row.status)) return false;
    this.db.prepare('UPDATE payments SET store_order = coalesce(?, store_order), test = ? WHERE id = ?').run(p.orderId, p.test ? 1 : 0, row.id);
    const o = this.orders.byId(orderId);
    if (p.state === 'cancelled') {
      this.set(row.id, 'failed', null);
      this.event(o, 'The payment did not go through. You were not charged.');
      return false;
    }
    if (row.status !== 'pending') {
      this.set(row.id, 'pending', 'check', 20_000);
      const until = o.created_at + PENDING_HOLD;
      if (o.status === 'reserved' && (o.expires_at ?? 0) < until) this.db.prepare('UPDATE orders SET expires_at = ? WHERE id = ?').run(until, o.id);
    }
    return true;
  }

  private accept(orderId: string, token: string, p: StorePurchase, money: StoreMoney | null) {
    const row = this.row(token)!;
    if (row.status !== 'pending') return;
    const o = this.orders.byId(orderId);
    if (p.test && this.production && !this.settings.get('payments').play.testPurchases) {
      this.set(row.id, 'failed', null);
      this.event(o, 'This was a test purchase, and those are switched off.');
      return;
    }
    // No order number and not a test: a promo code or a gift. Nobody paid us, so nothing is sold.
    if (!p.test && !p.orderId) { this.set(row.id, 'failed', null); this.event(o, 'Google Play reported no payment for this purchase.'); return; }
    const paid = money ? Math.round(money.paid / 100) : 0;
    this.db.prepare('UPDATE payments SET received = ? WHERE id = ?').run(paid, row.id);
    if (money?.refunded) { this.set(row.id, 'refunded', null); this.event(o, 'Google Play has already returned this payment.'); return; }
    const other = this.db.prepare("SELECT 1 FROM payments WHERE order_id = ? AND id <> ? AND status IN ('paid','refunded')").get(o.id, row.id);
    if (other) { this.set(row.id, 'extra', 'refund'); return; }
    // The listed price is before Google's own coupons and points, which are no fault of the buyer. It may leave out tax.
    const right = !money || (money.currency === 'INR' && [money.listed, money.listed + money.tax].some((x) => Math.abs(x - o.amount * 100) < 100));
    this.set(row.id, 'paid', 'consume');
    if (right) this.orders.settle(o, o.amount, 'play');
    else this.orders.refundDue(o, 'play', 'The price at Google Play did not match this order, so your money is going back.');
  }

  private event(o: Order, note: string) {
    this.db.prepare('INSERT INTO order_events (order_id,status,note,actor,at) VALUES (?,?,?,?,?)').run(o.id, 'payment_failed', note, 'play', Date.now());
  }

  /** Runs on a timer. One at a time, because Google may answer slower than the timer ticks. */
  async work(now = Date.now()) {
    if (this.working || !this.play.api) return;
    this.working = true;
    try {
      const due = this.db.prepare('SELECT * FROM payments WHERE task IS NOT NULL AND task_at <= ? ORDER BY task_at LIMIT 20').all(now) as Row[];
      for (const row of due) {
        try { await this.run(row); } catch (e) { this.later(row, 30_000, e instanceof Error ? e.message : String(e)); }
      }
      if (now - this.voidsAt > 10 * MINUTE) { this.voidsAt = now; await this.voids(now); }
    } finally { this.working = false; }
  }
  /** Waits twice as long each time. After three tries the CMS shows the order as stuck. A held profile is checked often, so money that lands in time is nearly always seen in time. */
  private later(row: Row, first: number, problem: string | null = null) {
    const most = row.task === 'check' && Date.now() - row.created_at < 2 * 60 * MINUTE ? 4 * MINUTE : 60 * MINUTE;
    this.db.prepare('UPDATE payments SET tries = CASE WHEN @problem IS NOT NULL AND problem IS NULL THEN 1 ELSE tries + 1 END, task_at = @at, problem = @problem WHERE id = @id AND task = @task').run({ at: Date.now() + Math.min(most, first * 2 ** Math.min(row.tries, 12)), problem: problem?.slice(0, 300) ?? null, id: row.id, task: row.task });
  }

  private async run(row: Row) {
    if (row.task === 'check') {
      await this.check(row.order_id, row.token);
      if (this.row(row.token)?.task === 'check') this.later(row, 20_000);
    } else if (row.task === 'consume') {
      const { productId } = JSON.parse(row.action) as { productId: string };
      try { await this.api.consume(productId, row.token); } catch (e) {
        // An earlier try may have worked while its answer got lost.
        if (!(await this.api.purchase(row.token).catch(() => null))?.consumed) throw e;
      }
      // A refund may have been asked for meanwhile, and that one must stay.
      this.db.prepare("UPDATE payments SET task = NULL, tries = 0, problem = NULL WHERE id = ? AND task = 'consume'").run(row.id);
    } else if (row.task === 'refund') {
      if (row.store_order && !(await this.api.money(row.store_order)).refunded) await this.api.refund(row.store_order);
      this.db.transaction(() => this.returned(this.row(row.token)!))();
    }
  }

  /** Google has given the money back, because we asked or by itself. */
  private returned(row: Row) {
    if (row.status === 'refunded') return;
    const extra = row.status === 'extra';
    this.set(row.id, 'refunded', null);
    if (extra) return;
    const o = this.orders.byId(row.order_id);
    if (['paid', 'ready', 'completed', 'disputed'].includes(o.status)) {
      const held = !!o.holds;
      this.orders.move(o, 'refund_due', 'play', 'Google Play returned this payment to the buyer.');
      if (held) this.db.prepare("UPDATE listings SET status = 'archived', updated_at = ? WHERE id = ?").run(Date.now(), o.listing_id);
    }
    if (o.status === 'refund_due') { this.orders.move(o, 'refunded', 'play', o.note); this.orders.tell(o, 'refunded'); }
  }

  /** Buyers can get money back from Google without asking us, even after they opened the login. */
  private async voids(now: number) {
    const saved = this.db.prepare('SELECT value FROM settings WHERE key = ?').get(VOIDS) as { value: string } | undefined;
    // Looks back a day further than needed, and never past the 30 days Google keeps.
    const since = Math.max(saved ? Number(saved.value) - DAY : 0, now - 29 * DAY);
    const tokens = await this.api.voided(since);
    this.db.transaction(() => {
      for (const t of tokens) { const row = this.row(t); if (row && ['paid', 'extra'].includes(row.status)) this.returned(row); }
      this.db.prepare('INSERT INTO settings VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value').run(VOIDS, String(now));
    })();
  }
}
