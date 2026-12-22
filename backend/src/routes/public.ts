import type { FastifyInstance, FastifyRequest } from 'fastify';
import { z } from 'zod';
import { GAMES } from '../catalog.js';
import type { Services } from '../app.js';
import { ApiError } from '../errors.js';
import { buildHome } from '../home.js';
import { listingQuery } from '../listings.js';

const idParam = z.object({ id: z.coerce.number().int().positive() });
const orderParam = z.object({ id: z.uuid() });

export async function publicRoutes(app: FastifyInstance, { s }: { s: Services }) {
  const bearer = (r: FastifyRequest) => /^Bearer (\S+)$/.exec(r.headers.authorization ?? '')?.[1];
  const user = (r: FastifyRequest) => s.auth.user(bearer(r));
  const tight = (max: number) => ({ config: { rateLimit: { max, timeWindow: '1 minute' } } });

  app.get('/config', async () => {
    const g = s.settings.get('general');
    return {
      games: GAMES.map(({ id, name, ranks }) => ({ id, name, ranks })),
      loginTypes: g.loginTypes, supportUrl: g.supportUrl, handoverHours: g.handoverHours, minAppVersion: g.minAppVersion, adsEnabled: g.adsEnabled,
    };
  });
  app.get('/home', async () => buildHome(s.settings, s.listings));
  app.get('/listings', async (r) => s.listings.search(listingQuery.parse(r.query)));
  app.get('/listings/:id', async (r) => s.listings.detail(idParam.parse(r.params).id));

  const byIp = (max: number) => ({ config: { rateLimit: { max, timeWindow: '1 minute', keyGenerator: (r: FastifyRequest) => r.ip } } });
  app.post('/auth/code', byIp(6), async (r) => s.auth.request(z.object({ identifier: z.string().max(120) }).parse(r.body).identifier));
  app.post('/auth/verify', byIp(12), async (r) => {
    const b = z.object({ identifier: z.string().max(120), code: z.string().regex(/^\d{6}$/) }).parse(r.body);
    return s.auth.verify(b.identifier, b.code);
  });
  app.post('/auth/sign-out', async (r) => {
    const b = z.object({ deviceToken: z.string().max(4096).optional() }).parse(r.body ?? {});
    const id = user(r);
    if (b.deviceToken) s.db.prepare('UPDATE devices SET user_id = NULL WHERE token = ? AND user_id = ?').run(b.deviceToken, id);
    s.auth.end(bearer(r));
    return { ok: true };
  });
  app.post('/devices', tight(20), async (r) => {
    const b = z.object({ token: z.string().min(20).max(4096), platform: z.enum(['android', 'ios']) }).parse(r.body);
    const id = bearer(r) ? user(r) : null;
    s.db.prepare('INSERT INTO devices VALUES (?, ?, ?, ?) ON CONFLICT(token) DO UPDATE SET user_id = excluded.user_id, platform = excluded.platform, updated_at = excluded.updated_at')
      .run(b.token, id, b.platform, Date.now());
    return { ok: true };
  });

  app.get('/orders', async (r) => ({ items: s.orders.list(user(r)) }));
  app.get('/orders/:id', async (r) => s.orders.get(orderParam.parse(r.params).id, user(r)));
  app.post('/orders', tight(10), async (r) => {
    const id = user(r);
    const b = z.object({ listingId: z.number().int().positive(), expectedPrice: z.number().int().positive(), acceptedRisk: z.boolean() }).parse(r.body);
    if (!b.acceptedRisk) throw new ApiError(400, 'risk', 'Please confirm that you understand the risk first.');
    return s.orders.create(id, b);
  });
  app.post('/orders/:id/utr', tight(10), async (r) => s.orders.submitUtr(orderParam.parse(r.params).id, user(r), z.object({ utr: z.string().max(40) }).parse(r.body).utr.trim()));
  app.post('/orders/:id/cancel', async (r) => s.orders.cancel(orderParam.parse(r.params).id, user(r)));
  app.post('/orders/:id/reveal', tight(10), async (r, reply) => {
    reply.header('cache-control', 'no-store');
    return s.orders.reveal(orderParam.parse(r.params).id, user(r));
  });
  app.post('/orders/:id/finish', async (r) => {
    const b = z.object({ works: z.boolean(), problem: z.string().trim().max(500).default('') }).parse(r.body);
    if (!b.works && b.problem.length < 5) throw new ApiError(400, 'problem', 'Tell us what went wrong.');
    return s.orders.finish(orderParam.parse(r.params).id, user(r), b.works, b.problem);
  });

  app.get('/notifications', async (r) => {
    const id = user(r);
    const items = s.db.prepare('SELECT id, type, title, body, link, read_at readAt, created_at createdAt FROM inbox WHERE user_id = ? ORDER BY id DESC LIMIT 100').all(id);
    const { n } = s.db.prepare('SELECT count(*) n FROM inbox WHERE user_id = ? AND read_at IS NULL').get(id) as { n: number };
    return { items, unread: n };
  });
  app.post('/notifications/read', async (r) => {
    s.db.prepare('UPDATE inbox SET read_at = ? WHERE user_id = ? AND read_at IS NULL').run(Date.now(), user(r));
    return { ok: true };
  });

  // Raw body, because gateways sign the exact bytes they send.
  await app.register(async (hooks) => {
    hooks.removeAllContentTypeParsers();
    hooks.addContentTypeParser('*', { parseAs: 'string' }, (_r, body, done) => done(null, body));
    hooks.post('/payments/webhooks/:provider', { config: { rateLimit: false } }, async (r) => {
      s.orders.webhook((r.params as { provider: string }).provider, r.headers, String(r.body ?? ''));
      return { ok: true };
    });
  });
}
