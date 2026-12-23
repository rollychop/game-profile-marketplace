import cookie from '@fastify/cookie';
import multipart from '@fastify/multipart';
import rateLimit from '@fastify/rate-limit';
import fastifyStatic from '@fastify/static';
import Fastify, { type FastifyError } from 'fastify';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { ZodError } from 'zod';
import { Games } from './catalog.js';
import { Events } from './events.js';
import { Auth } from './auth.js';
import type { Config } from './config.js';
import { openDb } from './db.js';
import { ApiError } from './errors.js';
import { Listings } from './listings.js';
import { buildChannels, type Channel } from './notifications/channels.js';
import { Notifications } from './notifications/service.js';
import { Orders } from './orders.js';
import { FakeGateway } from './payments/fake.js';
import { Payments } from './payments/registry.js';
import { PlayBilling } from './payments/play.js';
import { GooglePlay, PretendStore, type StoreApi } from './payments/play-api.js';
import { UpiManual } from './payments/upi.js';
import { adminRoutes } from './routes/admin.js';
import { fakeGatewayRoutes } from './routes/fake-gateway.js';
import { publicRoutes } from './routes/public.js';
import { Settings } from './settings.js';
import { StoreDesk } from './store-desk.js';

function storeApi(cfg: Config): StoreApi | null {
  const key = cfg.env.PLAY_SERVICE_ACCOUNT;
  return key ? new GooglePlay(JSON.parse(readFileSync(key, 'utf8')), cfg.appId) : cfg.production ? null : new PretendStore();
}

export function buildServices(cfg: Config, channels: Channel[] = buildChannels(cfg), store: StoreApi | null = storeApi(cfg)) {
  const db = openDb(cfg.dbPath);
  const settings = new Settings(db);
  const mediaUrl = (id: string, size: 'thumb' | 'full') => `${cfg.publicUrl}/media/${id}-${size}.webp`;
  const games = new Games(db);
  const listings = new Listings(db, games, mediaUrl);
  const notifications = new Notifications(db, settings, channels);
  // Register a real gateway here. Everything else, including the A/B split and the CMS, picks it up.
  const fake = new FakeGateway(cfg);
  const play = new PlayBilling(cfg, settings, store);
  const payments = new Payments(db, settings, [fake, new UpiManual(settings), play]);
  const auth = new Auth(db, cfg, notifications);
  const events = new Events(db, games, notifications, mediaUrl);
  const orders = new Orders(db, cfg, settings, listings, payments, notifications);
  const desk = new StoreDesk(db, orders, play, settings, cfg.production);
  return { cfg, db, settings, mediaUrl, games, events, listings, notifications, payments, auth, orders, desk, fake };
}
export type Services = ReturnType<typeof buildServices>;

export async function buildApp(s: Services, opts: { logger?: boolean } = {}) {
  const app = Fastify({ logger: opts.logger ? { redact: ['req.headers.authorization', 'req.headers.cookie'] } : false, trustProxy: s.cfg.trustProxy ? (_addr, hop) => hop < Number(s.cfg.trustProxy) : false, bodyLimit: 256 * 1024 });

  app.setErrorHandler((e: FastifyError | ApiError | ZodError, r, reply) => {
    if (e instanceof ApiError) {
      const { cause, ...extra } = e.extra;
      if (cause) r.log.error({ cause }, e.message);
      return reply.status(e.status).send({ error: e.code, message: e.message, ...extra });
    }
    if (e instanceof ZodError) {
      const i = e.issues[0];
      return reply.status(400).send({ error: 'invalid', message: i ? `${i.path.join('.') || 'Request'}: ${i.message}` : 'Invalid request.' });
    }
    const status = (e as FastifyError).statusCode ?? 500;
    if (status >= 500) r.log.error(e);
    return reply.status(status).send({ error: status === 429 ? 'slow_down' : 'error', message: status === 429 ? 'Too many tries. Wait a minute.' : status >= 500 ? 'Something went wrong on our side.' : e.message });
  });

  app.addHook('onSend', async (_r, reply) => {
    reply.header('x-content-type-options', 'nosniff').header('referrer-policy', 'no-referrer').header('x-frame-options', 'DENY');
  });

  await app.register(cookie);
  await app.register(rateLimit, {
    max: 300, timeWindow: '1 minute',
    allowList: (r) => r.url.startsWith('/media/'),
    // Many phones share one carrier address, so signed-in buyers are counted one by one.
    keyGenerator: (r) => s.auth.peek(/^Bearer (\S+)$/.exec(r.headers.authorization ?? '')?.[1]) ?? r.ip,
  });
  await app.register(multipart, { limits: { fileSize: 12 * 1024 * 1024, files: 1 } });

  await app.register(fastifyStatic, { root: join(s.cfg.dataDir, 'media'), prefix: '/media/', maxAge: '365d', immutable: true });
  await app.register(fastifyStatic, { root: join(s.cfg.dataDir, 'downloads'), prefix: '/downloads/', decorateReply: false, maxAge: '365d', immutable: true, setHeaders: (res) => res.header('content-type', 'application/vnd.android.package-archive') });
  await app.register(fastifyStatic, {
    root: fileURLToPath(new URL('../admin', import.meta.url)), prefix: '/admin/', decorateReply: false, redirect: true,
    setHeaders: (res) => res.header('content-security-policy', "default-src 'self'; img-src 'self' https: blob: data:; style-src 'self'; frame-ancestors 'none'"),
  });
  app.get('/', (_r, reply) => reply.redirect('/admin/'));
  app.get('/health', async () => ({ ok: true }));

  await app.register(publicRoutes, { prefix: '/v1', s });
  await app.register(adminRoutes, { prefix: '/admin/api', s });
  if (s.fake.available()) await app.register(fakeGatewayRoutes, { s, fake: s.fake });
  return app;
}
