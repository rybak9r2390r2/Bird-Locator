#!/usr/bin/env python3
"""Przygotowuje pliki wkładane do aplikacji (folder app/src/main/assets):
modele BirdNET, listę gatunków i zdjęcia ptaków na wolnych licencjach z Wikimedia Commons.
Najpierw trzeba pobrać modele: cd aplikacja && npm run modele. Wymaga biblioteki pillow."""
import base64, csv, html, io, json, pathlib, re, shutil, sys, time, urllib.parse, urllib.request
from PIL import Image

TU = pathlib.Path(__file__).parent
MODELE = TU.parent / 'aplikacja/public/modele'
CEL = TU / 'app/src/main/assets'
ZDJ = TU / 'zdjecia'  # zachowywane między budowami
TAKS = 'https://raw.githubusercontent.com/birdnet-team/birdnet-live-app/f5ae29275b89f453c2b265d1c3768703bfc9f700/assets/models/taxonomy.csv'
WOLNE = re.compile(r'^(public domain|pd\b|cc0|cc[ -]by([ -]sa)?[ -][\d.]+)', re.I)
# Zdjęcia wybrane ręcznie, gdy to z Wikidanych słabo pokazuje ptaka: nazwa łacińska -> plik w Commons.
WYBRANE = {}


def pobierz(url, n=5):
    for i in range(n):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'BirdAppBuild/1.0'}), timeout=60) as r:
                return r.read()
        except Exception as e:
            if i == n - 1 or getattr(e, 'code', 0) == 404: raise
            time.sleep(4 * (i + 1))


def api(host, **q):
    return json.loads(pobierz(f'https://{host}/w/api.php?' + urllib.parse.urlencode({'format': 'json', **q})))


def czysto(s):
    return re.sub(r'\s+', ' ', html.unescape(re.sub(r'<[^>]+>', '', s or ''))).strip()


def zapasowe(l):
    """Gdy zdjęcie z Wikidanych nie ma wolnej licencji: pierwsze ze zdjęć wyróżnionych za jakość, z nazwą ptaka w tytule."""
    d = api('commons.wikimedia.org', action='query', generator='search', gsrnamespace=6, gsrlimit=30, prop='imageinfo',
            gsrsearch=f'intitle:"{l}" incategory:"Quality images" filetype:bitmap', iiprop='url|extmetadata', iiurlwidth=960)
    for p in sorted(d.get('query', {}).get('pages', {}).values(), key=lambda p: p['index']):
        w = p['imageinfo'][0]
        # Jaja i okazy z muzeów to nie to, czego szuka się w lesie.
        if re.search(r'egg|museum|MHNT|skull|nest|juv|chick|female', p['title'], re.I): continue
        if WOLNE.match(czysto(w['extmetadata'].get('LicenseShortName', {}).get('value'))): return w


def zdjecia(lacinskie):
    ZDJ.mkdir(exist_ok=True)
    opisy = json.loads((ZDJ / 'opisy.json').read_text()) if (ZDJ / 'opisy.json').exists() else {}
    brak = [l for l in lacinskie if l not in opisy]
    if not brak: return opisy
    q = {r['scientific_name']: r['wikidata_qid'] for r in csv.DictReader(io.StringIO(pobierz(TAKS).decode()))}
    pliki = {}
    for i in range(0, len(brak), 50):
        cz = [l for l in brak[i:i + 50] if q.get(l)]
        d = api('www.wikidata.org', action='wbgetentities', ids='|'.join(q[l] for l in cz), props='claims')['entities']
        for l in cz:
            try: pliki[l] = d[q[l]]['claims']['P18'][0]['mainsnak']['datavalue']['value']
            except KeyError: pass
    pliki.update({l: p for l, p in WYBRANE.items() if l in brak})
    info = {}
    nazwy = sorted(set(pliki.values()))
    for i in range(0, len(nazwy), 40):
        d = api('commons.wikimedia.org', action='query', titles='|'.join('File:' + n for n in nazwy[i:i + 40]), prop='imageinfo',
                iiprop='url|extmetadata', iiurlwidth=960)['query']
        zm = {n['to']: n['from'] for n in d.get('normalized', [])}
        for p in d['pages'].values():
            if 'imageinfo' in p: info[zm.get(p['title'], p['title'])[5:]] = p['imageinfo'][0]
    for l in brak:
        w = info.get(pliki.get(l))
        if not w or not WOLNE.match(czysto(w['extmetadata'].get('LicenseShortName', {}).get('value'))): w = zapasowe(l); print('zapasowe zdjęcie:', l, w and w['descriptionurl'])
        if not w: continue
        m = w['extmetadata']; lic = czysto(m['LicenseShortName']['value'])
        try: o = Image.open(io.BytesIO(pobierz(w['thumburl']))).convert('RGB')
        except Exception as e: print('nie pobrano:', l, e); continue
        o.thumbnail((640, 640)); o.save(ZDJ / (l.replace(' ', '_') + '.webp'), quality=62, method=6)
        opisy[l] = {'autor': czysto(m.get('Artist', {}).get('value'))[:80] or 'autor nieznany', 'licencja': lic, 'strona': w['descriptionurl']}
        time.sleep(.3)
    (ZDJ / 'opisy.json').write_text(json.dumps(opisy, ensure_ascii=False))
    return opisy


def podglad(lacinskie):
    """Mały arkusz wszystkich zdjęć w dzienniku budowania, żeby można było sprawdzić, czy ptak jest widoczny."""
    for s in range(0, len(lacinskie), 60):
        cz = lacinskie[s:s + 60]; a = Image.new('RGB', (10 * 130, 6 * 130))
        for i, l in enumerate(cz):
            f = ZDJ / (l.replace(' ', '_') + '.webp')
            if not f.exists(): continue
            o = Image.open(f); k = min(o.size); o = o.crop(((o.width - k) // 2, (o.height - k) // 2, (o.width + k) // 2, (o.height + k) // 2)).resize((126, 126))
            a.paste(o, (i % 10 * 130, i // 10 * 130))
        b = io.BytesIO(); a.save(b, 'JPEG', quality=70); t = base64.b64encode(b.getvalue()).decode()
        for n in range(0, len(t), 4000): print(f'ARKUSZ{s // 60}:' + t[n:n + 4000])


def main():
    CEL.mkdir(parents=True, exist_ok=True)
    for f in ('glos.onnx', 'miejsce.onnx'): shutil.copy(MODELE / f, CEL / f)
    g = json.loads((MODELE / 'gatunki.json').read_text())
    (CEL / 'gatunki.tsv').write_text('\n'.join('' if v is None else '\t'.join(map(str, v)) for v in g))
    ptaki = [[x.strip() for x in w.split('|')] for w in (TU / 'ptaki.txt').read_text().splitlines() if w and not w.startswith('#')]
    znane = {v[1] for v in g if v}
    zle = [p[0] for p in ptaki if p[0] not in znane]
    if zle: sys.exit(f'Nazwy spoza listy modelu: {zle}')
    lac = [p[0] for p in ptaki]
    stare = json.loads((ZDJ / 'opisy.json').read_text()) if (ZDJ / 'opisy.json').exists() else {}
    o = zdjecia(lac)
    if len(o) < .8 * len(lac): sys.exit(f'Za mało zdjęć: {len(o)} z {len(lac)}')
    (CEL / 'zdjecia').mkdir(exist_ok=True)
    wiersze = []
    for l, opis in ptaki:
        z = o.get(l)
        if z: shutil.copy(ZDJ / (l.replace(' ', '_') + '.webp'), CEL / 'zdjecia')
        wiersze.append('\t'.join([l, opis] + ([z['autor'], z['licencja'], z['strona']] if z else ['', '', ''])))
    (CEL / 'ptaki.tsv').write_text('\n'.join(wiersze))
    for f in (TU / 'czcionki').glob('*.ttf'): shutil.copy(f, CEL / f.name)
    print('zdjęć', len(o), 'z', len(lac), 'razem kB', sum(f.stat().st_size for f in ZDJ.glob('*.webp')) // 1024)
    podglad([l for l in lac if l in o and l not in stare])


if __name__ == '__main__': main()
