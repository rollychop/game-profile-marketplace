import { randomUUID } from 'node:crypto';
import type { FastifyInstance } from 'fastify';
import type { Services } from '../app.js';
import { notFound } from '../errors.js';
import type { FakeGateway } from '../payments/fake.js';

/** The page a real gateway would host. It calls our webhook the way a real one would. */
export async function fakeGatewayRoutes(app: FastifyInstance, { s, fake }: { s: Services; fake: FakeGateway }) {
  app.addContentTypeParser('application/x-www-form-urlencoded', { parseAs: 'string' }, (_r, b, done) => done(null, Object.fromEntries(new URLSearchParams(b as string))));
  const find = (ref: string) => {
    const p = s.db.prepare("SELECT p.*, o.code, o.id order_id FROM payments p JOIN orders o ON o.id = p.order_id WHERE p.provider = 'fake' AND p.ref = ?").get(ref) as { amount: number; status: string; code: string; order_id: string } | undefined;
    if (!p) throw notFound('Payment');
    return p;
  };
  const page = (body: string) => `<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Test payment</title>
<style>*{box-sizing:border-box}body{margin:0;font:16px system-ui;background:#111412;color:#F2EFE6;display:grid;place-items:center;min-height:100vh;padding:24px}main{width:100%;max-width:360px}
small{color:#A9B2A8}h1{font-size:40px;margin:4px 0 24px}button,a.b{display:block;width:100%;min-height:52px;margin-top:12px;border:1px solid #849186;border-radius:4px;background:#1D231F;color:#F2EFE6;font:600 16px system-ui;text-align:center;line-height:50px;text-decoration:none}
a.p,.p{background:#FFB43D;color:#161100;border-color:#FFB43D}</style><main>${body}</main>`;

  app.get('/fake-gateway/:ref', async (r, reply) => {
    const p = find((r.params as { ref: string }).ref);
    reply.type('text/html').header('cache-control', 'no-store');
    if (p.status === 'paid') return page(`<small>Test gateway</small><h1>Already paid</h1><a class="b p" href="gameprofiles://order/${p.order_id}">Back to the app</a>`);
    return page(`<small>Test gateway. No real money moves.</small><br><br><small>Order ${p.code}</small><h1>₹${p.amount.toLocaleString('en-IN')}</h1>
<form method="post"><button class="p" name="result" value="paid">Pay</button><button name="result" value="failed">Make it fail</button></form>`);
  });

  app.post('/fake-gateway/:ref', async (r, reply) => {
    const { ref } = r.params as { ref: string };
    const p = find(ref);
    const status = (r.body as { result?: string }).result === 'paid' ? 'paid' : 'failed';
    const body = JSON.stringify({ id: randomUUID(), ref, status, amount: p.amount });
    await app.inject({ method: 'POST', url: '/v1/payments/webhooks/fake', headers: { 'content-type': 'application/json', 'x-signature': fake.signBody(body) }, payload: body });
    reply.type('text/html');
    return page(`<small>Order ${p.code}</small><h1>${status === 'paid' ? 'Paid' : 'Payment failed'}</h1><a class="b p" href="gameprofiles://order/${p.order_id}">Back to the app</a>
${status === 'failed' ? `<a class="b" href="/fake-gateway/${ref}">Try again</a>` : ''}`);
  });
}
