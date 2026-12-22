import { createHash } from 'node:crypto';
import { z } from 'zod';

/**
 * Server-driven screens. A screen is a tree of simple blocks. The server fills in the data, so the app only draws.
 * `native` puts one of the app's own parts (gallery, buy bar...) inside a server layout.
 * Any app that does not know a block skips it. If a screen is off, broken or missing, the app shows its native version.
 */
const color = z.enum(['bg', 'surface', 'raised', 'line', 'text', 'muted', 'accent', 'onAccent', 'checked', 'pending', 'danger']);
const path = z.string().regex(/^[a-zA-Z][\w.]{0,80}$/);
const str = z.string().max(1000);

export const action = z.discriminatedUnion('type', [
  z.object({ type: z.literal('browse'), game: str.optional(), minPrice: z.number().int().optional(), maxPrice: z.number().int().optional(), sort: z.enum(['newest', 'price_asc', 'price_desc', 'level_desc']).optional() }),
  z.object({ type: z.literal('listing'), id: z.union([z.number().int(), str]) }),
  z.object({ type: z.literal('event'), id: z.union([z.number().int(), str]) }),
  z.object({ type: z.literal('events') }),
  z.object({ type: z.literal('page'), page: z.string().regex(/^[a-z][a-z0-9-]{0,29}$/) }),
  z.object({ type: z.literal('url'), url: z.string().regex(/^https:\/\/\S+$/, 'Must start with https://').max(500) }),
]);

const base = { when: path.optional(), unless: path.optional() };
const box = { pad: z.number().int().min(0).max(48).optional(), gap: z.number().int().min(0).max(48).optional(), bg: color.optional(), border: z.boolean().optional(), weight: z.number().min(0).max(10).optional(), action: action.optional() };

export type Node = { type: string; when?: string; unless?: string; children?: Node[]; [k: string]: unknown };
export const node: z.ZodType<Node> = z.lazy(() => z.discriminatedUnion('type', [
  z.object({ ...base, ...box, type: z.literal('column'), align: z.enum(['start', 'center', 'end']).optional(), children: z.array(node).max(60) }),
  z.object({ ...base, ...box, type: z.literal('row'), scroll: z.boolean().optional(), wrap: z.boolean().optional(), align: z.enum(['start', 'center', 'end', 'between']).optional(), children: z.array(node).max(60) }),
  z.object({ ...base, type: z.literal('text'), text: str, style: z.enum(['hero', 'title', 'price', 'stat', 'strong', 'body', 'small', 'label']).optional(), color: color.optional(), align: z.enum(['start', 'center', 'end']).optional(), lines: z.number().int().min(1).max(20).optional(), weight: z.number().min(0).max(10).optional() }),
  z.object({ ...base, type: z.literal('image'), url: str, ratio: z.number().min(0.3).max(4).optional(), fit: z.boolean().optional(), label: str.optional() }),
  z.object({ ...base, type: z.literal('button'), text: str, look: z.enum(['main', 'plain', 'quiet']).optional(), action }),
  z.object({ ...base, type: z.literal('mark'), text: str, icon: z.enum(['check', 'close', 'clock', 'alert', 'help', 'lock', 'medal', 'star']).optional(), color: color.optional() }),
  z.object({ ...base, type: z.literal('chip'), text: str, action: action.optional() }),
  z.object({ ...base, type: z.literal('meter'), value: z.union([z.number(), str]), max: z.union([z.number(), str]), color: color.optional() }),
  z.object({ ...base, type: z.literal('divider') }),
  z.object({ ...base, type: z.literal('space'), size: z.number().int().min(1).max(96) }),
  z.object({ ...base, type: z.literal('native'), name: z.enum(['gallery', 'stats', 'ownership', 'groups', 'facts', 'awards', 'risk', 'similar', 'buy_bar']) }),
  /** Repeats its children for each entry of a list. Inside, use {{item}} or {{item.name}}. */
  z.object({ ...base, type: z.literal('each'), items: path, limit: z.number().int().min(1).max(50).optional(), children: z.array(node).max(20) }),
])) as z.ZodType<Node>;

function size(n: Node, depth = 1): number {
  if (depth > 12) throw new Error('A screen can be 12 levels deep at most');
  return 1 + (n.children ?? []).reduce((s, c) => s + size(c, depth + 1), 0);
}
export const screen = z.object({
  title: z.string().max(40).default(''),
  enabled: z.boolean().default(false),
  /** Percent of phones that get this version. The rest see the native screen. Pages with no native version ignore it. */
  share: z.number().int().min(0).max(100).default(100),
  root: node,
}).superRefine((s, ctx) => {
  try { if (size(s.root) > 300) ctx.addIssue({ code: 'custom', message: 'A screen can have 300 blocks at most' }); } catch (e) { ctx.addIssue({ code: 'custom', message: (e as Error).message }); }
});
export type Screen = z.infer<typeof screen>;
export const screens = z.record(z.string().regex(/^[a-z][a-z0-9-]{0,29}$/), screen);

const read = (data: unknown, p: string): unknown => p.split('.').reduce<unknown>((o, k) => (o !== null && typeof o === 'object' && Object.hasOwn(o, k) ? (o as Record<string, unknown>)[k] : undefined), data);
const truthy = (v: unknown) => (Array.isArray(v) ? v.length > 0 : !!v);
const say = (v: unknown) => (v === undefined || v === null ? '' : Array.isArray(v) ? v.join(', ') : typeof v === 'object' ? '' : typeof v === 'number' ? v.toLocaleString('en-IN') : String(v));

/** Fills {{path}} and drops what `when` and `unless` rule out. The result holds no templates. */
export function fill(root: Node, data: Record<string, unknown>): Node | null {
  let count = 0;
  const value = (v: unknown, scope: unknown): unknown => {
    if (typeof v === 'string') {
      const only = /^\{\{([\w.]+)\}\}$/.exec(v);
      if (only) { const got = read(scope, only[1]!); return typeof got === 'number' ? got : say(got); }
      return v.replace(/\{\{([\w.]+)\}\}/g, (_, p: string) => say(read(scope, p)));
    }
    if (v && typeof v === 'object' && !Array.isArray(v)) return Object.fromEntries(Object.entries(v).map(([k, x]) => [k, value(x, scope)]));
    return v;
  };
  const walk = (n: Node, scope: Record<string, unknown>): Node[] => {
    if (++count > 2000) return [];
    if (n.when && !truthy(read(scope, n.when))) return [];
    if (n.unless && truthy(read(scope, n.unless))) return [];
    const kids = (s: Record<string, unknown>) => (n.children ?? []).flatMap((c) => walk(c, s));
    if (n.type === 'each') {
      const list = read(scope, n.items as string);
      return Array.isArray(list) ? list.slice(0, (n.limit as number | undefined) ?? 50).flatMap((item) => kids({ ...scope, item })) : [];
    }
    const { when: _w, unless: _u, children, ...rest } = n;
    const out = Object.fromEntries(Object.entries(rest).map(([k, v]) => [k, value(v, scope)])) as Node;
    // Text always leaves as text, even when it is only a number.
    if (typeof out.text === 'number') out.text = say(out.text);
    // Money and ids inside actions must be numbers.
    const a = out.action as { id?: unknown } | undefined;
    if (a?.id !== undefined) a.id = Number(a.id);
    const url = (a as { url?: string } | undefined)?.url;
    if (url !== undefined && !/^https:\/\/[a-z0-9]/i.test(url)) delete out.action;
    for (const k of ['value', 'max']) if (typeof out[k] === 'string') out[k] = Number(String(out[k]).replaceAll(',', '')) || 0;
    if (children) out.children = kids(scope);
    return [out];
  };
  return walk(root, data)[0] ?? null;
}

export const inShare = (install: string, id: string, share: number) => createHash('sha256').update(`${id}:${install}`).digest().readUInt32BE(0) % 100 < share;

const T = (text: string, style: string, color?: string, more: object = {}): Node => ({ type: 'text', text, style, ...(color ? { color } : {}), ...more });
const panel = (children: Node[], more: object = {}): Node => ({ type: 'column', bg: 'surface', border: true, pad: 16, gap: 10, children, ...more });

export const DEFAULT_SCREENS: Record<string, Screen> = {
  /** Same job as the native profile page, laid out by the server. */
  listing: {
    title: '', enabled: false, share: 50,
    root: { type: 'column', gap: 16, children: [
      { type: 'native', name: 'gallery' },
      { type: 'column', pad: 16, gap: 16, children: [
        { type: 'column', gap: 6, children: [T('{{listing.code}}  {{listing.gameName}}', 'label', 'muted'), T('{{listing.title}}', 'hero')] },
        { type: 'row', gap: 12, align: 'between', children: [
          { type: 'column', gap: 2, children: [T('{{listing.priceLabel}}', 'label', 'muted'), T('{{listing.priceText}}', 'title', 'accent')] },
          { type: 'mark', text: 'Checked by us', icon: 'check', color: 'checked', when: 'listing.checkedAt' },
        ] },
        panel([{ type: 'native', name: 'stats' }]),
        { type: 'native', name: 'awards' },
        { type: 'native', name: 'groups' },
        { type: 'native', name: 'facts' },
        { type: 'native', name: 'ownership', when: 'listing.forSale' },
        { type: 'native', name: 'risk', when: 'listing.forSale' },
      ] },
      { type: 'native', name: 'similar' },
      { type: 'native', name: 'buy_bar' },
    ] },
  },
  about: {
    title: 'About the scores', enabled: true, share: 100,
    root: { type: 'column', pad: 16, gap: 16, children: [
      T('What is a profile worth?', 'hero'),
      T('Worth is our own estimate, based on level, rank, awards and rare items. It is for fun and comparison. Only profiles with a Buy button are for sale.', 'body', 'muted'),
      panel([
        { type: 'each', items: 'games', children: [{ type: 'row', align: 'between', gap: 12, children: [T('{{item.name}}', 'strong', undefined, { weight: 1 }), T('{{item.count}} profiles', 'small', 'muted')] }] },
      ]),
      { type: 'button', text: 'See the top profiles', look: 'main', action: { type: 'browse', sort: 'price_desc' } },
    ] },
  },
};
