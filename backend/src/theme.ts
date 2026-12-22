import { z } from 'zod';

const hex = z.string().regex(/^#[0-9A-Fa-f]{6}$/, 'Use a colour like #1A2B3C').transform((s) => s.toUpperCase());
const names = ['bg', 'surface', 'raised', 'line', 'outline', 'text', 'muted', 'accent', 'onAccent', 'checked', 'pending', 'danger'] as const;
type ColorName = (typeof names)[number];

export function contrast(a: string, b: string): number {
  const lum = (h: string) => {
    const [r, g, bl] = [1, 3, 5].map((i) => { const c = parseInt(h.slice(i, i + 2), 16) / 255; return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4; }) as [number, number, number];
    return 0.2126 * r + 0.7152 * g + 0.0722 * bl;
  };
  const [x, y] = [lum(a), lum(b)].sort((p, q) => q - p) as [number, number];
  return (x + 0.05) / (y + 0.05);
}

/** Pairs that carry text or meaning. A look that people cannot read is refused. */
const PAIRS: [ColorName, ColorName, number][] = [
  ['text', 'bg', 4.5], ['text', 'surface', 4.5], ['text', 'raised', 4.5], ['muted', 'bg', 4.5], ['muted', 'surface', 4.5], ['onAccent', 'accent', 4.5],
  ['accent', 'bg', 4.5], ['accent', 'surface', 4.5], ['checked', 'surface', 4.5], ['pending', 'surface', 4.5], ['danger', 'surface', 4.5], ['outline', 'surface', 3],
  // Server-driven layouts can put these on the page or on raised parts too.
  ['muted', 'raised', 4.5], ['accent', 'raised', 4.5], ['checked', 'bg', 4.5], ['checked', 'raised', 4.5], ['pending', 'bg', 4.5], ['pending', 'raised', 4.5], ['danger', 'bg', 4.5], ['danger', 'raised', 4.5],
];

export const theme = z.object({
  colors: z.object(Object.fromEntries(names.map((n) => [n, hex])) as Record<ColorName, typeof hex>),
  /** dp */
  corner: z.number().int().min(0).max(24),
  buttonCorner: z.number().int().min(0).max(28),
  /** Multiplies our type sizes. The phone's own text size still applies on top. */
  textScale: z.number().min(0.9).max(1.2),
  /** Multiplies the gaps between things. */
  spacing: z.number().min(0.75).max(1.4),
  /** The tear line and side notches on cards. */
  ticket: z.boolean(),
}).superRefine((t, ctx) => {
  for (const [a, b, min] of PAIRS) {
    const c = contrast(t.colors[a], t.colors[b]);
    if (c < min) ctx.addIssue({ code: 'custom', path: ['colors', a], message: `${a} on ${b} is too hard to read (${c.toFixed(1)}, needs ${min})` });
  }
});
export type Theme = z.infer<typeof theme>;

export const PRESETS: Record<string, Theme> = {
  Night: { colors: { bg: '#111412', surface: '#1D231F', raised: '#2B332D', line: '#3A443D', outline: '#849186', text: '#F2EFE6', muted: '#A9B2A8', accent: '#FFB43D', onAccent: '#161100', checked: '#5FD3B0', pending: '#FFD66B', danger: '#FF7A66' }, corner: 4, buttonCorner: 4, textScale: 1, spacing: 1, ticket: true },
  Paper: { colors: { bg: '#F1EFE6', surface: '#FFFFFF', raised: '#E6E3D6', line: '#D3CFBF', outline: '#7C7A6D', text: '#1B1D1A', muted: '#57594F', accent: '#B23A12', onAccent: '#FFFFFF', checked: '#0B6B4F', pending: '#7A5200', danger: '#B3261E' }, corner: 2, buttonCorner: 2, textScale: 1, spacing: 1, ticket: true },
  Harbour: { colors: { bg: '#0F1720', surface: '#182430', raised: '#243443', line: '#33475A', outline: '#8095A8', text: '#EEF3F7', muted: '#A6B5C3', accent: '#7FD6E8', onAccent: '#06212A', checked: '#8BE0A4', pending: '#FFD27A', danger: '#FF8F85' }, corner: 14, buttonCorner: 26, textScale: 1, spacing: 1.1, ticket: false },
};
