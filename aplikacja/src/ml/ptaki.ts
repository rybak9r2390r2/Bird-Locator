import type { Req } from './worker';

export interface Species { id: number; name: string; latin: string; ebird: string; bias: number }
export interface Hit { id: number; p: number; rare: boolean }
type Payload = Req extends infer R ? (R extends { id: number } ? Omit<R, 'id'> : never) : never;

const base = import.meta.env.BASE_URL;
const FILES = ['modele/glos.onnx', 'modele/miejsce.onnx'];
const SIZE = 68507118 + 8224982;
// Zmień numer razem z wersją modelu w scripts/pobierz-modele.mjs.
export const MODEL_CACHE = 'modele-v3.0-4.1';

export let species: (Species | null)[] = [];
export async function loadSpecies(): Promise<void> {
  const r = await fetch(`${base}modele/gatunki.json`);
  if (!r.ok) throw new Error('Brak listy gatunków');
  const raw: ([string, string, string, number] | null)[] = await r.json();
  species = raw.map((s, id) => s && { id, name: s[0], latin: s[1], ebird: s[2], bias: s[3] });
}
export const nameOf = (id: number | null) => (id === null ? 'nieznany głos' : species[id]?.name ?? 'nieznany głos');

const plain = (s: string) => s.toLowerCase().replace(/ł/g, 'l').normalize('NFD').replace(/\p{M}/gu, '');
export function searchSpecies(q: string, geoScore: Float32Array | null, limit = 25): Species[] {
  const n = plain(q.trim());
  if (n.length < 2) return [];
  return species
    .filter((s): s is Species => !!s && (plain(s.name).includes(n) || s.latin.toLowerCase().includes(n)))
    .sort((a, b) =>
      (geoScore ? Math.sign(geoScore[b.id] - geoScore[a.id]) : 0) ||
      Number(plain(b.name).startsWith(n)) - Number(plain(a.name).startsWith(n)) || a.name.length - b.name.length)
    .slice(0, limit);
}

let store: Cache | null = null;
async function getFile(path: string, onBytes: (n: number) => void): Promise<ArrayBuffer> {
  const url = new URL(base + path, location.href).href;
  try { store ??= await caches.open(MODEL_CACHE); } catch { store = null; }
  const hit = await store?.match(url);
  if (hit) { const b = await hit.arrayBuffer(); onBytes(b.byteLength); return b; }
  const r = await fetch(url);
  if (!r.ok || !r.body) throw new Error(`Nie udało się pobrać modelu (${r.status})`);
  const parts: Uint8Array<ArrayBuffer>[] = [];
  const reader = r.body.getReader();
  for (;;) { const { done, value } = await reader.read(); if (done) break; parts.push(value); onBytes(value.length); }
  const blob = new Blob(parts);
  try { await store?.put(url, new Response(blob)); } catch { /* Brak miejsca: aplikacja działa, ale nie offline. */ }
  return blob.arrayBuffer();
}

export class Recognizer {
  private w = new Worker(new URL('./worker.ts', import.meta.url), { type: 'module' });
  private next = 1;
  private wait = new Map<number, { ok: (v: unknown) => void; no: (e: Error) => void }>();
  geoScore: Float32Array | null = null;
  private constructor() {
    this.w.onmessage = (e: MessageEvent<{ id: number; ok?: unknown; error?: string }>) => {
      const p = this.wait.get(e.data.id);
      this.wait.delete(e.data.id);
      if (e.data.error) p?.no(new Error(e.data.error)); else p?.ok(e.data.ok);
    };
    this.w.onerror = (e) => { for (const p of this.wait.values()) p.no(new Error(e.message || 'Błąd rozpoznawania')); this.wait.clear(); };
  }
  private call(m: Payload, transfer: Transferable[] = []): Promise<unknown> {
    const id = this.next++;
    return new Promise((ok, no) => { this.wait.set(id, { ok, no }); this.w.postMessage({ ...m, id }, transfer); });
  }
  static async create(onProgress: (f: number) => void): Promise<Recognizer> {
    let done = 0;
    const add = (n: number) => { done += n; onProgress(Math.min(1, done / SIZE)); };
    const [audio, geo] = await Promise.all(FILES.map((f) => getFile(f, add)));
    const r = new Recognizer();
    try {
      await r.call({ type: 'start', audio, geo }, [audio, geo]);
    } catch (e) { r.w.terminate(); throw e; }
    return r;
  }
  async setPlace(lat: number, lon: number, d = new Date()): Promise<void> {
    const week = d.getMonth() * 4 + Math.min(3, Math.floor((d.getDate() - 1) / 7)) + 1;
    this.geoScore = (await this.call({ type: 'miejsce', lat, lon, week })) as Float32Array;
  }
  /** Prawdopodobieństwa dla 3 sekund dźwięku (jeden kanał). */
  async classify(samples: Float32Array, fs: number): Promise<Hit[]> {
    const p = (await this.call({ type: 'glos', samples, fs }, [samples.buffer])) as Float32Array;
    return pickHits(p, species, this.geoScore);
  }
}

export const SURE = 0.65;
export const MAYBE = 0.35;
export function pickHits(p: Float32Array, list: (Species | null)[], geo: Float32Array | null): Hit[] {
  const out: Hit[] = [];
  for (const s of list) {
    if (!s || p[s.id] < 0.1) continue;
    let v = Math.min(p[s.id], 1 - 1e-6);
    if (s.bias) v = 1 / (1 + Math.exp(-(Math.log(v / (1 - v)) + s.bias)));
    const rare = !!geo && geo[s.id] < 0.03;
    // Gatunek nietypowy dla miejsca i pory roku musi być naprawdę wyraźny.
    if (rare && v < 0.85) continue;
    if (v >= 0.1) out.push({ id: s.id, p: v, rare });
  }
  return out.sort((a, b) => b.p - a.p).slice(0, 10);
}
