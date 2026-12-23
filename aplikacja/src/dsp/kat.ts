export const RAD = Math.PI / 180;
export const norm360 = (d: number) => ((d % 360) + 360) % 360;
/** Różnica kątów a - b w zakresie (-180, 180]. */
export const diff = (a: number, b: number) => {
  const d = norm360(a - b);
  return d > 180 ? d - 360 : d;
};
export function circularMean(deg: number[]): { mean: number; std: number } {
  let s = 0, c = 0;
  for (const d of deg) { s += Math.sin(d * RAD); c += Math.cos(d * RAD); }
  const r = Math.min(1, Math.hypot(s, c) / Math.max(1, deg.length));
  return { mean: norm360(Math.atan2(s, c) / RAD), std: Math.sqrt(-2 * Math.log(Math.max(r, 1e-9))) / RAD };
}
export const quantile = (v: number[], q: number) => {
  if (!v.length) return NaN;
  const s = [...v].sort((a, b) => a - b);
  return s[Math.min(s.length - 1, Math.floor(q * s.length))];
};
