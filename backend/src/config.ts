import { randomBytes } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';

export interface Config {
  production: boolean;
  port: number;
  publicUrl: string;
  dataDir: string;
  dbPath: string;
  secret: string;
  adminPassword: string;
  trustProxy: number | false;
  /** The Android application id, for Play purchases and uploaded updates. */
  appId: string;
  env: NodeJS.ProcessEnv;
}

export function loadConfig(env: NodeJS.ProcessEnv = process.env, args: string[] = process.argv): Config {
  // Safe by default: test codes, the test gateway and the default password need an explicit opt-in.
  const production = env.NODE_ENV !== 'development' && !args.includes('--dev');
  const dataDir = resolve(env.DATA_DIR || './data');
  mkdirSync(join(dataDir, 'media'), { recursive: true });
  mkdirSync(join(dataDir, 'downloads'), { recursive: true });
  const port = Number(env.PORT || 8080);

  let secret = env.APP_SECRET ?? '';
  let adminPassword = env.ADMIN_PASSWORD ?? '';
  if (production) {
    if (secret.length < 32) throw new Error('APP_SECRET must be at least 32 characters in production');
    if (!env.PUBLIC_URL?.startsWith('https://')) throw new Error('PUBLIC_URL must be an https address in production');
    if (adminPassword.length < 12) throw new Error('ADMIN_PASSWORD must be at least 12 characters in production');
  } else {
    if (!secret) {
      const file = join(dataDir, 'dev-secret');
      if (!existsSync(file)) writeFileSync(file, randomBytes(32).toString('hex'), { mode: 0o600 });
      secret = readFileSync(file, 'utf8');
    }
    adminPassword ||= 'admin';
  }
  return {
    production,
    port,
    publicUrl: (env.PUBLIC_URL || `http://localhost:${port}`).replace(/\/$/, ''),
    dataDir,
    dbPath: env.DB_PATH || join(dataDir, 'app.db'),
    secret,
    adminPassword,
    appId: env.APP_ID || 'com.rollychop.profiles',
    trustProxy: Number(env.TRUST_PROXY) || false,
    env,
  };
}
