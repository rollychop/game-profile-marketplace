import { z } from 'zod';
import type { DB } from './db.js';

const link = z.discriminatedUnion('type', [
  z.object({
    type: z.literal('browse'),
    game: z.string().optional(),
    minPrice: z.number().int().optional(),
    maxPrice: z.number().int().optional(),
    sort: z.string().optional(),
  }),
  z.object({ type: z.literal('listing'), id: z.number().int() }),
  z.object({ type: z.literal('url'), url: z.url({ protocol: /^https$/ }) }),
]);

const query = z.object({
  game: z.string().optional(),
  minPrice: z.number().int().optional(),
  maxPrice: z.number().int().optional(),
  sort: z.enum(['newest', 'price_asc', 'price_desc', 'level_desc']).default('newest'),
  featured: z.boolean().optional(),
  limit: z.number().int().min(1).max(20).default(8),
});

const base = { id: z.string().min(1).max(40), enabled: z.boolean().default(true) };
export const homeSection = z.discriminatedUnion('type', [
  z.object({ ...base, type: z.literal('hero'), title: z.string().max(60), body: z.string().max(140), cta: z.string().max(24), image: z.string().default(''), link }),
  z.object({ ...base, type: z.literal('game_switch') }),
  z.object({ ...base, type: z.literal('budget_chips'), title: z.string().max(60), chips: z.array(z.object({ label: z.string().max(24), link })).max(10) }),
  z.object({ ...base, type: z.literal('listing_rail'), title: z.string().max(60), query }),
  z.object({ ...base, type: z.literal('listing_list'), title: z.string().max(60), query }),
  z.object({ ...base, type: z.literal('notice'), title: z.string().max(60), body: z.string().max(240), tone: z.enum(['info', 'warning']).default('info') }),
  z.object({ ...base, type: z.literal('ad_slot'), placement: z.string().max(40) }),
]);
export type HomeSection = z.infer<typeof homeSection>;

const channels = z.object({ push: z.boolean(), email: z.boolean(), sms: z.boolean(), whatsapp: z.boolean() });

export const schemas = {
  home: z.array(homeSection).max(30).refine((s) => new Set(s.map((x) => x.id)).size === s.length, 'Section ids must be unique'),
  payments: z.object({
    experiment: z.string().min(1).max(40),
    providers: z.record(z.string(), z.object({ enabled: z.boolean(), weight: z.number().int().min(0).max(100) })),
    upi: z.object({ payeeName: z.string().max(60), vpa: z.string().regex(/^[\w.\-]{2,}@[A-Za-z][\w.\-]+$/, 'Not a UPI ID').or(z.literal('')), reviewHours: z.number().int().min(1).max(72) }),
  }),
  notifications: z.record(z.string(), channels),
  general: z.object({
    supportUrl: z.url({ protocol: /^https$/ }).or(z.literal('')),
    handoverHours: z.number().int().min(1).max(168),
    minAppVersion: z.number().int().min(1),
    adsEnabled: z.boolean(),
    loginTypes: z.array(z.string().min(1).max(30)).min(1),
  }),
};
export type SettingKey = keyof typeof schemas;
export type Setting<K extends SettingKey> = z.infer<(typeof schemas)[K]>;

const DEFAULTS: { [K in SettingKey]: Setting<K> } = {
  home: [
    { id: 'hero', type: 'hero', enabled: true, title: 'Every ID, inspected', body: 'Level, rank, skins and login type checked before it goes live.', cta: 'See new IDs', image: '', link: { type: 'browse', sort: 'newest' } },
    { id: 'games', type: 'game_switch', enabled: true },
    { id: 'budget', type: 'budget_chips', enabled: true, title: 'Shop by budget', chips: [
      { label: 'Under ₹1,000', link: { type: 'browse', maxPrice: 1000 } },
      { label: '₹1,000 to 5,000', link: { type: 'browse', minPrice: 1000, maxPrice: 5000 } },
      { label: '₹5,000 to 15,000', link: { type: 'browse', minPrice: 5000, maxPrice: 15000 } },
      { label: '₹15,000 and up', link: { type: 'browse', minPrice: 15000 } },
    ] },
    { id: 'picks', type: 'listing_rail', enabled: true, title: 'Top picks', query: { featured: true, sort: 'newest', limit: 8 } },
    { id: 'ad1', type: 'ad_slot', enabled: true, placement: 'home_mid' },
    { id: 'new', type: 'listing_list', enabled: true, title: 'Just added', query: { sort: 'newest', limit: 10 } },
    { id: 'risk', type: 'notice', enabled: true, title: 'Know before you buy', body: 'Game publishers do not allow account sales. An account can be banned or recovered after purchase.', tone: 'warning' },
  ],
  payments: {
    experiment: 'checkout-1',
    providers: { fake: { enabled: true, weight: 50 }, upi_manual: { enabled: true, weight: 50 } },
    upi: { payeeName: '', vpa: '', reviewHours: 2 },
  },
  notifications: Object.fromEntries(
    ['otp', 'payment_submitted', 'payment_rejected', 'order_paid', 'order_ready', 'order_completed', 'order_cancelled', 'refund_due', 'refunded', 'dispute_opened', 'broadcast'].map(
      (t) => [t, { push: t !== 'otp', email: !['payment_submitted', 'broadcast'].includes(t), sms: t === 'otp', whatsapp: ['order_paid', 'order_ready'].includes(t) }],
    ),
  ),
  general: { supportUrl: '', handoverHours: 12, minAppVersion: 1, adsEnabled: false, loginTypes: ['Google', 'Facebook', 'X (Twitter)', 'Play Games', 'Apple', 'VK', 'Phone', 'Email'] },
};

export class Settings {
  constructor(private db: DB) {}
  get<K extends SettingKey>(key: K): Setting<K> {
    const row = this.db.prepare('SELECT value FROM settings WHERE key = ?').get(key) as { value: string } | undefined;
    return row ? (JSON.parse(row.value) as Setting<K>) : DEFAULTS[key];
  }
  set<K extends SettingKey>(key: K, value: unknown): Setting<K> {
    const parsed = schemas[key].parse(value) as Setting<K>;
    this.db.prepare('INSERT INTO settings VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value').run(key, JSON.stringify(parsed));
    return parsed;
  }
}
