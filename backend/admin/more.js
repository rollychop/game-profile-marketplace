import { act, api, ask, check, field, h, select, toast } from './lib.js';

const lines = (v) => v.split('\n').map((x) => x.trim()).filter(Boolean);

// Games ------------------------------------------------------------------
const KINDS = [['number', 'Number'], ['text', 'Text'], ['list', 'List of items'], ['choice', 'One of a few'], ['yesno', 'Yes or no']];
const PLACES = [['fact', 'Profile page only'], ['stat', 'Big number on cards'], ['chip', 'Tag on cards'], ['award', 'Award medal']];
const placesFor = (kind) => PLACES.filter(([p]) => p === 'fact' || p === 'stat' || (p === 'award' ? kind === 'list' : ['list', 'choice'].includes(kind)));

export async function games(arg, _, { meta, reload, go }) {
  if (!arg) return [
    h('div', { className: 'top' }, h('h1', {}, 'Games'), h('a', { className: 'btn go', href: '#/games/new' }, 'Add game')),
    h('div', { className: 'card' }, meta.games.length ? meta.games.map((g) => h('a', { className: 'item', href: `#/games/${g.id}` },
      h('span', { className: 'grow' }, h('b', {}, g.name), h('span', { className: 'muted small' }, `${g.fields.length} fields, ${g.ranks.length} ranks`)),
      h('span', { className: `tag ${g.mode === 'sale' ? 'ok' : ''}` }, g.mode === 'sale' ? 'For sale' : 'Showcase only'), !g.active && h('span', { className: 'tag bad' }, 'Hidden'))) : h('p', { className: 'muted' }, 'No games yet.')),
  ];
  const isNew = arg === 'new';
  const old = meta.games.find((g) => g.id === arg);
  if (!isNew && !old) return h('p', {}, 'This game does not exist.');
  const g = structuredClone(old ?? { id: '', name: '', prefix: '', active: true, mode: 'showcase', permission: '', ranks: [], fields: [] });
  const set = (k) => (e) => (g[k] = e.target.value);
  const permission = field('Where the publisher allows selling accounts', h('textarea', { maxLength: 500, value: g.permission, oninput: set('permission') }), 'Paste the link and the exact words. Selling stays off without this. Get legal advice before you turn it on.');
  permission.hidden = g.mode !== 'sale';
  const box = h('div', { className: 'stack' });
  const draw = () => box.replaceChildren(...g.fields.map((f, i) => {
    const move = (d) => { [g.fields[i], g.fields[i + d]] = [g.fields[i + d], g.fields[i]]; draw(); };
    return h('div', { className: 'card stack' },
      h('div', { className: 'grid' },
        field('Label', h('input', { required: true, maxLength: 30, value: f.label, onchange: (e) => { f.label = e.target.value; if (!f.key) { f.key = keyOf(f.label, g.fields); draw(); } } })),
        field('Kind', select(f.kind, KINDS, (e) => { f.kind = e.target.value; if (!placesFor(f.kind).some(([p]) => p === f.place)) f.place = 'fact'; draw(); })),
        field('Shown as', select(f.place, placesFor(f.kind), (e) => (f.place = e.target.value)))),
      f.kind === 'choice' && field('Options', h('textarea', { required: true, value: f.options.join('\n'), oninput: (e) => (f.options = lines(e.target.value)) }), 'One per line'),
      h('div', { className: 'row' }, ['number', 'choice', 'yesno'].includes(f.kind) && check('People can filter by it', f.filter, (e) => (f.filter = e.target.checked)), h('span', { className: 'grow' }),
        h('button', { type: 'button', disabled: i === 0, ariaLabel: `Move ${f.label} up`, onclick: () => move(-1) }, '↑'), h('button', { type: 'button', disabled: i === g.fields.length - 1, ariaLabel: `Move ${f.label} down`, onclick: () => move(1) }, '↓'),
        h('button', { type: 'button', className: 'danger', onclick: () => { g.fields.splice(i, 1); draw(); } }, 'Remove')));
  }));
  draw();
  return h('form', { onsubmit: act(async () => {
    if (old?.mode === 'sale' && (g.mode !== 'sale' || !g.active) && !(await ask('Stop selling this game?', () => ({ body: h('p', {}, 'Unpaid orders are cancelled now. Payments already sent for checking are still honoured. Money that arrives later is returned.'), value: () => true }), 'Stop selling', true))) return;
    const r = await api(isNew ? 'POST' : 'PUT', isNew ? '/games' : `/games/${g.id}`, g);
    toast(r.cancelled ? `Saved. ${r.cancelled} unpaid orders were cancelled.` : 'Game saved'); go('#/games'); reload();
  }) },
    h('div', { className: 'top' }, h('h1', {}, isNew ? 'New game' : g.name)),
    h('div', { className: 'card stack' }, h('div', { className: 'grid' },
      field('Name', h('input', { required: true, maxLength: 30, value: g.name, oninput: set('name') })),
      field('Short id', h('input', { required: true, disabled: !isNew, pattern: '[a-z][a-z0-9\\-]{1,19}', value: g.id, oninput: set('id') }), 'Small letters. It cannot change later.'),
      field('Code prefix', h('input', { required: true, pattern: '[A-Z]{2,4}', value: g.prefix, oninput: set('prefix') }), 'Profiles get codes like AB-0001.')),
      check('Show in the app', g.active, (e) => (g.active = e.target.checked)),
      field('What people can do', select(g.mode, [['showcase', 'Look and compare only'], ['sale', 'Buy profiles']], (e) => { g.mode = e.target.value; permission.hidden = g.mode !== 'sale'; })), permission,
      field('Ranks, lowest first', h('textarea', { value: g.ranks.join('\n'), oninput: (e) => (g.ranks = lines(e.target.value)) }), 'One per line')),
    h('h2', {}, 'Profile fields'), h('p', { className: 'muted' }, 'Every profile has a level and a rank. Add anything else here. Removing a field hides its values but keeps them.'), box,
    h('p', {}, h('button', { type: 'button', onclick: () => { g.fields.push({ key: '', label: '', kind: 'number', place: 'fact', options: [], filter: false }); draw(); } }, 'Add field')),
    h('div', { className: 'bar' }, h('button', { className: 'go' }, 'Save game'), h('a', { className: 'btn', href: '#/games' }, 'Cancel')));
}
function keyOf(label, fields) {
  const words = label.toLowerCase().replace(/[^a-z0-9 ]/g, '').trim().split(/\s+/).filter(Boolean);
  let key = words.map((w, i) => (i ? w[0].toUpperCase() + w.slice(1) : w)).join('').replace(/^[^a-z]+/, '').slice(0, 26) || 'field';
  for (let n = 2, base = key; key in {} || fields.some((f) => f.key === key); n++) key = `${base}${n}`;
  return key;
}

// Tournaments --------------------------------------------------------------
const STATE = { draft: 'Draft', open: 'Open for entries', live: 'Live now', done: 'Finished', cancelled: 'Cancelled' };
const local = (ms) => new Date(ms - new Date(ms).getTimezoneOffset() * 60_000).toISOString().slice(0, 16);

export async function tournaments(arg, _, { meta, go }) {
  if (!arg) {
    const { items } = await api('GET', '/events');
    return [
      h('div', { className: 'top' }, h('h1', {}, 'Tournaments'), h('a', { className: 'btn go', href: '#/events/new' }, 'Add tournament')),
      h('p', { className: 'muted' }, 'Entry is always free. Indian law bans games where people pay to win money, so there is no entry fee here.'),
      h('div', { className: 'card' }, items.length ? items.map((e) => h('a', { className: 'item', href: `#/events/${e.id}` }, h('span', { className: 'grow' }, h('b', {}, e.title), h('span', { className: 'muted small' }, `${e.gameName} · ${new Date(e.startsAt).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' })} · ${e.joined} of ${e.slots} joined`)), h('span', { className: `tag ${e.status === 'live' ? 'ok' : ''}` }, STATE[e.status]))) : h('p', { className: 'muted' }, 'No tournaments yet.')),
    ];
  }
  if (!meta.games.length) return h('div', { className: 'card' }, 'Add a game first.');
  const id = arg === 'new' ? null : Number(arg);
  const e = id ? await api('GET', `/events/${id}`) : { title: '', game: meta.games[0].id, startsAt: Date.now() + 86_400_000, slots: 32, format: '', prize: '', rules: '', status: 'draft', imageId: null, results: [], entries: [] };
  const text = (k, label, max, hint, big) => field(label, h(big ? 'textarea' : 'input', { maxLength: max, value: e[k], oninput: (x) => (e[k] = x.target.value) }), hint);
  return h('form', { onsubmit: act(async () => {
    await api(id ? 'PUT' : 'POST', id ? `/events/${id}` : '/events', { title: e.title, game: e.game, startsAt: e.startsAt, slots: e.slots, format: e.format, prize: e.prize, rules: e.rules, status: e.status, image: e.imageId, results: e.results });
    toast('Tournament saved'); go('#/events');
  }) },
    h('div', { className: 'top' }, h('h1', {}, id ? e.title : 'New tournament')),
    h('div', { className: 'card stack' }, text('title', 'Title', 60),
      h('div', { className: 'grid' }, field('Game', select(e.game, meta.games.map((g) => [g.id, g.name]), (x) => (e.game = x.target.value))),
        field('Starts', h('input', { type: 'datetime-local', required: true, value: local(e.startsAt), onchange: (x) => (e.startsAt = new Date(x.target.value).getTime()) })),
        field('Places', h('input', { type: 'number', min: 2, max: 10000, required: true, value: e.slots, oninput: (x) => (e.slots = Math.round(Number(x.target.value))) })),
        field('State', select(e.status, Object.entries(STATE), (x) => (e.status = x.target.value)), 'Players are told when it starts, ends or is cancelled.')),
      h('div', { className: 'grid' }, text('format', 'Format', 40, 'For example: Squads of 4'), text('prize', 'Prize', 80, 'A badge or a mention. Ask a lawyer before any cash prize.')), text('rules', 'Rules', 2000, '', true)),
    h('div', { className: 'card' }, field('Results, best first', h('textarea', { value: e.results.map((r) => [r.player, r.score].filter(Boolean).join(', ')).join('\n'), oninput: (x) => (e.results = lines(x.target.value).map((l) => { const [player, ...s] = l.split(','); return { player: player.trim(), score: s.join(',').trim() }; })) }), 'One per line: player, score')),
    e.entries.length > 0 && h('div', { className: 'card' }, h('h2', {}, `${e.entries.length} joined`), h('p', {}, e.entries.map((x) => x.player).join(', '))),
    h('div', { className: 'bar' }, h('button', { className: 'go' }, 'Save tournament'), h('a', { className: 'btn', href: '#/events' }, 'Cancel')));
}

// Look ---------------------------------------------------------------------
const COLORS = { bg: 'Background', surface: 'Cards', raised: 'Raised parts', line: 'Thin lines', outline: 'Borders', text: 'Text', muted: 'Quiet text', accent: 'Main colour', onAccent: 'Text on main colour', checked: 'Good', pending: 'Waiting', danger: 'Problem' };

export async function look(_, __, { meta }) {
  let { value: t } = await api('GET', '/settings/theme');
  const form = h('div'), phone = h('div', { className: 'phone' });
  const paint = () => { phone.style.background = t.colors.bg; phone.style.color = t.colors.text; phone.replaceChildren(preview(SAMPLE, t)); };
  const range = (k, label, min, max, step, unit) => { const out = h('b', {}, `${t[k]}${unit}`); return field(h('span', {}, `${label}: `, out), h('input', { type: 'range', min, max, step, value: t[k], oninput: (e) => { t[k] = Number(e.target.value); out.textContent = `${t[k]}${unit}`; paint(); } })); };
  const draw = () => {
    form.replaceChildren(
      h('div', { className: 'card' }, h('h2', {}, 'Start from'), h('div', { className: 'row' }, Object.entries(meta.presets).map(([name, p]) => h('button', { type: 'button', onclick: () => { t = structuredClone(p); draw(); } }, name)))),
      h('div', { className: 'card stack' }, h('h2', {}, 'Colours'), h('div', { className: 'grid' }, Object.entries(COLORS).map(([k, label]) => field(label, h('input', { type: 'color', value: t.colors[k], oninput: (e) => { t.colors[k] = e.target.value; paint(); } }))))),
      h('div', { className: 'card stack' }, h('h2', {}, 'Shape and size'), range('corner', 'Card corners', 0, 24, 1, ''), range('buttonCorner', 'Button corners', 0, 28, 1, ''), range('textScale', 'Text size', 0.9, 1.2, 0.05, '×'), range('spacing', 'Spacing', 0.75, 1.4, 0.05, '×'), check('Ticket cut on cards', t.ticket, (e) => { t.ticket = e.target.checked; })));
    paint();
  };
  draw();
  return [h('div', { className: 'top' }, h('h1', {}, 'Look')), h('p', { className: 'muted' }, 'The app changes the next time it opens. Colours that are hard to read are refused.'), h('div', { className: 'split' }, form, phone),
    h('div', { className: 'bar' }, h('button', { className: 'go', onclick: act(async () => { ({ value: t } = await api('PUT', '/settings/theme', { value: t })); draw(); toast('Look saved'); }) }, 'Save look'))];
}
const SAMPLE = { type: 'column', pad: 16, gap: 14, children: [
  { type: 'text', text: 'SQ-0007  Sample Squad', style: 'label', color: 'muted' }, { type: 'text', text: 'Collector with five suits', style: 'hero' }, { type: 'text', text: '₹12,499', style: 'title', color: 'accent' }, { type: 'mark', text: 'Checked by us', color: 'checked' },
  { type: 'column', bg: 'surface', border: true, pad: 16, gap: 8, children: [{ type: 'text', text: 'A card', style: 'strong' }, { type: 'text', text: 'Quiet text on a card.', style: 'body', color: 'muted' }, { type: 'mark', text: 'Waiting', color: 'pending' }, { type: 'mark', text: 'Problem', color: 'danger' }] },
  { type: 'button', text: 'Main button', look: 'main' }, { type: 'button', text: 'Other button', look: 'plain' }] };

// Screens --------------------------------------------------------------------
export async function screens() {
  const [{ value: all }, { value: t }] = await Promise.all([api('GET', '/settings/screens'), api('GET', '/settings/theme')]);
  const phone = h('div', { className: 'phone' }), box = h('div'), listing = h('input', { type: 'number', min: 1, value: 1 });
  Object.assign(phone.style, { background: t.colors.bg, color: t.colors.text });
  let name = Object.keys(all)[0];
  const draw = () => {
    const s = all[name];
    const code = h('textarea', { rows: 26, className: 'code', spellcheck: false, value: JSON.stringify(s.root, null, 2), ariaLabel: 'Blocks' });
    const read = () => { try { s.root = JSON.parse(code.value); } catch (e) { throw new Error(`That is not valid JSON: ${e.message}`); } };
    const show = async () => { read(); const r = await api('POST', '/screens/preview', { root: s.root, listing: name === 'listing' ? Number(listing.value) : undefined }); phone.replaceChildren(r.root ? preview(r.root, t) : 'Nothing to show'); };
    box.replaceChildren(
      h('div', { className: 'card stack' }, h('div', { className: 'row' }, h('div', { className: 'grow' }, field('Screen', select(name, Object.keys(all).map((k) => [k, k === 'listing' ? 'Profile page' : all[k].title || k]), (e) => { try { read(); name = e.target.value; draw(); } catch (x) { toast(x.message, true); e.target.value = name; } }))),
        h('button', { type: 'button', onclick: act(async () => { read(); const n = await ask('New page', () => { const i = h('input', { required: true, pattern: '[a-z][a-z0-9\\-]{0,29}' }); return { body: field('Short name', i, 'Small letters. Link to it from the home page or a button.'), value: () => i.value }; }, 'Create'); if (n && Object.hasOwn(all, n)) throw new Error('A page with this name exists already.'); if (n) { all[n] = { title: n, enabled: false, share: 100, root: { type: 'column', pad: 16, gap: 16, children: [{ type: 'text', text: 'New page', style: 'hero' }] } }; name = n; draw(); } }) }, 'New page')),
        check('Use the server version', s.enabled, (e) => (s.enabled = e.target.checked)),
        name === 'listing' ? [field('Share of phones that get it (%)', h('input', { type: 'number', min: 0, max: 100, value: s.share, oninput: (e) => (s.share = Math.round(Number(e.target.value))) }), 'The rest see the built-in page. The app always adds its own price, risk notice and buy button on profiles for sale.'), field('Profile number for the preview', listing)] : field('Title', h('input', { maxLength: 40, value: s.title, oninput: (e) => (s.title = e.target.value) }))),
      h('div', { className: 'card stack' }, h('h2', {}, 'Blocks'), h('p', { className: 'muted small' }, 'column, row, text, image, button, mark, chip, meter, divider, space, each, native. Fill in data with {{listing.title}}. See docs/SCREENS.md.'), code,
        h('div', { className: 'row' }, h('button', { type: 'button', onclick: act(show) }, 'Preview'), h('button', { type: 'button', className: 'go', onclick: act(async () => { read(); const r = await api('PUT', '/settings/screens', { value: all }); Object.assign(all, r.value); draw(); toast('Screens saved'); }) }, 'Save screens'),
          !['listing', 'about'].includes(name) && h('button', { type: 'button', className: 'danger', onclick: () => { delete all[name]; name = Object.keys(all)[0]; draw(); toast('Removed. Save to confirm.'); } }, 'Remove page'))));
    show().catch((e) => phone.replaceChildren(e.message));
  };
  draw();
  return [h('div', { className: 'top' }, h('h1', {}, 'Screens')), h('p', { className: 'muted' }, 'An experiment: these screens are drawn from the server, with no app update. If one fails, the app shows its built-in version.'), h('div', { className: 'split' }, box, phone)];
}

/** Rough picture of what the app draws. */
export function preview(n, t) {
  const e = draw(n, t);
  if (n.weight) e.style.flex = `${n.weight} 1 0`;
  return e;
}
function draw(n, t) {
  const c = (k, d) => t.colors[k ?? d], px = (v) => `${Math.round((v ?? 0) * t.spacing)}px`;
  const kids = () => (n.children ?? []).map((k) => preview(k, t));
  const el = (style, ...k) => { const e = h('div', {}, ...k); Object.assign(e.style, style); return e; };
  const box = { padding: px(n.pad), gap: px(n.gap), display: 'flex', background: n.bg ? c(n.bg) : '', border: n.border ? `1px solid ${c('line')}` : '', borderRadius: n.bg || n.border ? `${t.corner}px` : '' };
  const size = { hero: 30, title: 24, price: 20, stat: 20, strong: 16, body: 15, small: 13, label: 12 };
  switch (n.type) {
    case 'column': return el({ ...box, flexDirection: 'column', alignItems: { center: 'center', end: 'flex-end' }[n.align] ?? 'stretch' }, ...kids());
    case 'row': return el({ ...box, alignItems: 'center', flexWrap: n.wrap ? 'wrap' : 'nowrap', overflowX: n.scroll ? 'auto' : '', justifyContent: { between: 'space-between', center: 'center', end: 'flex-end' }[n.align] ?? '' }, ...kids());
    case 'text': return el({ color: c(n.color, 'text'), fontSize: `${(size[n.style] ?? 15) * t.textScale}px`, lineHeight: 1.25, fontWeight: ['body', 'small'].includes(n.style ?? 'body') ? 500 : 750, textAlign: n.align ?? '' }, n.text);
    case 'mark': return el({ color: c(n.color, 'checked'), fontWeight: 700, fontSize: '13px' }, `● ${n.text}`);
    case 'chip': return el({ border: `1px solid ${c('outline')}`, borderRadius: `${t.buttonCorner}px`, padding: '6px 10px', fontSize: '13px' }, n.text);
    case 'button': return el({ background: n.look === 'main' ? c('accent') : '', color: n.look === 'main' ? c('onAccent') : c('text'), border: n.look === 'plain' ? `1px solid ${c('outline')}` : '', borderRadius: `${t.buttonCorner}px`, padding: '14px', textAlign: 'center', fontWeight: 700 }, n.text);
    case 'image': { const i = h('img', { src: n.url, alt: '' }); i.style.width = '100%'; return i; }
    case 'meter': return el({ background: c('raised'), height: '6px' }, el({ background: c(n.color, 'accent'), height: '6px', width: `${Math.min(100, (100 * n.value) / (n.max || 1))}%` }));
    case 'divider': return el({ borderTop: `1px solid ${c('line')}` });
    case 'space': return el({ height: `${n.size}px` });
    case 'native': return el({ border: `1px dashed ${c('outline')}`, color: c('muted'), padding: '14px', fontSize: '13px' }, `Built-in part: ${n.name.replace('_', ' ')}`);
    default: return el({});
  }
}
