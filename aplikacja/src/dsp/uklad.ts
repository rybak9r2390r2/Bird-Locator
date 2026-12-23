import { spectrum, type Band } from './fft';
import { gccAt, gccPhat, SPEED_OF_SOUND } from './gcc';
import { norm360, RAD } from './kat';
import { N, songFrames } from './spiew';

/** Położenie mikrofonu w metrach: x = w prawo, y = do przodu (strzałka), z = w górę. */
export type Mic = [number, number, number];

const R = 0.22 / Math.sqrt(3);
/** Czworościan o boku 22 cm: trzy mikrofony na dole, czwarty na maszcie. */
export const DEFAULT_ARRAY: Mic[] = [
  [0, R, 0],
  [R * Math.sin(120 * RAD), R * Math.cos(120 * RAD), 0],
  [R * Math.sin(240 * RAD), R * Math.cos(240 * RAD), 0],
  [0, 0, 0.22 * Math.sqrt(2 / 3)],
];

export interface ArrayResult { ok: boolean; azimuth: number; elevation: number; score: number; sigma: number }

/**
 * Kierunek w poziomie i w pionie z układu co najmniej 4 mikrofonów (SRP-PHAT).
 * Azymut liczony od strzałki na obudowie, zgodnie z ruchem wskazówek zegara.
 */
export function locateArray(ch: Float32Array[], fs: number, mics: Mic[], band: Band): ArrayResult {
  const none: ArrayResult = { ok: false, azimuth: 0, elevation: 0, score: 0, sigma: 180 };
  if (ch.length < 4 || mics.length !== ch.length) return none;
  const loud = songFrames(ch[0], fs, band).sung.sort((a, b) => b.level - a.level).slice(0, 80);
  if (loud.length < 4) return none;

  const pairs: { i: number; j: number; d: Mic; acc: ReturnType<typeof gccPhat> | null }[] = [];
  let maxD = 0;
  for (let i = 0; i < ch.length; i++)
    for (let j = i + 1; j < ch.length; j++) {
      const d: Mic = [mics[j][0] - mics[i][0], mics[j][1] - mics[i][1], mics[j][2] - mics[i][2]];
      maxD = Math.max(maxD, Math.hypot(...d));
      pairs.push({ i, j, d, acc: null });
    }
  const lag = (maxD * 1.05) / SPEED_OF_SOUND;
  for (const f of loud) {
    const sp = ch.map((c) => spectrum(c, f.start, N));
    for (const p of pairs) {
      const g = gccPhat(sp[p.i], sp[p.j], band, fs, lag, f.mask);
      if (!p.acc) p.acc = g;
      else for (let k = 0; k < g.data.length; k++) p.acc.data[k] += g.data[k];
    }
  }
  const score = (az: number, el: number) => {
    const c = Math.cos(el * RAD);
    const u = [Math.sin(az * RAD) * c, Math.cos(az * RAD) * c, Math.sin(el * RAD)];
    let s = 0;
    for (const p of pairs) s += gccAt(p.acc!, (p.d[0] * u[0] + p.d[1] * u[1] + p.d[2] * u[2]) / SPEED_OF_SOUND);
    return s / pairs.length / loud.length;
  };
  let b = { az: 0, el: 0, s: -Infinity };
  const search = (a0: number, a1: number, e0: number, e1: number, st: number) => {
    for (let el = e0; el <= e1; el += st)
      for (let az = a0; az <= a1; az += st) { const s = score(az, el); if (s > b.s) b = { az, el, s }; }
  };
  search(0, 357, -30, 90, 3);
  search(b.az - 3, b.az + 3, Math.max(-30, b.el - 3), Math.min(90, b.el + 3), 0.5);
  return { ok: b.s > 0.3, azimuth: norm360(b.az), elevation: b.el, score: b.s, sigma: b.s > 0.6 ? 5 : 10 };
}

/** Wczytuje położenia z ustawień: jeden mikrofon w wierszu, „x y z” w milimetrach. */
export function parseArray(text: string): Mic[] | null {
  const rows = text.trim().split(/\n+/).map((r) => r.trim().split(/[\s;]+/).map((v) => Number(v.replace(',', '.')) / 1000));
  if (rows.length < 4 || rows.some((r) => r.length !== 3 || r.some((v) => !Number.isFinite(v) || Math.abs(v) > 5))) return null;
  return rows as Mic[];
}
export const formatArray = (m: Mic[]) => m.map((r) => r.map((v) => Math.round(v * 1000)).join(' ')).join('\n');
