import { randomInt, randomUUID } from 'node:crypto';
import type { Config } from './config.js';
import { safeEqual, sha256, sign, token } from './crypto.js';
import type { DB } from './db.js';
import { ApiError } from './errors.js';
import type { Notifications } from './notifications/service.js';

const DAY = 86_400_000;
const CODE_TTL = 5 * 60_000;

export function parseIdentifier(raw: string): { kind: 'email' | 'phone'; identifier: string } {
  const s = raw.trim().toLowerCase();
  if (/^[^\s@,;<>"]+@[^\s@,;<>"]+\.[a-z]{2,}$/.test(s) && s.length <= 120) return { kind: 'email', identifier: s };
  const digits = s.replace(/[\s\-()]/g, '').replace(/^(\+?91|0)(?=\d{10}$)/, '');
  if (/^[6-9]\d{9}$/.test(digits)) return { kind: 'phone', identifier: `+91${digits}` };
  throw new ApiError(400, 'bad_identifier', 'Enter an email or a 10-digit Indian mobile number.');
}

export class Auth {
  constructor(private db: DB, private cfg: Config, private notifications: Notifications) {}
  private hash(identifier: string, code: string) { return sign(this.cfg.secret, 'otp', `${identifier}:${code}`); }

  request(raw: string, now = Date.now()) {
    const { kind, identifier } = parseIdentifier(raw);
    const ready = this.notifications.codeChannelReady(kind);
    if (this.cfg.production && !ready) throw new ApiError(503, 'channel_off', `Sign-in by ${kind} is not available yet.`);
    const old = this.db.prepare('SELECT sent_at FROM otps WHERE identifier = ?').get(identifier) as { sent_at: number } | undefined;
    const wait = old ? Math.ceil((old.sent_at + 30_000 - now) / 1000) : 0;
    if (wait > 0) throw new ApiError(429, 'wait', `Wait ${wait} seconds before asking for a new code.`, { retryAfter: wait });
    if (this.limits(identifier, now).sends >= 8) throw new ApiError(429, 'too_many', 'Too many codes today. Please try again tomorrow.');
    this.db.prepare('UPDATE otp_limits SET sends = sends + 1 WHERE identifier = ?').run(identifier);
    const code = String(randomInt(1_000_000)).padStart(6, '0');
    this.db.prepare('INSERT OR REPLACE INTO otps VALUES (?, ?, ?, 0, ?)').run(identifier, this.hash(identifier, code), now + CODE_TTL, now);
    this.notifications.sendCode(kind, identifier, code);
    return { identifier, resendIn: 30, ...(this.cfg.production || ready ? {} : { devCode: code }) };
  }

  verify(raw: string, code: string, now = Date.now()) {
    const { kind, identifier } = parseIdentifier(raw);
    this.limits(identifier, now);
    const row = this.db.prepare('SELECT * FROM otps WHERE identifier = ?').get(identifier) as { code_hash: string; expires_at: number; attempts: number } | undefined;
    if (!row || row.expires_at < now) throw new ApiError(400, 'code_expired', 'This code has expired. Ask for a new one.');
    if (row.attempts >= 5) throw new ApiError(429, 'too_many', 'Too many wrong codes. Ask for a new one.');
    if (!safeEqual(row.code_hash, this.hash(identifier, code))) {
      this.db.prepare('UPDATE otps SET attempts = attempts + 1 WHERE identifier = ?').run(identifier);
      this.db.prepare('UPDATE otp_limits SET fails = fails + 1 WHERE identifier = ?').run(identifier);
      throw new ApiError(400, 'code_wrong', 'That code is not right.');
    }
    this.db.prepare('DELETE FROM otps WHERE identifier = ?').run(identifier);
    this.db.prepare('INSERT OR IGNORE INTO users VALUES (?, ?, ?, ?)').run(randomUUID(), identifier, kind, now);
    const user = this.db.prepare('SELECT id FROM users WHERE identifier = ?').get(identifier) as { id: string };
    return { token: this.session(user.id, 90 * DAY, now), user: { id: user.id, identifier } };
  }

  private session(userId: string | null, ttl: number, now: number) {
    const t = token();
    this.db.prepare('DELETE FROM sessions WHERE expires_at < ?').run(now);
    this.db.prepare('INSERT INTO sessions VALUES (?, ?, ?, ?, ?)').run(sha256(t), userId, userId ? 0 : 1, now, now + ttl);
    return t;
  }

  private limits(identifier: string, now: number) {
    const day = Math.floor(now / DAY);
    this.db.prepare('INSERT INTO otp_limits (identifier, day) VALUES (?, ?) ON CONFLICT(identifier) DO UPDATE SET day = excluded.day, sends = 0, fails = 0 WHERE day <> excluded.day').run(identifier, day);
    const l = this.db.prepare('SELECT sends, fails FROM otp_limits WHERE identifier = ?').get(identifier) as { sends: number; fails: number };
    if (l.fails >= 15) throw new ApiError(429, 'too_many', 'Too many wrong codes today. Please try again tomorrow.');
    return l;
  }

  peek(t: string | undefined): string | undefined {
    return t ? (this.db.prepare('SELECT user_id FROM sessions WHERE token_hash = ? AND admin = 0 AND expires_at > ?').get(sha256(t), Date.now()) as { user_id: string } | undefined)?.user_id : undefined;
  }
  user(t: string | undefined): string {
    const id = this.peek(t);
    if (!id) throw new ApiError(401, 'sign_in', 'Sign in to continue.');
    return id;
  }

  adminLogin(password: string) {
    if (!safeEqual(password, this.cfg.adminPassword)) throw new ApiError(401, 'wrong_password', 'Wrong password.');
    return this.session(null, DAY / 2, Date.now());
  }
  admin(t: string | undefined) {
    if (!t || !this.db.prepare('SELECT 1 FROM sessions WHERE token_hash = ? AND admin = 1 AND expires_at > ?').get(sha256(t), Date.now())) throw new ApiError(401, 'sign_in', 'Sign in to the CMS.');
  }
  end(t: string | undefined) { if (t) this.db.prepare('DELETE FROM sessions WHERE token_hash = ?').run(sha256(t)); }
}
