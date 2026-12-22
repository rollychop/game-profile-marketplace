import { z } from 'zod';
import type { DB } from './db.js';
import { names } from './catalog.js';
import { MAX_ID, money } from './limits.js';
import { DEFAULT_SCREENS, action, screens, tree } from './screens.js';
import { PRESETS, theme } from './theme.js';

/** Home banners and shortcuts are not filled with data, so an id here must be a real number. */
const link = action.refine((a) => !('id' in a) || (typeof a.id === 'number' && a.id > 0 && a.id <= MAX_ID), { path: ['id'], message: 'Use a number' });

const query = z.object({
  game: z.string().optional(),
  minPrice: money.optional(),
  maxPrice: money.optional(),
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
  /** Numbered, for "most valuable" and similar tables. */
  z.object({ ...base, type: z.literal('ranking'), title: z.string().max(60), query }),
  z.object({ ...base, type: z.literal('events'), title: z.string().max(60), limit: z.number().int().min(1).max(10).default(5) }),
  /** Free layout made of the same blocks as server-driven screens. */
  z.object({ ...base, type: z.literal('blocks'), root: tree }),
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
  theme,
  screens,
  general: z.object({
    appName: z.string().trim().min(1).max(24),
    /** Bottom bar, in order. Home always comes first. */
    tabs: z.array(z.enum(['home', 'browse', 'events', 'saved', 'orders'])).min(2).max(5).refine((t) => t[0] === 'home' && t.includes('browse') && new Set(t).size === t.length, 'Start with home, keep browse, and use each tab once'),
    supportUrl: z.url({ protocol: /^https$/ }).or(z.literal('')),
    handoverHours: z.number().int().min(1).max(168),
    minAppVersion: z.number().int().min(1).max(MAX_ID),
    adsEnabled: z.boolean(),
    loginTypes: names(30).refine((a) => a.length > 0, 'Add at least one'),
  }),
};
export type SettingKey = keyof typeof schemas;
export type Setting<K extends SettingKey> = z.infer<(typeof schemas)[K]>;

const DEFAULTS: { [K in SettingKey]: Setting<K> } = {
  home: [
    { id: 'hero', type: 'hero', enabled: true, title: 'What is your profile worth?', body: 'Compare levels, ranks, awards and rare items.', cta: 'See the top profiles', image: '', link: { type: 'browse', sort: 'price_desc' } },
    { id: 'games', type: 'game_switch', enabled: true },
    { id: 'top', type: 'ranking', enabled: true, title: 'Most valuable', query: { sort: 'price_desc', limit: 5 } },
    { id: 'events', type: 'events', enabled: true, title: 'Tournaments', limit: 5 },
    { id: 'picks', type: 'listing_rail', enabled: true, title: 'Top picks', query: { featured: true, sort: 'newest', limit: 8 } },
    { id: 'how', type: 'blocks', enabled: true, root: { type: 'column', bg: 'surface', border: true, pad: 16, gap: 8, action: { type: 'page', page: 'about' }, children: [
      { type: 'mark', text: 'For fun', icon: 'star', color: 'accent' }, { type: 'text', text: 'How we work out what a profile is worth', style: 'strong' }] } },
    { id: 'ad1', type: 'ad_slot', enabled: true, placement: 'home_mid' },
    { id: 'new', type: 'listing_list', enabled: true, title: 'Just added', query: { sort: 'newest', limit: 10 } },
  ],
  payments: {
    experiment: 'checkout-1',
    providers: { fake: { enabled: true, weight: 50 }, upi_manual: { enabled: true, weight: 50 } },
    upi: { payeeName: '', vpa: '', reviewHours: 2 },
  },
  notifications: Object.fromEntries(
    ['otp', 'payment_submitted', 'payment_rejected', 'order_paid', 'order_ready', 'order_completed', 'order_cancelled', 'refund_due', 'refunded', 'dispute_opened', 'event_joined', 'event_changed', 'broadcast'].map(
      (t) => [t, { push: t !== 'otp', email: !['payment_submitted', 'event_joined', 'event_changed', 'broadcast'].includes(t), sms: t === 'otp', whatsapp: ['order_paid', 'order_ready'].includes(t) }],
    ),
  ),
  theme: PRESETS.Night!,
  screens: DEFAULT_SCREENS,
  general: { appName: 'Game Profiles', tabs: ['home', 'browse', 'events', 'saved', 'orders'], supportUrl: '', handoverHours: 12, minAppVersion: 1, adsEnabled: false, loginTypes: ['Email', 'Phone', 'Social account', 'Console account', 'Game ID'] },
};

export class Settings {
  constructor(private db: DB) {}
  get<K extends SettingKey>(key: K): Setting<K> {
    const row = this.db.prepare('SELECT value FROM settings WHERE key = ?').get(key) as { value: string } | undefined;
    if (!row) return DEFAULTS[key];
    const saved = JSON.parse(row.value) as Setting<K>;
    // Settings saved before a new option existed get its default.
    return key === 'general' || key === 'notifications' ? { ...DEFAULTS[key], ...saved } : saved;
  }
  set<K extends SettingKey>(key: K, value: unknown): Setting<K> {
    const parsed = schemas[key].parse(value) as Setting<K>;
    this.db.prepare('INSERT INTO settings VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value').run(key, JSON.stringify(parsed));
    return parsed;
  }
}
