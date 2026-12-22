/** Original placeholder "inventory screenshot" art, so the repo and dummy data hold no publisher images. */
export function artSvg(o: { seed: number; title: string; level: number; rank: string; items: string[]; view: number }) {
  let x = (o.seed * 7919 + o.view * 104729) >>> 0 || 1;
  const rnd = () => ((x = (x * 1664525 + 1013904223) >>> 0) / 2 ** 32);
  const pal = [['#20332B', '#5FD3B0', '#E9DFC7'], ['#3A2A1C', '#FFB43D', '#F6E7CC'], ['#2B2F3D', '#8FA7D9', '#EDEFF5'], ['#3B2323', '#FF7A66', '#F7DFD6'], ['#2F3320', '#C6D36B', '#F1F2DC']][o.seed % 5]!;
  const [bg, hi, pale] = pal as [string, string, string];
  const esc = (s: string) => s.replace(/[<>&"]/g, '');
  const cells = Array.from({ length: 12 }, (_, i) => {
    const cx = 660 + (i % 4) * 225, cy = 130 + Math.floor(i / 4) * 205, k = Math.floor(rnd() * 4), rare = rnd() > 0.55;
    const c = rare ? hi : pale;
    const shape = [
      `<path d="M${cx + 25} ${cy + 105}h115l18-22h16v34h-52l-12 28h-22l6-28h-69z" fill="${c}"/>`,
      `<path d="M${cx + 70} ${cy + 35}l28 0 30 22-14 24-8-5v58h-44v-58l-8 5-14-24z" fill="${c}"/>`,
      `<path d="M${cx + 40} ${cy + 98}l22-34h72l24 34v24h-118z" fill="${c}"/><circle cx="${cx + 66}" cy="${cy + 124}" r="14" fill="${bg}"/><circle cx="${cx + 134}" cy="${cy + 124}" r="14" fill="${bg}"/>`,
      `<path d="M${cx + 100} ${cy + 32}l42 24v44l-42 30-42-30v-44z" fill="${c}"/>`,
    ][k];
    return `<rect x="${cx}" y="${cy}" width="205" height="185" fill="#000" fill-opacity=".28" stroke="${c}" stroke-opacity="${rare ? 0.9 : 0.25}" stroke-width="3"/>${shape}<text x="${cx + 12}" y="${cy + 172}" font-size="19" fill="${pale}" opacity=".85">${esc((o.items[(i + o.view * 3) % Math.max(1, o.items.length)] ?? 'Item').slice(0, 19))}</text>`;
  }).join('');
  const s = 0.9 + rnd() * 0.2;
  return `<svg xmlns="http://www.w3.org/2000/svg" width="1600" height="720" font-family="DejaVu Sans, sans-serif"><rect width="1600" height="720" fill="${bg}"/>
<path d="M0 720L${380 + rnd() * 160} 0H620L${300 + rnd() * 80} 720z" fill="${hi}" opacity=".16"/>
<g transform="translate(310 400) scale(${s})"><ellipse cx="0" cy="285" rx="170" ry="26" fill="#000" opacity=".35"/>
<path d="M-62-250q62-62 124 0v62q-62 46-124 0z" fill="${pale}"/><path d="M-62-222h124v30h-124z" fill="${bg}"/>
<path d="M-112-150L-50-178H50L112-150 134 40 88 48 72-60V80H-72V-60L-88 48-134 40z" fill="${hi}"/><path d="M-72 80H72L84 280H18L0 130-18 280H-84z" fill="${pale}" opacity=".85"/>
<path d="M-150-6h250l34-26h30v58h-96l-22 44h-34l10-44h-172z" fill="#0B0D0C"/></g>
<text x="40" y="62" font-size="30" font-weight="700" fill="${pale}">${esc(o.title.slice(0, 26))}</text><text x="40" y="98" font-size="22" fill="${pale}" opacity=".75">Level ${o.level}  ${esc(o.rank)}</text>
<text x="660" y="86" font-size="30" font-weight="700" fill="${pale}">${['Inventory', 'Weapons', 'Collection', 'Season history'][o.view % 4]}</text>${cells}</svg>`;
}
