import '@fontsource-variable/inter';
import '@fontsource-variable/bricolage-grotesque';
import './style.css';
import QRCode from 'qrcode';
import { decodeFile, Mic, mono, now } from './dzwiek';
import { DEFAULT_BAND, songBand } from './dsp/pasmo';
import type { Band } from './dsp/fft';
import { norm360 } from './dsp/kat';
import { analyseScan, SECTORS, type ScanResult } from './dsp/skan';
import { DEFAULT_ARRAY, formatArray, locateArray, parseArray } from './dsp/uklad';
import { nearby } from './ebird';
import { Compass, Gps, type Place } from './kompas';
import { loadSpecies, MAYBE, MODEL_CACHE, nameOf, Recognizer, searchSpecies, SURE, type Hit, type Species } from './ml/ptaki';
import { locate, toGeo } from './miejsce';
import { decodeObs, encodeObs, FRESH_MS, loadObs, newId, saveObs, type Obs } from './namiary';
import { simulateTurn } from './symulacja';
import { compassName, dial, esc, plan, relative, turnDial, type Sector } from './ui/rysunki';

type View = 'nasluch' | 'skan' | 'wynik' | 'mapa' | 'ustawienia';
interface Heard { p: number; t: number; rare: boolean }
interface Result extends ScanResult { place: Place | null; heard: boolean; target: number | null }

const $ = <T extends Element>(s: string) => document.querySelector<T>(s);
const app = $<HTMLElement>('#app')!;
const get = (k: string) => { try { return localStorage.getItem(k); } catch { return null; } };
const put = (k: string, v: string | null) => { try { if (v === null) localStorage.removeItem(k); else localStorage.setItem(k, v); } catch { /* tryb prywatny */ } };

const mic = new Mic(), compass = new Compass(), gps = new Gps();
let rec: Recognizer | null = null;
let recState: 'brak' | 'pobieram' | 'gotowe' | 'blad' = 'brak';
let progress = 0;
let offline = false;
let compassOk = true;
let view: View = 'nasluch';
let target: number | null = Number(get('gatunek') ?? NaN);
if (!Number.isInteger(target)) target = null;
let heard = new Map<number, Heard>();
let bands = new Map<number, { band: Band; p: number }>();
let query = '';
let near: { s: Species; when: string }[] = [];
let obs: Obs[] = loadObs();
let mapSpecies: number | null | undefined;
let qr: { id: string; svg: string; url: string } | null = null;
let startErr = '';
let starting = false;
let scan: { from: number; seen: number[]; lastT: number; windows: { from: number; to: number; p: number }[]; ran: boolean } | null = null;
let result: Result | null = null;
let busy = false;
let fileInfo: { name: string; hits: Hit[]; az?: { azimuth: number; elevation: number; sigma: number }; note: string } | null = null;
let wake: WakeLockSentinel | null = null;

const targetName = () => (target === null ? null : nameOf(target));
const cap = (s: string) => s.charAt(0).toUpperCase() + s.slice(1);
const fresh = (o: Obs) => Date.now() - o.t < FRESH_MS;
let toastTimer = 0;
function toast(s: string) {
  const t = $('#toast')!;
  t.textContent = s;
  t.classList.add('on');
  clearTimeout(toastTimer);
  toastTimer = window.setTimeout(() => t.classList.remove('on'), 4500);
}

// ---------- Nasłuch ----------
async function startListening() {
  if (starting) return;
  starting = true;
  startErr = '';
  // Zgoda na kompas i mikrofon musi ruszyć w tym samym dotknięciu.
  const c = compass.start();
  const m = mic.start();
  gps.start();
  render();
  compassOk = await c;
  try { await m; } catch (e) {
    const n = (e as Error).name;
    startErr = n === 'NotAllowedError' ? 'Nie mam zgody na mikrofon. Włącz ją w ustawieniach strony w przeglądarce i spróbuj ponownie.'
      : n === 'NotFoundError' ? 'Nie znalazłem mikrofonu w tym urządzeniu.' : `Mikrofon nie ruszył: ${(e as Error).message}`;
  }
  starting = false;
  if (mic.running) {
    try { wake = (await navigator.wakeLock?.request('screen')) ?? null; } catch { wake = null; }
    void loadModel();
    void loop();
  }
  render();
}
function stopListening() {
  mic.stop();
  void wake?.release().catch(() => {});
  wake = null;
  heard = new Map();
  render();
}
mic.onEnd = () => { scan = null; if (view === 'skan') view = 'nasluch'; toast('Mikrofon został wyłączony.'); stopListening(); };

let loading: Promise<void> | null = null;
function loadModel(): Promise<void> {
  if (rec) return Promise.resolve();
  return (loading ??= (async () => {
    recState = 'pobieram';
    if (view === 'nasluch') render();
    try {
      rec = await Recognizer.create((f) => {
        progress = f;
        const b = $<HTMLElement>('#postep');
        if (b) b.style.width = `${Math.round(f * 100)}%`;
      });
      recState = 'gotowe';
      if (gps.last) await rec.setPlace(gps.last.lat, gps.last.lon);
      await checkOffline();
    } catch (e) { console.error(e); recState = rec ? 'gotowe' : 'blad'; }
    loading = null;
    if (view === 'nasluch') render();
  })());
}
gps.onFirst = (p) => {
  compass.setPlace(p.lat, p.lon);
  void rec?.setPlace(p.lat, p.lon).catch(console.error);
  void loadNear();
};
async function loadNear() {
  const key = get('ebird');
  if (!key || !gps.last || !navigator.onLine) return;
  try { near = await nearby(key, gps.last.lat, gps.last.lon); if (view === 'nasluch') render(); }
  catch (e) { toast(e instanceof TypeError ? 'Nie udało się połączyć z eBird.' : (e as Error).message); }
}

let looping = false;
async function loop() {
  if (looping) return;
  looping = true;
  while (mic.running) {
    const t = performance.now();
    const w = rec && mic.last3();
    if (w) {
      try {
        const copy = w.x.slice();
        const hits = await rec!.classify(w.x, mic.fs);
        onHits(hits, copy, w.end);
      } catch (e) { console.error(e); recState = 'blad'; rec = null; render(); break; }
    }
    await new Promise((r) => setTimeout(r, Math.max(80, 1000 - (performance.now() - t))));
  }
  looping = false;
}
function onHits(hits: Hit[], x: Float32Array, end: number) {
  const t = now();
  for (const h of hits) {
    const old = heard.get(h.id);
    if (h.p < MAYBE) continue;
    heard.set(h.id, { p: old && t - old.t < 6 ? Math.max(h.p, old.p * 0.9) : h.p, t, rare: h.rare });
    const b = bands.get(h.id);
    if (h.id === target || !b) if (!b || h.p >= b.p * 0.95) bands.set(h.id, { band: songBand(x, mic.fs), p: h.p });
  }
  for (const [id, h] of heard) if (t - h.t > 20) heard.delete(id);
  if (scan) {
    scan.ran = true;
    const p = hits.find((h) => h.id === target)?.p ?? 0;
    if (p >= 0.2) scan.windows.push({ from: end - 3, to: end, p });
  }
  if (view === 'nasluch') paintBirds();
}

// ---------- Pomiar ----------
const NEED = 8;
function beginScan() {
  if (!mic.running) return;
  scan = { from: now(), seen: new Array(SECTORS).fill(0), lastT: now(), windows: [], ran: false };
  mic.startScan();
  compass.startLog();
  gps.startLog();
  view = 'skan';
  render();
}
async function finishScan() {
  if (!scan || busy) return;
  const s = scan;
  busy = true;
  const headings = compass.endLog(), audio = mic.endScan(), place = gps.endLog();
  render();
  await new Promise((r) => setTimeout(r, 60));
  if (audio) {
    const sg = Number(get('mikrofony'));
    const heardIt = s.windows.length > 0;
    const r = analyseScan({
      ...audio, fs: mic.fs, headings, windows: heardIt ? s.windows : undefined,
      band: (target !== null && bands.get(target)?.band) || DEFAULT_BAND,
      micSign: sg === 1 || sg === -1 ? sg : null,
    });
    result = { ...r, place, heard: heardIt, target };
    view = 'wynik';
  } else { toast('Nie dostałem dźwięku z mikrofonu.'); view = 'nasluch'; }
  scan = null;
  busy = false;
  render();
}
function cancelScan() { mic.endScan(); compass.endLog(); gps.endLog(); scan = null; view = 'nasluch'; render(); }

function addObs(o: Omit<Obs, 'id' | 't' | 'who'>) {
  obs.push({ ...o, id: newId(), t: Date.now(), who: get('podpis') ?? '' });
  saveObs(obs);
  mapSpecies = o.species;
  qr = null;
  view = 'mapa';
  render();
}
function saveResult() {
  if (!result?.ok) return;
  if (!result.place) return toast('Czekam na GPS. Bez położenia nie zapiszę kierunku.');
  const { place, bearing, sigma, method } = result;
  if (result.ambiguous) put('mikrofony', String(result.usedSign));
  addObs({ lat: place.lat, lon: place.lon, posSigma: place.acc, bearing, sigma, species: result.target, source: method! });
}
function saveManual(bearing: number | null, extra: Partial<Obs> = {}) {
  if (bearing === null) return toast('Kompas jeszcze nie działa. Porusz telefonem w powietrzu, kreśląc ósemkę.');
  const p = gps.last;
  if (!p || Date.now() - p.t > 30000) return toast(gps.error ?? 'Czekam na GPS. Spróbuj za chwilę.');
  addObs({ lat: p.lat, lon: p.lon, posSigma: p.acc, bearing, sigma: 12, species: target, source: 'reczny', ...extra });
}

// ---------- Przykład ----------
async function runDemo() {
  busy = true;
  render();
  await new Promise((r) => setTimeout(r, 60));
  const o = { lat: 52.2297, lon: 21.0122 }, bird = [18, 42], spots = [[0, 0], [27, 4]];
  obs = obs.filter((x) => !x.demo);
  const sp = searchSpecies('wilga', null).find((s) => s.latin === 'Oriolus oriolus')?.id ?? null;
  spots.forEach(([x, y], i) => {
    const truth = norm360((Math.atan2(bird[0] - x, bird[1] - y) * 180) / Math.PI);
    const r = analyseScan({ ...simulateTurn({ bearing: truth, stereo: i === 0, seconds: 24, seed: i + 3 }), band: { lo: 1000, hi: 4000 } });
    if (r.ok) obs.push({ id: newId(), ...toGeo(o, x, y), posSigma: 4, bearing: r.bearing, sigma: r.sigma, species: sp, t: Date.now(), source: r.method!, who: '', demo: true });
  });
  mapSpecies = sp;
  busy = false;
  view = 'mapa';
  render();
}

// ---------- Ekrany ----------
const nav = () => {
  const items: [View, string, string][] = [
    ['nasluch', 'Nasłuch', '<circle cx="11" cy="11" r="3"/><path d="M5.500 5.500a8 8 0 000 11M16.500 5.500a8 8 0 010 11"/>'],
    ['mapa', 'Mapa', '<path d="M2 5l6-2 6 2 6-2v14l-6 2-6-2-6 2zM8 3v14M14 5v14"/>'],
    ['ustawienia', 'Więcej', '<path d="M4 6h14M4 11h14M4 16h14"/>'],
  ];
  return `<nav aria-label="Główne">${items.map(([v, l, p]) => `<button type="button" data-act="view" data-v="${v}" ${view === v ? 'aria-current="page"' : ''}><svg viewBox="0 0 22 22" aria-hidden="true">${p}</svg>${l}</button>`).join('')}</nav>`;
};
const modelNote = () =>
  recState === 'pobieram' ? `<div class="card"><p>Pobieram rozpoznawanie ptaków. Potem działa bez internetu.</p><div class="bar"><i id="postep" style="width:${Math.round(progress * 100)}%"></i></div></div>`
  : recState === 'blad' ? `<div class="warn">Rozpoznawanie gatunków nie działa. Kierunek nadal możesz zmierzyć. <button type="button" class="small" data-act="model">Spróbuj ponownie</button></div>` : '';

function viewListen(): string {
  const on = mic.running, t = targetName();
  return `<main><header class="top"><div><p class="mut">Skąd śpiewa</p><h1>${t ? `Szukam: ${esc(t)}` : 'Czyj głos namierzyć?'}</h1></div>${offline ? '<span class="pill">Offline gotowe</span>' : ''}</header>
${startErr ? `<div class="warn" role="alert">${esc(startErr)}</div>` : ''}${on && !compassOk ? '<div class="warn">Kompas jest niedostępny, a bez niego nie zmierzę kierunku. Potrzebny jest telefon i zgoda na czujniki ruchu.</div>' : ''}
${on ? modelNote() : ''}
${on ? '<section><h2 class="mut" style="font-family:inherit;font-size:14px;margin-bottom:6px">Słyszę teraz. Dotknij, którego szukasz.</h2><div id="ptaki" class="birds"></div></section>' : ''}
<section class="panel">${on
    ? `<h2>${t ? 'Zmierz, skąd śpiewa' : 'Zmierz, skąd dochodzi głos'}</h2><p>Gdy ptak śpiewa, obróć się raz powoli dookoła. Jeśli sam słyszysz, skąd dochodzi głos, wyceluj telefonem.</p>
<button type="button" class="btn main" data-act="scan" ${compassOk ? '' : 'disabled'}>Zmierz obrotem</button><div class="row"><button type="button" class="btn dark" data-act="point" ${compassOk ? '' : 'disabled'}>Celuję sam</button><button type="button" class="btn dark" data-act="stop">Zakończ</button></div>`
    : `<h2>Zacznij nasłuch</h2><p>Potrzebna jest zgoda na mikrofon, kompas i lokalizację. Dźwięk zostaje w telefonie.${offline ? '' : ' Pierwsze uruchomienie pobiera ok. 90 MB, więc najlepiej zrób to przez Wi-Fi.'}</p>
<button type="button" class="btn main" data-act="start" ${starting ? 'disabled' : ''}>${starting ? 'Uruchamiam…' : 'Słuchaj'}</button>`}</section>
<section><label for="szukaj">${t ? 'Zmień gatunek' : 'Wybierz gatunek'}</label><input id="szukaj" type="search" autocomplete="off" placeholder="np. wilga" value="${esc(query)}"><div id="wyniki" style="margin-top:8px"></div></section>
<div id="tarcza"></div></main>${nav()}`;
}
function paintBirds() {
  const el = $('#ptaki');
  if (!el) return;
  const list = [...heard].sort((a, b) => b[1].p - a[1].p).slice(0, 6);
  const html = list.length ? list.map(([id, h]) => `<button type="button" class="bird" data-act="pick" data-id="${id}" aria-pressed="${id === target}">${esc(cap(nameOf(id)))}<small>${h.rare ? 'rzadki tutaj' : h.p >= SURE ? 'pewne' : 'możliwe'}</small></button>`).join('')
    : `<p class="mut" style="grid-column:1/-1">${rec ? 'Na razie nie rozpoznaję żadnego ptaka.' : 'Czekam na rozpoznawanie.'}</p>`;
  if (el.innerHTML !== html) el.innerHTML = html;
}
function paintSearch() {
  const el = $('#wyniki');
  if (!el) return;
  const found = searchSpecies(query, rec?.geoScore ?? null, 8);
  const recent = new Map(near.map((n) => [n.s.id, n.when]));
  const item = (s: Species) => `<li><button type="button" class="pick" data-act="pick" data-id="${s.id}">${esc(cap(s.name))}<br><span class="mut" style="font-weight:400">${esc(s.latin)}${recent.has(s.id) ? ` · eBird: ${recent.get(s.id)}` : ''}</span></button></li>`;
  el.innerHTML = found.length ? `<ul class="list">${found.map(item).join('')}</ul>`
    : query.trim().length > 1 ? '<p class="mut">Nie ma takiego gatunku na liście.</p>'
    : target !== null ? '<button type="button" class="small" data-act="pick" data-id="-1">Dowolny głos, bez gatunku</button>'
    : near.length ? `<p class="mut" style="margin-bottom:6px">Ostatnio w okolicy według eBird</p><ul class="list">${near.slice(0, 5).map((n) => item(n.s)).join('')}</ul>` : '';
}

function viewScan(): string {
  return `<main><header><p class="mut">Pomiar${targetName() ? ` · ${esc(targetName()!)}` : ''}</p><h1>${busy ? 'Liczę kierunek…' : 'Obracaj się powoli'}</h1></header><div id="obrot"></div>
<section class="panel"><p>Trzymaj telefon płasko, tuż przy klatce piersiowej, górną krawędzią od siebie. Zrób pełny obrót w ok. 40 sekund i nie zasłaniaj mikrofonów palcami.</p>
<p id="status" aria-live="polite"></p><button type="button" class="btn main" data-act="finish" ${busy ? 'disabled' : ''}>Gotowe, policz</button><button type="button" class="btn dark" data-act="cancel" ${busy ? 'disabled' : ''}>Przerwij</button></section></main>`;
}
function viewResult(): string {
  const r = result!;
  const why = { cisza: 'Za mało śpiewu w czasie obrotu. Poczekaj, aż ptak znów zacznie, i powtórz.', 'malo-obrotu': 'Śpiew było słychać tylko w części obrotu. Zrób pełne koło, wolniej.', niejasne: 'Dźwięk był podobny ze wszystkich stron. Podejdź bliżej albo wyceluj telefonem sam.' };
  if (!r.ok) return `<main><header><h1>Nie wiem, skąd</h1></header><section class="panel"><p>${why[r.reason ?? 'niejasne']}</p><button type="button" class="btn main" data-act="scan">Powtórz pomiar</button><button type="button" class="btn dark" data-act="view" data-v="nasluch">Wróć</button></section></main>${nav()}`;
  return `<main><header><p class="mut">${esc(cap(nameOf(r.target)))}</p><h1 id="gdzie"></h1></header><div id="tarcza"></div>
${r.target !== null && !r.heard ? `<div class="warn">Podczas obrotu nie rozpoznałem gatunku: ${esc(nameOf(r.target))}. To może być kierunek innego głosu.</div>` : ''}
${r.ambiguous ? '<div class="warn">Nie wiem, czy ptak jest przed Tobą, czy dokładnie po przeciwnej stronie. Posłuchaj i w razie potrzeby odwróć strzałkę. Zapamiętam to dla tego telefonu.</div>' : ''}
<section class="panel"><h2>Na ${compassName(r.bearing)}, ±${Math.round(r.sigma)}°</h2><p>${r.method === 'stereo' ? 'Zmierzone dwoma mikrofonami telefonu.' : 'Zmierzone głośnością, bo telefon daje jeden mikrofon. To tylko przybliżenie.'} Wysokości, na której siedzi ptak, telefon nie zmierzy.</p>
<button type="button" class="btn main" data-act="save">Zapisz kierunek</button><div class="row">${r.method === 'stereo' ? '<button type="button" class="btn dark" data-act="flip">Odwróć o 180°</button>' : ''}<button type="button" class="btn dark" data-act="scan">Powtórz</button></div></section></main>${nav()}`;
}

function currentObs() {
  if (mapSpecies === undefined || !obs.some((o) => o.species === mapSpecies)) mapSpecies = obs.at(-1)?.species;
  return obs.filter((o) => o.species === mapSpecies);
}
const SRC = { stereo: 'dwa mikrofony', glosnosc: 'głośność', uklad: 'urządzenie', reczny: 'wycelowany ręcznie' };
function viewMap(): string {
  const list = currentObs();
  if (!list.length) return `<main><header><h1>Mapa</h1></header><section class="panel"><h2>Nie ma jeszcze kierunków</h2><p>Zapisz kierunek z jednego miejsca, przejdź ok. 25 m w bok i zapisz drugi. Tam, gdzie się przetną, jest ptak. Drugi kierunek może też przysłać inny telefon.</p><button type="button" class="btn main" data-act="view" data-v="nasluch">Idź do nasłuchu</button><button type="button" class="btn dark" data-act="demo" ${busy ? 'disabled' : ''}>${busy ? 'Liczę…' : 'Zobacz przykład'}</button></section></main>${nav()}`;
  const demo = list.some((o) => o.demo), active = list.filter(fresh), stale = new Set(list.filter((o) => !fresh(o)).map((o) => o.id));
  const res = locate(active);
  const me = !demo && gps.last ? gps.last : null;
  let title = '', text = '', link = '';
  if (res.ok) {
    const f = res.fix, from = me ? Math.hypot(...(() => { const o = active[0]; const k = 111320; return [(me.lon - o.lon) * k * Math.cos(o.lat * Math.PI / 180) - f.x, (me.lat - o.lat) * k - f.y] as const; })()) : f.distances.at(-1)!;
    title = `Około ${Math.round(from)} m ${me ? 'od Ciebie' : `od miejsca ${list.indexOf(active.at(-1)!) + 1}`}`;
    text = `Ptak jest najpewniej w zaznaczonym polu, z dokładnością ok. ${Math.max(3, Math.round(f.major))} m. Podejdź cicho, ale nie bliżej niż na 20 m.${f.outliers.length ? ' Jeden kierunek nie pasuje do reszty, więc go pominąłem.' : f.major > 30 ? ' To mało dokładne. Pomoże kolejny kierunek z innego miejsca.' : ''}`;
    link = `<a class="btn dark" target="_blank" rel="noopener noreferrer" href="https://www.google.com/maps/search/?api=1&query=${f.lat.toFixed(6)},${f.lon.toFixed(6)}">Otwórz w Mapach Google</a>`;
  } else if (res.reason === 'za-malo') { title = active.length ? 'Przejdź ok. 25 m w bok' : 'Te kierunki są nieaktualne'; text = active.length ? 'Jeden kierunek nie mówi, jak daleko jest ptak. Zmierz drugi z boku albo poproś drugą osobę z telefonem.' : 'Minęło ponad 10 minut i ptak mógł przelecieć. Zmierz od nowa.'; }
  else if (res.reason === 'rownolegle') { title = 'Kierunki są prawie takie same'; text = 'Przejdź dalej w bok, a nie w stronę ptaka, i zmierz jeszcze raz.'; }
  else { title = 'Kierunki się nie przecinają'; text = 'Ptak przeleciał albo jeden pomiar jest zły. Usuń go lub zmierz jeszcze raz.'; }
  const kinds = [...new Set(obs.map((o) => o.species))];
  return `<main><header><p class="mut">${esc(cap(nameOf(mapSpecies ?? null)))} · ${list.length === 1 ? '1 kierunek' : list.length < 5 ? `${list.length} kierunki` : `${list.length} kierunków`}</p><h1>Gdzie jest ptak</h1></header>
${demo ? '<div class="warn">To przykład z wymyślonym ptakiem. Dźwięk jest sztuczny, ale kierunki policzył prawdziwy program.</div>' : ''}
${kinds.length > 1 ? `<div class="birds">${kinds.map((k) => `<button type="button" class="bird" style="min-height:44px" data-act="kind" data-id="${k ?? -1}" aria-pressed="${k === mapSpecies}">${esc(cap(nameOf(k)))}</button>`).join('')}</div>` : ''}
${plan(list, res, me, stale)}<section class="panel" aria-live="polite"><h2>${title}</h2><p>${text}</p>${link}</section>
<ul class="list">${list.map((o, i) => `<li><span class="num ${o.remote ? 'r' : ''}">${i + 1}</span><div><b>Na ${compassName(o.bearing)}, ±${Math.round(o.sigma)}°</b><p class="mut">${o.remote ? `${o.who ? esc(o.who) : 'Inny telefon'} · ` : ''}${SRC[o.source]}${o.elevation !== undefined ? `, ${Math.round(o.elevation)}° w górę` : ''} · ${age(o.t)}</p></div>
${o.demo ? '' : `<button type="button" class="small" data-act="share" data-o="${o.id}">Wyślij</button>`}<button type="button" class="small" data-act="del" data-o="${o.id}" aria-label="Usuń kierunek ${i + 1}">Usuń</button></li>${qr?.id === o.id ? `<li><div><p style="margin-bottom:8px">Zeskanuj aparatem drugiego telefonu. Kod zawiera Twoje położenie.</p>${qr.svg}<div class="row" style="margin-top:8px"><button type="button" class="btn line" data-act="sendlink">Wyślij link</button></div></div></li>` : ''}`).join('')}</ul>
<button type="button" class="btn line" data-act="clear">${demo ? 'Zamknij przykład' : 'Ptak przeleciał, zacznij od nowa'}</button></main>${nav()}`;
}
const age = (t: number) => { const m = Math.floor((Date.now() - t) / 60000); return m < 1 ? 'przed chwilą' : m < 60 ? `${m} min temu` : `${Math.floor(m / 60)} godz. temu`; };

function viewMore(): string {
  const f = fileInfo, sg = get('mikrofony');
  return `<main><header><h1>Więcej</h1></header>
<section class="card"><h2>Przykład</h2><p>Zobacz na sztucznym głosie, jak dwa kierunki wskazują miejsce.</p><button type="button" class="btn line" data-act="demo" ${busy ? 'disabled' : ''}>${busy ? 'Liczę…' : 'Zobacz przykład'}</button></section>
<section class="card"><h2>Kilka telefonów</h2><p>Każda osoba mierzy ze swojego miejsca i na mapie dotyka „Wyślij”. Podpis pokaże, czyj to kierunek.</p><label>Twój podpis<input id="podpis" maxlength="20" autocomplete="off" value="${esc(get('podpis') ?? '')}"></label></section>
<section class="card"><h2>Klucz eBird</h2><p>Nieobowiązkowy. Podpowie ptaki widziane w okolicy w ostatnich dwóch tygodniach. Klucz zostaje w tym telefonie.</p><label>Klucz<input id="ebird" type="password" autocomplete="off" value="${esc(get('ebird') ?? '')}"></label><button type="button" class="btn line" data-act="ebird">Zapisz klucz</button></section>
<section class="card"><h2>Nagranie z pliku</h2><p>Rozpozna ptaki w nagraniu. Z pliku WAV z czterech mikrofonów policzy też kierunek i wysokość.</p>
<label>Plik dźwiękowy<input id="plik" type="file" accept="audio/*,.wav"></label>
<label>Położenie mikrofonów w mm: w prawo, do przodu, w górę<textarea id="uklad" spellcheck="false">${esc(get('uklad') ?? formatArray(DEFAULT_ARRAY))}</textarea></label>
${f ? `<div role="status"><h3>${esc(f.name)}</h3><p>${esc(f.note)}</p>${f.hits.length ? `<div class="birds" style="margin-top:8px">${f.hits.map((h) => `<div class="bird">${esc(cap(nameOf(h.id)))}<small>${Math.round(h.p * 100)}%${h.rare ? ' · rzadki tutaj' : ''}</small></div>`).join('')}</div>` : ''}${f.az ? `<button type="button" class="btn green" style="margin-top:10px" data-act="savefile">Telefon wzdłuż strzałki: zapisz kierunek</button>` : ''}</div>` : ''}</section>
${sg ? '<section class="card"><h2>Mikrofony telefonu</h2><p>Zapamiętałem, który mikrofon jest z przodu.</p><button type="button" class="btn line" data-act="resetmic">Zapomnij i sprawdzaj od nowa</button></section>' : ''}
<section class="card"><h2>O aplikacji</h2><p class="mut">Rozpoznawanie: BirdNET (Cornell Lab of Ornithology i Politechnika w Chemnitz), modele na licencji Apache 2.0. To niezależny projekt, niezwiązany z BirdNET ani eBird. Wyniki bywają błędne. Nie płosz ptaków i nie podawaj publicznie miejsc lęgowych rzadkich gatunków.</p></section></main>${nav()}`;
}

async function analyseFile(f: File) {
  const text = $<HTMLTextAreaElement>('#uklad')!.value, mics = parseArray(text);
  if (!mics) return toast('Położenie mikrofonów: w każdym wierszu wpisz trzy liczby w milimetrach.');
  put('uklad', text === formatArray(DEFAULT_ARRAY) ? null : text);
  const show = (note: string, hits: Hit[] = [], az?: NonNullable<typeof fileInfo>['az']) => { fileInfo = { name: f.name, note, hits, az }; if (view === 'ustawienia') render(); };
  show('Analizuję…');
  try {
    const { channels, fs } = await decodeFile(f);
    await loadModel();
    const best = new Map<number, Hit>();
    let bestAt = 0, bestP = 0;
    const m = mono(channels), len = Math.min(m.length, fs * 180);
    for (let s = 0; rec && s < Math.max(1, len - fs * 1.5); s += fs * 1.5) {
      for (const h of await rec.classify(m.slice(s, s + fs * 3), fs)) {
        if (h.p >= (best.get(h.id)?.p ?? MAYBE)) best.set(h.id, h);
        if ((target === null || h.id === target) && h.p > bestP) { bestP = h.p; bestAt = s; }
      }
    }
    const hits = [...best.values()].sort((a, b) => b.p - a.p).slice(0, 8);
    let note = !rec ? 'Rozpoznawanie nie działa, bo nie udało się pobrać modelu.' : hits.length ? 'Rozpoznane głosy:' : 'Nie rozpoznałem żadnego ptaka.';
    if (channels.length >= 4 && channels.length !== mics.length) note += ` Plik ma ${channels.length} kanałów, a wpisane są położenia ${mics.length} mikrofonów.`;
    else if (channels.length >= 4) {
      const cut = channels.map((c) => c.slice(bestAt, bestAt + fs * 3));
      const r = locateArray(cut, fs, mics, bestP >= MAYBE ? songBand(cut[0], fs) : DEFAULT_BAND);
      if (r.ok) return show(`Kierunek: ${Math.round(r.azimuth)}° w prawo od strzałki, ${Math.round(r.elevation)}° w górę. ${note}`, hits, r);
      note += ' Kierunku nie da się ustalić.';
    } else note += ` Plik ma ${channels.length === 1 ? 'jeden kanał' : `${channels.length} kanały`}, więc nie policzę kierunku.`;
    show(note, hits);
  } catch (e) { console.error(e); show('Nie umiem odczytać tego pliku. Najpewniejszy jest WAV.'); }
}

// ---------- Rysowanie ----------
function render() {
  const y = scrollY, active = document.activeElement?.id, pos = (document.activeElement as HTMLInputElement | null)?.selectionStart;
  app.innerHTML = { nasluch: viewListen, skan: viewScan, wynik: viewResult, mapa: viewMap, ustawienia: viewMore }[view]();
  paintBirds();
  paintSearch();
  tick();
  if (active) { const el = document.getElementById(active) as HTMLInputElement | null; el?.focus({ preventScroll: true }); if (el?.type === 'search' && pos != null) el.setSelectionRange(pos, pos); }
  scrollTo(0, y);
}
function sectors(): Sector[] {
  if (view === 'wynik' && result?.ok) return [{ bearing: result.bearing, sigma: result.sigma, name: '', main: true },
    ...(result.ambiguous ? [{ bearing: result.bearing + 180, sigma: result.sigma, name: '?', main: false }] : [])];
  const last = new Map<number | null, Obs>();
  for (const o of obs) if (!o.remote && !o.demo && fresh(o)) last.set(o.species, o);
  return [...last.values()].map((o) => ({ bearing: o.bearing, sigma: o.sigma, name: o.species === null ? '?' : cap(nameOf(o.species)), main: o.species === target }))
    .sort((a, b) => Number(a.main) - Number(b.main));
}
function tick() {
  const h = compass.heading;
  if (view === 'nasluch' || view === 'wynik') {
    const el = $('#tarcza');
    const s = sectors();
    if (el) el.innerHTML = h !== null || s.length ? dial(h, s) : '';
    const g = $('#gdzie');
    if (g && result) { const t = relative(result.bearing, h); if (g.textContent !== t) g.textContent = t; }
  }
  if (view === 'skan' && scan && !busy) {
    const t = now(), dt = Math.min(0.5, t - scan.lastT);
    scan.lastT = t;
    if (h !== null) scan.seen[Math.floor(h / (360 / SECTORS)) % SECTORS] += dt * 10;
    const el = $('#obrot');
    if (el) el.innerHTML = turnDial(h, scan.seen, NEED);
    const done = scan.seen.filter((x) => x >= NEED).length, st = $('#status');
    const msg = h === null ? 'Kompas nie daje odczytu. Pokreśl telefonem ósemkę w powietrzu.'
      : done >= SECTORS ? 'Pełny obrót gotowy. Możesz zakończyć albo zrobić drugi, dokładniejszy.'
      : target !== null && scan.ran && !scan.windows.length ? `Jeszcze nie słyszę: ${targetName()}.` : `Zebrane ${done} z ${SECTORS} kierunków.`;
    if (st && st.textContent !== msg) st.textContent = msg;
    if (t - scan.from > 88) void finishScan();
  }
}
setInterval(tick, 100);

// ---------- Zdarzenia ----------
async function share(id: string) {
  if (qr?.id === id) { qr = null; return render(); }
  const o = obs.find((x) => x.id === id);
  if (!o) return;
  const url = `${location.origin}${location.pathname}#n=${encodeObs(o)}`;
  const svg = await QRCode.toString(url, { type: 'svg', margin: 2, errorCorrectionLevel: 'L' });
  qr = { id, url, svg: svg.replace('<svg ', '<svg class="qr" role="img" aria-label="Kod QR z kierunkiem" ') };
  render();
}
app.addEventListener('click', (e) => {
  const b = (e.target as Element).closest<HTMLElement>('[data-act]');
  if (!b) return;
  const id = Number(b.dataset.id);
  switch (b.dataset.act) {
    case 'start': void startListening(); break;
    case 'stop': stopListening(); break;
    case 'model': void loadModel().then(loop); break;
    case 'view': view = b.dataset.v as View; render(); scrollTo(0, 0); break;
    case 'pick': target = id < 0 ? null : id; put('gatunek', target === null ? null : String(target)); query = ''; render(); break;
    case 'scan': if (mic.running) beginScan(); else { view = 'nasluch'; render(); } break;
    case 'finish': void finishScan(); break;
    case 'cancel': cancelScan(); break;
    case 'point': saveManual(compass.heading); break;
    case 'save': saveResult(); break;
    case 'flip':
      if (result) { result.usedSign = result.usedSign === 1 ? -1 : 1; result.bearing = norm360(result.bearing + 180); result.ambiguous = false; put('mikrofony', String(result.usedSign)); render(); }
      break;
    case 'savefile': {
      const a = fileInfo?.az;
      if (!mic.running && compass.heading === null) { void compass.start(); gps.start(); toast('Włączam kompas i GPS. Ustaw telefon wzdłuż strzałki i dotknij jeszcze raz.'); }
      else if (a) saveManual(compass.heading === null ? null : norm360(compass.heading + a.azimuth), { sigma: Math.hypot(a.sigma, 7), elevation: a.elevation, source: 'uklad', species: target ?? fileInfo!.hits[0]?.id ?? null });
      break;
    }
    case 'kind': mapSpecies = id < 0 ? null : id; qr = null; render(); break;
    case 'share': void share(b.dataset.o!); break;
    case 'sendlink':
      if (qr) {
        const url = qr.url;
        if (navigator.share) navigator.share({ title: 'Skąd śpiewa', url }).catch(() => {});
        else navigator.clipboard.writeText(url).then(() => toast('Link skopiowany.'), () => toast('Nie udało się skopiować linku.'));
      }
      break;
    case 'del': obs = obs.filter((o) => o.id !== b.dataset.o); saveObs(obs); render(); break;
    case 'clear': { const gone = currentObs(); obs = obs.filter((o) => !gone.includes(o)); saveObs(obs); render(); scrollTo(0, 0); break; }
    case 'demo': void runDemo(); break;
    case 'ebird': put('ebird', $<HTMLInputElement>('#ebird')!.value.trim() || null); near = []; toast('Zapisane w tym telefonie.'); void loadNear(); break;
    case 'resetmic': put('mikrofony', null); render(); break;
  }
});
app.addEventListener('input', (e) => {
  const i = e.target as HTMLInputElement;
  if (i.id === 'szukaj') { query = i.value; paintSearch(); }
  if (i.id === 'podpis') put('podpis', i.value.trim() || null);
});
app.addEventListener('change', (e) => {
  const i = e.target as HTMLInputElement;
  if (i.id === 'plik' && i.files?.[0]) void analyseFile(i.files[0]);
});
document.addEventListener('visibilitychange', () => {
  if (document.hidden || !mic.running) return;
  void mic.resume().catch(() => {});
  navigator.wakeLock?.request('screen').then((w) => { wake = w; }, () => {});
});

function readLink() {
  const m = location.hash.match(/^#n=([\w-]+)$/);
  if (!m) return;
  history.replaceState(null, '', location.pathname + location.search);
  const o = decodeObs(m[1]);
  if (!o) return toast('Ten link z kierunkiem jest uszkodzony.');
  if (obs.some((x) => x.id === o.id)) toast('Ten kierunek już tu jest.');
  else { obs.push(o); saveObs(obs); toast('Dodałem kierunek z innego telefonu.'); }
  mapSpecies = o.species;
  view = 'mapa';
  render();
}
addEventListener('hashchange', readLink);

async function checkOffline() {
  try { offline = !!navigator.serviceWorker?.controller && (await (await caches.open(MODEL_CACHE)).keys()).length >= 2; } catch { offline = false; }
}
async function main() {
  render();
  try { await loadSpecies(); } catch { startErr = 'Nie udało się wczytać listy gatunków. Odśwież stronę.'; }
  if (import.meta.env.PROD && 'serviceWorker' in navigator) {
    navigator.serviceWorker.addEventListener('controllerchange', () => void checkOffline().then(() => { if (view === 'nasluch') render(); }));
    navigator.serviceWorker.register('./sw.js').catch(console.error);
  }
  await checkOffline();
  render();
  readLink();
}
void main();
