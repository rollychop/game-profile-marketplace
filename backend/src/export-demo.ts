/** Writes the dummy listings into the app, so test builds work with no server. Run `npm run seed` first. */
import { mkdirSync, rmSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import sharp from 'sharp';
import { buildServices } from './app.js';
import { loadConfig } from './config.js';
import { buildConfig, buildHome, buildScreen } from './home.js';
import { listingQuery } from './listings.js';

const cfg = loadConfig();
const s = buildServices(cfg);
const out = resolve('../app/shared/src/commonMain/composeResources/files/demo');
rmSync(out, { recursive: true, force: true });
mkdirSync(out, { recursive: true });

const items = s.listings.search(listingQuery.parse({ limit: 50 })).items;
// The demo always carries the server layouts; a switch in the app's settings turns them on.
const screens = s.settings.get('screens');
s.settings.set('screens', { ...screens, listing: { ...screens.listing!, enabled: true, share: 100 } });
const pages = Object.keys(screens).filter((k) => k !== 'listing');
const bundle = {
  config: { ...buildConfig(s), minAppVersion: 1, update: null, ads: null },
  home: buildHome(s.settings, s.listings, s.events, { channel: 'direct', version: 1 }),
  listings: items.map((i) => s.listings.detail(i.id)),
  events: s.events.list().map((e) => s.events.get(e.id)),
  screens: { ...Object.fromEntries(pages.map((k) => [k, buildScreen(s, k)])), ...Object.fromEntries(items.map((i) => [`listing:${i.id}`, buildScreen(s, 'listing', i.id)])) },
};
s.settings.set('screens', screens);
const used = new Set<string>();
const json = JSON.stringify(bundle).replaceAll(new RegExp(`${cfg.publicUrl}/media/([a-z0-9-]+\\.webp)`, 'g'), (_, f: string) => { used.add(f); return `demo:${f}`; });
writeFileSync(join(out, 'demo.json'), json);
for (const f of used) {
  const img = sharp(join(cfg.dataDir, 'media', f));
  await (f.includes('-full') ? img.resize({ width: 1100 }) : img).webp({ quality: 68 }).toFile(join(out, f));
}
console.log(`${items.length} listings, ${used.size} images`);
s.db.close();
