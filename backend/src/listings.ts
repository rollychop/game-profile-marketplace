import { z } from 'zod';
import { type Field, type Game, type Games, OWNERSHIP } from './catalog.js';
import type { DB } from './db.js';
import { ApiError, notFound } from './errors.js';
import { money } from './limits.js';

const answer = z.enum(['yes', 'no', 'unknown']).default('unknown');
export const image = z.object({ id: z.string().regex(/^[a-f0-9]{32}$/), w: z.number().int().positive(), h: z.number().int().positive() });
export const listingInput = z.object({
  game: z.string().max(20),
  title: z.string().trim().min(3).max(90),
  description: z.string().trim().max(2000).default(''),
  price: money.min(1),
  mrp: money.min(1).nullable().default(null),
  status: z.enum(['draft', 'live', 'sold', 'archived']),
  level: z.number().int().min(0).max(1000),
  rank: z.string().max(40).default(''),
  loginTypes: z.array(z.string().max(30)).max(8),
  attrs: z.record(z.string(), z.union([z.boolean(), z.number().int().min(0), z.string().max(80), z.array(z.string().trim().min(1).max(60)).max(80)])),
  ownership: z.object({ emailIncluded: answer, singleLogin: answer, firstOwner: answer, noBans: answer }),
  images: z.array(image).max(12),
  featured: z.boolean().default(false),
  checked: z.boolean().default(false),
});
export type ListingInput = z.infer<typeof listingInput>;

const csv = z.string().max(1000).transform((s) => s.split(',').map((x) => x.trim()).filter(Boolean));
export const listingQuery = z.object({
  game: z.string().max(20).optional(),
  minPrice: z.coerce.number().int().min(0).optional(),
  maxPrice: z.coerce.number().int().min(0).optional(),
  minLevel: z.coerce.number().int().min(0).optional(),
  rank: csv.optional(),
  login: csv.optional(),
  q: z.string().trim().max(60).optional(),
  ids: csv.optional(),
  /** Game fields, sent as f=key:value,key:value. */
  f: z.string().max(1000).transform((s) => Object.fromEntries(s.split(',').map((p) => p.split(/:(.*)/s).slice(0, 2)).filter((p) => p.length === 2)) as Record<string, string>).optional(),
  featured: z.enum(['true', 'false']).transform((v) => v === 'true').optional(),
  hideSold: z.enum(['true', 'false']).default('false').transform((v) => v === 'true'),
  sort: z.enum(['newest', 'price_asc', 'price_desc', 'level_desc']).default('newest'),
  limit: z.coerce.number().int().min(1).max(50).default(20),
  offset: z.coerce.number().int().min(0).max(10_000).default(0),
});
export type ListingQuery = z.output<typeof listingQuery>;

interface Row {
  id: number; code: string; game: string; title: string; description: string; price: number; mrp: number | null;
  status: string; level: number; rank: string; login_types: string; attrs: string; ownership: string; images: string;
  featured: number; checked_at: number | null; created_at: number; updated_at: number; held: number;
}
type Attrs = Record<string, unknown>;

/** A field can change kind after profiles were saved, so old values are checked every time and ignored if they no longer fit. */
function valid(f: Field, v: unknown): boolean {
  switch (f.kind) {
    case 'number': return typeof v === 'number';
    case 'list': return Array.isArray(v) && v.length > 0 && v.every((x) => typeof x === 'string');
    case 'choice': return typeof v === 'string' && f.options.includes(v);
    case 'yesno': return typeof v === 'boolean';
    case 'text': return typeof v === 'string' && v !== '';
  }
}
const shown = (f: Field, v: unknown) => (f.kind === 'number' ? (v as number).toLocaleString('en-IN') : f.kind === 'yesno' ? (v ? 'Yes' : 'No') : f.kind === 'list' ? String((v as string[]).length) : String(v));

const HELD = `EXISTS (SELECT 1 FROM orders o WHERE o.listing_id = listings.id AND o.holds = 1)`;
const SORT = { newest: 'created_at DESC', price_asc: 'price ASC', price_desc: 'price DESC', level_desc: 'level DESC' };

export class Listings {
  constructor(private db: DB, private games: Games, private mediaUrl: (id: string, size: 'thumb' | 'full') => string) {}

  card(r: Row, g: Game = this.games.get(r.game)) {
    const sale = g.mode === 'sale' && g.active;
    const attrs = JSON.parse(r.attrs) as Attrs;
    const img = (JSON.parse(r.images) as { id: string; w: number; h: number }[])[0];
    return {
      id: r.id, code: r.code, game: r.game, gameName: g.name, title: r.title, price: r.price, mrp: sale ? r.mrp : null, forSale: sale,
      status: r.status === 'sold' ? 'sold' : r.held ? 'reserved' : 'available',
      stats: [
        { label: 'LEVEL', value: String(r.level) },
        ...(g.ranks.length ? [{ label: 'RANK', value: r.rank || 'Unranked' }] : []),
        ...g.fields.filter((f) => f.place === 'stat').map((f) => ({ label: f.label.toUpperCase(), value: valid(f, attrs[f.key]) ? shown(f, attrs[f.key]) : f.kind === 'list' ? '0' : '–' })),
      ],
      chips: g.fields.filter((f) => f.place === 'chip' && valid(f, attrs[f.key])).map((f) => {
        const v = attrs[f.key] as string | string[];
        return typeof v === 'string' ? v : v.length === 1 ? v[0]! : `${v.length} ${f.label}`;
      }).slice(0, 3),
      awards: g.fields.filter((f) => f.place === 'award' && valid(f, attrs[f.key])).flatMap((f) => attrs[f.key] as string[]),
      loginTypes: JSON.parse(r.login_types) as string[],
      thumb: img ? this.mediaUrl(img.id, 'thumb') : null,
      image: img ? { url: this.mediaUrl(img.id, 'full'), w: img.w, h: img.h } : null,
      checkedAt: r.checked_at, createdAt: r.created_at,
    };
  }

  private where(q: Partial<ListingQuery>, forAdmin = false) {
    const c = [forAdmin ? '1=1' : 'game IN (SELECT id FROM games WHERE active = 1)', forAdmin ? '1=1' : q.hideSold ? "status = 'live'" : "status IN ('live','sold')"];
    const p: unknown[] = [];
    const add = (sql: string, ...v: unknown[]) => { c.push(sql); p.push(...v); };
    const marks = (a: unknown[]) => a.map(() => '?').join(',');
    if (q.game) add('game = ?', q.game);
    if (q.minPrice !== undefined) add('price >= ?', q.minPrice);
    if (q.maxPrice !== undefined) add('price <= ?', q.maxPrice);
    if (q.minLevel) add('level >= ?', q.minLevel);
    if (q.rank?.length) add(`rank IN (${marks(q.rank)})`, ...q.rank);
    if (q.login?.length) add(`EXISTS (SELECT 1 FROM json_each(login_types) WHERE value IN (${marks(q.login)}))`, ...q.login);
    if (q.ids) add(q.ids.length ? `id IN (${marks(q.ids)})` : '0', ...q.ids.map(Number));
    if (q.featured) add('featured = 1');
    if (q.game && q.f) {
      const fields = this.games.find(q.game)?.fields.filter((f) => f.filter) ?? [];
      for (const [k, v] of Object.entries(q.f)) {
        const f = fields.find((x) => x.key === k);
        // The key comes from our own list, never from the request. Values left from before a field changed kind never match.
        if (f?.kind === 'number' && /^\d{1,9}$/.test(v)) add(`json_type(attrs, '$.${f.key}') = 'integer' AND json_extract(attrs, '$.${f.key}') >= ?`, Number(v));
        else if (f?.kind === 'choice') add(`json_extract(attrs, '$.${f.key}') = ?`, v);
        else if (f?.kind === 'yesno') add(`json_type(attrs, '$.${f.key}') = ?`, v === 'true' ? 'true' : 'false');
      }
    }
    for (const word of (q.q ?? '').toLowerCase().split(/\s+/).filter(Boolean)) {
      const like = `%${word.replace(/[\\%_]/g, '\\$&')}%`;
      // The name is looked up now, so a renamed game is found by its new name.
      add(`(search LIKE ? ESCAPE '\\' OR game IN (SELECT id FROM games WHERE name LIKE ? ESCAPE '\\'))`, like, like);
    }
    return { sql: c.join(' AND '), params: p };
  }

  search(q: ListingQuery) {
    const w = this.where(q);
    const rows = this.db.prepare(`SELECT *, ${HELD} held FROM listings WHERE ${w.sql} ORDER BY status = 'sold', ${SORT[q.sort]}, id DESC LIMIT ? OFFSET ?`)
      .all(...w.params, q.limit, q.offset) as Row[];
    const { n } = this.db.prepare(`SELECT count(*) n FROM listings WHERE ${w.sql}`).get(...w.params) as { n: number };
    const next = q.offset + rows.length;
    return { items: rows.map((r) => this.card(r)), total: n, nextOffset: next < n ? next : null };
  }

  counts() {
    const rows = this.db.prepare("SELECT game, count(*) n FROM listings WHERE status = 'live' GROUP BY game").all() as { game: string; n: number }[];
    return this.games.active().map((g) => ({ id: g.id, name: g.name, mode: g.mode, count: rows.find((r) => r.game === g.id)?.n ?? 0 }));
  }

  private row(id: number): Row {
    const r = this.db.prepare(`SELECT *, ${HELD} held FROM listings WHERE id = ?`).get(id) as Row | undefined;
    if (!r) throw notFound('Listing');
    return r;
  }

  /** Every price on sale now, lowest first. */
  salePrices(): number[] {
    return (this.db.prepare("SELECT DISTINCT l.price FROM listings l JOIN games g ON g.id = l.game WHERE l.status = 'live' AND g.mode = 'sale' AND g.active = 1 ORDER BY l.price").all() as { price: number }[]).map((r) => r.price);
  }
  cardById(id: number) { return this.card(this.row(id)); }

  detail(id: number) {
    const r = this.row(id);
    const g = this.games.get(r.game);
    if (!g.active || (r.status !== 'live' && r.status !== 'sold')) throw notFound('Listing');
    const attrs = JSON.parse(r.attrs) as Attrs;
    const own = JSON.parse(r.ownership) as Record<string, string>;
    const similar = this.db.prepare(`SELECT *, ${HELD} held FROM listings WHERE status = 'live' AND game = ? AND id <> ? ORDER BY abs(price - ?) LIMIT 6`)
      .all(r.game, r.id, r.price) as Row[];
    return {
      ...this.card(r),
      description: r.description,
      images: (JSON.parse(r.images) as { id: string; w: number; h: number }[]).map((i) => ({ url: this.mediaUrl(i.id, 'full'), w: i.w, h: i.h })),
      facts: g.fields.filter((f) => f.kind !== 'list' && f.place !== 'stat' && valid(f, attrs[f.key])).map((f) => ({ label: f.label, value: shown(f, attrs[f.key]) })),
      groups: g.fields.filter((f) => f.kind === 'list' && f.place !== 'award' && valid(f, attrs[f.key]))
        .map((f) => ({ title: f.label, items: attrs[f.key] as string[] })),
      ownership: !(g.mode === 'sale') ? [] : OWNERSHIP.map((o) => ({ label: o.label, answer: own[o.key] ?? 'unknown' })),
      similar: similar.map((s) => this.card(s)),
    };
  }

  // Admin ------------------------------------------------------------------
  adminList(q: { game?: string; status?: string; q?: string }) {
    const w = this.where({ game: q.game, q: q.q }, true);
    const status = q.status ? ' AND status = ?' : '';
    const rows = this.db.prepare(`SELECT *, ${HELD} held FROM listings WHERE ${w.sql}${status} ORDER BY id DESC LIMIT 200`).all(...w.params, ...(q.status ? [q.status] : [])) as Row[];
    return rows.map((r) => ({ ...this.card(r), rawStatus: r.status, featured: !!r.featured }));
  }

  adminGet(id: number) {
    const r = this.row(id);
    const images = JSON.parse(r.images) as { id: string; w: number; h: number }[];
    return {
      id: r.id, code: r.code, game: r.game, title: r.title, description: r.description, price: r.price, mrp: r.mrp, status: r.status,
      level: r.level, rank: r.rank, loginTypes: JSON.parse(r.login_types), attrs: JSON.parse(r.attrs), ownership: JSON.parse(r.ownership),
      images: images.map((i) => ({ ...i, url: this.mediaUrl(i.id, 'thumb') })), featured: !!r.featured, checked: !!r.checked_at, held: !!r.held,
    };
  }

  save(input: ListingInput, id?: number, now = Date.now()): number {
    const g = this.games.get(input.game);
    const same = id ? this.row(id) : undefined;
    // A rank that was taken off the game's list may stay on a profile that has it already.
    if (input.rank && !g.ranks.includes(input.rank) && !(same?.game === input.game && same.rank === input.rank)) throw new ApiError(400, 'invalid', `${input.rank} is not a ${g.name} rank.`);
    if (input.mrp !== null && input.mrp <= input.price) throw new ApiError(400, 'invalid', 'The old price must be higher than the price.');
    if (input.status === 'live' && !input.images.length) throw new ApiError(400, 'invalid', 'Add artwork before going live.');
    for (const f of g.fields) {
      const v = input.attrs[f.key];
      const blank = v === undefined || v === '' || (Array.isArray(v) && !v.length);
      if (!blank && !valid(f, v)) throw new ApiError(400, 'invalid', `${f.label} has a value that does not fit.`);
    }
    const attrs = Object.fromEntries(g.fields.filter((f) => input.attrs[f.key] !== undefined).map((f) => [f.key, input.attrs[f.key]!]));
    return this.db.transaction(() => {
      const old = id ? this.row(id) : undefined;
      // Values of fields that were removed stay in the row, so putting a field back brings them back.
      const kept = old?.game === input.game ? Object.fromEntries(Object.entries(JSON.parse(old.attrs) as Attrs).filter(([k]) => !g.fields.some((f) => f.key === k))) : {};
      if (old?.held && (input.status !== old.status || input.game !== old.game)) {
        const done = !!this.db.prepare("SELECT 1 FROM orders WHERE listing_id = ? AND holds = 1 AND status = 'completed'").get(old.id);
        if (!done) throw new ApiError(409, 'held', 'A buyer is holding this listing. Finish or cancel that order first.');
        if (input.status !== 'archived' && input.status !== 'sold') throw new ApiError(409, 'held', 'This was sold. Refund the order if you want to sell it again.');
      }
      const code = old && old.game === input.game ? old.code : null;
      const v = {
        game: input.game, title: input.title, description: input.description, price: input.price, mrp: input.mrp, status: input.status,
        level: input.level, rank: input.rank, login_types: JSON.stringify(input.loginTypes), attrs: JSON.stringify({ ...kept, ...attrs }),
        ownership: JSON.stringify(input.ownership), images: JSON.stringify(input.images), featured: input.featured ? 1 : 0,
        checked_at: input.checked ? (old?.checked_at ?? now) : null, now,
      };
      let rowId = id;
      if (id) {
        this.db.prepare(`UPDATE listings SET game=@game,title=@title,description=@description,price=@price,mrp=@mrp,status=@status,level=@level,rank=@rank,
          login_types=@login_types,attrs=@attrs,ownership=@ownership,images=@images,featured=@featured,checked_at=@checked_at,updated_at=@now WHERE id=@id`).run({ ...v, id });
      } else {
        rowId = Number(this.db.prepare(`INSERT INTO listings (game,title,description,price,mrp,status,level,rank,login_types,attrs,ownership,images,featured,checked_at,created_at,updated_at)
          VALUES (@game,@title,@description,@price,@mrp,@status,@level,@rank,@login_types,@attrs,@ownership,@images,@featured,@checked_at,@now,@now)`).run(v).lastInsertRowid);
      }
      const finalCode = code ?? `${g.prefix}-${String(rowId).padStart(4, '0')}`;
      const search = [finalCode, input.title, input.rank, ...Object.values(attrs).flat().filter((v) => typeof v === 'string')].join(' ').toLowerCase();
      this.db.prepare('UPDATE listings SET code = ?, search = ? WHERE id = ?').run(finalCode, search, rowId);
      return rowId!;
    })();
  }
}
