import { buildServices } from './app.js';
import { artSvg } from './art.js';
import { GAMES } from './catalog.js';
import { loadConfig } from './config.js';
import { listingInput } from './listings.js';
import { storeImage } from './media.js';

const cfg = loadConfig();
if (cfg.production) throw new Error('Dummy data is for development only.');
const s = buildServices(cfg);
if ((s.db.prepare('SELECT count(*) n FROM listings').get() as { n: number }).n > 0) {
  console.log('Listings exist already. Delete the data folder to start again.');
  process.exit(0);
}

let x = 20261222;
const rnd = () => ((x = (x * 1664525 + 1013904223) >>> 0) / 2 ** 32);
const int = (a: number, b: number) => a + Math.floor(rnd() * (b - a + 1));
const some = <T>(from: T[], n: number) => [...from].sort(() => rnd() - 0.5).slice(0, n);

// Invented item names, in the style of each game.
const pool = {
  xsuits: ['Ember Monarch 4★', 'Tidecaller 3★', 'Ashen Regent 6★', 'Sunken King 2★', 'Storm Warden 5★'],
  guns: ['M416 Frostline Lv 7', 'AKM Red Dune Lv 5', 'UMP45 Paper Crane Lv 4', 'AWM Night Tram Lv 6', 'SCAR-L Copper Rain Lv 3', 'Kar98k Old Harbour Lv 4', 'M762 Saffron Lv 5', 'DP-28 Junkyard Lv 2'],
  outfits: ['Dust Courier', 'Rooftop Ronin', 'Glass Beekeeper', 'Monsoon Rider', 'Clay Sentinel', 'Paper Tiger', 'Night Porter', 'Brass Diver', 'Winter Scout'],
  vehicles: ['Dacia Mango Taxi', 'Buggy Rustbird', 'UAZ Night Milk', 'Coupe Blue Ticket'],
  evoGuns: ['AK47 Clay Dragon Lv 7', 'MP40 Tin Cobra Lv 6', 'M1014 Green Lantern Lv 5', 'SCAR Kite Lv 4', 'UMP Marigold Lv 7', 'M4A1 Stormglass Lv 3'],
  bundles: ['Criminal Teal', 'Harbour Thief', 'Neon Farmer', 'Bone Drummer', 'Old School Hip Hop', 'Paper Samurai', 'Cobalt Monk'],
  emotes: ['Chair Lean', 'Coin Flip', 'Slow Clap', 'Kite Dance', 'Tea Break', 'Flag Plant', 'Moon Step'],
  pets: ['Otter', 'Falcon', 'Panda', 'Robo Cat', 'Mongoose'],
};
const titles = {
  bgmi: ['Conqueror push ID with maxed M416', 'Old season outfits, clean login', 'X-Suit starter for ranked squads', 'Sniper loadout with AWM Lv 6', 'Budget Crown ID, full email access', 'Collector ID with five X-Suits', 'Ace ID for daily scrims', 'Classic Season 3 outfits', 'Low price, high level, few skins', 'Vehicle skin collection', 'TDM ready with M762 Lv 5', 'Duo partner ID, Ace Master'],
  freefire: ['Evo MP40 and rare bundles', 'Heroic ID with old Elite Passes', 'Grandmaster push, two maxed evos', 'Emote collector, 40 plus emotes', 'Budget Diamond rank ID', 'Season 2 bundle, untouched login', 'Shotgun main with M1014 Lv 5', 'Prime 8 collector ID', 'First ID for new players', 'Clash Squad Master ID', 'Pets and bundles, clean history', 'All-round ID, pets and bundles'],
};

let n = 0;
for (let i = 0; i < 12; i++) {
  for (const g of GAMES) {
    const seed = n++;
    const tier = [0, 1, 1, 2, 0, 3, 2, 1, 0, 2, 1, 2][i]!;
    const price = [int(4, 9) * 100 + 99, int(12, 48) * 100 + 99, int(55, 140) * 100 + 99, int(180, 420) * 100 + 99][tier]!;
    const rank = g.ranks[Math.min(g.ranks.length - 1, 3 + tier * 2 + int(0, 1))]!;
    const level = int(32 + tier * 10, 48 + tier * 11);
    const title = titles[g.id as 'bgmi' | 'freefire'][i]!;
    const attrs = g.id === 'bgmi'
      ? { mythics: tier * int(6, 30), xsuits: some(pool.xsuits, Math.min(5, tier + (i === 5 ? 2 : 0))), guns: some(pool.guns, 1 + tier * 2), outfits: some(pool.outfits, 3 + tier * 2), vehicles: some(pool.vehicles, tier), royalPasses: tier * 5 + int(0, 4), uc: int(0, 40) * 15, accountYear: String(int(2020, 2024)) }
      : { evoCount: 1 + tier * 2, evoGuns: some(pool.evoGuns, 1 + tier), bundles: some(pool.bundles, 2 + tier), emotes: some(pool.emotes, 2 + tier), elitePasses: tier * 6 + int(0, 5), prime: Math.min(8, 1 + tier * 2), diamonds: int(0, 90) * 10, pets: some(pool.pets, 1 + tier), accountYear: String(int(2018, 2024)) };
    const items = Object.values(attrs).flatMap((v) => (Array.isArray(v) ? v : []));
    const { default: sharp } = await import('sharp');
    const images = await Promise.all(Array.from({ length: 2 + (seed % 3) }, async (_, view) => storeImage(cfg.dataDir, await sharp(Buffer.from(artSvg({ seed, title, level, rank, items, view }))).png().toBuffer())));
    const a = () => (rnd() > 0.35 ? 'yes' : rnd() > 0.5 ? 'unknown' : 'no') as 'yes' | 'no' | 'unknown';
    s.listings.save(listingInput.parse({
      game: g.id, title, price, mrp: rnd() > 0.6 ? Math.round((price * 1.25) / 100) * 100 + 99 : null, status: i === 8 ? 'sold' : 'live', level, rank,
      description: 'Dummy listing for testing. All items and numbers here are made up.', loginTypes: some(g.id === 'bgmi' ? ['X (Twitter)', 'Google', 'Facebook', 'Play Games'] : ['Google', 'Facebook', 'VK'], int(1, 2)),
      attrs, ownership: { emailIncluded: a(), singleLogin: a(), firstOwner: a(), noBans: 'yes' }, images, featured: tier >= 2 && i !== 8, checked: rnd() > 0.25,
    }), undefined, Date.now() - (24 - seed) * 5 * 3_600_000);
  }
}
const pay = s.settings.get('payments');
s.settings.set('payments', { ...pay, upi: { ...pay.upi, payeeName: 'Loadout Test', vpa: 'test@example' } });
console.log(`Added ${n} listings.`);
s.db.close();
