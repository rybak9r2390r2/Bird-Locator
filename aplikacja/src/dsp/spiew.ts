import { bandBins, spectrum, type Band } from './fft';
import { quantile } from './kat';

export const N = 2048;
export interface SongFrame {
  start: number;
  /** Głośność samego śpiewu (prążki ponad tłem), w dB. */
  level: number;
  /** Prążki, w których śpiew wystaje ponad tło. */
  mask: Uint8Array;
  peakBin: number;
  /** Ile razy najsilniejszy ton jest mocniejszy od tła. */
  snr: number;
}
export interface SongFrames {
  sung: SongFrame[];
  total: number;
  /** Głośność każdej ramki (także bez śpiewu) na częstotliwościach, których używa ptak, w dB. */
  levels: Float32Array;
}

const FRAME_SNR = 9; // ok. 9,5 dB: sam szum prawie nigdy tyle nie osiąga
const BIN_SNR = 3;

/**
 * Znajduje chwile ze śpiewem. Tło liczymy osobno dla każdej częstotliwości,
 * bo w terenie niski szum (wiatr, droga) bywa głośniejszy od ptaka.
 */
export function songFrames(x: Float32Array, fs: number, band: Band): SongFrames {
  const [lo, hi] = bandBins(band, N, fs);
  const w = hi - lo + 1;
  const power: Float32Array[] = [];
  for (let s = 0; s + N <= x.length; s += N) {
    const sp = spectrum(x, s, N);
    const raw = (k: number) => sp.re[k] ** 2 + sp.im[k] ** 2;
    const p = new Float32Array(w);
    for (let i = 0; i < w; i++) p[i] = (raw(lo + i - 1) + raw(lo + i) + raw(lo + i + 1)) / 3;
    power.push(p);
  }
  if (power.length < 10) return { sung: [], total: power.length, levels: new Float32Array(power.length) };
  const bg = new Float32Array(w);
  const step = Math.max(1, Math.floor(power.length / 250));
  for (let i = 0; i < w; i++) {
    const v: number[] = [];
    for (let f = 0; f < power.length; f += step) v.push(power[f][i]);
    // Dolny kwantyl przeliczony na średnią szumu, żeby częsty śpiew nie podniósł tła.
    bg[i] = quantile(v, 0.3) / 0.55 + 1e-12;
  }
  const sung: SongFrame[] = [];
  power.forEach((p, f) => {
    let snr = 0, at = 0, sum = 0;
    const mask = new Uint8Array(N / 2);
    for (let i = 0; i < w; i++) {
      const r = p[i] / bg[i];
      if (r > snr) { snr = r; at = i; }
      if (r > BIN_SNR) { mask[lo + i] = 1; sum += p[i] - bg[i]; }
    }
    if (snr > FRAME_SNR) sung.push({ start: f * N, level: 10 * Math.log10(sum), mask, peakBin: lo + at, snr });
  });
  const used: number[] = [];
  for (let i = 0; i < w; i++) {
    let c = 0;
    for (const f of sung) c += f.mask[lo + i];
    if (c > sung.length * 0.1) used.push(i);
  }
  const levels = Float32Array.from(power, (p) => 10 * Math.log10(used.reduce((s, i) => s + p[i], 1e-12)));
  return { sung, total: power.length, levels };
}
