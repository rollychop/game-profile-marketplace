import type { Client } from './client.js';
import type { Events } from './events.js';
import type { Listings } from './listings.js';
import { listingQuery } from './listings.js';
import type { Services } from './app.js';
import { type Node, fill as fillNode, inShare } from './screens.js';
import type { HomeSection, Settings } from './settings.js';

/** Older versions draw an empty box where an ad goes. */
const FIRST_WITH_ADS = 7;

/** What this copy of the app needs to show ads, or null for none. */
export function adsFor(settings: Settings, { channel, version }: Client) {
  const { enabled, test, unit, personalised, channels, browse } = settings.get('ads');
  if (!enabled || version < FIRST_WITH_ADS || !(channels as string[]).includes(channel)) return null;
  const { enabled: inBrowse, ...rule } = browse;
  return { network: 'admob', test, unit, personalised, browse: inBrowse ? rule : null };
}

/** Turns the stored layout into sections the app can draw without further calls. */
export function buildHome(settings: Settings, listings: Listings, events: Events, client: Client) {
  const ads = adsFor(settings, client);
  const fill = (s: HomeSection) => {
    const { enabled: _, ...rest } = s;
    switch (s.type) {
      case 'game_switch':
        return { ...rest, games: listings.counts() };
      case 'events': {
        const items = events.list().filter((e) => e.status === 'open' || e.status === 'live').slice(0, s.limit);
        return items.length ? { ...rest, items } : null;
      }
      case 'blocks': {
        const root = fillNode(s.root, { games: listings.counts(), appName: settings.get('general').appName });
        return root && { ...rest, root };
      }
      case 'ranking':
      case 'listing_rail':
      case 'listing_list': {
        const { items } = listings.search({ ...listingQuery.parse({ hideSold: 'true' }), ...s.query });
        return items.length ? { ...rest, items } : null;
      }
      case 'ad_slot':
        return ads ? rest : null;
      default:
        return rest;
    }
  };
  return { sections: settings.get('home').filter((s) => s.enabled).map(fill).filter((s) => s !== null) };
}

/** What this copy of the app should know about newer versions. Nobody is locked out by a version they cannot get. */
function updateFor(s: Services, { channel }: Client) {
  const u = s.settings.get('update');
  if (channel === 'ios') return { min: 1, update: null };
  const c = u[channel];
  const file = channel === 'direct' && u.direct.file ? { url: `${s.cfg.publicUrl}/downloads/${u.direct.file}`, size: u.direct.size, sha256: u.direct.sha256 } : {};
  return { min: Math.max(1, Math.min(c.min, c.latest)), update: c.latest ? { version: c.latest, name: u.name, notes: u.notes, ...file } : null };
}

export function buildConfig(s: Services, install = '', client: Client = { channel: 'direct', version: 1 }) {
  const { min, update } = updateFor(s, client);
  const screens = Object.entries(s.settings.get('screens')).filter(([k, v]) => v.enabled && (k !== 'listing' || inShare(install, k, v.share))).map(([k]) => k);
  const g = s.settings.get('general');
  return {
    appName: g.appName, tabs: g.tabs, theme: s.settings.get('theme'), screens,
    games: s.games.active().map(({ id, name, ranks, mode, fields }) => ({
      id, name, ranks, mode,
      filters: fields.filter((f) => f.filter && (f.kind === 'number' || f.kind === 'choice' || f.kind === 'yesno')).map(({ key, label, kind, options }) => ({ key, label, kind, options })),
    })),
    loginTypes: g.loginTypes, supportUrl: g.supportUrl, handoverHours: g.handoverHours, minAppVersion: min, update, ads: adsFor(s.settings, client),
  };
}

/** Null means: show the native screen. `install` decides who is in a partial rollout; leave it out to skip that check. */
export function buildScreen(s: Services, name: string, listingId?: number, install?: string) {
  const all = s.settings.get('screens');
  const screen = Object.hasOwn(all, name) ? all[name] : undefined;
  if (!screen?.enabled) return null;
  if (name === 'listing' && (!listingId || (install !== undefined && !inShare(install, name, screen.share)))) return null;
  const root = fillScreen(s, screen.root, listingId);
  return root && { title: screen.title, root };
}

export function fillScreen(s: Services, root: Node, listingId?: number) {
  const listing = listingId ? s.listings.detail(listingId) : undefined;
  return fillNode(root, {
    games: s.listings.counts(), appName: s.settings.get('general').appName,
    ...(listing ? { listing: { ...listing, priceLabel: listing.forSale ? 'Price' : 'Worth', priceText: `₹${listing.price.toLocaleString('en-IN')}` } } : {}),
  });
}
