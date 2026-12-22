import { mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import type { FastifyInstance } from 'fastify';
import { beforeEach, describe, expect, it } from 'vitest';
import { buildApp, buildServices, type Services } from '../src/app.js';
import { loadConfig } from '../src/config.js';
import { listingInput } from '../src/listings.js';
import type { Channel, Outgoing } from '../src/notifications/channels.js';

let s: Services, app: FastifyInstance, sent: Outgoing[], pushFails: boolean;
const GAME = { id: 'squad', name: 'Sample Squad', prefix: 'SQ', mode: 'sale', permission: 'We own this test game.', ranks: ['Iron', 'Jade'], fields: [
  { key: 'rare', label: 'Rare', kind: 'number', place: 'stat', filter: true }, { key: 'skins', label: 'Skins', kind: 'list', place: 'chip' }, { key: 'style', label: 'Style', kind: 'choice', options: ['Scout', 'Rusher'], filter: true }, { key: 'awards', label: 'Awards', kind: 'list', place: 'award' }] };
const J = (r: { json(): unknown }) => r.json() as any;

function listing(over: Record<string, unknown> = {}) {
  return s.listings.save(listingInput.parse({
    game: 'squad', title: 'Test ID', price: 4499, status: 'live', level: 60, rank: 'Jade', loginTypes: ['Email'], attrs: { rare: 12, skins: ['Frostline'], style: 'Scout' },
    ownership: {}, images: [{ id: 'a'.repeat(32), w: 1600, h: 720 }], ...over,
  }));
}
async function signIn(identifier: string) {
  const c = J(await app.inject({ method: 'POST', url: '/v1/auth/code', payload: { identifier } }));
  const v = J(await app.inject({ method: 'POST', url: '/v1/auth/verify', payload: { identifier, code: c.devCode } }));
  return { authorization: `Bearer ${v.token}` };
}
const buy = (headers: Record<string, string>, listingId: number, expectedPrice = 4499) =>
  app.inject({ method: 'POST', url: '/v1/orders', headers, payload: { listingId, expectedPrice, acceptedRisk: true } });
function only(provider: 'fake' | 'upi_manual') {
  s.settings.set('payments', { experiment: 't', providers: { [provider]: { enabled: true, weight: 1 } }, upi: { payeeName: 'T', vpa: 'test@example', reviewHours: 2 } });
}
function gateway(order: any, status = 'paid', amount = order.amount, id = 'evt1') {
  const ref = order.payment.url.split('/').pop();
  const body = JSON.stringify({ id, ref, status, amount });
  return app.inject({ method: 'POST', url: '/v1/payments/webhooks/fake', headers: { 'content-type': 'application/json', 'x-signature': s.fake.signBody(body) }, payload: body });
}
const status = (id: string) => (s.db.prepare('SELECT status FROM orders WHERE id = ?').get(id) as any).status;
const code = (r: any) => J(r).error;

beforeEach(async () => {
  const dir = mkdtempSync(join(tmpdir(), 'profiles-'));
  sent = []; pushFails = false;
  const push: Channel = { id: 'push', configured: () => true, send: async (m) => { if (pushFails) throw new Error('down'); sent.push(m); } };
  s = buildServices(loadConfig({ NODE_ENV: 'development', DATA_DIR: dir, DB_PATH: ':memory:' }), [push]);
  s.games.save(GAME, true);
  app = await buildApp(s);
});

describe('browse', () => {
  it('filters, sorts and hides drafts', async () => {
    listing(); listing({ price: 900, rank: 'Iron', title: 'Cheap 100% ID' }); listing({ status: 'draft' }); listing({ status: 'sold', price: 100 });
    const get = async (q: string) => J(await app.inject(`/v1/listings?${q}`));
    expect((await get('')).total).toBe(3);
    expect((await get('hideSold=true&sort=price_asc')).items.map((i: any) => i.price)).toEqual([900, 4499]);
    expect((await get('rank=Iron&maxPrice=1000')).total).toBe(1);
    expect((await get('q=100%25')).total).toBe(1);
    expect((await get('q=frostline+jade')).total).toBe(2);
    expect((await get('login=Phone')).total).toBe(0);
  });
  it('serves the home layout and skips empty and switched-off parts', async () => {
    let home = J(await app.inject('/v1/home'));
    expect(home.sections.map((x: any) => x.type)).toEqual(['hero', 'game_switch', 'blocks']);
    listing({ featured: true });
    home = J(await app.inject('/v1/home'));
    expect(home.sections.find((x: any) => x.id === 'picks').items).toHaveLength(1);
    expect(home.sections.some((x: any) => x.type === 'ad_slot')).toBe(false);
  });
});

describe('sign in', () => {
  it('locks after five wrong codes', async () => {
    const { devCode } = J(await app.inject({ method: 'POST', url: '/v1/auth/code', payload: { identifier: '98765 43210' } }));
    const wrong = devCode === '000000' ? '111111' : '000000';
    const tryCode = (c: string) => app.inject({ method: 'POST', url: '/v1/auth/verify', payload: { identifier: '+919876543210', code: c } });
    for (let i = 0; i < 5; i++) expect(code(await tryCode(wrong))).toBe('code_wrong');
    expect(code(await tryCode(devCode))).toBe('too_many');
  });
});

describe('hosted payment', () => {
  it('runs from hold to login handover', async () => {
    only('fake');
    const id = listing(); const me = await signIn('a@example.com'); const other = await signIn('b@example.com');
    const o = J(await buy(me, id));
    expect(o).toMatchObject({ status: 'reserved', amount: 4499 });
    expect(J(await buy(me, id)).id).toBe(o.id);
    expect(code(await buy(other, id))).toBe('reserved');
    expect((await gateway(o)).statusCode).toBe(200);
    await gateway(o);
    expect(status(o.id)).toBe('paid');
    expect(code(await buy(other, id))).toBe('sold');
    s.orders.deliver(o.id, { loginType: 'Email', username: 'u', password: 'hunter2-secret', notes: '' });
    const reveal = (h: any) => app.inject({ method: 'POST', url: `/v1/orders/${o.id}/reveal`, headers: h });
    expect((await reveal(other)).statusCode).toBe(404);
    expect(J(await reveal(me)).password).toBe('hunter2-secret');
    const everything = ['orders', 'inbox', 'deliveries', 'audit', 'order_events'].map((t) => JSON.stringify(s.db.prepare(`SELECT * FROM ${t}`).all())).join();
    expect(everything).not.toContain('hunter2');
    const done = J(await app.inject({ method: 'POST', url: `/v1/orders/${o.id}/finish`, headers: me, payload: { works: true } }));
    expect(done.status).toBe('completed');
  });
  it('rejects forged webhooks', async () => {
    only('fake');
    const o = J(await buy(await signIn('a@example.com'), listing()));
    const r = await app.inject({ method: 'POST', url: '/v1/payments/webhooks/fake', headers: { 'content-type': 'application/json', 'x-signature': 'x' }, payload: JSON.stringify({ id: '1', ref: o.payment.url.split('/').pop(), status: 'paid', amount: 4499 }) });
    expect(r.statusCode).toBe(401);
    expect(status(o.id)).toBe('reserved');
  });
  it('honours late money if the ID is free and refunds it if not', async () => {
    only('fake');
    const id = listing(); const a = await signIn('a@example.com'); const b = await signIn('b@example.com');
    const first = J(await buy(a, id));
    s.db.prepare('UPDATE orders SET expires_at = 1 WHERE id = ?').run(first.id);
    const second = J(await buy(b, id));
    expect(second.status).toBe('reserved');
    await gateway(first);
    expect(status(first.id)).toBe('refund_due');
    s.db.prepare('UPDATE orders SET expires_at = 1 WHERE id = ?').run(second.id);
    s.orders.expireDue();
    await gateway(second, 'paid', 4499, 'evt2');
    expect(status(second.id)).toBe('paid');
  });
  it('refunds a wrong amount and allows a retry after failure', async () => {
    only('fake');
    const a = await signIn('a@example.com');
    const o = J(await buy(a, listing()));
    await gateway(o, 'failed');
    expect(status(o.id)).toBe('reserved');
    await gateway(o, 'paid', 1, 'evt2');
    expect(status(o.id)).toBe('refund_due');
  });
  it('asks again when the price changed', async () => {
    expect(J(await buy(await signIn('a@example.com'), listing(), 10))).toMatchObject({ error: 'price_changed', price: 4499 });
  });
});

describe('UPI and UTR', () => {
  const utr = (h: any, id: string, v: string) => app.inject({ method: 'POST', url: `/v1/orders/${id}/utr`, headers: h, payload: { utr: v } });
  it('checks format, blocks reuse, gives one retry', async () => {
    only('upi_manual');
    const a = await signIn('a@example.com'); const b = await signIn('b@example.com');
    const o1 = J(await buy(a, listing())); const o2 = J(await buy(b, listing()));
    expect(o1.payment).toMatchObject({ type: 'upi_qr', amount: 4499 });
    expect(code(await utr(a, o1.id, '123'))).toBe('utr_format');
    expect(J(await utr(a, o1.id, '123456789012'))).toMatchObject({ status: 'submitted', utrLast4: '9012' });
    expect(code(await utr(b, o2.id, '123456789012'))).toBe('utr_used');
    expect(status(o2.id)).toBe('reserved');
    s.orders.reject(o1.id, 'Not on the statement.');
    expect(status(o1.id)).toBe('reserved');
    await utr(a, o1.id, '123456789013');
    s.orders.reject(o1.id, 'Still not there.');
    expect(status(o1.id)).toBe('cancelled');
    await utr(b, o2.id, '123456789014');
    expect(() => s.orders.approve(o2.id, '123456789012', 4499)).toThrow(/different UTR/);
    s.orders.approve(o2.id, '123456789014', 4499);
    expect(status(o2.id)).toBe('paid');
  });
  it('reviews a late UTR and refunds when the ID is gone', async () => {
    only('upi_manual');
    const id = listing(); const a = await signIn('a@example.com'); const b = await signIn('b@example.com');
    const o1 = J(await buy(a, id));
    s.db.prepare('UPDATE orders SET expires_at = 1 WHERE id = ?').run(o1.id);
    const o2 = J(await buy(b, id));
    expect(J(await utr(a, o1.id, '123456789012')).status).toBe('submitted');
    expect(status(o2.id)).toBe('reserved');
    s.orders.approve(o1.id, '123456789012', 4499);
    expect(status(o1.id)).toBe('refund_due');
  });
});

describe('review fixes', () => {
  const utr = (h: any, id: string, v: string) => app.inject({ method: 'POST', url: `/v1/orders/${id}/utr`, headers: h, payload: { utr: v } });
  it('lets one buyer hold only one ID, even with a UTR sent', async () => {
    only('upi_manual');
    const a = await signIn('a@example.com');
    const o = J(await buy(a, listing()));
    await utr(a, o.id, '123456789012');
    expect(code(await buy(a, listing()))).toBe('open_order');
  });
  it('takes money that lands after a cancel, and shows the real refund', async () => {
    only('upi_manual');
    const a = await signIn('a@example.com');
    const o = J(await buy(a, listing()));
    const c = J(await app.inject({ method: 'POST', url: `/v1/orders/${o.id}/cancel`, headers: a }));
    expect(c.canSubmitUtr).toBe(true);
    await utr(a, o.id, '123456789012');
    s.orders.approve(o.id, '123456789012', 10);
    expect(s.orders.adminList('refund_due')[0]).toMatchObject({ received: 10 });
  });
  it('refunds after completion and lets a sold listing be archived', async () => {
    only('fake');
    const id = listing(); const a = await signIn('a@example.com');
    const o = J(await buy(a, id));
    await gateway(o);
    s.orders.deliver(o.id, { loginType: 'x', username: 'u', password: 'p', notes: '' });
    await app.inject({ method: 'POST', url: `/v1/orders/${o.id}/finish`, headers: a, payload: { works: true } });
    const save = (st: string) => { const l = s.listings.adminGet(id); return s.listings.save(listingInput.parse({ ...l, images: [{ id: 'a'.repeat(32), w: 1, h: 1 }], status: st }), id); };
    expect(() => save('live')).toThrow(/sold/);
    save('archived');
    s.orders.refund(o.id, 'Recovered by the old owner', false);
    expect(status(o.id)).toBe('refund_due');
    expect((s.orders.stats().variants as any)[0]).toMatchObject({ buyers: 1, paid: 1 });
  });
  it('caps guesses per day across new codes', () => {
    const t0 = Date.now(); let n = 0;
    for (let i = 0; i < 8; i++) {
      const at = t0 + i * 31_000;
      try { const r = s.auth.request('a@example.com', at) as any; const bad = r.devCode === '000000' ? '1' : '000000'; for (let k = 0; k < 5; k++) { try { s.auth.verify('a@example.com', bad, at); } catch (e: any) { if (e.code === 'code_wrong') n++; } } } catch { /* capped */ }
    }
    expect(n).toBe(15);
  });
  it('keeps devices when push is not configured', async () => {
    s.db.prepare("INSERT INTO devices VALUES ('tok', NULL, 'android', 1)").run();
    s.notifications.broadcast({ title: 'x', body: 'y' }, null);
    (s.notifications.channels[0] as any).configured = () => false;
    await s.notifications.drain();
    expect(s.db.prepare('SELECT count(*) n FROM devices').get()).toEqual({ n: 1 });
  });
  it('does not count images against the API limit', async () => {
    for (let i = 0; i < 320; i++) await app.inject('/media/x.webp');
    expect((await app.inject('/v1/config')).statusCode).toBe(200);
  });
  it('refuses unsafe production settings', () => {
    const env = { DATA_DIR: mkdtempSync(join(tmpdir(), 'l-')), APP_SECRET: 'x'.repeat(32), ADMIN_PASSWORD: 'y'.repeat(12) };
    expect(() => loadConfig(env, [])).toThrow(/PUBLIC_URL/);
    expect(loadConfig({ ...env, PUBLIC_URL: 'https://a.example' }, []).production).toBe(true);
  });
});

describe('A/B split', () => {
  it('is sticky, follows weights and respects the kill switch', () => {
    const set = (f: number, u: number, on = true) => s.settings.set('payments', { experiment: 'x', providers: { fake: { enabled: on, weight: f }, upi_manual: { enabled: true, weight: u } }, upi: { payeeName: 'T', vpa: 'test@example', reviewHours: 2 } });
    set(80, 20);
    const picks = Array.from({ length: 1000 }, (_, i) => s.payments.assign(`u${i}`).provider.id);
    const fake = picks.filter((p) => p === 'fake').length;
    expect(fake).toBeGreaterThan(740); expect(fake).toBeLessThan(860);
    set(1, 99);
    expect(picks.every((p, i) => s.payments.assign(`u${i}`).provider.id === p)).toBe(true);
    set(80, 20, false);
    expect(s.payments.assign(`u${picks.indexOf('fake')}`).provider.id).toBe('upi_manual');
    set(80, 20);
    expect(s.payments.assign(`u${picks.indexOf('fake')}`).provider.id).toBe('fake');
  });
});

describe('notifications', () => {
  it('fills the inbox, pushes, and retries failures', async () => {
    only('fake');
    const a = await signIn('a@example.com');
    await app.inject({ method: 'POST', url: '/v1/devices', headers: a, payload: { token: 't'.repeat(30), platform: 'android' } });
    pushFails = true;
    await gateway(J(await buy(a, listing())));
    await s.notifications.drain();
    expect(sent).toHaveLength(0);
    pushFails = false;
    await s.notifications.drain(Date.now() + 60_000);
    expect(sent[0]).toMatchObject({ type: 'order_paid' });
    expect(J(await app.inject({ url: '/v1/notifications', headers: a })).unread).toBe(1);
  });
});

describe('CMS access', () => {
  it('needs a session and the CMS header', async () => {
    expect((await app.inject('/admin/api/orders')).statusCode).toBe(401);
    const login = (h: any) => app.inject({ method: 'POST', url: '/admin/api/login', headers: h, payload: { password: 'admin' } });
    expect((await login({})).statusCode).toBe(403);
    const r = await login({ 'x-cms': '1' });
    const cookie = String(r.headers['set-cookie']).split(';')[0]!;
    expect((await app.inject({ url: '/admin/api/orders', headers: { cookie } })).statusCode).toBe(200);
    const user = await signIn('a@example.com');
    expect((await app.inject({ url: '/admin/api/orders', headers: { cookie: `cms_session=${user.authorization.slice(7)}` } })).statusCode).toBe(401);
  });
  it('will not take a held listing off sale', async () => {
    only('fake');
    const id = listing();
    await buy(await signIn('a@example.com'), id);
    expect(() => listing.call(null, {}) && s.listings.save(listingInput.parse({ ...s.listings.adminGet(id), images: [{ id: 'a'.repeat(32), w: 1, h: 1 }], status: 'archived' }), id)).toThrow(/holding/);
  });
});

describe('games and fields', () => {
  const cookie = async () => String((await app.inject({ method: 'POST', url: '/admin/api/login', headers: { 'x-cms': '1' }, payload: { password: 'admin' } })).headers['set-cookie']).split(';')[0]!;
  const flip = async (over: object) => app.inject({ method: 'PUT', url: '/admin/api/games/squad', headers: { cookie: await cookie(), 'x-cms': '1' }, payload: { ...GAME, ...over } });
  it('sells only with a permission note, and never sells showcase profiles', async () => {
    expect((await flip({ permission: '' })).statusCode).toBe(400);
    expect((await flip({ mode: 'showcase' })).statusCode).toBe(200);
    const id = listing({ loginTypes: [] });
    expect(J(await app.inject(`/v1/listings/${id}`))).toMatchObject({ forSale: false, ownership: [] });
    expect(code(await buy(await signIn('a@example.com'), id))).toBe('not_for_sale');
  });
  it('stops unpaid orders, returns late money and honours sent payments when selling ends', async () => {
    only('upi_manual');
    const utr = (h: any, id: string, v: string) => app.inject({ method: 'POST', url: `/v1/orders/${id}/utr`, headers: h, payload: { utr: v } });
    const [a, b] = [await signIn('a@example.com'), await signIn('b@example.com')];
    const o1 = J(await buy(a, listing())); const o2 = J(await buy(b, listing()));
    await utr(b, o2.id, '123456789012');
    expect(J(await flip({ mode: 'showcase' })).cancelled).toBe(1);
    expect(status(o1.id)).toBe('cancelled');
    await utr(a, o1.id, '123456789013');
    s.orders.approve(o1.id, '123456789013', 4499); s.orders.approve(o2.id, '123456789012', 4499);
    expect([status(o1.id), status(o2.id)]).toEqual(['refund_due', 'paid']);
  });
  it('filters by fields and survives a field that changed or left', async () => {
    const id = listing();
    const total = async (f: string) => J(await app.inject(`/v1/listings?game=squad&f=${f}`)).total;
    expect([await total('rare:10'), await total('rare:13'), await total('style:Scout'), await total('style:Rusher'), await total("x')--:1")]).toEqual([1, 0, 1, 0, 1]);
    s.games.save({ ...GAME, fields: [{ key: 'rare', label: 'Rare', kind: 'text' }] }, false);
    expect(J(await app.inject(`/v1/listings/${id}`)).facts).toEqual([]);
    s.listings.save(listingInput.parse({ ...s.listings.adminGet(id), attrs: {}, images: [{ id: 'a'.repeat(32), w: 1, h: 1 }] }), id);
    s.games.save(GAME, false);
    expect(J(await app.inject(`/v1/listings/${id}`)).chips).toContain('Frostline');
  });
  it('hides a game that is switched off', async () => {
    const id = listing(); s.games.save({ ...GAME, active: false }, false);
    expect((await app.inject(`/v1/listings/${id}`)).statusCode).toBe(404);
    expect(J(await app.inject('/v1/listings')).total).toBe(0);
  });
});

describe('repeats after a lost reply', () => {
  it('does not count the same UTR twice', async () => {
    only('upi_manual');
    const a = await signIn('a@example.com'); const o = J(await buy(a, listing()));
    const utr = () => app.inject({ method: 'POST', url: `/v1/orders/${o.id}/utr`, headers: a, payload: { utr: '123456789012' } });
    await utr(); s.orders.reject(o.id, 'Not there.');
    expect(J(await utr()).status).toBe('reserved');
  });
  it('joins once, fills up, and answers a late repeat', async () => {
    const e = { title: 'Cup', game: 'squad', startsAt: Date.now() + 1e6, slots: 2, format: '', prize: '', rules: '', status: 'open' as const, image: null, results: [] };
    const id = s.events.save(e);
    const heads: Record<string, any> = {};
    const go = async (who: string, what = 'join') => app.inject({ method: 'POST', url: `/v1/events/${id}/${what}`, headers: (heads[who] ??= await signIn(who)), payload: { player: 'Kite' } });
    await go('a@example.com'); await go('a@example.com');
    expect(J(await go('b@example.com')).joined).toBe(2);
    expect(code(await go('c@example.com'))).toBe('full');
    s.events.save({ ...e, status: 'live' }, id);
    expect(J(await go('a@example.com')).player).toBe('Kite');
    expect((await go('c@example.com', 'leave')).statusCode).toBe(200);
    expect(code(await go('a@example.com', 'leave'))).toBe('closed');
  });
  it('marks only seen messages as read', async () => {
    const h = await signIn('a@example.com'); const id = (s.db.prepare('SELECT id FROM users').get() as any).id;
    s.notifications.notify(id, 'refunded', { order: 'A' }, null); s.notifications.notify(id, 'refunded', { order: 'B' }, null);
    const { items } = J(await app.inject({ url: '/v1/notifications', headers: h }));
    await app.inject({ method: 'POST', url: '/v1/notifications/read', headers: h, payload: { upTo: items[1].id } });
    expect(J(await app.inject({ url: '/v1/notifications', headers: h })).unread).toBe(1);
  });
});

describe('look and server-driven screens', () => {
  it('refuses colours nobody can read', () => {
    const t = s.settings.get('theme');
    expect(() => s.settings.set('theme', { ...t, colors: { ...t.colors, text: '#202020' } })).toThrow(/hard to read/);
  });
  it('fills a screen, or hands over to the native one', async () => {
    const id = listing();
    expect((await app.inject(`/v1/screens/listing?listing=${id}`)).statusCode).toBe(204);
    const all = s.settings.get('screens');
    s.settings.set('screens', { ...all, listing: { ...all.listing!, enabled: true, share: 100 }, bad: { title: '', enabled: true, share: 100, root: { type: 'each', items: 'games', children: [] } } });
    const body = (await app.inject(`/v1/screens/listing?listing=${id}`)).body;
    expect(body).toContain('₹4,499'); expect(body).not.toContain('{{');
    expect((await app.inject('/v1/screens/bad')).statusCode).toBe(204);
    expect((await app.inject('/v1/screens/constructor')).statusCode).toBe(204);
    expect(J(await app.inject('/v1/screens/about')).root.children[2].children[0].children[1].text).toBe('1 profiles');
  });
  it('refuses screens that are too deep', () => {
    let root: any = { type: 'text', text: 'x' }; for (let i = 0; i < 14; i++) root = { type: 'column', children: [root] };
    expect(() => s.settings.set('screens', { deep: { title: '', enabled: true, share: 100, root } })).toThrow(/12 levels/);
  });
});

describe('second review', () => {
  const save = (id: number, over: object = {}) => s.listings.save(listingInput.parse({ ...s.listings.adminGet(id), images: [{ id: 'a'.repeat(32), w: 1, h: 1 }], ...over }), id);
  const event = { title: 'Cup', game: 'squad', startsAt: Date.now() + 1e6, slots: 4, format: '', prize: '', rules: '', status: 'open' as const, image: null, results: [] };
  const page = (root: any) => s.settings.set('screens', { ...s.settings.get('screens'), test: { title: '', enabled: true, share: 100, root } });
  const root = async () => J(await app.inject('/v1/screens/test')).root;

  it('does not sell from a hidden game, or sell it to late money', async () => {
    only('fake');
    const [a, b] = [await signIn('a@example.com'), await signIn('b@example.com')];
    const id = listing(); const late = J(await buy(a, listing()));
    s.db.prepare('UPDATE orders SET expires_at = 1 WHERE id = ?').run(late.id); s.orders.expireDue();
    s.games.save({ ...GAME, active: false }, false);
    expect(code(await buy(b, id))).toBe('not_for_sale');
    await gateway(late);
    expect(status(late.id)).toBe('refund_due');
  });
  it('refuses names that would break filters or crash a list in the app', () => {
    const f = GAME.fields[2]!;
    const bad = (over: object) => () => s.games.save({ ...GAME, ...over }, false);
    expect(bad({ fields: [{ ...f, options: ['Fast, loud'] }] })).toThrow(/commas/);
    expect(bad({ fields: [f, { ...f, key: 'other', label: 'STYLE' }] })).toThrow(/own label/);
    expect(bad({ fields: [{ ...f, key: 'constructor' }] })).toThrow(/reserved/);
    expect(() => s.games.save({ ...GAME, id: 'new', prefix: 'NW' }, true)).toThrow(/reserved/);
    expect(s.games.save({ ...GAME, ranks: ['Iron', 'Jade', 'Iron'] }, false).ranks).toEqual(['Iron', 'Jade']);
  });
  it('ignores old values in filters after a field changed kind', async () => {
    s.games.save({ ...GAME, fields: [{ key: 'rare', label: 'Rare', kind: 'text' }] }, false);
    listing({ attrs: { rare: 'lots' } });
    s.games.save(GAME, false);
    expect(J(await app.inject('/v1/listings?game=squad&f=rare:10')).total).toBe(0);
  });
  it('keeps a retired rank on an old profile, and finds a renamed game', async () => {
    const id = listing();
    s.games.save({ ...GAME, name: 'Other Name', ranks: ['Iron'] }, false);
    save(id, { title: 'Edited' });
    expect(s.listings.adminGet(id)).toMatchObject({ title: 'Edited', rank: 'Jade' });
    expect(() => listing()).toThrow(/not a Other Name rank/);
    const total = async (q: string) => J(await app.inject(`/v1/listings?q=${q}`)).total;
    expect([await total('other+edited'), await total('sample')]).toEqual([1, 0]);
  });
  it('shows a dash, not zero, for a big number nobody filled in', () => {
    expect(s.listings.detail(listing({ attrs: {} })).stats.at(-1)).toEqual({ label: 'RARE', value: '–' });
  });
  it('hides tournaments of a hidden game, but lets players see and leave theirs', async () => {
    const id = s.events.save(event); const a = await signIn('a@example.com'); const b = await signIn('b@example.com');
    const post = (h: any, what: string) => app.inject({ method: 'POST', url: `/v1/events/${id}/${what}`, headers: h, payload: { player: 'Kite' } });
    await post(a, 'join');
    expect(() => s.events.save({ ...event, status: 'draft' }, id)).toThrow(/Cancel it instead/);
    s.games.save({ ...GAME, active: false }, false);
    expect((await app.inject(`/v1/events/${id}`)).statusCode).toBe(404);
    expect(code(await post(b, 'join'))).toBe('closed');
    expect((await app.inject({ url: `/v1/events/${id}`, headers: a })).statusCode).toBe(200);
    expect(J(await post(a, 'leave'))).toMatchObject({ joined: 0, player: null });
  });
  it('sends blocks only in the types the app reads', async () => {
    const id = listing();
    page({ type: 'column', children: [
      { type: 'each', items: 'games', children: [{ type: 'image', url: 'https://a.example/{{ item.count }}.png', label: '{{item.count}}' }, { type: 'meter', value: '{{item.count}}', max: 'abc' }] },
      { type: 'chip', text: 'a', action: { type: 'listing', id: `${id}` } }, { type: 'chip', text: 'b', action: { type: 'listing', id: '{{nothing}}' } }, { type: 'chip', text: 'c', action: { type: 'listing', id: 'x' } }, { type: 'image', url: '{{nothing}}' },
    ] });
    expect((await root()).children).toEqual([
      { type: 'image', url: 'https://a.example/1.png', label: '1' }, { type: 'meter', value: 1, max: 0 },
      { type: 'chip', text: 'a', action: { type: 'listing', id } }, { type: 'chip', text: 'b' }, { type: 'chip', text: 'c' },
    ]);
    page({ type: 'each', items: 'games', children: [{ type: 'text', text: '{{item.name}}' }, { type: 'text', text: 'two' }] });
    expect((await root()).children).toHaveLength(2);
  });
  it('limits layouts on the home page too, and fills the app name there', async () => {
    let deep: any = { type: 'text', text: 'x' }; for (let i = 0; i < 14; i++) deep = { type: 'column', children: [deep] };
    const home = (r: any) => s.settings.set('home', [{ id: 'b', type: 'blocks', root: r }]);
    expect(() => home(deep)).toThrow(/12 levels/);
    home({ type: 'text', text: '{{appName}}' });
    expect(J(await app.inject('/v1/home')).sections[0].root.text).toBe('Game Profiles');
    expect(() => s.settings.set('home', [{ id: 'h', type: 'hero', title: 'a', body: 'b', cta: 'c', link: { type: 'listing', id: 'x' } }])).toThrow(/number/);
  });
  it('gives settings saved by an older version the new defaults', () => {
    s.db.prepare("INSERT INTO settings VALUES ('general', ?), ('notifications', '{}')").run(JSON.stringify({ appName: 'Old' }));
    expect(s.settings.get('general')).toMatchObject({ appName: 'Old', tabs: ['home', 'browse', 'events', 'saved', 'orders'] });
    expect(s.settings.get('notifications').event_changed?.push).toBe(true);
  });
  it('answers clearly when an order never got a payment', async () => {
    only('fake');
    s.fake.create = async () => { throw new Error('down'); };
    const a = await signIn('a@example.com');
    expect(code(await buy(a, listing()))).toBe('gateway_down');
    const { id } = s.db.prepare('SELECT id FROM orders').get() as any;
    expect(() => s.orders.recordPayment(id, 4499)).toThrow(/No payment was ever started/);
    s.fake.create = async () => { s.orders.stopSales('squad'); throw new Error('down'); };
    expect(code(await buy(a, listing()))).toBe('gateway_down');
  });
  it('refuses layouts, tabs and sums that would break the app', () => {
    const row = (name: string) => ({ type: 'row', children: [{ type: 'column', children: [{ type: 'native', name }] }] });
    expect(() => page(row('gallery'))).toThrow(/inside a row/);
    page(row('stats')); page({ type: 'row', children: [{ type: 'meter', value: 1, max: 2, weight: 1 }] });
    expect((s.settings.get('screens').test!.root.children![0] as any).weight).toBe(1);
    const g = s.settings.get('general');
    expect(() => s.settings.set('general', { ...g, tabs: ['home', 'saved'] })).toThrow(/keep browse/);
    const big = 10_000_001;
    expect(() => listing({ mrp: big })).toThrow();
    expect(() => s.settings.set('home', [{ id: 'r', type: 'ranking', title: '', query: { maxPrice: big } }])).toThrow();
    expect(() => s.settings.set('home', [{ id: 'h', type: 'hero', title: 'a', body: 'b', cta: 'c', link: { type: 'browse', minPrice: big } }])).toThrow();
  });
  it('says how long a hold lasts, without trusting the phone clock', async () => {
    only('fake');
    const a = await signIn('a@example.com'); const o = J(await buy(a, listing()));
    expect(o.expiresIn).toBeGreaterThan(9 * 60_000); expect(o.expiresIn).toBeLessThanOrEqual(10 * 60_000);
    await gateway(o);
    expect(J(await app.inject({ url: `/v1/orders/${o.id}`, headers: a })).expiresIn).toBeNull();
  });
});
