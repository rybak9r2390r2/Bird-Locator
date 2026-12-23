// Pobiera modele BirdNET (Apache 2.0) z oficjalnego repozytorium BirdNET Live
// i buduje listę gatunków. Wersja jest przypięta, a sumy kontrolne sprawdzane.
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';

const COMMIT = 'f5ae29275b89f453c2b265d1c3768703bfc9f700';
const DIR = new URL('../public/modele/', import.meta.url).pathname;
const REPO = `birdnet-team/birdnet-live-app/${COMMIT}/assets/models/`;
const LFS = `https://media.githubusercontent.com/media/${REPO}`;
const RAW = `https://raw.githubusercontent.com/${REPO}`;
const FILES = [
  ['glos.onnx', 'BirdNET+_V3.0_Global_10K_FP16_BNL.onnx', '0de9e11c9e93494919618a4c7f5df258f426acf5597aa64ee825706b6ad64c31'],
  ['miejsce.onnx', 'BirdNET+_Geomodel_V4.1_Global_10K_INT8_BNL.onnx', '10e37de925ed4ae1a1588640a9a3c45e91c470dfdb08f18f7845b386b4cf0200'],
];
const sha = (b) => createHash('sha256').update(b).digest('hex');
// curl, bo Node nie korzysta sam z ustawień proxy.
const get = (url) => execFileSync('curl', ['-fsSL', '--retry', '4', url], { maxBuffer: 2 ** 28 });

mkdirSync(DIR, { recursive: true });
for (const [name, src, sum] of FILES) {
  if (existsSync(DIR + name) && sha(readFileSync(DIR + name)) === sum) { console.log(name, 'już jest'); continue; }
  const data = get(LFS + encodeURIComponent(src));
  if (sha(data) !== sum) throw new Error(`Zła suma kontrolna: ${name}`);
  writeFileSync(DIR + name, data);
  console.log(name, 'pobrano', data.length);
}

function csv(text, sep) {
  const rows = []; let row = [], cell = '', q = false;
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (q) { if (c === '"') { if (text[i + 1] === '"') { cell += '"'; i++; } else q = false; } else cell += c; }
    else if (c === '"') q = true;
    else if (c === sep) { row.push(cell); cell = ''; }
    else if (c === '\n') { row.push(cell.replace(/\r$/, '')); rows.push(row); row = []; cell = ''; }
    else cell += c;
  }
  if (cell || row.length) { row.push(cell); rows.push(row); }
  const head = rows.shift().map((h) => h.replace(/^\uFEFF/, ''));
  return rows.filter((r) => r.length > 1).map((r) => Object.fromEntries(head.map((h, i) => [h, r[i]])));
}
const base = 'BirdNET+_V3.0_Global_10K_FP16_BNL';
const labels = csv(get(RAW + encodeURIComponent(`${base}_Labels.csv`)).toString(), ';');
const tax = new Map(csv(get(RAW + 'taxonomy.csv').toString(), ',').map((r) => [r.birdnet_id, r]));
const bias = JSON.parse(get(RAW + encodeURIComponent(`${base}_ScoreBlacklist.json`)).toString());
// [nazwa polska, nazwa łacińska, kod eBird, przesunięcie wyniku]; null = to nie ptak.
const list = labels.map((l, i) => {
  if (Number(l.idx) !== i) throw new Error('Etykiety nie są po kolei');
  if (l.class !== 'Aves') return null;
  const t = tax.get(l.birdnet_id) ?? {};
  return [t.common_name_pl || l.com_name, l.sci_name, t.ebird_code || '', bias[l.com_name] ? +((bias[l.com_name] - 1) * 5).toFixed(2) : 0];
});
writeFileSync(DIR + 'gatunki.json', JSON.stringify(list));
console.log('gatunki.json', list.filter(Boolean).length, 'ptaków');
