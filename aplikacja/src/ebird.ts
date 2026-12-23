import { species, type Species } from './ml/ptaki';

/** Ptaki widziane w okolicy w ostatnich 14 dniach. Klucz zostaje w telefonie. */
export async function nearby(key: string, lat: number, lon: number): Promise<{ s: Species; when: string }[]> {
  // Do eBird wysyłamy położenie zaokrąglone do ok. 1 km.
  const q = new URLSearchParams({ lat: lat.toFixed(2), lng: lon.toFixed(2), dist: '15', back: '14', maxResults: '300' });
  const r = await fetch(`https://api.ebird.org/v2/data/obs/geo/recent?${q}`, { headers: { 'X-eBirdApiToken': key } });
  if (r.status === 401 || r.status === 403) throw new Error('eBird nie przyjął klucza.');
  if (!r.ok) throw new Error(`eBird odpowiedział błędem ${r.status}.`);
  const byCode = new Map(species.flatMap((s) => (s?.ebird ? [[s.ebird, s] as const] : [])));
  const rows: { speciesCode: string; obsDt: string }[] = await r.json();
  return rows.flatMap((o) => { const s = byCode.get(o.speciesCode); return s ? [{ s, when: o.obsDt.slice(0, 10) }] : []; });
}
