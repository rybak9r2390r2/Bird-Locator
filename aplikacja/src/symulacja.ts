import type { HeadingSample } from './dsp/skan';
import { diff, norm360, RAD } from './dsp/kat';
import type { Mic } from './dsp/uklad';

export function prng(seed: number) {
  let s = seed >>> 0;
  return () => { s = (s + 0x6d2b79f5) | 0; let t = Math.imul(s ^ (s >>> 15), 1 | s); t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t; return ((t ^ (t >>> 14)) >>> 0) / 4294967296; };
}
/** Sztuczny śpiew: gwizdy 1,5–3 kHz z przerwami. */
export function song(t: number): number {
  const p = t % 1.3;
  if (t < 0 || p > 0.75) return 0;
  const env = Math.sin((Math.PI * p) / 0.75) ** 2;
  return env * Math.sin(2 * Math.PI * (1600 * p + 500 * Math.sin(p * 9) / 9 * 2 + 700 * p * p));
}

export interface SimOpts { bearing: number; stereo: boolean; seconds?: number; noise?: number; seed?: number; swap?: boolean; shadowDb?: number; fs?: number; jitterDb?: number }

/** Obrót z telefonem w dłoni: dwa mikrofony co 14 cm i ciało, które zasłania dźwięk z tyłu. */
export function simulateTurn(o: SimOpts): { channels: Float32Array[]; fs: number; t0: number; headings: HeadingSample[] } {
  const fs = o.fs ?? 48000, secs = o.seconds ?? 36, len = Math.floor(fs * secs);
  const r = prng(o.seed ?? 1), noise = o.noise ?? 0.05, shadow = o.shadowDb ?? 5;
  const h = (t: number) => norm360(20 + (t / secs) * 380);
  const a = new Float32Array(len), b = new Float32Array(len);
  // Ptak śpiewa każdą zwrotkę trochę inaczej: raz głośniej, raz ciszej.
  const loud = Array.from({ length: Math.ceil(secs / 1.3) + 1 }, () => 10 ** (((o.jitterDb ?? 0) * (r() * 2 - 1)) / 20));
  for (let i = 0; i < len; i++) {
    const t = i / fs, c = Math.cos(diff(o.bearing, h(t)) * RAD);
    const g = 0.3 * loud[Math.floor(t / 1.3)] * 10 ** ((shadow * (c - 1)) / 20);
    const d = ((0.14 / 343) * c) / 2;
    // Kanał b jest na górnej krawędzi telefonu, bliżej ptaka, gdy patrzymy w jego stronę.
    a[i] = g * song(t - d) + noise * (r() - 0.5);
    b[i] = g * song(t + d) + noise * (r() - 0.5);
  }
  const headings: HeadingSample[] = [];
  for (let t = 0; t <= secs; t += 0.05) headings.push({ t, heading: norm360(h(t) + (r() - 0.5) * 4) });
  const channels = o.stereo ? (o.swap ? [b, a] : [a, b]) : [a];
  return { channels, fs, t0: 0, headings };
}

export function simulateArray(mics: Mic[], az: number, el: number, noise = 0.05, seconds = 4, fs = 48000): Float32Array[] {
  const r = prng(7), c = Math.cos(el * RAD);
  const u = [Math.sin(az * RAD) * c, Math.cos(az * RAD) * c, Math.sin(el * RAD)];
  return mics.map((m) => {
    const lead = (m[0] * u[0] + m[1] * u[1] + m[2] * u[2]) / 343;
    return Float32Array.from({ length: seconds * fs }, (_, i) => 0.3 * song(i / fs + lead) + noise * (r() - 0.5));
  });
}
