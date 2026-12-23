import { buildApp, buildServices } from './app.js';
import { loadConfig } from './config.js';

const cfg = loadConfig();
const services = buildServices(cfg);
const app = await buildApp(services, { logger: true });

const timer = setInterval(() => {
  try { services.orders.expireDue(); } catch (e) { app.log.error(e); }
  services.desk.work().catch((e) => app.log.error(e));
  services.notifications.drain().catch((e) => app.log.error(e));
}, 5_000);

for (const signal of ['SIGINT', 'SIGTERM'] as const) {
  process.once(signal, async () => { clearInterval(timer); await app.close(); services.db.close(); process.exit(0); });
}
if (!cfg.production && cfg.adminPassword === 'admin') app.log.warn('CMS password is "admin". Set ADMIN_PASSWORD before sharing this server.');
await app.listen({ port: cfg.port, host: '0.0.0.0' });
