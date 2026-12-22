import type { Listings } from './listings.js';
import { listingQuery } from './listings.js';
import type { HomeSection, Settings } from './settings.js';

/** Turns the stored layout into sections the app can draw without further calls. */
export function buildHome(settings: Settings, listings: Listings) {
  const ads = settings.get('general').adsEnabled;
  const fill = (s: HomeSection) => {
    const { enabled: _, ...rest } = s;
    switch (s.type) {
      case 'game_switch':
        return { ...rest, games: listings.counts() };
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
