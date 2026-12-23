import { createHash } from 'node:crypto';
import { writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import type { FastifyInstance } from 'fastify';
import { z } from 'zod';
import { readApk } from '../apk.js';
import type { Services } from '../app.js';
import { OWNERSHIP } from '../catalog.js';
import { fillScreen } from '../home.js';
import { tree } from '../screens.js';
import { artwork } from '../art.js';
import { eventInput } from '../events.js';
import { PRESETS } from '../theme.js';
import { ApiError } from '../errors.js';
import { listingInput } from '../listings.js';
import { storeImage } from '../media.js';
import { schemas, type SettingKey } from '../settings.js';

const COOKIE = 'cms_session';
const num = z.object({ id: z.coerce.number().int().positive() });
const uid = z.object({ id: z.uuid() });
const reason = z.object({ reason: z.string().trim().min(3).max(300) });

export async function adminRoutes(app: FastifyInstance, { s }: { s: Services }) {
  const audit = (action: string, target: string | number, detail = '') =>
    s.db.prepare('INSERT INTO audit (action,target,detail,at) VALUES (?,?,?,?)').run(action, String(target), detail, Date.now());

  // The custom header cannot be sent by another site's form, which blocks cross-site requests even without SameSite.
  app.addHook('onRequest', async (r) => {
    if (r.method !== 'GET' && r.headers['x-cms'] !== '1') throw new ApiError(403, 'forbidden', 'Missing CMS header.');
    if (r.routeOptions.url?.endsWith('/login')) return;
    s.auth.admin(r.cookies[COOKIE]);
  });

  app.post('/login', { config: { rateLimit: { max: 5, timeWindow: '5 minutes' } } }, async (r, reply) => {
    const t = s.auth.adminLogin(z.object({ password: z.string().max(200) }).parse(r.body).password);
    reply.setCookie(COOKIE, t, { httpOnly: true, sameSite: 'strict', secure: s.cfg.production, path: '/', maxAge: 43_200 });
    return { ok: true };
  });
  app.post('/logout', async (r, reply) => { s.auth.end(r.cookies[COOKIE]); reply.clearCookie(COOKIE, { path: '/' }); return { ok: true }; });

  app.get('/meta', async () => ({
    games: s.games.all(), presets: PRESETS, appName: s.settings.get('general').appName, ownership: OWNERSHIP, loginTypes: s.settings.get('general').loginTypes,
    providers: s.payments.providers.map((p) => ({ id: p.id, label: p.label, kind: p.kind, available: p.available(), where: p.where, only: p.only ?? null, pretend: p.kind === 'store' && !s.cfg.env.PLAY_SERVICE_ACCOUNT })),
    channels: s.notifications.channels.map((c) => ({ id: c.id, configured: c.configured() })),
  }));
  /** Prices of profiles on sale now, so the Google Play price list can be filled with one click. */
  app.get('/sale-prices', async () => ({ prices: s.listings.salePrices() }));
  /** A new version for people who install from a file. It is offered once the App updates page is saved. */
  app.post('/app-file', async (r) => {
    const f = await r.file({ limits: { fileSize: 200 * 1024 * 1024 } });
    if (!f) throw new ApiError(400, 'no_file', 'Choose the app file.');
    const data = await f.toBuffer();
    const { appId, version, name } = readApk(data);
    if (appId !== s.cfg.appId) throw new ApiError(400, 'wrong_app', `This file is ${appId}, not ${s.cfg.appId}.`);
    const sha256 = createHash('sha256').update(data).digest('hex');
    const file = `app-${version}-${sha256.slice(0, 12)}.apk`;
    await writeFile(join(s.cfg.dataDir, 'downloads', file), data);
    audit('app.upload', version, file);
    return { latest: version, name, file, size: data.length, sha256 };
  });
  app.get('/stats', async () => s.orders.stats());

  app.get('/listings', async (r) => ({ items: s.listings.adminList(z.object({ game: z.string().optional(), status: z.string().optional(), q: z.string().max(60).optional() }).parse(r.query)) }));
  app.get('/listings/:id', async (r) => s.listings.adminGet(num.parse(r.params).id));
  app.post('/listings', async (r) => { const id = s.listings.save(listingInput.parse(r.body)); audit('listing.create', id); return { id }; });
  app.put('/listings/:id', async (r) => { const { id } = num.parse(r.params); s.listings.save(listingInput.parse(r.body), id); audit('listing.update', id); return { id }; });
  app.post('/images', async (r) => {
    const f = await r.file();
    if (!f) throw new ApiError(400, 'no_file', 'Choose an image.');
    const img = await storeImage(s.cfg.dataDir, await f.toBuffer());
    return { ...img, url: s.mediaUrl(img.id, 'thumb') };
  });

  /** Our own cover art, drawn from the numbers in the form. */
  app.post('/artwork', async (r) => {
    const b = z.object({ game: z.string().max(20), level: z.number().int().min(0).max(1000), rank: z.string().max(40), seed: z.number().int().min(0) }).parse(r.body);
    const g = s.games.get(b.game);
    const img = await storeImage(s.cfg.dataDir, await artwork({ seed: b.seed, level: b.level, tier: g.ranks.length ? (Math.max(0, g.ranks.indexOf(b.rank)) + 1) / g.ranks.length : 0.5, view: b.seed % 3 }));
    return { ...img, url: s.mediaUrl(img.id, 'thumb') };
  });

  app.post('/games', async (r) => { const g = s.games.save(r.body, true); audit('game.create', g.id, g.mode); return g; });
  app.put('/games/:id', async (r) => { const id = (r.params as { id: string }).id; const before = s.games.get(id); const g = s.games.save({ ...(r.body as object), id }, false); const cancelled = before.mode === 'sale' && (g.mode !== 'sale' || !g.active) ? s.orders.stopSales(g.id) : 0; audit('game.update', g.id, `${g.mode} ${g.permission}`); return { ...g, cancelled }; });

  app.get('/events', async () => ({ items: s.events.list(true) }));
  app.get('/events/:id', async (r) => s.events.adminGet(num.parse(r.params).id));
  app.post('/events', async (r) => { const id = s.events.save(eventInput.parse(r.body)); audit('event.create', id); return { id }; });
  app.put('/events/:id', async (r) => { const { id } = num.parse(r.params); s.events.save(eventInput.parse(r.body), id); audit('event.update', id); return { id }; });

  app.get('/orders', async (r) => ({ items: s.orders.adminList(z.object({ status: z.string().optional() }).parse(r.query).status) }));
  app.post('/orders/:id/approve', async (r) => { const { id } = uid.parse(r.params); const b = z.object({ utr: z.string(), received: z.number().int().positive() }).parse(r.body); s.orders.approve(id, b.utr, b.received); audit('order.approve', id, `${b.utr} ${b.received}`); return { ok: true }; });
  app.post('/orders/:id/record-payment', async (r) => { const { id } = uid.parse(r.params); const b = z.object({ received: z.number().int().positive() }).parse(r.body); s.orders.recordPayment(id, b.received); audit('order.record_payment', id, String(b.received)); return { ok: true }; });
  app.post('/orders/:id/reject', async (r) => { const { id } = uid.parse(r.params); const b = reason.parse(r.body); s.orders.reject(id, b.reason); audit('order.reject', id, b.reason); return { ok: true }; });
  app.post('/orders/:id/deliver', async (r) => {
    const { id } = uid.parse(r.params);
    s.orders.deliver(id, z.object({ loginType: z.string().min(1).max(30), username: z.string().trim().min(1).max(200), password: z.string().min(1).max(200), notes: z.string().max(1000).default('') }).parse(r.body));
    audit('order.deliver', id);
    return { ok: true };
  });
  app.post('/orders/:id/refund', async (r) => { const { id } = uid.parse(r.params); const b = reason.extend({ relist: z.boolean() }).parse(r.body); s.orders.refund(id, b.reason, b.relist); audit('order.refund', id, b.reason); return { ok: true }; });
  app.post('/orders/:id/refunded', async (r) => { const { id } = uid.parse(r.params); s.orders.refunded(id); audit('order.refunded', id); return { ok: true }; });
  app.post('/orders/:id/close', async (r) => { const { id } = uid.parse(r.params); s.orders.close(id); audit('order.close', id); return { ok: true }; });

  const key = (r: { params: unknown }) => {
    const k = (r.params as { key: string }).key;
    if (!Object.hasOwn(schemas, k)) throw new ApiError(404, 'not_found', 'Unknown setting.');
    return k as SettingKey;
  };
  app.post('/screens/preview', async (r) => {
    const b = z.object({ root: tree, listing: z.number().int().positive().optional() }).parse(r.body);
    return { root: fillScreen(s, b.root, b.listing) };
  });

  app.get('/settings/:key', async (r) => ({ value: s.settings.get(key(r)) }));
  app.put('/settings/:key', { bodyLimit: 2 * 1024 * 1024 }, async (r) => { const k = key(r); const value = s.settings.set(k, (r.body as { value: unknown }).value); audit('settings', k); return { value }; });

  app.post('/broadcast', async (r) => {
    const b = z.object({ title: z.string().trim().min(3).max(60), body: z.string().trim().min(3).max(200), link: z.string().regex(/^(listing\/\d+|event\/\d+|browse)$/).nullable().default(null) }).parse(r.body);
    const sent = s.notifications.broadcast(b, b.link);
    audit('broadcast', '-', b.title);
    return sent;
  });
  app.get('/deliveries', async () => ({ items: s.db.prepare('SELECT id, channel, type, status, attempts, error, created_at createdAt FROM deliveries ORDER BY id DESC LIMIT 100').all() }));
  app.get('/audit', async () => ({ items: s.db.prepare('SELECT action, target, detail, at FROM audit ORDER BY id DESC LIMIT 100').all() }));
}
