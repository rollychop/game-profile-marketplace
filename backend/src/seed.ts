import { buildServices } from './app.js';
import { artwork } from './art.js';
import { eventInput } from './events.js';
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

// Two made-up games: one that allows sales and one that does not.
const GAMES = [
  { id: 'squad', name: 'Sample Squad', prefix: 'SQ', mode: 'sale', permission: 'Made-up game for testing. We own it and allow sales.',
    ranks: ['Copper', 'Iron', 'Steel', 'Jade', 'Topaz', 'Opal', 'Comet', 'Nova', 'Zenith'],
    fields: [
      { key: 'rareItems', label: 'Rare', kind: 'number', place: 'stat', filter: true }, { key: 'suits', label: 'Suits', kind: 'list', place: 'chip' }, { key: 'skins', label: 'Gear skins', kind: 'list', place: 'chip' },
      { key: 'awards', label: 'Awards', kind: 'list', place: 'award' }, { key: 'vehicles', label: 'Vehicles', kind: 'list' }, { key: 'coins', label: 'Coins', kind: 'number' },
      { key: 'style', label: 'Play style', kind: 'choice', options: ['Scout', 'Support', 'Rusher'], filter: true }, { key: 'renamed', label: 'Has a rename card', kind: 'yesno', filter: true }, { key: 'since', label: 'Playing since', kind: 'text' },
    ] },
  { id: 'island', name: 'Sample Island', prefix: 'IS', mode: 'showcase', permission: '',
    ranks: ['Drift', 'Shore', 'Reef', 'Tide', 'Lagoon', 'Storm', 'Summit', 'Beacon'],
    fields: [
      { key: 'wins', label: 'Wins', kind: 'number', place: 'stat', filter: true }, { key: 'bundles', label: 'Bundles', kind: 'list', place: 'chip' }, { key: 'pets', label: 'Pets', kind: 'list', place: 'chip' },
      { key: 'awards', label: 'Awards', kind: 'list', place: 'award' }, { key: 'dances', label: 'Dances', kind: 'list' }, { key: 'region', label: 'Region', kind: 'choice', options: ['North', 'South', 'East', 'West'], filter: true }, { key: 'since', label: 'Playing since', kind: 'text' },
    ] },
];
for (const g of GAMES) s.games.save(g, true);

const pool = {
  suits: ['Ember Monarch', 'Tidecaller', 'Ashen Regent', 'Sunken King', 'Storm Warden'],
  skins: ['Frostline', 'Red Dune', 'Paper Crane', 'Night Tram', 'Copper Rain', 'Old Harbour', 'Saffron', 'Junkyard'],
  vehicles: ['Mango Taxi', 'Rustbird', 'Night Milk Van', 'Blue Ticket Bus'],
  bundles: ['Dust Courier', 'Harbour Thief', 'Neon Farmer', 'Bone Drummer', 'Paper Tiger', 'Cobalt Monk', 'Brass Diver'],
  dances: ['Chair Lean', 'Coin Flip', 'Slow Clap', 'Kite Dance', 'Tea Break', 'Moon Step'],
  pets: ['Otter', 'Falcon', 'Panda', 'Tin Cat', 'Mongoose'],
  awards: ['Season 3 finalist', 'Top 100 in July', '50 win streak', 'Team captain', 'Founder badge', 'City cup winner'],
};
const titles: Record<string, string[]> = {
  squad: ['Fresh start, ready to rank', 'Early seasons, clean login', 'First suit for ranked squads', 'Long range specialist', 'Low budget, full email access', 'Collector with five suits', 'Daily scrim profile', 'Season 3 originals', 'High level, few skins', 'Every vehicle skin', 'Close range specialist', 'Duo partner, top rank'],
  island: ['Rare bundles and tall wins', 'Storm rank veteran', 'Beacon push, two maxed bundles', 'Dance collector', 'Quiet starter island', 'Season 2 bundle, untouched', 'Island regular, top rank', 'The big collector', 'First steps', 'Team captain profile', 'Pets and bundles', 'A bit of everything'],
};

let n = 0;
for (let i = 0; i < 12; i++) {
  for (const g of GAMES) {
    const seed = n++;
    const tier = [0, 1, 1, 2, 0, 3, 2, 1, 0, 2, 1, 2][i]!;
    const price = [int(4, 9) * 100 + 99, int(12, 48) * 100 + 99, int(55, 140) * 100 + 99, int(180, 420) * 100 + 99][tier]!;
    const rank = g.ranks[Math.min(g.ranks.length - 1, 3 + tier * 2 + int(0, 1))]!;
    const level = int(32 + tier * 10, 48 + tier * 11);
    const title = titles[g.id]![i]!;
    const common = { awards: some(pool.awards, tier), since: String(int(2019, 2025)) };
    const attrs = g.id === 'squad'
      ? { ...common, rareItems: tier * int(6, 30), suits: some(pool.suits, Math.min(5, tier + (i === 5 ? 2 : 0))), skins: some(pool.skins, 1 + tier * 2), vehicles: some(pool.vehicles, tier), coins: int(0, 40) * 15, style: some(['Scout', 'Support', 'Rusher'], 1)[0]!, renamed: rnd() > 0.5 }
      : { ...common, wins: int(20, 90) * (tier + 1), bundles: some(pool.bundles, 2 + tier), dances: some(pool.dances, 2 + tier), pets: some(pool.pets, 1 + tier), region: some(['North', 'South', 'East', 'West'], 1)[0]! };
    const images = await Promise.all(Array.from({ length: 2 + (seed % 2) }, async (_, view) => storeImage(cfg.dataDir, await artwork({ seed, level, tier: (g.ranks.indexOf(rank) + 1) / g.ranks.length, view }))));
    const a = () => (rnd() > 0.35 ? 'yes' : rnd() > 0.5 ? 'unknown' : 'no') as 'yes' | 'no' | 'unknown';
    s.listings.save(listingInput.parse({
      game: g.id, title, price, mrp: rnd() > 0.6 ? Math.round((price * 1.25) / 100) * 100 + 99 : null, status: i === 8 && g.mode === 'sale' ? 'sold' : 'live', level, rank,
      description: 'Dummy profile for testing. All items and numbers here are made up.', loginTypes: g.mode === 'sale' ? some(['Email', 'Phone', 'Social account', 'Game ID'], int(1, 2)) : [],
      attrs, ownership: { emailIncluded: a(), singleLogin: a(), firstOwner: a(), noBans: 'yes' }, images, featured: tier >= 2 && i !== 8, checked: rnd() > 0.25,
    }), undefined, Date.now() - (24 - seed) * 5 * 3_600_000);
  }
}
// Counted from 8 in the evening, India time.
const hour = 3_600_000, at = Math.floor(Date.now() / (24 * hour)) * 24 * hour + 14.5 * hour;
for (const e of [
  { title: 'Friday night squads', game: 'squad', startsAt: at + 48 * hour, slots: 64, format: 'Squads of 4', prize: 'Winner badge', status: 'open' },
  { title: 'Island sprint', game: 'island', startsAt: at + 96 * hour, slots: 32, format: 'Solo', prize: 'Winner badge', status: 'open' },
  { title: 'Lagoon cup', game: 'island', startsAt: at - 48 * hour, slots: 32, format: 'Duos', prize: 'Winner badge', status: 'done', results: [{ player: 'Kite', score: '42' }, { player: 'Marigold', score: '39' }, { player: 'Otter', score: '31' }] },
]) s.events.save(eventInput.parse({ rules: 'Free to enter. Be ready 15 minutes before the start. One entry per person.', ...e }));
const pay = s.settings.get('payments');
s.settings.set('payments', { ...pay, play: { ...pay.play, prices: s.listings.salePrices() }, upi: { ...pay.upi, payeeName: 'Test Payee', vpa: 'test@example' } });
console.log(`Added ${n} listings.`);
s.db.close();
