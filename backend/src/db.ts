import Database from 'better-sqlite3';

export type DB = Database.Database;

const SCHEMA = `
CREATE TABLE settings (key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE games (id TEXT PRIMARY KEY, name TEXT NOT NULL, prefix TEXT NOT NULL UNIQUE, active INTEGER NOT NULL, mode TEXT NOT NULL CHECK (mode IN ('sale','showcase')),
  permission TEXT NOT NULL DEFAULT '', ranks TEXT NOT NULL, fields TEXT NOT NULL, sort INTEGER NOT NULL DEFAULT 0);
CREATE TABLE listings (
  id INTEGER PRIMARY KEY, code TEXT UNIQUE, game TEXT NOT NULL REFERENCES games(id), title TEXT NOT NULL,
  description TEXT NOT NULL DEFAULT '', price INTEGER NOT NULL CHECK (price > 0), mrp INTEGER,
  status TEXT NOT NULL DEFAULT 'draft' CHECK (status IN ('draft','live','sold','archived')),
  level INTEGER NOT NULL DEFAULT 0, rank TEXT NOT NULL DEFAULT '', login_types TEXT NOT NULL DEFAULT '[]',
  attrs TEXT NOT NULL DEFAULT '{}', ownership TEXT NOT NULL DEFAULT '{}', images TEXT NOT NULL DEFAULT '[]',
  featured INTEGER NOT NULL DEFAULT 0, search TEXT NOT NULL DEFAULT '', checked_at INTEGER,
  created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL);
CREATE INDEX listings_browse ON listings(status, game, created_at DESC);
CREATE TABLE users (id TEXT PRIMARY KEY, identifier TEXT NOT NULL UNIQUE, kind TEXT NOT NULL, created_at INTEGER NOT NULL);
CREATE TABLE otps (identifier TEXT PRIMARY KEY, code_hash TEXT NOT NULL, expires_at INTEGER NOT NULL,
  attempts INTEGER NOT NULL DEFAULT 0, sent_at INTEGER NOT NULL);
-- Counts survive a new code, so asking again does not buy more guesses.
CREATE TABLE otp_limits (identifier TEXT PRIMARY KEY, day INTEGER NOT NULL, sends INTEGER NOT NULL DEFAULT 0, fails INTEGER NOT NULL DEFAULT 0);
CREATE TABLE sessions (token_hash TEXT PRIMARY KEY, user_id TEXT, admin INTEGER NOT NULL DEFAULT 0,
  created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL);
CREATE TABLE devices (token TEXT PRIMARY KEY, user_id TEXT, platform TEXT NOT NULL, updated_at INTEGER NOT NULL);
CREATE TABLE orders (
  id TEXT PRIMARY KEY, code TEXT NOT NULL UNIQUE, user_id TEXT NOT NULL REFERENCES users(id),
  listing_id INTEGER NOT NULL REFERENCES listings(id), amount INTEGER NOT NULL, status TEXT NOT NULL,
  holds INTEGER NOT NULL, provider TEXT NOT NULL, experiment TEXT NOT NULL, variant TEXT NOT NULL, paid_at INTEGER, note TEXT NOT NULL DEFAULT '', rejections INTEGER NOT NULL DEFAULT 0,
  expires_at INTEGER, credentials TEXT, revealed_at INTEGER, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL);
-- The database itself guarantees one holder per listing and one unconfirmed hold per buyer.
CREATE UNIQUE INDEX orders_one_holder ON orders(listing_id) WHERE holds = 1;
CREATE UNIQUE INDEX orders_one_unpaid ON orders(user_id) WHERE status = 'reserved' OR (status = 'submitted' AND holds = 1);
CREATE INDEX orders_user ON orders(user_id, created_at DESC);
CREATE TABLE order_events (id INTEGER PRIMARY KEY, order_id TEXT NOT NULL REFERENCES orders(id), status TEXT NOT NULL,
  note TEXT NOT NULL DEFAULT '', actor TEXT NOT NULL, at INTEGER NOT NULL);
CREATE INDEX order_events_order ON order_events(order_id);
CREATE TABLE payments (
  id TEXT PRIMARY KEY, order_id TEXT NOT NULL REFERENCES orders(id), provider TEXT NOT NULL, ref TEXT NOT NULL,
  amount INTEGER NOT NULL, received INTEGER, status TEXT NOT NULL, utr TEXT, action TEXT NOT NULL, created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL, UNIQUE (provider, ref));
CREATE UNIQUE INDEX payments_utr ON payments(utr) WHERE utr IS NOT NULL AND status <> 'rejected';
CREATE INDEX payments_order ON payments(order_id);
CREATE TABLE events (id INTEGER PRIMARY KEY, title TEXT NOT NULL, game TEXT NOT NULL REFERENCES games(id), starts_at INTEGER NOT NULL, slots INTEGER NOT NULL,
  format TEXT NOT NULL DEFAULT '', prize TEXT NOT NULL DEFAULT '', rules TEXT NOT NULL DEFAULT '', status TEXT NOT NULL CHECK (status IN ('draft','open','live','done','cancelled')),
  results TEXT NOT NULL DEFAULT '[]', image TEXT, created_at INTEGER NOT NULL);
CREATE TABLE entries (event_id INTEGER NOT NULL REFERENCES events(id), user_id TEXT NOT NULL REFERENCES users(id), player TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (event_id, user_id));
CREATE TABLE webhook_events (provider TEXT NOT NULL, event_id TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (provider, event_id));
CREATE TABLE assignments (user_id TEXT NOT NULL, experiment TEXT NOT NULL, variant TEXT NOT NULL, PRIMARY KEY (user_id, experiment));
CREATE TABLE inbox (id INTEGER PRIMARY KEY, user_id TEXT NOT NULL, type TEXT NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL,
  link TEXT, read_at INTEGER, created_at INTEGER NOT NULL);
CREATE INDEX inbox_user ON inbox(user_id, id DESC);
CREATE TABLE deliveries (id INTEGER PRIMARY KEY, channel TEXT NOT NULL, target TEXT NOT NULL, type TEXT NOT NULL,
  title TEXT NOT NULL, body TEXT NOT NULL, link TEXT, status TEXT NOT NULL DEFAULT 'queued', attempts INTEGER NOT NULL DEFAULT 0,
  error TEXT, next_at INTEGER NOT NULL, created_at INTEGER NOT NULL);
CREATE INDEX deliveries_due ON deliveries(status, next_at);
CREATE TABLE audit (id INTEGER PRIMARY KEY, action TEXT NOT NULL, target TEXT NOT NULL, detail TEXT NOT NULL DEFAULT '', at INTEGER NOT NULL);
`;

/** Purchases made through an app store. `task` is what we still have to ask or tell the store. */
const STORE = `
ALTER TABLE payments ADD COLUMN token TEXT;
ALTER TABLE payments ADD COLUMN store_order TEXT;
ALTER TABLE payments ADD COLUMN test INTEGER NOT NULL DEFAULT 0;
ALTER TABLE payments ADD COLUMN task TEXT CHECK (task IN ('check','consume','refund'));
ALTER TABLE payments ADD COLUMN task_at INTEGER;
ALTER TABLE payments ADD COLUMN tries INTEGER NOT NULL DEFAULT 0;
CREATE UNIQUE INDEX payments_token ON payments(token) WHERE token IS NOT NULL;
CREATE INDEX payments_task ON payments(task_at) WHERE task IS NOT NULL;
`;

/** Why the last try at the store failed, for the CMS. */
const STORE_PROBLEM = 'ALTER TABLE payments ADD COLUMN problem TEXT;';

const MIGRATIONS = [SCHEMA, STORE, STORE_PROBLEM];

export function openDb(path: string): DB {
  const db = new Database(path);
  db.pragma('journal_mode = WAL');
  db.pragma('foreign_keys = ON');
  const from = db.pragma('user_version', { simple: true }) as number;
  for (let v = from; v < MIGRATIONS.length; v++) {
    db.transaction(() => {
      db.exec(MIGRATIONS[v]!);
      db.pragma(`user_version = ${v + 1}`);
    })();
  }
  return db;
}
