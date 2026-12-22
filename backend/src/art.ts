import sharp from 'sharp';

/**
 * All pictures in the app are ours: a crest drawn from the profile's own numbers. No game characters, items or screenshots.
 * `tier` runs from 0 to 1 and decides how rich the crest looks.
 */
export function artSvg(o: { seed: number; level: number; tier: number; view: number }): string {
  let x = (o.seed * 7919 + o.view * 104729 + 17) >>> 0 || 1;
  const rnd = () => ((x = (x * 1664525 + 1013904223) >>> 0) / 2 ** 32);
  for (let i = 0; i < 4; i++) rnd();
  const pals = [['#17352C', '#5FD3B0', '#E9DFC7'], ['#40280F', '#FFB43D', '#F9EBD2'], ['#232B45', '#8FB0F0', '#EDF1FA'], ['#45201C', '#FF7A66', '#FBE3DB'], ['#2E3513', '#CBDB6A', '#F4F6DF'], ['#3A1F3A', '#E59BE0', '#F8E9F7']];
  const [bg, hi, pale] = pals[(o.seed * 5 + 1) % pals.length] as [string, string, string];
  const cx = [800, 480, 1120][o.view % 3]!, cy = 360;
  const poly = (n: number, r: number, turn = 0) => Array.from({ length: n }, (_, i) => { const a = turn + (i / n) * Math.PI * 2 - Math.PI / 2; return `${(cx + Math.cos(a) * r).toFixed(1)},${(cy + Math.sin(a) * r).toFixed(1)}`; }).join(' ');
  const star = (n: number, r: number, k: number) => Array.from({ length: n * 2 }, (_, i) => { const a = (i / n) * Math.PI - Math.PI / 2; const q = i % 2 ? r * k : r; return `${(cx + Math.cos(a) * q).toFixed(1)},${(cy + Math.sin(a) * q).toFixed(1)}`; }).join(' ');
  const sides = [5, 6, 8, 7][Math.floor(rnd() * 4)]!;
  const rays = 12 + Math.floor(rnd() * 3) * 6;
  const beams = Array.from({ length: rays }, (_, i) => { const a = (i / rays) * Math.PI * 2; const w = Math.PI / rays / 2; return `<path d="M${cx} ${cy}L${cx + Math.cos(a - w) * 1500} ${cy + Math.sin(a - w) * 1500}L${cx + Math.cos(a + w) * 1500} ${cy + Math.sin(a + w) * 1500}Z" fill="${hi}" opacity="${i % 2 ? 0.07 : 0.14}"/>`; }).join('');
  const wings = Array.from({ length: Math.round(o.tier * 5) }, (_, i) => [-1, 1].map((s) => `<path d="M${cx + s * (190 + i * 6)} ${cy + 70 - i * 48}l${s * (170 - i * 16)} ${-58 + i * 4}l${s * -26} 48l${s * (-150 + i * 14)} 42z" fill="${i % 2 ? pale : hi}"/>`).join('')).join('');
  const pips = Math.max(1, Math.round(o.tier * 5));
  const stars = Array.from({ length: pips }, (_, i) => { const px = cx + (i - (pips - 1) / 2) * 62; return `<path d="M${px} 590l12 24 27 4-19 19 4 27-24-13-24 13 4-27-19-19 27-4z" fill="${hi}"/>`; }).join('');
  const inner = [
    `<polygon points="${star(sides, 118, 0.52)}" fill="${bg}"/>`,
    `<polygon points="${poly(sides, 112, Math.PI / sides)}" fill="none" stroke="${bg}" stroke-width="20"/><circle cx="${cx}" cy="${cy}" r="42" fill="${bg}"/>`,
    `<path d="M${cx - 88} ${cy + 30}l88-92 88 92v44l-88-92-88 92zM${cx - 60} ${cy + 84}l60-62 60 62v34l-60-62-60 62z" fill="${bg}"/>`,
  ][Math.floor(rnd() * 3)];
  return `<svg xmlns="http://www.w3.org/2000/svg" width="1600" height="720"><rect width="1600" height="720" fill="${bg}"/>${beams}${wings}
<polygon points="${poly(sides, 232)}" fill="${pale}"/><polygon points="${poly(sides, 208)}" fill="${bg}"/><polygon points="${poly(sides, 190)}" fill="${hi}"/>${inner}${stars}</svg>`;
}
export const artwork = (o: Parameters<typeof artSvg>[0]) => sharp(Buffer.from(artSvg(o))).png().toBuffer();
