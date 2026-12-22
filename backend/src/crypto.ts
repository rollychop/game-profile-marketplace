import { createCipheriv, createDecipheriv, createHash, createHmac, hkdfSync, randomBytes, timingSafeEqual } from 'node:crypto';

const key = (secret: string, purpose: string) => Buffer.from(hkdfSync('sha256', secret, 'game-profiles', purpose, 32));

export const token = () => randomBytes(32).toString('base64url');
export const sha256 = (s: string) => createHash('sha256').update(s).digest('hex');
export const sign = (secret: string, purpose: string, body: string) =>
  createHmac('sha256', key(secret, purpose)).update(body).digest('hex');

export function safeEqual(a: string, b: string): boolean {
  return timingSafeEqual(Buffer.from(sha256(a)), Buffer.from(sha256(b)));
}

/** AES-256-GCM. `context` ties the text to one order, so rows cannot be swapped. */
export function encrypt(secret: string, context: string, plain: string): string {
  const iv = randomBytes(12);
  const c = createCipheriv('aes-256-gcm', key(secret, 'credentials'), iv);
  c.setAAD(Buffer.from(context));
  const body = Buffer.concat([c.update(plain, 'utf8'), c.final()]);
  return Buffer.concat([iv, c.getAuthTag(), body]).toString('base64');
}

export function decrypt(secret: string, context: string, packed: string): string {
  const b = Buffer.from(packed, 'base64');
  const d = createDecipheriv('aes-256-gcm', key(secret, 'credentials'), b.subarray(0, 12));
  d.setAAD(Buffer.from(context));
  d.setAuthTag(b.subarray(12, 28));
  return Buffer.concat([d.update(b.subarray(28)), d.final()]).toString('utf8');
}
