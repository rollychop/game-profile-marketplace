/** Per-game fields. The CMS form, card stats and detail groups are all built from this, so a new game is one entry. */
export interface Field {
  key: string;
  label: string;
  kind: 'number' | 'text' | 'list';
  /** Shown in the ticket's stat strip, next to level and rank. */
  stat?: string;
  /** Shown as a chip on cards, for example "3 X-Suits". */
  chip?: boolean;
}
export interface Game { id: string; name: string; prefix: string; ranks: string[]; fields: Field[] }

export const GAMES: Game[] = [
  {
    id: 'bgmi', name: 'BGMI', prefix: 'BG',
    ranks: ['Bronze', 'Silver', 'Gold', 'Platinum', 'Diamond', 'Crown', 'Ace', 'Ace Master', 'Ace Dominator', 'Conqueror'],
    fields: [
      { key: 'mythics', label: 'Mythics', kind: 'number', stat: 'MYTHIC' },
      { key: 'xsuits', label: 'X-Suits', kind: 'list', chip: true },
      { key: 'guns', label: 'Upgraded guns', kind: 'list', chip: true },
      { key: 'outfits', label: 'Outfits', kind: 'list' },
      { key: 'vehicles', label: 'Vehicle skins', kind: 'list', chip: true },
      { key: 'royalPasses', label: 'Royal Passes', kind: 'number' },
      { key: 'uc', label: 'UC balance', kind: 'number' },
      { key: 'popularity', label: 'Popularity', kind: 'text' },
      { key: 'accountYear', label: 'Account since', kind: 'text' },
    ],
  },
  {
    id: 'freefire', name: 'Free Fire', prefix: 'FF',
    ranks: ['Bronze', 'Silver', 'Gold', 'Platinum', 'Diamond', 'Heroic', 'Master', 'Grandmaster'],
    fields: [
      { key: 'evoCount', label: 'Evo guns owned', kind: 'number', stat: 'EVO' },
      { key: 'evoGuns', label: 'Evo guns', kind: 'list', chip: true },
      { key: 'bundles', label: 'Rare bundles', kind: 'list', chip: true },
      { key: 'emotes', label: 'Emotes', kind: 'list', chip: true },
      { key: 'elitePasses', label: 'Elite Passes', kind: 'number' },
      { key: 'prime', label: 'Prime level', kind: 'number' },
      { key: 'diamonds', label: 'Diamonds', kind: 'number' },
      { key: 'pets', label: 'Pets', kind: 'list' },
      { key: 'accountYear', label: 'Account since', kind: 'text' },
    ],
  },
];
export const game = (id: string) => GAMES.find((g) => g.id === id);

export const OWNERSHIP = [
  { key: 'emailIncluded', label: 'Email access included' },
  { key: 'singleLogin', label: 'Only one login linked' },
  { key: 'firstOwner', label: 'Bought from the first owner' },
  { key: 'noBans', label: 'No past bans' },
] as const;
