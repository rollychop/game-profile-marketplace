import type { DB } from '../db.js';
import type { Settings } from '../settings.js';
import { GoneError, type Channel, type ChannelId, type Outgoing } from './channels.js';
import { templates, type Message } from './templates.js';

const MAX_ATTEMPTS = 5;
/** Codes are secrets, so they are wiped from the queue as soon as they are sent. */
const SECRET_TYPES = new Set(['otp']);

export class Notifications {
  private busy = false;
  constructor(private db: DB, private settings: Settings, readonly channels: Channel[]) {}

  private queue(channel: ChannelId, target: string, type: string, m: Message, link: string | null, now: number) {
    const on = this.channels.find((c) => c.id === channel)?.configured();
    const secret = SECRET_TYPES.has(type) && !on;
    this.db.prepare('INSERT INTO deliveries (channel,target,type,title,body,link,status,next_at,created_at) VALUES (?,?,?,?,?,?,?,?,?)')
      .run(channel, target, type, secret ? '' : m.title, secret ? '' : m.body, link, on ? 'queued' : 'skipped', now, now);
  }

  /** Writes to the inbox and queues every channel that the CMS has switched on for this type. Safe inside a transaction. */
  notify(userId: string, type: keyof typeof templates, vars: Record<string, string>, link: string | null = null) {
    const now = Date.now();
    const m = templates[type]!(vars);
    const user = this.db.prepare('SELECT identifier, kind FROM users WHERE id = ?').get(userId) as { identifier: string; kind: string } | undefined;
    if (!user) return;
    this.db.prepare('INSERT INTO inbox (user_id,type,title,body,link,created_at) VALUES (?,?,?,?,?,?)').run(userId, type, m.title, m.body, link, now);
    const on = this.settings.get('notifications')[type];
    if (!on) return;
    if (on.push) for (const d of this.db.prepare('SELECT token FROM devices WHERE user_id = ?').all(userId) as { token: string }[]) this.queue('push', d.token, type, m, link, now);
    if (on.email && user.kind === 'email') this.queue('email', user.identifier, type, m, link, now);
    if (on.sms && user.kind === 'phone') this.queue('sms', user.identifier, type, m, link, now);
    if (on.whatsapp && user.kind === 'phone') this.queue('whatsapp', user.identifier, type, m, link, now);
  }

  sendCode(kind: 'email' | 'phone', identifier: string, code: string) {
    this.queue(kind === 'email' ? 'email' : 'sms', identifier, 'otp', templates.otp!({ code }), null, Date.now());
  }

  codeChannelReady(kind: 'email' | 'phone') {
    return !!this.channels.find((c) => c.id === (kind === 'email' ? 'email' : 'sms'))?.configured();
  }

  broadcast(m: Message, link: string | null) {
    const now = Date.now();
    return this.db.transaction(() => {
      const users = this.db.prepare('INSERT INTO inbox (user_id,type,title,body,link,created_at) SELECT id, ?, ?, ?, ?, ? FROM users').run('broadcast', m.title, m.body, link, now).changes;
      const devices = this.settings.get('notifications').broadcast?.push ? (this.db.prepare('SELECT token FROM devices').all() as { token: string }[]) : [];
      for (const d of devices) this.queue('push', d.token, 'broadcast', m, link, now);
      return { users, devices: devices.length };
    })();
  }

  /** Sends what is due. Failures back off: 30s, 1m, 2m, 4m, then "failed". */
  async drain(now = Date.now()) {
    if (this.busy) return;
    this.busy = true;
    try {
      const due = this.db.prepare("SELECT * FROM deliveries WHERE status = 'queued' AND next_at <= ? ORDER BY id LIMIT 50").all(now) as (Outgoing & { id: number; channel: ChannelId; attempts: number })[];
      await Promise.all(due.map(async (d) => {
        const channel = this.channels.find((c) => c.id === d.channel);
        try {
          if (!channel?.configured()) throw new GoneError('Channel is not set up');
          await channel.send(d);
          this.db.prepare(`UPDATE deliveries SET status='sent', attempts=attempts+1, error=NULL ${SECRET_TYPES.has(d.type) ? ", title='', body=''" : ''} WHERE id=?`).run(d.id);
        } catch (e) {
          const attempts = d.attempts + 1;
          const dead = e instanceof GoneError || attempts >= MAX_ATTEMPTS;
          this.db.prepare(`UPDATE deliveries SET status=?, attempts=?, error=?, next_at=? ${dead && SECRET_TYPES.has(d.type) ? ", title='', body=''" : ''} WHERE id=?`)
            .run(dead ? 'failed' : 'queued', attempts, String((e as Error).message).slice(0, 200), now + 15_000 * 2 ** attempts, d.id);
          if (e instanceof GoneError && d.channel === 'push') this.db.prepare('DELETE FROM devices WHERE token = ?').run(d.target);
        }
      }));
    } finally {
      this.busy = false;
    }
  }
}
