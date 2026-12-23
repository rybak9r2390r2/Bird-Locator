/** Zmiana częstotliwości próbkowania z filtrem sinc (okno Hanna). */
export function resample(x: Float32Array, from: number, to: number, outLen = Math.floor((x.length * to) / from)): Float32Array {
  const out = new Float32Array(outLen);
  if (from === to) { out.set(x.subarray(0, outLen)); return out; }
  const cut = Math.min(1, to / from) * 0.97;
  const half = Math.ceil(16 / cut);
  const ratio = from / to;
  // Dla 48→32 kHz fazy się powtarzają, więc współczynniki liczymy raz.
  const kernels = new Map<number, Float32Array>();
  for (let i = 0; i < outLen; i++) {
    const p = i * ratio;
    const c = Math.floor(p + 1e-9);
    const key = Math.round((p - c) * 1e6);
    let k = kernels.get(key);
    if (!k) {
      k = new Float32Array(2 * half + 1);
      const frac = key / 1e6;
      let sum = 0;
      for (let j = -half; j <= half; j++) {
        const d = j - frac;
        const w = Math.abs(d) > half ? 0 : 0.5 + 0.5 * Math.cos((Math.PI * d) / half);
        const a = Math.PI * d * cut;
        k[j + half] = (Math.abs(a) < 1e-9 ? 1 : Math.sin(a) / a) * w;
        sum += k[j + half];
      }
      for (let j = 0; j < k.length; j++) k[j] /= sum;
      if (kernels.size < 2000) kernels.set(key, k);
    }
    let v = 0;
    for (let j = Math.max(-half, -c), e = Math.min(half, x.length - 1 - c); j <= e; j++) v += x[c + j] * k[j + half];
    out[i] = v;
  }
  return out;
}
