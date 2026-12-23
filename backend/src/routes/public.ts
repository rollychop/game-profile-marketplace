import type { FastifyInstance, FastifyRequest } from 'fastify';
import { z } from 'zod';
import { clientOf } from '../client.js';
import type { Services } from '../app.js';
import { ApiError } from '../errors.js';
import { buildConfig, buildHome, buildScreen } from '../home.js';
import { listingQuery } from '../listings.js';

const idParam = z.object({ id: z.coerce.number().int().positive() });
const orderParam = z.object({ id: z.uuid() });

export async function publicRoutes(app: FastifyInstance, { s }: { s: Services }) {
  const bearer = (r: FastifyRequest) => /^Bearer (\S+)$/.exec(r.headers.authorization ?? '')?.[1];
  const user = (r: FastifyRequest) => s.auth.user(bearer(r));
  const installOf = (r: FastifyRequest) => String(r.headers['x-install'] ?? r.ip).slice(0, 64);
  const tight = (max: number) => ({ config: { rateLimit: { max, timeWindow: '1 minute' } } });

  app.get('/config', async (r) => buildConfig(s, installOf(r), clientOf(r)));
  app.get('/home', async (r) => buildHome(s.settings, s.listings, s.events, clientOf(r)));
  app.get('/listings', async (r) => s.listings.search(listingQuery.parse(r.query)));
  app.get('/listings/:id', async (r) => s.listings.detail(idParam.parse(r.params).id));

  const byIp = (max: number) => ({ config: { rateLimit: { max, timeWindow: '1 minute', keyGenerator: (r: FastifyRequest) => r.ip } } });

  /** A server-driven screen, or 204 when this phone should show its native one. */
  app.get('/screens/:name', async (r, reply) => {
    const { name } = z.object({ name: z.string().max(30) }).parse(r.params);
    const q = z.object({ listing: z.coerce.number().int().positive().optional() }).parse(r.query);
    return buildScreen(s, name, q.listing, installOf(r)) ?? reply.status(204).send();
  });

  app.get('/events', async (r) => ({ items: s.events.list(false, s.auth.peek(bearer(r))) }));
  app.get('/events/:id', async (r) => s.events.get(idParam.parse(r.params).id, s.auth.peek(bearer(r))));
  app.post('/events/:id/join', tight(10), async (r) => s.events.join(idParam.parse(r.params).id, user(r), z.object({ player: z.string().trim().min(2).max(30) }).parse(r.body).player));
  app.post('/events/:id/leave', tight(10), async (r) => s.events.leave(idParam.parse(r.params).id, user(r)));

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
    const client = clientOf(r);
    if (client.version < buildConfig(s, '', client).minAppVersion) throw new ApiError(409, 'update', 'Please update the app before you buy.');
    return s.orders.create(id, b, client.channel);
  });
  app.post('/orders/:id/utr', tight(10), async (r) => s.orders.submitUtr(orderParam.parse(r.params).id, user(r), z.object({ utr: z.string().max(40) }).parse(r.body).utr.trim()));
  /** The phone passes on what Google gave it. Someone else may be signed in by now, and then only the money is handled. */
  app.post('/orders/:id/play', tight(30), async (r) => {
    const me = user(r);
    const { id } = orderParam.parse(r.params);
    await s.desk.claim(id, z.object({ token: z.string().min(10).max(2000) }).parse(r.body).token);
    return s.orders.isMine(id, me) ? s.orders.get(id, me) : { ok: true };
  });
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
    // Only what the person had on screen: the request can arrive late, after newer messages.
    const { upTo } = z.object({ upTo: z.number().int().positive() }).parse(r.body);
    s.db.prepare('UPDATE inbox SET read_at = ? WHERE user_id = ? AND id <= ? AND read_at IS NULL').run(Date.now(), user(r), upTo);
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
