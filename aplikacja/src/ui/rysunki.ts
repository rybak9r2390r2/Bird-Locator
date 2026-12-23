import { diff, norm360, RAD } from '../dsp/kat';
import { toLocal, type FixResult } from '../miejsce';
import type { Obs } from '../namiary';

export const esc = (s: string) => s.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
const f1 = (n: number) => n.toFixed(1);
const pt = (deg: number, r: number, cx = 150, cy = 150) => `${f1(cx + r * Math.sin(deg * RAD))} ${f1(cy - r * Math.cos(deg * RAD))}`;
export const wedge = (dir: number, half: number, r: number, cx = 150, cy = 150) => {
  const h = Math.min(half, 89);
  return `M${f1(cx)} ${f1(cy)}L${pt(dir - h, r, cx, cy)}A${f1(r)} ${f1(r)} 0 0 1 ${pt(dir + h, r, cx, cy)}z`;
};

export interface Sector { bearing: number; sigma: number; name: string; main: boolean }
/** Tarcza: góra = tam, gdzie patrzysz. Szerokość pola pokazuje niepewność. */
export function dial(heading: number | null, sectors: Sector[]): string {
  const h = heading ?? 0;
  const marks = [['N', 0], ['E', 90], ['S', 180], ['W', 270]] as const;
  return `<svg class="dial" viewBox="-6 -6 312 312" role="img" aria-label="Tarcza kierunku. Ty jesteś w środku, góra to kierunek, w którym patrzysz.">
<circle cx="150" cy="150" r="146" fill="#fff" stroke="#C4D3CF" stroke-width="2"/><circle cx="150" cy="150" r="90" fill="none" stroke="#DCE6E3" stroke-width="2"/>
${sectors.map((s) => `<path d="${wedge(s.bearing - h, Math.max(6, s.sigma), 120)}" fill="${s.main ? '#FF9A3D' : '#E3EAE8'}" stroke="${s.main ? '#8F4300' : '#B4C3BF'}" stroke-width="2"/>`).join('')}
${sectors.map((s) => { const [x, y] = pt(s.bearing - h, 84).split(' '); return `<text x="${x}" y="${y}" dy="5" text-anchor="middle" font-size="14" font-weight="700" fill="#14231F">${esc(s.name)}</text>`; }).join('')}
${heading === null ? '' : marks.map(([l, a]) => { const [x, y] = pt(a - h, 133).split(' '); return `<text x="${x}" y="${y}" dy="5" text-anchor="middle" font-size="14" font-weight="700" fill="${l === 'N' ? '#9A3E00' : '#4A5C57'}">${l}</text>`; }).join('')}
<rect x="136" y="126" width="28" height="48" rx="6" fill="#0B4A3E"/><path d="M150 134l6 9h-12z" fill="#fff"/></svg>`;
}

/** Tarcza podczas obrotu: zapełnia się tam, gdzie telefon już patrzył. */
export function turnDial(heading: number | null, seen: number[], need: number): string {
  const n = seen.length, w = 360 / n, h = heading ?? 0;
  return `<svg class="dial" viewBox="-6 -6 312 312" role="img" aria-label="Postęp obrotu: ${seen.filter((s) => s >= need).length} z ${n} kierunków">
<circle cx="150" cy="150" r="146" fill="#fff" stroke="#C4D3CF" stroke-width="2"/>
${seen.map((s, i) => `<path d="${wedge((i + 0.5) * w - h, w / 2 - 1, 140)}" fill="${s >= need ? '#0B5D4E' : s > 0 ? '#9CC7BC' : '#E3EAE8'}"/>`).join('')}
<circle cx="150" cy="150" r="98" fill="#fff"/><path d="M150 6l13 24h-26z" fill="#FF9A3D" stroke="#8F4300" stroke-width="2"/>
<rect x="136" y="126" width="28" height="48" rx="6" fill="#0B4A3E"/><path d="M150 134l6 9h-12z" fill="#fff"/></svg>`;
}

export function relative(bearing: number, heading: number | null): string {
  if (heading === null) return `Na ${compassName(bearing)}`;
  const d = diff(bearing, heading), a = Math.abs(d), side = d > 0 ? 'prawo' : 'lewo';
  if (a < 15) return 'Na wprost';
  if (a < 60) return `Trochę w ${side}`;
  if (a < 120) return `W ${side}`;
  if (a < 165) return `Za Tobą, po ${d > 0 ? 'prawej' : 'lewej'}`;
  return 'Za Tobą';
}
const NAMES = ['północ', 'północny wschód', 'wschód', 'południowy wschód', 'południe', 'południowy zachód', 'zachód', 'północny zachód'];
export const compassName = (b: number) => NAMES[Math.round(norm360(b) / 45) % 8];

/** Plan z góry, północ u góry. Skala dobiera się sama. */
export function plan(obs: Obs[], res: FixResult, me: { lat: number; lon: number } | null, stale: Set<string>): string {
  const W = 390, H = 380, o = obs[0];
  const pts = obs.map((p) => toLocal(o, p));
  const fix = res.ok ? res.fix : null;
  const all = [...pts];
  if (fix) all.push([fix.x + Math.min(fix.major, 60), fix.y + Math.min(fix.major, 60)], [fix.x - Math.min(fix.major, 60), fix.y - Math.min(fix.major, 60)]);
  else obs.forEach((b, i) => all.push([pts[i][0] + 40 * Math.sin(b.bearing * RAD), pts[i][1] + 40 * Math.cos(b.bearing * RAD)]));
  const mePt = me ? toLocal(o, me) : null;
  if (mePt && Math.hypot(...mePt) < 500) all.push(mePt);
  const xs = all.map((p) => p[0]), ys = all.map((p) => p[1]);
  const cx = (Math.min(...xs) + Math.max(...xs)) / 2, cy = (Math.min(...ys) + Math.max(...ys)) / 2;
  const span = Math.max(30, Math.max(...xs) - Math.min(...xs), Math.max(...ys) - Math.min(...ys));
  const k = 270 / span;
  const X = (x: number) => W / 2 + (x - cx) * k, Y = (y: number) => H / 2 - (y - cy) * k;
  const bar = [5, 10, 20, 50, 100, 200, 500, 1000, 5000, 20000].find((b) => b * k > 45) ?? 100000;
  return `<svg class="plan" viewBox="0 0 ${W} ${H}" role="img" aria-label="Plan z góry: kierunki z ${obs.length} miejsc${fix ? ' i miejsce, w którym się przecinają' : ''}">
<rect width="${W}" height="${H}" fill="#DCE8CF"/>
${obs.map((b, i) => { const off = stale.has(b.id) || (fix?.outliers.length && stale.size === 0 && fix.outliers.includes(i)); const [x, y] = [X(pts[i][0]), Y(pts[i][1])];
    return `<path d="${wedge(b.bearing, b.sigma, 700, x, y)}" fill="${off ? '#8A9A94' : '#FF9A3D'}" opacity="${off ? 0.15 : 0.32}"/><path d="M${f1(x)} ${f1(y)}L${pt(b.bearing, 700, x, y)}" stroke="${off ? '#6E7F79' : '#8F4300'}" stroke-width="2.5" stroke-dasharray="7 6"/>`; }).join('')}
${fix ? `<ellipse cx="${f1(X(fix.x))}" cy="${f1(Y(fix.y))}" rx="${f1(Math.max(8, fix.minor * k))}" ry="${f1(Math.max(8, fix.major * k))}" transform="rotate(${f1(fix.axis)} ${f1(X(fix.x))} ${f1(Y(fix.y))})" fill="#0B4A3E" fill-opacity=".25" stroke="#0B4A3E" stroke-width="4"/>` : ''}
${mePt ? `<circle cx="${f1(X(mePt[0]))}" cy="${f1(Y(mePt[1]))}" r="8" fill="#1467C6" stroke="#fff" stroke-width="3"/>` : ''}
${obs.map((b, i) => `<circle cx="${f1(X(pts[i][0]))}" cy="${f1(Y(pts[i][1]))}" r="13" fill="${b.remote ? '#6B3FA0' : '#0B4A3E'}" stroke="#fff" stroke-width="3"/><text x="${f1(X(pts[i][0]))}" y="${f1(Y(pts[i][1]))}" dy="5" text-anchor="middle" font-size="13" font-weight="700" fill="#fff">${i + 1}</text>`).join('')}
<path d="M16 ${H - 18}v6h${f1(bar * k)}v-6" fill="none" stroke="#14231F" stroke-width="2"/><text x="16" y="${H - 24}" font-size="13" font-weight="600" fill="#14231F">${bar >= 1000 ? `${bar / 1000} km` : `${bar} m`}</text>
<text x="${W - 24}" y="26" text-anchor="middle" font-size="15" font-weight="700" fill="#9A3E00">N</text><path d="M${W - 24} 32v22m-5-16l5-6 5 6" fill="none" stroke="#9A3E00" stroke-width="2.5"/></svg>`;
}
