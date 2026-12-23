import type { Band } from './fft';
import { quantile } from './kat';
import { N, songFrames } from './spiew';

export const DEFAULT_BAND: Band = { lo: 1200, hi: 9000 };

/**
 * Pasmo, w którym śpiewa ptak: wysokości najmocniejszych tonów ponad tłem.
 * Dzięki temu pomiar kierunku pomija dźwięki o innej wysokości.
 */
export function songBand(x: Float32Array, fs: number): Band {
  const { sung } = songFrames(x, fs, { lo: 800, hi: Math.min(11000, fs * 0.45) });
  if (sung.length < 3) return DEFAULT_BAND;
  const limit = Math.max(...sung.map((f) => f.snr)) / 50;
  const tones = sung.filter((f) => f.snr >= limit).map((f) => (f.peakBin * fs) / N);
  if (tones.length < 3) return DEFAULT_BAND;
  let l = quantile(tones, 0.05) * 0.85 - 100, h = quantile(tones, 0.95) * 1.15 + 100;
  if (h - l < 800) { const c = (l + h) / 2; l = c - 400; h = c + 400; }
  return { lo: Math.max(500, l), hi: Math.min(fs * 0.45, h) };
}
