import { z } from 'zod';
import type { DB } from './db.js';
import { ApiError, notFound } from './errors.js';

/**
 * Games and their profile fields live in the database and are edited in the CMS. Cards, detail pages, filters and the
 * CMS form are all built from the fields, so adding a game or a field needs no code and no app update.
 */
/** Filters travel as comma-separated lists, and the app draws one row per entry, so entries hold no commas and repeat nothing. */
export const names = (max: number) => z.array(z.string().trim().min(1).max(max).regex(/^[^,]*$/, 'Do not use commas here')).max(40).transform((a) => [...new Set(a)]);

export const field = z.object({
  key: z.string().regex(/^[a-z][A-Za-z0-9]{0,29}$/, 'Use letters and numbers, starting with a small letter').refine((k) => !(k in {}), 'This key is reserved, pick another'),
  label: z.string().trim().min(1).max(30),
  kind: z.enum(['number', 'text', 'list', 'choice', 'yesno']),
  /** stat: big number on cards. chip: small tag on cards. award: medal. fact: detail page only. */
  place: z.enum(['stat', 'chip', 'award', 'fact']).default('fact'),
  options: names(40).default([]),
  /** Lets people filter by it in the app. Works for number, choice and yesno. */
  filter: z.boolean().default(false),
}).refine((f) => f.kind !== 'choice' || f.options.length > 0, 'A choice needs options')
  .refine((f) => f.place !== 'award' || f.kind === 'list', 'Awards must be a list')
  .refine((f) => f.place !== 'chip' || f.kind === 'list' || f.kind === 'choice', 'Chips must be a list or a choice');
export type Field = z.infer<typeof field>;

export const gameInput = z.object({
  id: z.string().regex(/^[a-z][a-z0-9-]{1,19}$/, 'Use small letters, numbers and dashes').refine((id) => id !== 'new', 'This id is reserved, pick another'),
  name: z.string().trim().min(1).max(30),
  prefix: z.string().regex(/^[A-Z]{2,4}$/, 'Use 2 to 4 capital letters'),
  active: z.boolean().default(true),
  /** sale: people can buy. showcase: people can look, rank and compare, and nothing is sold. */
  mode: z.enum(['sale', 'showcase']).default('showcase'),
  /** Where the publisher says that selling is allowed. Sale mode cannot be saved without it. */
  permission: z.string().trim().max(500).default(''),
  ranks: names(40).default([]),
  fields: z.array(field).max(40).default([]),
}).refine((g) => g.mode === 'showcase' || g.permission.length >= 10, { path: ['permission'], message: 'Say where the publisher allows sales before you turn on selling' })
  .refine((g) => new Set(g.fields.map((f) => f.key)).size === g.fields.length, { path: ['fields'], message: 'Each field key must be different' })
  .refine((g) => new Set(g.fields.map((f) => f.label.toLowerCase())).size === g.fields.length, { path: ['fields'], message: 'Each field needs its own label' })
  .refine((g) => g.fields.filter((f) => f.place === 'stat').length <= 2, { path: ['fields'], message: 'A card has room for 2 extra stats' });
export type Game = z.infer<typeof gameInput>;

interface GameRow { id: string; name: string; prefix: string; active: number; mode: Game['mode']; permission: string; ranks: string; fields: string }

export class Games {
  constructor(private db: DB) {}
  private of = (r: GameRow): Game => ({ ...r, active: !!r.active, ranks: JSON.parse(r.ranks), fields: JSON.parse(r.fields) });
  all(): Game[] { return (this.db.prepare('SELECT * FROM games ORDER BY sort, name').all() as GameRow[]).map(this.of); }
  active() { return this.all().filter((g) => g.active); }
  find(id: string): Game | undefined {
    const r = this.db.prepare('SELECT * FROM games WHERE id = ?').get(id) as GameRow | undefined;
    return r && this.of(r);
  }
  get(id: string): Game { const g = this.find(id); if (!g) throw notFound('Game'); return g; }

  save(input: unknown, isNew: boolean): Game {
    const g = gameInput.parse(input);
    const old = this.find(g.id);
    if (isNew && old) throw new ApiError(409, 'exists', 'A game with this id exists already.');
    if (!isNew && !old) throw notFound('Game');
    if (this.db.prepare('SELECT 1 FROM games WHERE prefix = ? AND id <> ?').get(g.prefix, g.id)) throw new ApiError(409, 'exists', 'Another game uses this prefix.');
    const v = { ...g, active: g.active ? 1 : 0, ranks: JSON.stringify(g.ranks), fields: JSON.stringify(g.fields) };
    this.db.prepare(`INSERT INTO games (id,name,prefix,active,mode,permission,ranks,fields,sort) VALUES (@id,@name,@prefix,@active,@mode,@permission,@ranks,@fields,(SELECT count(*) FROM games))
      ON CONFLICT(id) DO UPDATE SET name=@name, prefix=@prefix, active=@active, mode=@mode, permission=@permission, ranks=@ranks, fields=@fields`).run(v);
    return g;
  }
}

export const OWNERSHIP = [
  { key: 'emailIncluded', label: 'Email access included' },
  { key: 'singleLogin', label: 'Only one login linked' },
  { key: 'firstOwner', label: 'Bought from the first owner' },
  { key: 'noBans', label: 'No past bans' },
] as const;
