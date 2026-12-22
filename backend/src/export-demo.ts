/** Writes the dummy listings into the app, so test builds work with no server. Run `npm run seed` first. */
import { mkdirSync, rmSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import sharp from 'sharp';
import { buildServices } from './app.js';
import { GAMES } from './catalog.js';
import { loadConfig } from './config.js';
import { buildHome } from './home.js';
import { listingQuery } from './listings.js';

const cfg = loadConfig();
const s = buildServices(cfg);
const out = resolve('../app/shared/src/commonMain/composeResources/files/demo');
rmSync(out, { recursive: true, force: true });
mkdirSync(out, { recursive: true });

const g = s.settings.get('general');
const items = s.listings.search(listingQuery.parse({ limit: 50 })).items;
const bundle = {
  config: { games: GAMES.map(({ id, name, ranks }) => ({ id, name, ranks })), loginTypes: g.loginTypes, supportUrl: g.supportUrl, handoverHours: g.handoverHours, minAppVersion: 1, adsEnabled: false },
  home: buildHome(s.settings, s.listings),
  listings: items.map((i) => s.listings.detail(i.id)),
};
const used = new Set<string>();
const json = JSON.stringify(bundle).replaceAll(new RegExp(`${cfg.publicUrl}/media/([a-z0-9-]+\\.webp)`, 'g'), (_, f: string) => { used.add(f); return `demo:${f}`; });
writeFileSync(join(out, 'demo.json'), json);
for (const f of used) {
  const img = sharp(join(cfg.dataDir, 'media', f));
  await (f.includes('-full') ? img.resize({ width: 1100 }) : img).webp({ quality: 68 }).toFile(join(out, f));
}
console.log(`${items.length} listings, ${used.size} images`);
s.db.close();
