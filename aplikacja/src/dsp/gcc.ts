import { bandBins, fft, type Band, type Spectrum } from './fft';

export const SPEED_OF_SOUND = 343;
const UP = 4;

/** Korelacja wzajemna GCC-PHAT, tylko w zadanym paśmie, z 4-krotnym nadpróbkowaniem. */
export interface Gcc { data: Float32Array; maxLag: number; fs: number }

/**
 * Szczyt wypada przy opóźnieniu tA - tB: dodatnie znaczy, że dźwięk
 * dotarł do kanału A później niż do kanału B. Wartość 1 = pełna zgodność.
 */
export function gccPhat(a: Spectrum, b: Spectrum, band: Band, fs: number, maxLagSec: number, mask?: Uint8Array): Gcc {
  const n = a.re.length;
  const m = n * UP;
  const re = new Float64Array(m);
  const im = new Float64Array(m);
  const [lo, hi] = bandBins(band, n, fs);
  // Wagi: tylko prążki, w których naprawdę coś słychać.
  let peak = 0;
  const mags = new Float64Array(hi - lo + 1);
  for (let k = lo; k <= hi; k++) {
    if (mask && !mask[k]) continue;
    const xr = a.re[k] * b.re[k] + a.im[k] * b.im[k];
    const xi = a.im[k] * b.re[k] - a.re[k] * b.im[k];
    const mag = Math.hypot(xr, xi);
    mags[k - lo] = mag;
    if (mag > peak) peak = mag;
    re[k] = xr;
    im[k] = xi;
  }
  let sum = 0;
  for (let k = lo; k <= hi; k++) {
    const mag = mags[k - lo];
    const w = mag > peak * 1e-3 ? 1 / Math.pow(mag + 1e-20, 0.7) : 0;
    re[k] *= w;
    im[k] *= w;
    sum += mag * w;
  }
  fft(re, im, true);
  const maxLag = Math.ceil(maxLagSec * fs * UP) + 1;
  const data = new Float32Array(2 * maxLag + 1);
  const norm = sum > 0 ? 1 / sum : 0;
  for (let l = -maxLag; l <= maxLag; l++) data[l + maxLag] = re[(l + m) % m] * norm;
  return { data, maxLag, fs };
}

export function gccAt(g: Gcc, tauSec: number): number {
  const x = tauSec * g.fs * UP + g.maxLag;
  const i = Math.floor(x);
  if (i < 0 || i + 1 >= g.data.length) return 0;
  const f = x - i;
  return g.data[i] * (1 - f) + g.data[i + 1] * f;
}
