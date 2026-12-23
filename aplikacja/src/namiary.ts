import { norm360 } from './dsp/kat';
import type { Method } from './dsp/skan';
import type { Bearing } from './miejsce';

export type Source = Method | 'uklad' | 'reczny';
export interface Obs extends Bearing {
  id: string;
  /** Numer gatunku z listy BirdNET albo null, gdy nieznany. */
  species: number | null;
  t: number;
  source: Source;
  elevation?: number;
  who: string;
  /** Z innego telefonu. */
  remote?: boolean;
  demo?: boolean;
}
const SOURCES: Source[] = ['stereo', 'glosnosc', 'uklad', 'reczny'];
const KEY = 'namiary';
/** Po tym czasie ptak pewnie jest już gdzie indziej. */
export const FRESH_MS = 10 * 60 * 1000;
export const newId = () => Array.from(crypto.getRandomValues(new Uint8Array(6)), (b) => b.toString(16).padStart(2, '0')).join('');

export function loadObs(): Obs[] {
  try {
    const v: unknown = JSON.parse(localStorage.getItem(KEY) ?? '[]');
    return Array.isArray(v) ? v.filter((o: Obs) => Date.now() - o.t < 24 * 3600 * 1000) : [];
  } catch { return []; }
}
export const saveObs = (o: Obs[]) => { try { localStorage.setItem(KEY, JSON.stringify(o.filter((x) => !x.demo))); } catch { /* tryb prywatny */ } };

/** Namiar w linku: tylko liczby i krótki podpis, bez serwera. */
export function encodeObs(o: Obs): string {
  const a = [2, o.id, o.species ?? -1, +o.lat.toFixed(6), +o.lon.toFixed(6), Math.round(o.posSigma), Math.round(o.bearing),
    Math.round(o.sigma), Math.round(o.t / 1000), SOURCES.indexOf(o.source), o.elevation === undefined ? null : Math.round(o.elevation), o.who.slice(0, 20)];
  const bytes = new TextEncoder().encode(JSON.stringify(a));
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
/** Link może przysłać każdy, więc sprawdzamy każde pole. */
export function decodeObs(s: string): Obs | null {
  try {
    if (s.length > 600) return null;
    const bin = atob(s.replace(/-/g, '+').replace(/_/g, '/'));
    const a: unknown = JSON.parse(new TextDecoder().decode(Uint8Array.from(bin, (c) => c.charCodeAt(0))));
    if (!Array.isArray(a) || a[0] !== 2 || typeof a[1] !== 'string' || !/^[0-9a-f]{12}$/.test(a[1])) return null;
    const nums = a.slice(2, 10);
    if (nums.some((v) => typeof v !== 'number' || !Number.isFinite(v))) return null;
    const [sp, lat, lon, ps, brg, sg, t, src] = nums as number[];
    if (Math.abs(lat) > 90 || Math.abs(lon) > 180 || ps < 0 || sg <= 0 || !SOURCES[src] || !Number.isInteger(sp)) return null;
    const el = a[10];
    return {
      id: a[1], species: sp >= 0 && sp < 20000 ? sp : null, lat, lon, posSigma: Math.min(ps, 1000), bearing: norm360(brg), sigma: Math.min(sg, 90),
      t: Math.min(t * 1000, Date.now()), source: SOURCES[src], ...(typeof el === 'number' && Number.isFinite(el) ? { elevation: el } : {}),
      who: typeof a[11] === 'string' ? a[11].slice(0, 20) : '', remote: true,
    };
  } catch { return null; }
}
