import { randomBytes, randomUUID } from 'node:crypto';
import type { Config } from './config.js';
import { decrypt, encrypt } from './crypto.js';
import type { AppChannel } from './client.js';
import type { DB } from './db.js';
import { ApiError, notFound } from './errors.js';
import type { Listings } from './listings.js';
import type { Notifications } from './notifications/service.js';
import type { Payments } from './payments/registry.js';
import type { PaymentAction } from './payments/types.js';
import { UTR } from './payments/upi.js';
import type { Settings } from './settings.js';

export type Status = 'reserved' | 'submitted' | 'paid' | 'ready' | 'completed' | 'disputed' | 'expired' | 'cancelled' | 'refund_due' | 'refunded';

/** The only allowed moves. `expired` can still become paid, because money can arrive late. */
const NEXT: Record<Status, Status[]> = {
  reserved: ['submitted', 'paid', 'expired', 'cancelled', 'refund_due'],
  submitted: ['reserved', 'paid', 'cancelled', 'refund_due'],
  paid: ['ready', 'refund_due'],
  ready: ['completed', 'disputed', 'refund_due'],
  completed: ['ready', 'refund_due'],
  disputed: ['ready', 'completed', 'refund_due'],
  expired: ['submitted', 'paid', 'refund_due'],
  cancelled: ['submitted', 'paid', 'refund_due'],
  refund_due: ['refunded'],
  refunded: [],
};
/** States in which the order keeps the listing away from everyone else. */
const HOLDS = new Set<Status>(['reserved', 'submitted', 'paid', 'ready', 'completed', 'disputed']);
const LATE_UTR_WINDOW = 24 * 3_600_000;

export interface Order {
  id: string; code: string; user_id: string; listing_id: number; amount: number; status: Status; holds: number; provider: string;
  experiment: string; variant: string; paid_at: number | null; note: string; rejections: number; expires_at: number | null; credentials: string | null; revealed_at: number | null; created_at: number; updated_at: number;
}
interface Payment { id: string; order_id: string; provider: string; ref: string; amount: number; received: number | null; status: string; utr: string | null; action: string }
export interface Credentials { loginType: string; username: string; password: string; notes: string }

const isUnique = (e: unknown, on: string) => (e as { code?: string }).code === 'SQLITE_CONSTRAINT_UNIQUE' && (e as Error).message.includes(on);

export class Orders {
  constructor(private db: DB, private cfg: Config, private settings: Settings, private listings: Listings, private payments: Payments, private notifications: Notifications) {}

  byId(id: string): Order {
    const o = this.db.prepare('SELECT * FROM orders WHERE id = ?').get(id) as Order | undefined;
    if (!o) throw notFound('Order');
    return o;
  }
  isMine(id: string, userId: string) { return this.byId(id).user_id === userId; }
  private own(id: string, userId: string): Order {
    const o = this.byId(id);
    if (o.user_id !== userId) throw notFound('Order');
    return o;
  }
  private findPayment(orderId: string) {
    return this.db.prepare("SELECT * FROM payments WHERE order_id = ? AND status <> 'extra' ORDER BY status IN ('paid','refunded') DESC, status = 'pending' DESC, created_at DESC, rowid DESC").get(orderId) as Payment | undefined;
  }
  payment(orderId: string): Payment {
    const p = this.findPayment(orderId);
    if (!p) throw new ApiError(409, 'no_payment', 'No payment was ever started for this order.');
    return p;
  }
  private forSale(o: Order) { return this.listings.cardById(o.listing_id).forSale; }

  /** A game left sale mode: nobody may start paying now. Payments already sent for checking are still honoured. */
  stopSales(game: string) {
    const open = this.db.prepare("SELECT o.* FROM orders o JOIN listings l ON l.id = o.listing_id WHERE o.status = 'reserved' AND l.game = ?").all(game) as Order[];
    const reason = 'Profiles from this game can no longer be bought here. If you paid already, you will get your money back.';
    this.db.transaction(() => { for (const o of open) { this.move(o, 'cancelled', 'system', reason); this.tell(o, 'order_cancelled', { reason }); } })();
    return open.length;
  }

  /** What approving a payment on this order would do: true sells the profile, false sends the money back. */
  private canSell(o: Order) { return this.listingFree(o) && (!!o.holds || this.forSale(o)); }

  private listingFree(o: Order) {
    const l = this.db.prepare('SELECT status FROM listings WHERE id = ?').get(o.listing_id) as { status: string };
    const other = this.db.prepare('SELECT 1 FROM orders WHERE listing_id = ? AND holds = 1 AND id <> ?').get(o.listing_id, o.id);
    return !other && (l.status === 'live' || (l.status === 'sold' && !!o.holds));
  }

  /** Every status change goes through here. Call it inside a transaction. */
  move(o: Order, to: Status, actor: string, note = '', extra: { expiresAt?: number | null; holds?: boolean } = {}) {
    if (!NEXT[o.status].includes(to)) throw new ApiError(409, 'bad_state', `This order is ${o.status.replace('_', ' ')}, so that is not possible.`);
    const now = Date.now();
    const holds = extra.holds ?? HOLDS.has(to);
    this.db.prepare('UPDATE orders SET status=?, holds=?, note=?, expires_at=?, updated_at=? WHERE id=?').run(to, holds ? 1 : 0, note, extra.expiresAt ?? null, now, o.id);
    this.db.prepare('INSERT INTO order_events (order_id,status,note,actor,at) VALUES (?,?,?,?,?)').run(o.id, to, note, actor, now);
    // Sold from the moment money is confirmed, back on sale if that order is refunded.
    if (to === 'paid') {
      this.db.prepare("UPDATE listings SET status='sold', updated_at=? WHERE id=?").run(now, o.listing_id);
      this.db.prepare('UPDATE orders SET paid_at = ? WHERE id = ?').run(now, o.id);
    }
    Object.assign(o, { status: to, holds: holds ? 1 : 0, note, expires_at: extra.expiresAt ?? null });
  }
  tell(o: Order, type: string, vars: Record<string, string> = {}) {
    this.notifications.notify(o.user_id, type, { order: o.code, ...vars }, `order/${o.id}`);
  }

  private isStore(o: Order) { return this.payments.get(o.provider).kind === 'store'; }
  /** The store has a payment for this order that is not decided yet. */
  private paying(orderId: string) { return !!this.db.prepare("SELECT 1 FROM payments WHERE order_id = ? AND status = 'pending' AND token IS NOT NULL").get(orderId); }
  /** Google sells one price once until we confirm it, so the same buyer has to wait for the last one. */
  private storeBusy(userId: string, amount: number) {
    return !!this.db.prepare("SELECT 1 FROM payments p JOIN orders o ON o.id = p.order_id WHERE o.user_id = ? AND p.amount = ? AND p.task IS NOT NULL").get(userId, amount);
  }

  private openOrder(userId: string, except = '') {
    return this.db.prepare("SELECT * FROM orders WHERE user_id = ? AND id <> ? AND (status = 'reserved' OR (status = 'submitted' AND holds = 1))").get(userId, except) as Order | undefined;
  }

  async create(userId: string, input: { listingId: number; expectedPrice: number }, channel: AppChannel = 'direct') {
    this.expireDue();
    let open = this.openOrder(userId);
    // Made in another copy of the app, with a way to pay that this copy may not use.
    if (open?.listing_id === input.listingId && open.status === 'reserved' && !this.paying(open.id) && !this.payments.accepted(this.payments.get(open.provider), channel, open.amount)) {
      const old = open;
      this.db.transaction(() => this.move(old, 'cancelled', 'system', 'Started again with another way to pay.'))();
      open = undefined;
    }
    if (open?.listing_id === input.listingId) return this.view(open);
    if (open) throw new ApiError(409, 'open_order', open.status === 'submitted' ? 'We are still checking your last payment. You can buy another one after that.' : 'You already have an unpaid order. Pay for it or cancel it first.', { orderId: open.id });

    const id = randomUUID();
    const code = `OR-${randomBytes(4).toString('hex').toUpperCase()}`;
    const { provider, experiment, variant } = this.payments.assign(userId, { channel, amount: input.expectedPrice, storeBusy: this.storeBusy(userId, input.expectedPrice) });
    const now = Date.now();
    const expiresAt = now + provider.holdMinutes * 60_000;
    const amount = this.db.transaction(() => {
      const l = this.db.prepare('SELECT price, status FROM listings WHERE id = ?').get(input.listingId) as { price: number; status: string } | undefined;
      if (!l || (l.status !== 'live' && l.status !== 'sold')) throw notFound('Listing');
      if (!this.listings.cardById(input.listingId).forSale) throw new ApiError(409, 'not_for_sale', 'This profile is only here to look at. It is not for sale.');
      if (l.status === 'sold') throw new ApiError(409, 'sold', 'Someone else bought this one. You were not charged.');
      if (l.price !== input.expectedPrice) throw new ApiError(409, 'price_changed', 'The price has changed. Please check it again.', { price: l.price });
      try {
        this.db.prepare('INSERT INTO orders (id,code,user_id,listing_id,amount,status,holds,provider,experiment,variant,expires_at,created_at,updated_at) VALUES (?,?,?,?,?,?,1,?,?,?,?,?,?)')
          .run(id, code, userId, input.listingId, l.price, 'reserved', provider.id, experiment, variant, expiresAt, now, now);
      } catch (e) {
        if (isUnique(e, 'orders.listing_id')) throw new ApiError(409, 'reserved', 'Someone is paying for this right now. Try again in a few minutes.');
        if (isUnique(e, 'orders.user_id')) throw new ApiError(409, 'open_order', 'You already have an unpaid order.');
        throw e;
      }
      this.db.prepare('INSERT INTO order_events (order_id,status,actor,at) VALUES (?,?,?,?)').run(id, 'reserved', 'buyer', now);
      return l.price;
    })();

    try {
      const { ref, action } = await provider.create({ orderId: id, orderCode: code, userId, amount, expiresAt });
      this.db.prepare('INSERT INTO payments (id,order_id,provider,ref,amount,status,action,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?,?)')
        .run(randomUUID(), id, provider.id, ref, amount, 'created', JSON.stringify(action), now, now);
    } catch (e) {
      // The buyer, or the end of selling, may have cancelled it while the gateway was answering.
      this.db.transaction(() => { const o = this.byId(id); if (o.status === 'reserved') this.move(o, 'cancelled', 'system', 'The payment could not be started. You were not charged.'); })();
      throw new ApiError(502, 'gateway_down', 'The payment could not be started. You were not charged.', { cause: String(e) });
    }
    return this.view(this.byId(id));
  }

  /** The gateway's word is the only thing that marks a hosted payment as paid. Repeated events do nothing. */
  webhook(providerId: string, headers: Record<string, unknown>, raw: string) {
    const provider = this.payments.get(providerId);
    if (!provider.parseWebhook) throw new ApiError(404, 'not_found', 'This provider has no webhook.');
    const e = provider.parseWebhook(headers, raw);
    if (!e) return;
    this.db.transaction(() => {
      const p = this.db.prepare('SELECT * FROM payments WHERE provider = ? AND ref = ?').get(providerId, e.ref) as Payment | undefined;
      if (!p) throw notFound('Payment');
      const fresh = this.db.prepare('INSERT OR IGNORE INTO webhook_events VALUES (?, ?, ?)').run(providerId, e.eventId, Date.now()).changes;
      if (!fresh || p.status === 'paid') return;
      this.db.prepare('UPDATE payments SET status=?, received=?, updated_at=? WHERE id=?').run(e.status, e.status === 'paid' ? e.amount : null, Date.now(), p.id);
      const o = this.byId(p.order_id);
      if (e.status === 'failed') {
        this.db.prepare('INSERT INTO order_events (order_id,status,note,actor,at) VALUES (?,?,?,?,?)').run(o.id, 'payment_failed', 'The payment did not go through. You can try again.', providerId, Date.now());
        return;
      }
      this.settle(o, e.amount, providerId);
    })();
  }

  /** Money is confirmed. It either buys the profile or goes back. */
  settle(o: Order, received: number, actor: string) {
    if (received !== o.amount) return this.refundDue(o, actor, `We received ₹${received} instead of ₹${o.amount}, so we are returning it.`);
    if (!o.holds && !this.forSale(o)) return this.refundDue(o, actor, 'Profiles from this game can no longer be bought here, so we are returning your money.');
    if (!this.listingFree(o)) return this.refundDue(o, actor, 'This profile sold before your payment arrived.');
    this.move(o, 'paid', actor);
    this.tell(o, 'order_paid');
  }
  refundDue(o: Order, actor: string, reason: string) {
    // Store money goes back through the store. This takes the place of any thank-you still waiting to be sent there.
    this.db.prepare("UPDATE payments SET task = 'refund', task_at = ?, tries = 0 WHERE order_id = ? AND status = 'paid' AND token IS NOT NULL").run(Date.now(), o.id);
    this.move(o, 'refund_due', actor, reason);
    this.tell(o, 'refund_due', { reason });
  }

  private lateUtrOk(o: Order) {
    return ['expired', 'cancelled'].includes(o.status) && o.rejections < 2 && Date.now() - o.created_at < LATE_UTR_WINDOW;
  }

  submitUtr(id: string, userId: string, utr: string) {
    if (!UTR.test(utr)) throw new ApiError(400, 'utr_format', 'A UTR is 12 digits.');
    return this.db.transaction(() => {
      const o = this.own(id, userId);
      if (this.payments.get(o.provider).kind !== 'manual') throw new ApiError(409, 'bad_state', 'This order does not use a UTR.');
      const p = this.payment(o.id);
      // The phone may send the same UTR again after a lost reply. That must never count as a second try.
      if (this.db.prepare('SELECT 1 FROM payments WHERE order_id = ? AND utr = ?').get(o.id, utr)) return this.view(o);
      if (o.status !== 'reserved' && !this.lateUtrOk(o)) throw new ApiError(409, 'too_late', 'This order can no longer take a UTR. Please contact support.');
      const free = this.canSell(o) && !this.openOrder(userId, o.id);
      this.move(o, 'submitted', 'buyer', '', { holds: free });
      const now = Date.now();
      try {
        if (p.status === 'rejected') {
          this.db.prepare('INSERT INTO payments (id,order_id,provider,ref,amount,status,utr,action,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?,?,?)')
            .run(randomUUID(), o.id, p.provider, `${o.id}:${o.rejections}`, p.amount, 'submitted', utr, p.action, now, now);
        } else {
          this.db.prepare("UPDATE payments SET utr=?, status='submitted', updated_at=? WHERE id=?").run(utr, now, p.id);
        }
      } catch (e) {
        if (isUnique(e, 'payments.utr')) throw new ApiError(409, 'utr_used', 'This UTR is already on another order. Check it or contact support.');
        throw e;
      }
      this.tell(o, 'payment_submitted', { hours: String(this.settings.get('payments').upi.reviewHours) });
      return this.view(o);
    })();
  }

  cancel(id: string, userId: string) {
    const o = this.own(id, userId);
    if (o.status !== 'reserved') throw new ApiError(409, 'bad_state', 'This order can no longer be cancelled here. Please contact support.');
    if (this.paying(o.id)) throw new ApiError(409, 'paying', 'Google Play is still working on your payment. Wait for its answer first.');
    this.db.transaction(() => this.move(o, 'cancelled', 'buyer', 'You cancelled this order.'))();
    return this.view(o);
  }

  finish(id: string, userId: string, works: boolean, problem: string) {
    const o = this.own(id, userId);
    if (o.status !== 'ready') throw new ApiError(409, 'bad_state', 'The login is not ready yet.');
    this.db.transaction(() => {
      this.move(o, works ? 'completed' : 'disputed', 'buyer', works ? '' : problem);
      this.tell(o, works ? 'order_completed' : 'dispute_opened');
    })();
    return this.view(o);
  }

  reveal(id: string, userId: string): Credentials {
    const o = this.own(id, userId);
    if (!o.credentials || !['ready', 'completed', 'disputed'].includes(o.status)) throw new ApiError(409, 'bad_state', 'The login is not ready yet.');
    this.db.prepare('UPDATE orders SET revealed_at = coalesce(revealed_at, ?) WHERE id = ?').run(Date.now(), o.id);
    return JSON.parse(decrypt(this.cfg.secret, o.id, o.credentials)) as Credentials;
  }

  expireDue(now = Date.now()) {
    const due = this.db.prepare("SELECT * FROM orders WHERE status = 'reserved' AND expires_at <= ?").all(now) as Order[];
    this.db.transaction(() => { for (const o of due) this.move(o, 'expired', 'system', 'The hold ran out before payment.'); })();
    return due.length;
  }

  list(userId: string) {
    this.expireDue();
    return (this.db.prepare('SELECT * FROM orders WHERE user_id = ? ORDER BY created_at DESC LIMIT 100').all(userId) as Order[]).map((o) => this.view(o));
  }
  get(id: string, userId: string) {
    this.expireDue();
    return this.view(this.own(id, userId));
  }

  private view(o: Order) {
    const events = this.db.prepare('SELECT status, note, at FROM order_events WHERE order_id = ? ORDER BY id').all(o.id) as { status: string; note: string; at: number }[];
    const p = this.findPayment(o.id);
    const manual = this.payments.get(o.provider).kind === 'manual';
    return {
      id: o.id, code: o.code, amount: o.amount, status: o.status, note: o.note, provider: o.provider, createdAt: o.created_at, expiresAt: o.expires_at,
      // The app counts down from this, because a phone's clock can be wrong.
      expiresIn: o.expires_at === null ? null : Math.max(0, o.expires_at - Date.now()),
      listing: this.listings.cardById(o.listing_id),
      canSubmitUtr: manual && !!p && (o.status === 'reserved' || this.lateUtrOk(o)),
      /** Do not pay again: the store is still deciding. */
      paying: ['reserved', 'expired', 'cancelled'].includes(o.status) && this.paying(o.id),
      payment: p && o.status === 'reserved' ? (JSON.parse(p.action) as PaymentAction) : null,
      utrLast4: p?.utr ? p.utr.slice(-4) : null,
      handoverHours: this.settings.get('general').handoverHours,
      hasLogin: !!o.credentials && ['ready', 'completed', 'disputed'].includes(o.status),
      events,
    };
  }

  // Admin ------------------------------------------------------------------
  adminList(status?: string) {
    this.expireDue();
    const rows = this.db.prepare(`SELECT o.*, u.identifier FROM orders o JOIN users u ON u.id = o.user_id ${status ? 'WHERE o.status = ?' : ''} ORDER BY o.updated_at DESC LIMIT 200`)
      .all(...(status ? [status] : [])) as (Order & { identifier: string })[];
    return rows.map((o) => {
      const p = this.findPayment(o.id);
      const utr = p?.utr ?? null;
      const reused = utr ? (this.db.prepare('SELECT count(*) n FROM payments WHERE utr = ? AND order_id <> ?').get(utr, o.id) as { n: number }).n > 0 : false;
      return { ...this.view(o), payment: undefined, buyer: o.identifier, received: p?.received ?? null, utr, utrReused: reused, revealedAt: o.revealed_at, canSell: this.canSell(o), store: this.isStore(o) ? this.storeState(o) : null };
    });
  }

  private storeState(o: Order) {
    const p = this.db.prepare("SELECT store_order orderId, test, task, tries, status, problem FROM payments WHERE order_id = ? AND token IS NOT NULL ORDER BY status IN ('paid','refunded') DESC, created_at DESC").get(o.id) as { orderId: string | null; test: number; task: string | null; tries: number; status: string; problem: string | null } | undefined;
    return p ? { ...p, test: !!p.test, stuck: !!p.task && p.tries >= 3 && (p.task !== 'check' || !!p.problem) } : null;
  }

  /** `utr` is what the admin was looking at, so an old tab cannot approve a newer claim. */
  approve(id: string, utr: string, received: number) {
    this.db.transaction(() => {
      const o = this.byId(id);
      if (o.status !== 'submitted') throw new ApiError(409, 'bad_state', 'There is no payment to approve on this order.');
      const p = this.payment(id);
      if (p.utr !== utr) throw new ApiError(409, 'stale', 'The buyer sent a different UTR. Refresh the page and check again.');
      this.db.prepare("UPDATE payments SET status='paid', received=?, updated_at=? WHERE id=?").run(received, Date.now(), p.id);
      this.settle(o, received, 'admin');
    })();
  }

  /** For money that arrived on an order that already ended. */
  recordPayment(id: string, received: number) {
    this.db.transaction(() => {
      const o = this.byId(id);
      if (!['expired', 'cancelled'].includes(o.status)) throw new ApiError(409, 'bad_state', 'This is only for expired or cancelled orders.');
      if (this.isStore(o)) throw new ApiError(409, 'bad_state', 'Google Play tells us about late payments by itself.');
      this.db.prepare("UPDATE payments SET status='paid', received=?, updated_at=? WHERE id=?").run(received, Date.now(), this.payment(id).id);
      this.settle(o, received, 'admin');
    })();
  }

  /** First rejection gives the buyer one more try. The second one ends the order. */
  reject(id: string, reason: string) {
    this.db.transaction(() => {
      const o = this.byId(id);
      if (o.status !== 'submitted') throw new ApiError(409, 'bad_state', 'There is no payment to reject on this order.');
      this.db.prepare("UPDATE payments SET status='rejected', updated_at=? WHERE id=?").run(Date.now(), this.payment(id).id);
      this.db.prepare('UPDATE orders SET rejections = rejections + 1 WHERE id = ?').run(id);
      const busy = this.openOrder(o.user_id, id);
      if (o.rejections > 0 || !o.holds || busy || !this.forSale(o)) {
        this.move(o, 'cancelled', 'admin', reason);
        this.tell(o, 'order_cancelled', { reason });
      } else {
        this.move(o, 'reserved', 'admin', reason, { expiresAt: Date.now() + 60 * 60_000 });
        this.tell(o, 'payment_rejected', { reason: `${reason} You can enter the UTR again within 1 hour.` });
      }
    })();
  }

  deliver(id: string, c: Credentials) {
    this.db.transaction(() => {
      const o = this.byId(id);
      if (!['paid', 'ready', 'disputed', 'completed'].includes(o.status)) throw new ApiError(409, 'bad_state', 'Only paid orders can get a login.');
      // Until Google has our confirmation it may still give the money back by itself.
      if (this.isStore(o) && this.storeState(o)?.task === 'consume') throw new ApiError(409, 'not_confirmed', 'Google Play has not confirmed this payment yet. Try again in a minute.');
      this.db.prepare('UPDATE orders SET credentials = ? WHERE id = ?').run(encrypt(this.cfg.secret, id, JSON.stringify(c)), id);
      if (o.status !== 'ready') this.move(o, 'ready', 'admin');
      this.tell(o, 'order_ready');
    })();
  }

  refund(id: string, reason: string, relist: boolean) {
    this.db.transaction(() => {
      const o = this.byId(id);
      if (!['paid', 'ready', 'disputed', 'completed'].includes(o.status)) throw new ApiError(409, 'bad_state', 'Only a confirmed payment can be refunded.');
      this.refundDue(o, 'admin', reason);
      this.db.prepare('UPDATE listings SET status = ?, updated_at = ? WHERE id = ?').run(relist ? 'live' : 'archived', Date.now(), o.listing_id);
    })();
  }

  refunded(id: string) {
    this.db.transaction(() => {
      const o = this.byId(id);
      const store = this.isStore(o) ? this.storeState(o) : null;
      if (store?.task === 'refund' && !store.stuck) throw new ApiError(409, 'bad_state', 'Google Play is sending this money back by itself. Wait a few minutes.');
      this.move(o, 'refunded', 'admin');
      this.db.prepare("UPDATE payments SET status='refunded', task=NULL, updated_at=? WHERE id=?").run(Date.now(), this.payment(id).id);
      this.tell(o, 'refunded');
    })();
  }

  close(id: string) {
    this.db.transaction(() => {
      const o = this.byId(id);
      if (o.status !== 'disputed') throw new ApiError(409, 'bad_state', 'Only a reported order can be closed.');
      this.move(o, 'completed', 'admin');
      this.tell(o, 'order_completed');
    })();
  }

  stats() {
    const n = (sql: string) => (this.db.prepare(sql).get() as { n: number | null }).n ?? 0;
    const paid = "('paid','ready','completed','disputed')";
    return {
      live: n("SELECT count(*) n FROM listings WHERE status = 'live'"),
      toReview: n("SELECT count(*) n FROM orders WHERE status = 'submitted'"),
      toDeliver: n("SELECT count(*) n FROM orders WHERE status = 'paid'"),
      disputes: n("SELECT count(*) n FROM orders WHERE status = 'disputed'"),
      refunds: n("SELECT count(*) n FROM orders WHERE status = 'refund_due'"),
      revenue: n(`SELECT sum(amount) n FROM orders WHERE status IN ${paid}`),
      // Buyers, not orders, in the running test only. Buyers moved to another method by the kill switch are left out.
      variants: this.db.prepare(`SELECT variant, count(DISTINCT user_id) buyers, count(DISTINCT CASE WHEN paid_at IS NOT NULL THEN user_id END) paid
        FROM orders WHERE experiment = ? AND variant = provider GROUP BY variant`).all(this.settings.get('payments').experiment),
    };
  }
}
