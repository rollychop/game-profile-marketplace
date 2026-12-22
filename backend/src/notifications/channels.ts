import { createSign } from 'node:crypto';
import { readFileSync } from 'node:fs';
import nodemailer, { type Transporter } from 'nodemailer';
import type { Config } from '../config.js';

export type ChannelId = 'push' | 'email' | 'sms' | 'whatsapp';
export interface Outgoing { target: string; type: string; title: string; body: string; link: string | null }
/** Thrown when the address itself is dead, so retrying is pointless. */
export class GoneError extends Error {}
export class OffError extends Error {}

export interface Channel {
  readonly id: ChannelId;
  configured(): boolean;
  send(m: Outgoing): Promise<void>;
}

async function post(url: string, headers: Record<string, string>, body: unknown) {
  const res = await fetch(url, { method: 'POST', headers: { 'content-type': 'application/json', ...headers }, body: JSON.stringify(body), signal: AbortSignal.timeout(10_000) });
  return { status: res.status, ok: res.ok, text: (await res.text()).slice(0, 500) };
}

/** Firebase Cloud Messaging HTTP v1. Turns on once FCM_SERVICE_ACCOUNT points at the service account JSON. */
class Push implements Channel {
  readonly id = 'push';
  private account?: { project_id: string; client_email: string; private_key: string };
  private access?: { token: string; until: number };
  constructor(file?: string) { if (file) this.account = JSON.parse(readFileSync(file, 'utf8')); }
  configured() { return !!this.account; }
  private async bearer() {
    if (this.access && this.access.until > Date.now()) return this.access.token;
    const a = this.account!;
    const now = Math.floor(Date.now() / 1000);
    const enc = (o: unknown) => Buffer.from(JSON.stringify(o)).toString('base64url');
    const head = `${enc({ alg: 'RS256', typ: 'JWT' })}.${enc({ iss: a.client_email, scope: 'https://www.googleapis.com/auth/firebase.messaging', aud: 'https://oauth2.googleapis.com/token', iat: now, exp: now + 3600 })}`;
    const assertion = `${head}.${createSign('RSA-SHA256').update(head).sign(a.private_key, 'base64url')}`;
    const res = await fetch('https://oauth2.googleapis.com/token', { method: 'POST', body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion }), signal: AbortSignal.timeout(10_000) });
    if (!res.ok) throw new Error(`FCM auth ${res.status}`);
    const j = (await res.json()) as { access_token: string; expires_in: number };
    this.access = { token: j.access_token, until: Date.now() + (j.expires_in - 60) * 1000 };
    return j.access_token;
  }
  async send(m: Outgoing) {
    const r = await post(`https://fcm.googleapis.com/v1/projects/${this.account!.project_id}/messages:send`, { authorization: `Bearer ${await this.bearer()}` }, {
      message: { token: m.target, notification: { title: m.title, body: m.body }, data: { type: m.type, link: m.link ?? '' }, android: { priority: 'HIGH' } },
    });
    if (r.status === 404 || r.text.includes('UNREGISTERED')) throw new GoneError('Device token expired');
    if (!r.ok) throw new Error(`FCM ${r.status}`);
  }
}

class Email implements Channel {
  readonly id = 'email';
  private transport?: Transporter;
  constructor(url: string | undefined, private from: string | undefined) { if (url && from) this.transport = nodemailer.createTransport(url, { connectionTimeout: 10_000, greetingTimeout: 10_000, socketTimeout: 15_000 } as object); }
  configured() { return !!this.transport; }
  async send(m: Outgoing) { await this.transport!.sendMail({ from: this.from, to: m.target, subject: m.title, text: m.body }); }
}

/** Any SMS vendor that takes a JSON POST. Swap this class for a vendor SDK if one is chosen. */
class Sms implements Channel {
  readonly id = 'sms';
  constructor(private url?: string, private secret?: string) {}
  configured() { return !!this.url; }
  async send(m: Outgoing) {
    const r = await post(this.url!, this.secret ? { authorization: `Bearer ${this.secret}` } : {}, { to: m.target, text: m.body });
    if (!r.ok) throw new Error(`SMS ${r.status}`);
  }
}

/** WhatsApp Cloud API. Needs an approved template with two body variables: title and body. */
class WhatsApp implements Channel {
  readonly id = 'whatsapp';
  constructor(private phoneId?: string, private secret?: string, private template?: string) {}
  configured() { return !!(this.phoneId && this.secret && this.template); }
  async send(m: Outgoing) {
    const r = await post(`https://graph.facebook.com/v23.0/${this.phoneId}/messages`, { authorization: `Bearer ${this.secret}` }, {
      messaging_product: 'whatsapp', to: m.target.replace('+', ''), type: 'template',
      template: { name: this.template, language: { code: 'en' }, components: [{ type: 'body', parameters: [{ type: 'text', text: m.title }, { type: 'text', text: m.body }] }] },
    });
    if (!r.ok) throw new Error(`WhatsApp ${r.status}`);
  }
}

export const buildChannels = ({ env }: Config): Channel[] => [
  new Push(env.FCM_SERVICE_ACCOUNT || undefined),
  new Email(env.SMTP_URL || undefined, env.SMTP_FROM || undefined),
  new Sms(env.SMS_WEBHOOK_URL || undefined, env.SMS_WEBHOOK_TOKEN || undefined),
  new WhatsApp(env.WHATSAPP_PHONE_ID || undefined, env.WHATSAPP_TOKEN || undefined, env.WHATSAPP_TEMPLATE || undefined),
];
