import { z } from 'zod';
import type { Games } from './catalog.js';
import type { DB } from './db.js';
import { ApiError, notFound } from './errors.js';
import type { Notifications } from './notifications/service.js';

/**
 * Tournaments are free to enter, and there is no field for a fee on purpose: India's Promotion and Regulation of Online
 * Gaming Act, 2025 bans online money games. Take legal advice before adding fees or cash prizes.
 */
export const eventInput = z.object({
  title: z.string().trim().min(3).max(60),
  game: z.string().max(20),
  startsAt: z.number().int().positive(),
  slots: z.number().int().min(2).max(10_000),
  format: z.string().trim().max(40).default(''),
  prize: z.string().trim().max(80).default(''),
  rules: z.string().trim().max(2000).default(''),
  status: z.enum(['draft', 'open', 'live', 'done', 'cancelled']),
  image: z.string().regex(/^[a-f0-9]{32}$/).nullable().default(null),
  results: z.array(z.object({ player: z.string().trim().min(1).max(30), score: z.string().trim().max(20).default('') })).max(100).default([]),
});
export type EventInput = z.infer<typeof eventInput>;
interface Row { id: number; title: string; game: string; starts_at: number; slots: number; format: string; prize: string; rules: string; status: EventInput['status']; results: string; image: string | null; joined: number }

const SELECT = 'SELECT e.*, (SELECT count(*) FROM entries n WHERE n.event_id = e.id) joined FROM events e';

export class Events {
  constructor(private db: DB, private games: Games, private notifications: Notifications, private mediaUrl: (id: string, size: 'thumb' | 'full') => string) {}

  private card(r: Row) {
    return { id: r.id, title: r.title, game: r.game, gameName: this.games.get(r.game).name, startsAt: r.starts_at, slots: r.slots, joined: r.joined, format: r.format, prize: r.prize, status: r.status, image: r.image ? this.mediaUrl(r.image, 'full') : null };
  }
  private row(id: number): Row { const r = this.db.prepare(`${SELECT} WHERE e.id = ?`).get(id) as Row | undefined; if (!r) throw notFound('Tournament'); return r; }

  list(forAdmin = false, userId?: string) {
    const rows = this.db.prepare(`${SELECT} ${forAdmin ? '' : "WHERE e.status <> 'draft' AND e.game IN (SELECT id FROM games WHERE active = 1)"}
      ORDER BY CASE e.status WHEN 'live' THEN 0 WHEN 'open' THEN 1 ELSE 2 END, CASE WHEN e.status IN ('live','open') THEN e.starts_at ELSE -e.starts_at END LIMIT 100`).all() as Row[];
    const mine = new Map(userId ? (this.db.prepare('SELECT event_id, player FROM entries WHERE user_id = ?').all(userId) as { event_id: number; player: string }[]).map((e) => [e.event_id, e.player]) : []);
    return rows.map((r) => ({ ...this.card(r), player: mine.get(r.id) ?? null }));
  }
  get(id: number, userId?: string) {
    const r = this.row(id);
    const mine = userId ? (this.db.prepare('SELECT player FROM entries WHERE event_id = ? AND user_id = ?').get(id, userId) as { player: string } | undefined) : undefined;
    // People who joined can still open it after its game was hidden.
    if (r.status === 'draft' || (!mine && !this.games.get(r.game).active)) throw notFound('Tournament');
    return this.view(r, mine?.player ?? null);
  }
  private view(r: Row, player: string | null) {
    return { ...this.card(r), rules: r.rules, results: JSON.parse(r.results) as EventInput['results'], player };
  }
  join(id: number, userId: string, player: string) {
    return this.db.transaction(() => {
      const r = this.row(id);
      // First, so that a repeat after a lost reply still says yes.
      if (this.db.prepare('SELECT 1 FROM entries WHERE event_id = ? AND user_id = ?').get(id, userId)) return this.get(id, userId);
      if (r.status === 'draft') throw notFound('Tournament');
      if (r.status !== 'open' || !this.games.get(r.game).active) throw new ApiError(409, 'closed', 'Entries are closed.');
      if (r.joined >= r.slots) throw new ApiError(409, 'full', 'Every place is taken.');
      this.db.prepare('INSERT INTO entries VALUES (?, ?, ?, ?)').run(id, userId, player, Date.now());
      this.notifications.notify(userId, 'event_joined', { event: r.title }, `event/${id}`);
      return this.get(id, userId);
    })();
  }
  leave(id: number, userId: string) {
    return this.db.transaction(() => {
      const joined = this.db.prepare('SELECT 1 FROM entries WHERE event_id = ? AND user_id = ?').get(id, userId);
      if (!joined) return this.get(id, userId);
      if (this.row(id).status !== 'open') throw new ApiError(409, 'closed', 'You can only leave while entries are open.');
      this.db.prepare('DELETE FROM entries WHERE event_id = ? AND user_id = ?').run(id, userId);
      return this.view(this.row(id), null);
    })();
  }

  adminGet(id: number) {
    const r = this.row(id);
    return { ...this.card(r), imageId: r.image, rules: r.rules, results: JSON.parse(r.results), entries: this.db.prepare('SELECT player, at FROM entries WHERE event_id = ? ORDER BY at').all(id) };
  }
  save(e: EventInput, id?: number): number {
    this.games.get(e.game);
    const v = { ...e, results: JSON.stringify(e.results), now: Date.now(), id };
    return this.db.transaction(() => {
      if (!id) return Number(this.db.prepare(`INSERT INTO events (title,game,starts_at,slots,format,prize,rules,status,results,image,created_at) VALUES (@title,@game,@startsAt,@slots,@format,@prize,@rules,@status,@results,@image,@now)`).run(v).lastInsertRowid);
      const old = this.row(id);
      if (e.slots < old.joined) throw new ApiError(409, 'slots', `${old.joined} people have joined, so there must be at least that many places.`);
      if (e.status === 'draft' && old.joined > 0) throw new ApiError(409, 'joined', `${old.joined} people have joined, so it cannot go back to draft. Cancel it instead.`);
      this.db.prepare('UPDATE events SET title=@title,game=@game,starts_at=@startsAt,slots=@slots,format=@format,prize=@prize,rules=@rules,status=@status,results=@results,image=@image WHERE id=@id').run(v);
      const note = old.status !== e.status ? { live: 'It has started. Good luck!', done: 'Results are in.', cancelled: 'It was cancelled.', open: '', draft: '' }[e.status] : old.starts_at !== e.startsAt ? 'The start time has changed.' : '';
      if (note) for (const p of this.db.prepare('SELECT user_id FROM entries WHERE event_id = ?').all(id) as { user_id: string }[]) this.notifications.notify(p.user_id, 'event_changed', { event: e.title, note }, `event/${id}`);
      return id;
    })();
  }
}
