import { act, api, ask, check, field, h, rupees, select, toast, when } from './lib.js';
import { games, look, screens, tournaments } from './more.js';

const root = document.getElementById('app');
let meta, turn = 0;

const PAGES = { home: ['Overview', overview], listings: ['Profiles', listings], orders: ['Orders', orders], games: ['Games', games], events: ['Tournaments', tournaments], layout: ['App home', layout], look: ['Look', look], screens: ['Screens', screens], payments: ['Payments', payments], notify: ['Notifications', notify], ads: ['Ads', ads], updates: ['App updates', updates], settings: ['Settings', general] };
const STATUS = {
  reserved: ['Waiting for payment', 'wait'], submitted: ['Check payment', 'wait'], paid: ['Send login', 'wait'], ready: ['Login sent', 'ok'], completed: ['Completed', 'ok'],
  disputed: ['Problem reported', 'bad'], expired: ['Expired', ''], cancelled: ['Cancelled', ''], refund_due: ['Refund to send', 'bad'], refunded: ['Refunded', ''],
};
const tag = (text, tone = '') => h('span', { className: `tag ${tone}` }, text);
const go = (hash) => { if (location.hash === hash) render(); else location.hash = hash; };

async function render() {
  const mine = ++turn;
  const [page = 'home', arg] = location.hash.slice(2).split('/');
  try {
    meta ??= await api('GET', '/meta');
    const stats = await api('GET', '/stats');
    const [, view] = PAGES[page] ?? PAGES.home;
    const body = await view(arg, stats, { meta, reload: () => { meta = undefined; return render(); }, go });
    if (mine !== turn) return; // The person moved on while this page was loading.
    const todo = stats.toReview + stats.toDeliver + stats.disputes + stats.refunds;
    root.replaceChildren(h('div', { className: 'shell' },
      h('nav', {}, h('b', {}, meta.appName),
        Object.entries(PAGES).map(([k, [name]]) => h('a', { href: `#/${k}`, className: k === page ? 'on' : '' }, name, k === 'orders' && todo > 0 && h('i', {}, todo))),
        h('button', { onclick: act(async () => { await api('POST', '/logout'); meta = undefined; signIn(); }) }, 'Sign out')),
      h('main', {}, body)));
    scrollTo(0, 0);
  } catch (e) {
    if (mine !== turn) return;
    if (e.status === 401) return signIn();
    root.replaceChildren(h('main', {}, h('p', { className: 'err' }, e.message), h('button', { onclick: render }, 'Try again')));
  }
}

function signIn() {
  const pw = h('input', { type: 'password', autocomplete: 'current-password', required: true });
  root.replaceChildren(h('form', { className: 'login stack', onsubmit: act(async () => { await api('POST', '/login', { password: pw.value }); render(); }) },
    h('h1', {}, 'CMS sign in'), field('Password', pw), h('button', { className: 'go' }, 'Sign in')));
  pw.focus();
}

async function overview(_, s) {
  const tile = (n, label, href) => h('a', { className: 'card', href }, h('strong', {}, n), label);
  return [
    h('div', { className: 'top' }, h('h1', {}, 'Overview'), h('a', { className: 'btn go', href: '#/listings/new' }, 'Add profile')),
    h('div', { className: 'grid stats' },
      tile(s.toReview, 'Payments to check', '#/orders/submitted'), tile(s.toDeliver, 'Logins to send', '#/orders/paid'),
      tile(s.disputes, 'Problems reported', '#/orders/disputed'), tile(s.refunds, 'Refunds to send', '#/orders/refund_due'),
      tile(s.live, 'Live profiles', '#/listings'), tile(rupees(s.revenue), 'Paid sales', '#/orders')),
    h('p', {}),
    s.variants.length > 0 && h('div', { className: 'card' }, h('h2', {}, 'Checkout test'), h('div', { className: 'scroll' }, h('table', {},
      h('tr', {}, ['Payment method', 'Buyers', 'Paid', 'Rate'].map((t) => h('th', {}, t))),
      s.variants.map((v) => h('tr', {}, h('td', {}, meta.providers.find((p) => p.id === v.variant)?.label ?? v.variant), h('td', {}, v.buyers), h('td', {}, v.paid), h('td', {}, `${Math.round((v.paid / v.buyers) * 100)}%`)))))),
  ];
}

async function listings(arg) {
  if (arg) return editor(arg === 'new' ? null : Number(arg));
  const f = { game: '', status: '', q: '' };
  const out = h('div', { className: 'card' });
  const load = act(async () => {
    const { items } = await api('GET', `/listings?${new URLSearchParams(Object.entries(f).filter(([, v]) => v))}`);
    out.replaceChildren(...(items.length ? items.map((l) => h('a', { className: 'item', href: `#/listings/${l.id}` },
      l.thumb ? h('img', { src: l.thumb, alt: '', loading: 'lazy' }) : h('span', { className: 'noimg' }),
      h('span', { className: 'grow' }, h('b', {}, l.title), h('span', { className: 'muted small' }, `${l.code} · ${l.gameName} · ${l.stats.map((s) => `${s.label.toLowerCase()} ${s.value}`).join(', ')}`)),
      l.featured && tag('Top pick'), l.status === 'reserved' && tag('On hold', 'wait'), tag(l.rawStatus, l.rawStatus === 'live' ? 'ok' : ''), h('span', { className: 'price' }, rupees(l.price)))) : [h('p', { className: 'muted' }, 'No profiles match.')]));
  });
  let t;
  await load();
  return [
    h('div', { className: 'top' }, h('h1', {}, 'Profiles'), h('a', { className: 'btn go', href: '#/listings/new' }, 'Add profile')),
    h('div', { className: 'row card' },
      h('div', { className: 'grow' }, h('input', { type: 'search', placeholder: 'Search title, ID or item', ariaLabel: 'Search', oninput: (e) => { f.q = e.target.value; clearTimeout(t); t = setTimeout(load, 250); } })),
      h('div', {}, select('', [['', 'All games'], ...meta.games.map((g) => [g.id, g.name])], (e) => { f.game = e.target.value; load(); })),
      h('div', {}, select('', [['', 'Any status'], 'live', 'draft', 'sold', 'archived'], (e) => { f.status = e.target.value; load(); }))),
    out,
  ];
}

async function editor(id) {
  if (!meta.games.length) return h('div', { className: 'card stack' }, h('p', {}, 'Add a game first. Profiles take their fields from it.'), h('a', { className: 'btn go', href: '#/games/new' }, 'Add game'));
  const l = id ? await api('GET', `/listings/${id}`) : { game: meta.games[0].id, title: '', description: '', price: '', mrp: null, status: 'draft', level: '', rank: '', loginTypes: [], attrs: {}, ownership: {}, images: [], featured: false, checked: false };
  const set = (k) => (e) => (l[k] = e.target.value);
  const int = (v) => (v === '' || v === null ? null : Math.round(Number(v)));
  const specs = h('div'), shots = h('div', { className: 'shots' });

  function drawSpecs() {
    const g = meta.games.find((x) => x.id === l.game);
    specs.replaceChildren(h('div', { className: 'stack' },
      h('div', { className: 'grid' },
        field('Level', h('input', { type: 'number', min: 0, required: true, value: l.level, oninput: set('level') })),
        field('Rank', select(l.rank, [['', 'Unranked'], ...(l.rank && !g.ranks.includes(l.rank) ? [[l.rank, `${l.rank} (no longer used)`]] : []), ...g.ranks], set('rank'))),
        g.fields.filter((f) => f.kind !== 'list').map((f) => {
          const v = l.attrs[f.key];
          if (f.kind === 'choice') return field(f.label, select(f.options.includes(v) ? v : '', [['', 'Not set'], ...f.options], (e) => (l.attrs[f.key] = e.target.value)));
          if (f.kind === 'yesno') return field(f.label, select(v === true ? 'yes' : v === false ? 'no' : '', [['', 'Not set'], ['yes', 'Yes'], ['no', 'No']], (e) => (l.attrs[f.key] = e.target.value === '' ? undefined : e.target.value === 'yes')));
          return field(f.label, h('input', { type: f.kind === 'number' ? 'number' : 'text', min: 0, maxLength: 80, value: typeof v === 'object' || typeof v === 'boolean' ? '' : (v ?? ''), oninput: (e) => (l.attrs[f.key] = e.target.value) }));
        })),
      h('div', { className: 'grid' }, g.fields.filter((f) => f.kind === 'list').map((f) =>
        field(f.label, h('textarea', { value: (Array.isArray(l.attrs[f.key]) ? l.attrs[f.key] : []).join('\n'), oninput: (e) => (l.attrs[f.key] = e.target.value.split('\n').map((x) => x.trim()).filter(Boolean)) }), 'One per line')))));
  }
  function drawShots() {
    const swap = (i, j) => { [l.images[i], l.images[j]] = [l.images[j], l.images[i]]; drawShots(); };
    shots.replaceChildren(...l.images.map((m, i) => h('div', { className: 'shot' }, h('img', { src: m.url, alt: `Picture ${i + 1}` }),
      h('div', { className: 'row' },
        h('button', { type: 'button', disabled: i === 0, ariaLabel: 'Move earlier', onclick: () => swap(i, i - 1) }, '←'),
        h('button', { type: 'button', disabled: i === l.images.length - 1, ariaLabel: 'Move later', onclick: () => swap(i, i + 1) }, '→'),
        h('button', { type: 'button', className: 'danger', onclick: () => { l.images.splice(i, 1); drawShots(); } }, 'Remove')))));
  }
  const sale = h('div', { className: 'card stack' }), priceName = h('span');
  function drawSale() {
    const g = meta.games.find((x) => x.id === l.game);
    sale.hidden = g.mode !== 'sale';
    priceName.textContent = g.mode === 'sale' ? 'Price (₹)' : 'Worth (₹), our own estimate';
  }
  drawSpecs(); drawShots(); drawSale();

  const save = act(async () => {
    const g = meta.games.find((x) => x.id === l.game);
    const attrs = {};
    for (const f of g.fields) {
      const v = l.attrs[f.key];
      if (v === undefined || v === '' || v === null) continue;
      // A value from before the field changed kind is left out instead of blocking the save.
      const fits = { number: Number.isFinite(Number(v)) && typeof v !== 'boolean' && typeof v !== 'object', list: Array.isArray(v), choice: f.options.includes(v), yesno: typeof v === 'boolean', text: typeof v === 'string' }[f.kind];
      if (fits) attrs[f.key] = f.kind === 'number' ? int(v) : v;
    }
    const body = { game: l.game, title: l.title, description: l.description, price: int(l.price), mrp: int(l.mrp), status: l.status, level: int(l.level) ?? 0, rank: l.rank,
      loginTypes: l.loginTypes, attrs, ownership: l.ownership, images: l.images.map(({ id, w, h: height }) => ({ id, w, h: height })), featured: l.featured, checked: l.checked };
    await api(id ? 'PUT' : 'POST', id ? `/listings/${id}` : '/listings', body);
    toast('Saved');
    go('#/listings');
  });
  const file = h('input', { type: 'file', accept: 'image/*', multiple: true, onchange: act(async () => {
    for (const f of file.files) {
      if (l.images.length >= 12) { toast('A profile can have 12 pictures.', true); break; }
      const d = new FormData(); d.append('file', f);
      toast(`Uploading ${f.name}`);
      l.images.push(await api('POST', '/images', d)); drawShots();
    }
    file.value = '';
  }) });

  return h('form', { onsubmit: save },
    h('div', { className: 'top' }, h('h1', {}, id ? `Edit ${l.code}` : 'New profile'), l.held && tag('A buyer is holding this', 'wait')),
    h('div', { className: 'card stack' }, h('h2', {}, 'Basics'),
      field('Title', h('input', { required: true, minLength: 3, maxLength: 90, value: l.title, oninput: set('title') })),
      h('div', { className: 'grid' },
        field('Game', h('select', { disabled: !!id, onchange: (e) => { l.game = e.target.value; l.rank = ''; l.attrs = {}; drawSpecs(); drawSale(); } }, meta.games.map((g) => h('option', { value: g.id, selected: g.id === l.game }, g.name)))),
        field(priceName, h('input', { type: 'number', min: 1, step: 1, required: true, value: l.price, oninput: set('price') })),
        field('Old price (₹)', h('input', { type: 'number', min: 1, step: 1, value: l.mrp ?? '', oninput: set('mrp') }), 'Optional. Shown crossed out.')),
      field('Description', h('textarea', { maxLength: 2000, value: l.description, oninput: set('description') }))),
    h('div', { className: 'card stack' }, h('h2', {}, 'Artwork'), h('p', { className: 'muted small' }, 'The first one is the cover. Use only art that is ours. Do not upload screenshots or art from a game.'), shots,
      h('div', { className: 'row' }, h('button', { type: 'button', className: 'go', onclick: act(async () => {
        if (l.images.length >= 12) return toast('A profile can have 12 pictures.', true);
        l.images.push(await api('POST', '/artwork', { game: l.game, level: int(l.level) ?? 0, rank: l.rank, seed: Math.floor(Math.random() * 1e6) })); drawShots();
      }) }, 'Draw a cover for me'), file)),
    h('div', { className: 'card' }, h('h2', {}, 'Game details'), specs),
    (sale.replaceChildren(h('h2', {}, 'Login and ownership'),
      h('div', { className: 'row' }, meta.loginTypes.map((t) => check(t, l.loginTypes.includes(t), (e) => (l.loginTypes = e.target.checked ? [...l.loginTypes, t] : l.loginTypes.filter((x) => x !== t))))),
      h('div', { className: 'grid' }, meta.ownership.map((o) => field(o.label, select(l.ownership[o.key] ?? 'unknown', [['yes', 'Yes'], ['no', 'No'], ['unknown', 'Not sure']], (e) => (l.ownership[o.key] = e.target.value)))))), sale),
    h('div', { className: 'card' }, check('I signed in and checked these details myself', l.checked, (e) => (l.checked = e.target.checked))),
    h('div', { className: 'bar' },
      h('div', {}, select(l.status, [['draft', 'Draft'], ['live', 'Live'], ['sold', 'Sold'], ['archived', 'Archived']], set('status'))),
      check('Top pick', l.featured, (e) => (l.featured = e.target.checked)),
      h('button', { className: 'go' }, 'Save profile'), h('a', { className: 'btn', href: '#/listings' }, 'Cancel')));
}

async function orders(status = '') {
  const { items } = await api('GET', `/orders${status ? `?status=${status}` : ''}`);
  const done = (text) => { toast(text); render(); };
  const why = (title, ok) => ask(title, () => { const t = h('textarea', { required: true, minLength: 3, maxLength: 300 }); return { body: field('Reason the buyer will see', t), value: () => t.value }; }, ok, true);

  const askReceived = (o, text) => ask('Is this money in your bank account?', () => {
    const n = h('input', { type: 'number', min: 1, step: 1, required: true, value: o.amount });
    return { body: h('div', { className: 'stack' }, h('p', {}, text), field('Amount received (₹)', n, `The order is ${rupees(o.amount)}. Any other amount starts a refund.`)), value: () => Number(n.value) };
  }, 'Yes, I can see it');
  const byStore = (o) => meta.providers.find((p) => p.id === o.provider)?.kind === 'store';
  const buttons = (o) => {
    const b = [];
    if (['expired', 'cancelled'].includes(o.status) && !byStore(o)) b.push(h('button', { onclick: act(async () => {
      const received = await askReceived(o, 'Use this only if the money really arrived after the order ended.');
      if (received) { await api('POST', `/orders/${o.id}/record-payment`, { received }); done('Payment recorded'); }
    }) }, 'Payment arrived anyway'));
    if (o.status === 'submitted') b.push(
      h('button', { className: 'go', onclick: act(async () => {
        const received = await askReceived(o, `Find UTR ${o.utr} in your bank statement. A screenshot from the buyer is not proof.`);
        if (received) { await api('POST', `/orders/${o.id}/approve`, { utr: o.utr, received }); done(received === o.amount ? 'Payment approved' : 'Wrong amount, refund started'); }
      }) }, 'Approve payment'),
      h('button', { className: 'danger', onclick: act(async () => { const reason = await why('Reject this payment', 'Reject'); if (reason) { await api('POST', `/orders/${o.id}/reject`, { reason }); done('Payment rejected'); } }) }, 'Reject'));
    if (['paid', 'ready', 'disputed', 'completed'].includes(o.status)) b.push(
      h('button', { className: o.status === 'paid' ? 'go' : '', onclick: act(async () => {
        const c = await ask(`Send login for ${o.code}`, () => {
          const type = select(o.listing.loginTypes[0], meta.loginTypes), u = h('input', { required: true, autocomplete: 'off' }), p = h('input', { required: true, autocomplete: 'off' }), n = h('textarea', { maxLength: 1000 });
          return { body: h('div', { className: 'stack' }, field('Login type', type), field('Username or email', u), field('Password', p), field('Steps for the buyer', n), h('p', { className: 'muted small' }, 'Stored encrypted. Only this buyer can open it in the app.')), value: () => ({ loginType: type.value, username: u.value, password: p.value, notes: n.value }) };
        }, 'Send login');
        if (c) { await api('POST', `/orders/${o.id}/deliver`, c); done('Login sent'); }
      }) }, o.status === 'paid' ? 'Send login' : 'Send new login'));
    if (o.status === 'disputed') b.push(h('button', { onclick: act(async () => { await api('POST', `/orders/${o.id}/close`); done('Closed'); }) }, 'Problem solved'));
    if (['paid', 'ready', 'disputed', 'completed'].includes(o.status)) b.push(h('button', { className: 'danger', onclick: act(async () => {
      const r = await ask('Refund this order', () => { const t = h('textarea', { required: true, minLength: 3, maxLength: 300 }), again = h('input', { type: 'checkbox' }); return { body: h('div', { className: 'stack' }, field('Reason the buyer will see', t), h('label', { className: 'check' }, again, 'Put the profile back on sale')), value: () => ({ reason: t.value, relist: again.checked }) }; }, 'Start refund', true);
      if (r) { await api('POST', `/orders/${o.id}/refund`, r); done('Refund started'); }
    }) }, 'Refund'));
    if (o.status === 'refund_due' && (o.store?.task !== 'refund' || o.store.stuck)) b.push(h('button', { className: 'go', onclick: act(async () => { if (await ask('Have you sent the money back?', () => ({ body: h('p', {}, `${rupees(o.received ?? o.amount)} to ${o.buyer}.`), value: () => true }), 'Yes, sent')) { await api('POST', `/orders/${o.id}/refunded`); done('Marked as refunded'); } }) }, 'Mark refund sent'));
    return b;
  };

  return [
    h('div', { className: 'top' }, h('h1', {}, 'Orders'), h('div', {}, select(status, [['', 'All orders'], ...Object.entries(STATUS).map(([k, [t]]) => [k, t])], (e) => go(`#/orders/${e.target.value}`)))),
    items.length === 0 && h('div', { className: 'card muted' }, 'No orders here.'),
    items.map((o) => h('div', { className: 'card' },
      h('div', { className: 'row' }, o.listing.thumb ? h('img', { className: 'noimg', src: o.listing.thumb, alt: '' }) : null,
        h('div', { className: 'grow' }, h('b', {}, `${o.listing.code} · ${o.listing.title}`), h('div', { className: 'muted small' }, `${o.code} · ${o.buyer} · ${when(o.createdAt)} · ${meta.providers.find((p) => p.id === o.provider)?.label ?? o.provider}`)),
        tag(...STATUS[o.status]), h('span', { className: 'price' }, rupees(o.amount))),
      o.utr && h('p', {}, 'UTR ', h('code', {}, o.utr), o.utrReused && h('span', { className: 'err' }, '  This UTR was used on another order.')),
      o.status === 'submitted' && !o.canSell && h('p', { className: 'err' }, 'This profile was sold or is no longer for sale. Approving starts a refund.'),
      o.note && h('p', {}, o.note),
      o.store && h('p', { className: 'muted small' }, o.store.test ? 'Test purchase, no money moved. ' : '', o.store.orderId && ['Google order ', h('code', {}, o.store.orderId)]),
      o.store?.task === 'check' && h('p', { className: o.store.stuck ? 'err' : '' }, o.store.stuck ? 'We cannot check this payment with Google Play. The buyer may have paid. It is tried again by itself.' : 'Google Play is still waiting for the money.'),
      o.store?.task === 'consume' && h('p', { className: o.store.stuck ? 'err' : '' }, o.store.stuck ? 'Google Play has not taken our confirmation. Look for this order in Play Console before you do anything. If it was never confirmed, Google returns the money after three days.' : 'Confirming with Google Play. You can send the login in a minute.'),
      o.store?.task === 'refund' && h('p', { className: o.store.stuck ? 'err' : '' }, o.store.stuck ? 'The refund through Google Play keeps failing. Refund it in Play Console, then mark it here.' : 'Google Play is sending the money back. Nothing to do.'),
      o.store?.stuck && o.store.problem && h('p', { className: 'muted small' }, `Last answer: ${o.store.problem}`),
      o.status === 'refund_due' && o.store?.task !== 'refund' && h('p', {}, h('b', {}, `Send back ${rupees(o.received ?? o.amount)}`)),
      o.revealedAt && h('p', { className: 'muted small' }, `Buyer opened the login ${when(o.revealedAt)}`),
      h('div', { className: 'row' }, buttons(o)))),
  ];
}

/** Every part of a section is edited from its own shape, so new text or number fields need no new form code. */
async function layout() {
  let { value: list } = await api('GET', '/settings/home');
  const names = { hero: 'Banner', game_switch: 'Game switch', budget_chips: 'Budget shortcuts', listing_rail: 'Sideways row', listing_list: 'List', notice: 'Notice', ad_slot: 'Ad space', ranking: 'Ranking', events: 'Tournaments', blocks: 'Free layout' };
  const fresh = {
    hero: { title: 'New banner', body: 'Say what is new.', cta: 'Look', image: '', link: { type: 'browse' } }, game_switch: {}, budget_chips: { title: 'Shop by budget', chips: [{ label: 'Under ₹1,000', link: { type: 'browse', maxPrice: 1000 } }] },
    listing_rail: { title: 'New row', query: { sort: 'newest', limit: 8 } }, listing_list: { title: 'New list', query: { sort: 'newest', limit: 10 } }, notice: { title: 'Notice', body: 'Your message.', tone: 'info' }, ad_slot: { placement: 'home_extra' }, ranking: { title: 'Most valuable', query: { sort: 'price_desc', limit: 5 } }, events: { title: 'Tournaments', limit: 5 },
    blocks: { root: { type: 'column', bg: 'surface', border: true, pad: 16, gap: 8, children: [{ type: 'text', text: 'New block', style: 'strong' }] } },
  };
  const box = h('div');
  const games = [['', 'All games'], ...meta.games.map((g) => [g.id, g.name])];
  const text = (o, k, label, big) => field(label, h(big ? 'textarea' : 'input', { value: o[k] ?? '', oninput: (e) => (o[k] = e.target.value) }));
  const price = (o, k, label) => field(label, h('input', { type: 'number', min: 0, value: o[k] ?? '', oninput: (e) => { if (e.target.value === '') delete o[k]; else o[k] = Math.round(Number(e.target.value)); } }));
  const gamePick = (o) => field('Game', select(o.game ?? '', games, (e) => { if (e.target.value) o.game = e.target.value; else delete o.game; }));
  const broken = new Map(); // Sections whose JSON does not parse. Saving waits until they do.
  const linkForm = (o) => {
    const wrap = h('div', { className: 'grid' });
    const draw = () => wrap.replaceChildren(
      field('Opens', select(o.link.type, [['browse', 'Browse with filters'], ['listing', 'One profile'], ['event', 'One tournament'], ['events', 'All tournaments'], ['page', 'One of our pages'], ['url', 'Web page']], (e) => { o.link = ['listing', 'event'].includes(e.target.value) ? { type: e.target.value, id: 1 } : e.target.value === 'url' ? { type: 'url', url: 'https://' } : e.target.value === 'events' ? { type: 'events' } : e.target.value === 'page' ? { type: 'page', page: 'about' } : { type: 'browse' }; draw(); })),
      ...(o.link.type === 'browse' ? [gamePick(o.link), price(o.link, 'minPrice', 'From ₹'), price(o.link, 'maxPrice', 'Up to ₹')] : ['listing', 'event'].includes(o.link.type) ? [price(o.link, 'id', o.link.type === 'event' ? 'Tournament number' : 'Profile number')] : o.link.type === 'page' ? [text(o.link, 'page', 'Page name, from Screens')] : o.link.type === 'events' ? [] : [text(o.link, 'url', 'Address (https)')]));
    draw();
    return wrap;
  };
  const form = (s) => {
    const f = [];
    if ('title' in s) f.push(text(s, 'title', 'Title'));
    if ('body' in s) f.push(text(s, 'body', 'Text', true));
    if (s.type === 'hero') f.push(text(s, 'cta', 'Button text'), linkForm(s));
    if (s.type === 'notice') f.push(field('Style', select(s.tone, [['info', 'Info'], ['warning', 'Warning']], (e) => (s.tone = e.target.value))));
    if (s.query) f.push(h('div', { className: 'grid' }, gamePick(s.query), field('Order', select(s.query.sort, [['newest', 'Newest'], ['price_asc', 'Cheapest'], ['price_desc', 'Most expensive'], ['level_desc', 'Highest level']], (e) => (s.query.sort = e.target.value))), price(s.query, 'maxPrice', 'Up to ₹'), price(s.query, 'limit', 'How many (1 to 20)')), check('Top picks only', !!s.query.featured, (e) => { if (e.target.checked) s.query.featured = true; else delete s.query.featured; }));
    if (s.type === 'events') f.push(price(s, 'limit', 'How many (1 to 10)'));
    if (s.type === 'blocks') f.push(field('Blocks (JSON)', h('textarea', { rows: 14, className: 'code', value: broken.get(s.id) ?? JSON.stringify(s.root, null, 2), onchange: (e) => { try { s.root = JSON.parse(e.target.value); broken.delete(s.id); } catch (x) { broken.set(s.id, e.target.value); toast(`That is not valid JSON: ${x.message}`, true); } } }), 'Same blocks as in Screens.'));
    if (s.chips) f.push(s.chips.map((c, i) => h('div', { className: 'card stack' }, text(c, 'label', `Shortcut ${i + 1}`), linkForm(c), h('button', { type: 'button', onclick: () => { s.chips.splice(i, 1); draw(); } }, 'Remove shortcut'))), h('button', { type: 'button', onclick: () => { s.chips.push({ label: 'New', link: { type: 'browse' } }); draw(); } }, 'Add shortcut'));
    return f;
  };
  const open = new Set();
  const draw = () => box.replaceChildren(...list.map((s, i) => {
    const move = (d) => { [list[i], list[i + d]] = [list[i + d], list[i]]; draw(); };
    return h('div', { className: 'card' }, h('div', { className: 'row' },
      h('div', { className: 'grow' }, h('b', {}, s.title || names[s.type]), h('div', { className: 'muted small' }, names[s.type])),
      check('Show', s.enabled, (e) => (s.enabled = e.target.checked)),
      h('button', { type: 'button', disabled: i === 0, ariaLabel: 'Move up', onclick: () => move(-1) }, '↑'), h('button', { type: 'button', disabled: i === list.length - 1, ariaLabel: 'Move down', onclick: () => move(1) }, '↓'),
      s.type !== 'game_switch' && s.type !== 'ad_slot' && h('button', { type: 'button', onclick: () => { if (open.has(s.id)) open.delete(s.id); else open.add(s.id); draw(); } }, open.has(s.id) ? 'Close' : 'Edit'),
      h('button', { type: 'button', className: 'danger', onclick: () => { broken.delete(s.id); list.splice(i, 1); draw(); } }, 'Remove')),
      open.has(s.id) && h('div', { className: 'stack' }, h('p', {}), form(s)));
  }));
  draw();
  const kind = select('listing_rail', Object.entries(names));
  return [
    h('div', { className: 'top' }, h('h1', {}, 'App home')), h('p', { className: 'muted' }, 'Changes appear the next time someone opens or refreshes the app. No app update needed.'), box,
    h('div', { className: 'row card' }, h('div', { className: 'grow' }, kind), h('button', { onclick: () => { const s = { id: `s${Date.now().toString(36)}`, type: kind.value, enabled: true, ...structuredClone(fresh[kind.value]) }; list.push(s); open.add(s.id); draw(); } }, 'Add section')),
    h('div', { className: 'bar' }, h('button', { className: 'go', onclick: act(async () => { if (broken.size) throw new Error('A free layout is not valid JSON yet. Fix it before you save.'); ({ value: list } = await api('PUT', '/settings/home', { value: list })); draw(); toast('App home saved'); }) }, 'Save app home')),
  ];
}

const COPIES = { play: 'Play Store copy', direct: 'File you share (APK)', ios: 'iPhone' };

async function payments() {
  const [{ value: v }, { prices: onSale }] = await Promise.all([api('GET', '/settings/payments'), api('GET', '/sale-prices')]);
  for (const p of meta.providers) { v.providers[p.id] ??= { enabled: false, weight: 50 }; v.providers[p.id].channels ??= [...p.where]; }
  const whole = (e) => (e.target.value === '' ? null : Math.round(Number(e.target.value)));
  const outside = () => meta.providers.some((p) => p.kind !== 'store' && v.providers[p.id].enabled && v.providers[p.id].channels.includes('play'));
  const warn = h('p', { className: 'err', hidden: !outside() }, 'Google removes Play Store apps that take other payments for digital goods, unless your account has joined its programme for other billing systems in India. Tick this only after you have.');
  const missing = h('p', { className: 'err small' }), ids = h('p', { className: 'muted small' });
  const list = h('textarea', { rows: 4, value: v.play.prices.join('\n'), placeholder: '3499\n11199', oninput: () => read() });
  const read = () => {
    v.play.prices = [...new Set(list.value.replace(/\b\d{1,2}(,\d{2})*,\d{3}\b/g, (m) => m.replaceAll(',', '')).split(/[\s,₹]+/).map(Number).filter((n) => Number.isInteger(n) && n > 0))];
    const gap = onSale.filter((n) => !v.play.prices.includes(n));
    missing.textContent = gap.length ? `Not on this list, so not sold through Google Play: ${gap.map(rupees).join(', ')}` : '';
    ids.textContent = v.play.prices.length ? `Products to create in Play Console: ${v.play.prices.map((n) => v.play.prefix + n).join(', ')}` : '';
  };
  read();
  const method = (p) => {
    const m = v.providers[p.id];
    return h('div', { className: 'card stack' },
      h('div', { className: 'row' }, h('div', { className: 'grow' }, check(p.label, m.enabled, (e) => { m.enabled = e.target.checked; warn.hidden = !outside(); })),
        p.pretend && h('span', { className: 'tag wait' }, 'Pretend store'), !p.available && h('span', { className: 'err small' }, 'Not set up, so no buyer will get it')),
      h('div', { className: 'row' }, h('span', { className: 'muted small' }, 'Accept it in'), Object.entries(COPIES).map(([k, name]) => (!p.only || p.only.includes(k)) && check(name, m.channels.includes(k), (e) => { m.channels = Object.keys(COPIES).filter((x) => (x === k ? e.target.checked : m.channels.includes(x))); warn.hidden = !outside(); }))),
      h('div', { className: 'row' },
        field('Share', h('input', { type: 'number', min: 0, max: 100, required: true, value: m.weight, oninput: (e) => (m.weight = whole(e) ?? 0) })),
        field('From price (₹)', h('input', { type: 'number', min: 1, placeholder: 'Any', value: m.min ?? '', oninput: (e) => (m.min = whole(e)) })),
        field('Up to price (₹)', h('input', { type: 'number', min: 1, placeholder: 'Any', value: m.max ?? '', oninput: (e) => (m.max = whole(e)) }))));
  };
  return h('form', { onsubmit: act(async () => { await api('PUT', '/settings/payments', { value: v }); meta = undefined; toast('Payments saved'); render(); }) },
    h('div', { className: 'top' }, h('h1', {}, 'Payments')),
    h('p', { className: 'muted' }, 'Choose what each copy of the app accepts. When several fit, each buyer sees one, and a higher share sends more new buyers to it. Changes apply at once to new orders.'),
    warn, meta.providers.map(method),
    h('div', { className: 'card stack' }, field('Test name', h('input', { required: true, maxLength: 40, value: v.experiment, oninput: (e) => (v.experiment = e.target.value) }), 'Change this to start a new test. Everyone is then split again.')),
    h('div', { className: 'card stack' }, h('h2', {}, 'Google Play prices'),
      h('p', { className: 'muted' }, 'Google keeps the prices, so each price needs its own one-time product in Play Console. Create the product there first, with the same price in rupees, then list the price here.'),
      field('Prices, one per line', list), missing, ids,
      h('div', { className: 'row' }, h('button', { type: 'button', onclick: () => { list.value = [...new Set([...v.play.prices, ...onSale])].sort((a, b) => a - b).join('\n'); read(); } }, 'Add prices on sale now')),
      field('Product name starts with', h('input', { required: true, maxLength: 31, value: v.play.prefix, oninput: (e) => { v.play.prefix = e.target.value.trim(); read(); } })),
      check('Accept test purchases from Play testers. They pay nothing and still get the login.', v.play.testPurchases, (e) => (v.play.testPurchases = e.target.checked))),
    h('div', { className: 'card stack' }, h('h2', {}, 'UPI details'),
      field('UPI ID', h('input', { placeholder: 'name@bank', value: v.upi.vpa, oninput: (e) => (v.upi.vpa = e.target.value.trim()) }), 'Buyers send money here. Check every letter.'),
      field('Name on the UPI account', h('input', { maxLength: 60, value: v.upi.payeeName, oninput: (e) => (v.upi.payeeName = e.target.value) })),
      field('Hours to check a payment', h('input', { type: 'number', min: 1, max: 72, required: true, value: v.upi.reviewHours, oninput: (e) => (v.upi.reviewHours = Math.round(Number(e.target.value))) }))),
    h('div', { className: 'bar' }, h('button', { className: 'go' }, 'Save payments')));
}

async function notify() {
  const [{ value: v }, { items }] = await Promise.all([api('GET', '/settings/notifications'), api('GET', '/deliveries')]);
  const names = { otp: 'Sign-in code', payment_submitted: 'Payment being checked', payment_rejected: 'Payment not matched', order_paid: 'Payment received', order_ready: 'Login ready', order_completed: 'Order complete', order_cancelled: 'Order cancelled', refund_due: 'Refund started', refunded: 'Refund sent', dispute_opened: 'Problem reported', event_joined: 'Joined a tournament', event_changed: 'Tournament changed', broadcast: 'Message to everyone' };
  const title = h('input', { required: true, minLength: 3, maxLength: 60 }), body = h('textarea', { required: true, minLength: 3, maxLength: 200 }), link = h('input', { type: 'number', min: 1 });
  return [
    h('div', { className: 'top' }, h('h1', {}, 'Notifications')),
    h('form', { className: 'card stack', onsubmit: act(async (e) => {
      if (!(await ask('Send this to everyone?', () => ({ body: h('p', {}, `${title.value}: ${body.value}`), value: () => true }), 'Send'))) return;
      const r = await api('POST', '/broadcast', { title: title.value, body: body.value, link: link.value ? `listing/${link.value}` : null });
      toast(`Sent to ${r.users} inboxes and ${r.devices} phones`); e.target.reset();
    }) }, h('h2', {}, 'Message everyone'), field('Title', title), field('Message', body), field('Profile number to open', link, 'Optional'), h('button', { className: 'go' }, 'Send')),
    h('div', { className: 'card' }, h('h2', {}, 'What goes where'), h('p', { className: 'muted small' }, 'Every message also lands in the app inbox. A channel that is not set up sends nothing. Sign-in codes always go by email or SMS.'),
      h('div', { className: 'scroll' }, h('table', {}, h('tr', {}, h('th', {}, 'Message'), meta.channels.map((c) => h('th', {}, `${c.id}${c.configured ? '' : ' (not set up)'}`))),
        Object.entries(v).map(([k, row]) => h('tr', {}, h('td', {}, names[k] ?? k), meta.channels.map((c) => h('td', {}, h('input', { type: 'checkbox', checked: row[c.id], disabled: k === 'otp' || (k === 'broadcast' && c.id !== 'push'), ariaLabel: `${names[k] ?? k} by ${c.id}`, onchange: (e) => (row[c.id] = e.target.checked) }))))))),
      h('p', {}), h('button', { className: 'go', onclick: act(async () => { await api('PUT', '/settings/notifications', { value: v }); toast('Saved'); }) }, 'Save channels')),
    h('div', { className: 'card' }, h('h2', {}, 'Recent sends'), items.length ? h('div', { className: 'scroll' }, h('table', {}, h('tr', {}, ['When', 'Channel', 'Message', 'Result'].map((t) => h('th', {}, t))), items.map((d) => h('tr', {}, h('td', {}, when(d.createdAt)), h('td', {}, d.channel), h('td', {}, names[d.type] ?? d.type), h('td', {}, d.status === 'skipped' ? 'not set up' : d.status, d.error && ` (${d.error})`))))) : h('p', { className: 'muted' }, 'Nothing sent yet.')),
  ];
}

async function general() {
  const { value: v } = await api('GET', '/settings/general');
  const n = (k, label, hint, max) => field(label, h('input', { type: 'number', min: 1, max, required: true, value: v[k], oninput: (e) => (v[k] = Math.round(Number(e.target.value))) }), hint);
  return h('form', { onsubmit: act(async () => { await api('PUT', '/settings/general', { value: v }); meta = undefined; toast('Settings saved'); render(); }) },
    h('div', { className: 'top' }, h('h1', {}, 'Settings')),
    h('div', { className: 'card stack' },
      field('App name', h('input', { required: true, maxLength: 24, value: v.appName, oninput: (e) => (v.appName = e.target.value) }), 'Shown inside the app.'),
      field('Bottom bar', h('div', { className: 'row' }, ['events', 'saved', 'orders'].map((t) => check({ events: 'Tournaments', saved: 'Saved', orders: 'Orders' }[t], v.tabs.includes(t), (e) => { v.tabs = ['home', 'browse', ...['events', 'saved', 'orders'].filter((x) => (x === t ? e.target.checked : v.tabs.includes(x)))]; }))), 'Home and Browse are always there.'),
      field('Support link', h('input', { type: 'url', placeholder: 'https://wa.me/91…', value: v.supportUrl, oninput: (e) => (v.supportUrl = e.target.value.trim()) }), 'Opens from Help in the app.'),
      n('handoverHours', 'Hours to send a login after payment', 'Buyers see this promise at checkout.', 168),
      field('Login types', h('textarea', { required: true, value: v.loginTypes.join('\n'), oninput: (e) => (v.loginTypes = e.target.value.split('\n').map((x) => x.trim()).filter(Boolean)) }), 'One per line')),
    h('div', { className: 'bar' }, h('button', { className: 'go' }, 'Save settings')));
}

async function ads() {
  const { value: v } = await api('GET', '/settings/ads');
  const whole = (o, k, label, min, max, hint) => field(label, h('input', { type: 'number', min, max, required: true, value: o[k], oninput: (e) => (o[k] = Math.round(Number(e.target.value))) }), hint);
  const real = h('p', { className: 'err', hidden: v.test }, 'Never tap your own real ads. The ad network closes accounts for it.');
  return h('form', { onsubmit: act(async () => { await api('PUT', '/settings/ads', { value: v }); toast('Ads saved'); }) },
    h('div', { className: 'top' }, h('h1', {}, 'Ads')),
    h('p', { className: 'muted' }, 'Ads appear only on the home page and in the browse list. They are never shown beside a buy button or during payment, orders and sign-in. Needs app version 7 or newer.'),
    h('div', { className: 'card stack' },
      check('Show ads', v.enabled, (e) => (v.enabled = e.target.checked)),
      h('div', { className: 'row' }, h('span', { className: 'muted small' }, 'Show them in'), ['play', 'direct'].map((k) => check(COPIES[k], v.channels.includes(k), (e) => { v.channels = ['play', 'direct'].filter((x) => (x === k ? e.target.checked : v.channels.includes(x))); }))),
      check('Use test ads. They pay nothing and are safe to tap.', v.test, (e) => { v.test = e.target.checked; real.hidden = v.test; }), real,
      field('Ad unit', h('input', { placeholder: 'ca-app-pub-…/…', value: v.unit, oninput: (e) => (v.unit = e.target.value.trim()) }), 'A native ad unit from AdMob. Other networks, such as Meta, join its auction in AdMob itself.'),
      check('Allow personalised ads. They usually pay more. Leave this off until the legal questions about players under 18 are answered.', v.personalised, (e) => (v.personalised = e.target.checked))),
    h('div', { className: 'card stack' }, h('h2', {}, 'In the browse list'),
      check('Show ads between profiles', v.browse.enabled, (e) => (v.browse.enabled = e.target.checked)),
      h('div', { className: 'row' }, whole(v.browse, 'first', 'First ad after profile', 3, 20), whole(v.browse, 'every', 'Then after every', 6, 40, 'profiles'), whole(v.browse, 'max', 'At most', 1, 8, 'ads in the list'))),
    h('p', { className: 'muted' }, 'To move or remove the ad on the home page, open App home.'),
    h('div', { className: 'bar' }, h('button', { className: 'go' }, 'Save ads')));
}

async function updates() {
  const { value: v } = await api('GET', '/settings/update');
  const n = (c, k, label, hint) => field(label, h('input', { type: 'number', min: 0, required: true, value: v[c][k], oninput: (e) => (v[c][k] = Math.round(Number(e.target.value))) }), hint);
  const file = h('p', {}), pick = h('input', { type: 'file', accept: '.apk' });
  const show = () => file.replaceChildren(v.direct.file ? `Version ${v.direct.latest}, ${(v.direct.size / 1048576).toFixed(1)} MB` : 'No file yet');
  const name = h('input', { maxLength: 20, value: v.name, placeholder: '1.2.0', oninput: (e) => (v.name = e.target.value) });
  show();
  pick.addEventListener('change', act(async () => {
    if (!pick.files[0]) return;
    toast('Uploading…');
    const form = new FormData(); form.append('file', pick.files[0]);
    const { name: label, ...f } = await api('POST', '/app-file', form);
    v.direct = { ...v.direct, ...f }; v.name = label || v.name; name.value = v.name; show(); toast('Uploaded. Save to offer it.');
  }));
  return h('form', { onsubmit: act(async () => { await api('PUT', '/settings/update', { value: v }); toast('Saved'); render(); }) },
    h('div', { className: 'top' }, h('h1', {}, 'App updates')),
    h('p', { className: 'muted' }, 'People on an older version see the update inside the app. Below the oldest version allowed, the app opens on the update page. Orders and logins stay open to them.'),
    h('div', { className: 'card stack' }, h('h2', {}, 'What is new'), field('Version name', name), field('Notes', h('textarea', { maxLength: 600, value: v.notes, oninput: (e) => (v.notes = e.target.value) }), 'One change per line. Shown in the app.')),
    h('div', { className: 'card stack' }, h('h2', {}, 'File you share (APK)'), file, field('Upload a new file', pick, 'It must be signed with the same key as the installed app, or phones refuse it.'), n('direct', 'min', 'Oldest version allowed', '0 lets every version in. This is the version code, such as 6.')),
    h('div', { className: 'card stack' }, h('h2', {}, 'Play Store copy'), n('play', 'latest', 'Newest version on Google Play', 'Enter it after Google has published it. Phones get it from Google Play.'), n('play', 'min', 'Oldest version allowed')),
    h('div', { className: 'bar' }, h('button', { className: 'go' }, 'Save')));
}

addEventListener('hashchange', render);
render();
