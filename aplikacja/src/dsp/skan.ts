import { spectrum, type Band } from './fft';
import { gccAt, gccPhat, SPEED_OF_SOUND, type Gcc } from './gcc';
import { circularMean, diff, norm360, quantile, RAD } from './kat';
import { N, songFrames, type SongFrame } from './spiew';

/**
 * Pomiar kierunku jednym telefonem podczas powolnego obrotu.
 *
 * 1. Dwa mikrofony (część Androidów): różnica czasu dotarcia zmienia się przy
 *    obrocie jak cosinus. Sumujemy korelację po całym obrocie, więc znika
 *    niejednoznaczność czystych tonów i problem dwóch stron.
 * 2. Jeden mikrofon: ciało zasłania dźwięk z tyłu, więc głośność też rośnie
 *    i maleje jak cosinus. To działa zawsze, ale jest dużo mniej dokładne.
 */
export interface HeadingSample { t: number; heading: number }
export interface ScanInput {
  channels: Float32Array[];
  fs: number;
  /** Czas pierwszej próbki, w sekundach, w tej samej skali co headings[].t */
  t0: number;
  headings: HeadingSample[];
  band: Band;
  /** Przedziały czasu, w których rozpoznano szukany gatunek. */
  windows?: { from: number; to: number }[];
  /** Kolejność mikrofonów zapamiętana dla tego telefonu. */
  micSign?: 1 | -1 | null;
}
export type Method = 'stereo' | 'glosnosc';
export interface ScanResult {
  ok: boolean;
  reason?: 'cisza' | 'malo-obrotu' | 'niejasne';
  method?: Method;
  bearing: number;
  sigma: number;
  /** Tylko stereo: nie wiadomo, czy ptak jest z przodu, czy z tyłu. */
  ambiguous: boolean;
  usedSign: 1 | -1;
  stereoAvailable: boolean;
  coverage: number;
  levels: (number | null)[];
}

export const SECTORS = 24;
const MAX_D = 0.18;
const DS = [0.08, 0.1, 0.12, 0.135, 0.15, 0.165, MAX_D];
const STEP = 3;
const DIRS = 360 / STEP;

export function headingAt(h: HeadingSample[], t: number): number | null {
  if (!h.length) return null;
  let lo = 0, hi = h.length - 1;
  if (t < h[0].t - 0.5 || t > h[hi].t + 0.5) return null;
  while (hi - lo > 1) { const m = (lo + hi) >> 1; if (h[m].t <= t) lo = m; else hi = m; }
  const a = h[lo], b = h[hi];
  const f = b.t > a.t ? Math.min(1, Math.max(0, (t - a.t) / (b.t - a.t))) : 0;
  return norm360(a.heading + diff(b.heading, a.heading) * f);
}

/** Czy to prawdziwe stereo, a nie ten sam sygnał powielony w dwóch kanałach. */
export function isRealStereo(ch: Float32Array[]): boolean {
  if (ch.length < 2) return false;
  let d = 0, s = 0, ea = 0, eb = 0;
  const step = Math.max(1, Math.floor(ch[0].length / 200000));
  for (let i = 0; i < ch[0].length; i += step) {
    d += (ch[0][i] - ch[1][i]) ** 2;
    s += (ch[0][i] + ch[1][i]) ** 2;
    ea += ch[0][i] ** 2;
    eb += ch[1][i] ** 2;
  }
  return s > 0 && d / s > 1e-3 && Math.min(ea, eb) / Math.max(ea, eb) > 1e-3;
}

type Frame = SongFrame & { heading: number; t: number };

export function analyseScan(input: ScanInput): ScanResult {
  const { channels, fs, t0, headings, band } = input;
  const stereoAvailable = isRealStereo(channels);
  const base: ScanResult = {
    ok: false, bearing: 0, sigma: 180, ambiguous: false, usedSign: input.micSign ?? 1,
    stereoAvailable, coverage: 0, levels: new Array(SECTORS).fill(null),
  };
  const found = songFrames(channels[0], fs, band);
  if (found.total < 40) return { ...base, reason: 'cisza' };
  let sung: Frame[] = found.sung.flatMap((f) => {
    const t = t0 + (f.start + N / 2) / fs;
    const heading = headingAt(headings, t);
    return heading === null ? [] : [{ ...f, t, heading }];
  });
  if (input.windows?.length) {
    const inWin = sung.filter((f) => input.windows!.some((w) => f.t >= w.from && f.t <= w.to));
    if (inWin.length >= 30) sung = inWin;
  }
  const groups: Frame[][] = Array.from({ length: SECTORS }, () => []);
  for (const f of sung) groups[Math.floor(f.heading / (360 / SECTORS)) % SECTORS].push(f);
  const used = groups.filter((g) => g.length >= 3);
  const coverage = used.length / SECTORS;
  // Głośność liczymy ze wszystkich ramek w sektorze. Gdyby brać tylko te ze śpiewem,
  // z tyłu próg przepuszczałby same najgłośniejsze i wynik mógłby wyjść odwrotny.
  const every: number[][] = Array.from({ length: SECTORS }, () => []);
  found.levels.forEach((l, i) => {
    const h = headingAt(headings, t0 + ((i + 0.5) * N) / fs);
    if (h !== null) every[Math.floor(h / (360 / SECTORS)) % SECTORS].push(l);
  });
  const levels = groups.map((g, i) => (g.length >= 1 && every[i].length >= 10 ? quantile(every[i], 0.9) : null));
  const partial = { ...base, coverage, levels };
  if (sung.length < 25) return { ...partial, reason: 'cisza' };
  if (used.length < 7) return { ...partial, reason: 'malo-obrotu' };

  const level = fitLevel(levels);
  if (stereoAvailable) {
    const st = fitStereo(channels, fs, used, band);
    if (st) {
      const sign = input.micSign ?? null;
      let bearing = sign === -1 ? norm360(st.bearing + 180) : st.bearing;
      let usedSign: 1 | -1 = sign ?? 1;
      let ambiguous = false;
      if (sign === null) {
        // Głośność rozstrzyga stronę tylko wtedy, gdy wyraźnie zgadza się z osią mikrofonów.
        const off = level ? Math.abs(diff(level.bearing, bearing)) : 90;
        if (level && level.amp > 2 && level.sigma < 25 && Math.min(off, 180 - off) < 40) {
          if (off > 90) { bearing = norm360(bearing + 180); usedSign = -1; }
        } else ambiguous = true;
      }
      return { ...partial, ok: true, method: 'stereo', bearing, sigma: st.sigma, ambiguous, usedSign };
    }
  }
  if (level && level.amp > 1.5 && level.sigma < 40)
    return { ...partial, ok: true, method: 'glosnosc', bearing: level.bearing, sigma: level.sigma };
  return { ...partial, reason: 'niejasne' };
}

/** Dopasowuje L(h) = B + a·cos h + b·sin h do poziomów w sektorach. */
export function fitLevel(levels: (number | null)[]): { bearing: number; amp: number; sigma: number } | null {
  const pts = levels.flatMap((l, i) => (l === null ? [] : [{ h: ((i + 0.5) * 360) / levels.length, l }]));
  if (pts.length < 6) return null;
  const A = [[0, 0, 0], [0, 0, 0], [0, 0, 0]];
  const y = [0, 0, 0];
  for (const p of pts) {
    const r = [1, Math.cos(p.h * RAD), Math.sin(p.h * RAD)];
    for (let i = 0; i < 3; i++) { y[i] += r[i] * p.l; for (let j = 0; j < 3; j++) A[i][j] += r[i] * r[j]; }
  }
  const inv = invert3(A);
  if (!inv) return null;
  const x = inv.map((r) => r[0] * y[0] + r[1] * y[1] + r[2] * y[2]);
  let ss = 0;
  for (const p of pts) ss += (p.l - x[0] - x[1] * Math.cos(p.h * RAD) - x[2] * Math.sin(p.h * RAD)) ** 2;
  const s2 = ss / Math.max(1, pts.length - 3);
  const amp = Math.hypot(x[1], x[2]);
  const th = Math.atan2(x[2], x[1]);
  // Niepewność prostopadle do znalezionego kierunku.
  const u = [-Math.sin(th), Math.cos(th)];
  const v = u[0] * u[0] * inv[1][1] + 2 * u[0] * u[1] * inv[1][2] + u[1] * u[1] * inv[2][2];
  const sigma = Math.atan2(Math.sqrt(s2 * v), Math.max(amp, 1e-9)) / RAD;
  // Ciało nie jest idealnie symetryczną zasłoną, więc nie obiecujemy mniej niż 15°.
  return { bearing: norm360(th / RAD), amp, sigma: Math.hypot(sigma, 15) };
}

function invert3(m: number[][]): number[][] | null {
  const [a, b, c] = m[0], [d, e, f] = m[1], [g, h, i] = m[2];
  const D = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
  if (Math.abs(D) < 1e-6) return null;
  return [
    [(e * i - f * h) / D, (c * h - b * i) / D, (b * f - c * e) / D],
    [(f * g - d * i) / D, (a * i - c * g) / D, (c * d - a * f) / D],
    [(d * h - e * g) / D, (b * g - a * h) / D, (a * e - b * d) / D],
  ];
}

function fitStereo(ch: Float32Array[], fs: number, sectors: Frame[][], band: Band) {
  const maxLag = (MAX_D * 1.1) / SPEED_OF_SOUND;
  // Wynik każdego sektora osobno, żeby móc ocenić powtarzalność (bootstrap).
  const maps: Float64Array[] = [];
  const zeros: number[] = [];
  for (const sec of sectors) {
    const frames = [...sec].sort((a, b) => b.level - a.level).slice(0, 25);
    const map = new Float64Array(DIRS * DS.length);
    let zero = 0;
    for (const f of frames) {
      const g: Gcc = gccPhat(spectrum(ch[0], f.start, N), spectrum(ch[1], f.start, N), band, fs, maxLag, f.mask);
      zero += gccAt(g, 0);
      for (let i = 0; i < DIRS; i++) {
        const c = Math.cos((i * STEP - f.heading) * RAD) / SPEED_OF_SOUND;
        for (let j = 0; j < DS.length; j++) map[i * DS.length + j] += gccAt(g, DS[j] * c);
      }
    }
    for (let i = 0; i < map.length; i++) map[i] /= frames.length;
    maps.push(map);
    zeros.push(zero / frames.length);
  }
  const best = (pick: number[]) => {
    let top = -Infinity, at = 0;
    const len = DIRS * DS.length;
    const sum = new Float64Array(len);
    for (const p of pick) { const m = maps[p]; for (let i = 0; i < len; i++) sum[i] += m[i]; }
    for (let i = 0; i < len; i++) if (sum[i] > top) { top = sum[i]; at = i; }
    // Parabola między sąsiednimi kierunkami.
    const j = at % DS.length, i = (at - j) / DS.length;
    const l = sum[((i + DIRS - 1) % DIRS) * DS.length + j], r = sum[((i + 1) % DIRS) * DS.length + j];
    const den = l - 2 * top + r;
    const off = den < 0 ? (0.5 * (l - r)) / den : 0;
    return { bearing: norm360((i + off) * STEP), score: top / pick.length };
  };
  const idx = maps.map((_, i) => i);
  const main = best(idx);
  const zero = zeros.reduce((a, b) => a + b, 0) / zeros.length;
  if (main.score < 0.2 || main.score < zero * 1.1) return null;
  let seed = 12345;
  const rnd = () => (seed = (seed * 1103515245 + 12345) % 2147483648) / 2147483648;
  const boots = Array.from({ length: 24 }, () => best(idx.map(() => Math.floor(rnd() * idx.length))).bearing);
  const spread = circularMean(boots).std;
  if (spread > 40) return null;
  // Sam kompas telefonu myli się zwykle o kilka stopni.
  return { bearing: main.bearing, sigma: Math.hypot(spread, 7) };
}
