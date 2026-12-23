import { createSign } from 'node:crypto';

export interface ServiceAccount { project_id: string; client_email: string; private_key: string }

/** Signs in to Google as a service account and keeps the access token until it runs out. */
export class GoogleAuth {
  private access?: { token: string; until: number };
  constructor(private account: ServiceAccount, private scope: string) {}
  async bearer() {
    if (this.access && this.access.until > Date.now()) return this.access.token;
    const now = Math.floor(Date.now() / 1000);
    const enc = (o: unknown) => Buffer.from(JSON.stringify(o)).toString('base64url');
    const head = `${enc({ alg: 'RS256', typ: 'JWT' })}.${enc({ iss: this.account.client_email, scope: this.scope, aud: 'https://oauth2.googleapis.com/token', iat: now, exp: now + 3600 })}`;
    const assertion = `${head}.${createSign('RSA-SHA256').update(head).sign(this.account.private_key, 'base64url')}`;
    const res = await fetch('https://oauth2.googleapis.com/token', { method: 'POST', body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion }), signal: AbortSignal.timeout(10_000) });
    if (!res.ok) throw new Error(`Google sign-in ${res.status}`);
    const j = (await res.json()) as { access_token: string; expires_in: number };
    this.access = { token: j.access_token, until: Date.now() + (j.expires_in - 60) * 1000 };
    return j.access_token;
  }
}
