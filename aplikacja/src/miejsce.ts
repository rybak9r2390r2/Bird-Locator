import { diff, norm360, RAD } from './dsp/kat';

export interface Bearing { lat: number; lon: number; posSigma: number; bearing: number; sigma: number }
export interface Fix {
  lat: number; lon: number; x: number; y: number;
  /** Półosie elipsy niepewności (1 sigma) i jej kierunek od północy. */
  major: number; minor: number; axis: number;
  /** Numery namiarów, które nie zgadzają się z wynikiem. */
  outliers: number[];
  distances: number[];
}
export type FixResult = { ok: true; fix: Fix } | { ok: false; reason: 'za-malo' | 'rownolegle' | 'rozbiezne' };

const M = 111320;
export function toLocal(o: { lat: number; lon: number }, p: { lat: number; lon: number }): [number, number] {
  return [(p.lon - o.lon) * M * Math.cos(o.lat * RAD), (p.lat - o.lat) * M];
}
export function toGeo(o: { lat: number; lon: number }, x: number, y: number) {
  return { lat: o.lat + y / M, lon: o.lon + x / (M * Math.cos(o.lat * RAD)) };
}

const solve = (b: Bearing[], pts: [number, number][], start?: [number, number]) => {
  let pos: [number, number] | null = start ?? null;
  let H = [0, 0, 0];
  for (let it = 0; it < 25; it++) {
    let a = 0, c = 0, d = 0, g = 0, h = 0;
    b.forEach((o, i) => {
      const [px, py] = pts[i];
      const n = [Math.cos(o.bearing * RAD), -Math.sin(o.bearing * RAD)];
      const r = pos ? Math.max(5, Math.hypot(pos[0] - px, pos[1] - py)) : 40;
      const w = 1 / ((r * Math.tan(Math.min(o.sigma, 60) * RAD)) ** 2 + o.posSigma ** 2 + 0.25);
      const q = n[0] * px + n[1] * py;
      a += w * n[0] * n[0]; c += w * n[0] * n[1]; d += w * n[1] * n[1];
      g += w * n[0] * q; h += w * n[1] * q;
    });
    const det = a * d - c * c;
    if (det <= 1e-12 * (a + d) ** 2) return null;
    const next: [number, number] = [(d * g - c * h) / det, (a * h - c * g) / det];
    H = [d / det, -c / det, a / det];
    const moved = pos ? Math.hypot(next[0] - pos[0], next[1] - pos[1]) : Infinity;
    pos = next;
    if (moved < 0.01) break;
  }
  return { pos: pos!, cov: H };
};

/** Przecina kierunki z kilku miejsc. Działa dla 2 i więcej namiarów. */
export function locate(b: Bearing[]): FixResult {
  if (b.length < 2) return { ok: false, reason: 'za-malo' };
  const o = b[0];
  const pts = b.map((p) => toLocal(o, p));
  let spread = 0;
  for (let i = 0; i < b.length; i++) for (let j = i + 1; j < b.length; j++) {
    const base = Math.hypot(pts[i][0] - pts[j][0], pts[i][1] - pts[j][1]);
    if (base < 3) continue;
    const d = Math.abs(diff(b[i].bearing, b[j].bearing));
    spread = Math.max(spread, Math.min(d, 180 - d));
  }
  if (spread < 8) return { ok: false, reason: 'rownolegle' };

  const angErr = (pos: [number, number], i: number) => {
    const brg = Math.atan2(pos[0] - pts[i][0], pos[1] - pts[i][1]) / RAD;
    const r = Math.hypot(pos[0] - pts[i][0], pos[1] - pts[i][1]);
    const s = Math.hypot(b[i].sigma, Math.atan2(b[i].posSigma, Math.max(r, 1)) / RAD);
    return Math.abs(diff(norm360(brg), b[i].bearing)) / s;
  };
  let idx = b.map((_, i) => i);
  let s = solve(b, pts);
  // Przy trzech i więcej namiarach można odrzucić jeden, który nie pasuje.
  const worst = s ? Math.max(...idx.map((i) => angErr(s!.pos, i))) : Infinity;
  if (b.length >= 3 && worst > 2.5) {
    let bestErr = Infinity;
    for (const drop of b.keys()) {
      const keep = b.map((_, i) => i).filter((i) => i !== drop);
      const t = solve(keep.map((i) => b[i]), keep.map((i) => pts[i]));
      if (!t) continue;
      const e = Math.max(...keep.map((i) => angErr(t.pos, i)));
      if (e < bestErr) { bestErr = e; if (e < worst) { s = t; idx = keep; } }
    }
  }
  if (!s) return { ok: false, reason: 'rownolegle' };
  if (idx.some((i) => angErr(s!.pos, i) > 3)) return { ok: false, reason: 'rozbiezne' };
  const [cxx, cxy, cyy] = s.cov;
  const mid = (cxx + cyy) / 2, rad = Math.hypot((cxx - cyy) / 2, cxy);
  return {
    ok: true,
    fix: {
      ...toGeo(o, s.pos[0], s.pos[1]), x: s.pos[0], y: s.pos[1],
      major: Math.sqrt(mid + rad), minor: Math.sqrt(Math.max(0, mid - rad)),
      axis: norm360(90 - (0.5 * Math.atan2(2 * cxy, cxx - cyy)) / RAD) % 180,
      outliers: b.map((_, i) => i).filter((i) => !idx.includes(i)),
      distances: pts.map((p) => Math.hypot(s!.pos[0] - p[0], s!.pos[1] - p[1])),
    },
  };
}
