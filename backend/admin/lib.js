/** Tiny DOM helper. Text always goes in as text nodes, so buyer input cannot become markup. */
export function h(tag, props = {}, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(props ?? {})) {
    if (v === null || v === undefined || v === false) continue;
    if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else if (k in el && k !== 'list') el[k] = v;
    else el.setAttribute(k, v);
  }
  el.append(...kids.flat(9).filter((x) => x !== null && x !== undefined && x !== false));
  return el;
}
export const rupees = (n) => `₹${Number(n).toLocaleString('en-IN')}`;
export const when = (ms) => new Date(ms).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' });

let timer;
export function toast(text, bad = false) {
  const t = document.getElementById('toast');
  t.textContent = text;
  t.className = `on${bad ? ' bad' : ''}`;
  clearTimeout(timer);
  timer = setTimeout(() => (t.className = ''), bad ? 6000 : 2500);
}

export async function api(method, path, body) {
  const form = body instanceof FormData;
  const res = await fetch(`/admin/api${path}`, {
    method, headers: { 'x-loadout-admin': '1', ...(body && !form ? { 'content-type': 'application/json' } : {}) },
    body: form ? body : body ? JSON.stringify(body) : undefined,
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw Object.assign(new Error(data.message || `Request failed (${res.status})`), { status: res.status });
  return data;
}

/** Runs a click handler with the button disabled, and shows any error. */
export const act = (fn) => async (e) => {
  e?.preventDefault?.();
  const b = e?.submitter ?? e?.currentTarget;
  if (b) b.disabled = true;
  try { await fn(e); } catch (err) { toast(err.message, true); } finally { if (b) b.disabled = false; }
};

export const field = (label, input, hint) => h('label', {}, h('span', {}, label), input, hint && h('span', { className: 'muted small' }, hint));
export const check = (label, checked, onchange) => h('label', { className: 'check' }, h('input', { type: 'checkbox', checked, onchange }), label);
export const select = (value, options, onchange) =>
  h('select', { onchange }, options.map((o) => { const [v, t] = Array.isArray(o) ? o : [o, o]; return h('option', { value: v, selected: v === value }, t); }));

export function ask(title, build, ok = 'Save', danger = false) {
  return new Promise((done) => {
    const { body, value } = build();
    const d = h('dialog', { onclose: () => { d.remove(); done(null); } },
      h('form', { className: 'stack', onsubmit: (e) => { e.preventDefault(); const v = value(); d.onclose = null; done(v); d.close(); } },
        h('h2', {}, title), body,
        h('div', { className: 'row' }, h('button', { className: danger ? 'danger' : 'go' }, ok), h('button', { type: 'button', onclick: () => d.close() }, 'Cancel'))));
    document.body.append(d);
    d.showModal();
  });
}
