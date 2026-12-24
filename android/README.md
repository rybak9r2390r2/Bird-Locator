# Skąd śpiewa – aplikacja na Androida

Słucha, sama rozpoznaje ptaki (BirdNET, w telefonie) i na obrazie z kamery pokazuje, gdzie szukać wybranego ptaka. Kierunek liczy z różnicy czasu, z jaką śpiew dochodzi do dwóch mikrofonów telefonu. Telefon pionowo daje wysokość, telefon na boku daje kierunek w poziomie.

## Uczciwie o dokładności

Kółko pokazuje się dopiero wtedy, gdy zgadzają się na nie co najmniej dwa śpiewy usłyszane pionowo i dwa na boku. Gdy śpiewy sobie przeczą, bo na przykład śpiewają na zmianę dwa ptaki tego samego gatunku, aplikacja o tym mówi, zamiast zgadywać.

Tę zasadę dobrano na symulowanym lesie z prawdziwymi śpiewami, a potem sprawdzono na 72 innych scenach, po 10 śpiewów w każdej, z prawdziwym rozpoznawaniem BirdNET. Pierwsze kółko: na ptaku / w pustym miejscu / nie pokazało się wcale.

| | zwykły las | gęsty las | ptak za pniami |
|---|---|---|---|
| jeden ptak | 22 / 0 / 2 | 21 / 0 / 3 | 14 / 1 / 9 |
| ptak, który zmienia gałęzie | 23 / 0 / 1 | 21 / 0 / 3 | 10 / 4 / 10 |
| dwa takie ptaki na zmianę | 1 / 0 / 23 | 0 / 2 / 22 | 1 / 2 / 21 |

„Na ptaku” znaczy najwyżej 6° od niego (10°, gdy zmienia gałęzie). Wersja 1 przy dwóch ptakach na zmianę stawiała kółko w pustym miejscu w 81 próbach na 180, obecna w 3 (te próby bez BirdNET: każdy śpiew uznany za rozpoznany).

**W prawdziwym lesie jeszcze tego nie sprawdzono.** Mikrofony sprawdzono na jednym telefonie (OnePlus CPH2465) w pokoju, z ok. 1 m. Dlatego aplikacja sprawdza się sama: po „Widzę go!” trzeba dotknąć ptaka na obrazie, a ona liczy, o ile stopni kółko albo pasek był obok. Wyniki są w „Moje ptaki” i w raporcie w ustawieniach. Dotknięcie palcem też nie jest dokładne, szacunkowo do 2–3°.

## Pliki

- `Dzwiek.kt` – porównanie dwóch mikrofonów
- `Szukanie.kt` – składa śpiewy w jedno miejsce i decyduje, kiedy pokazać kółko
- `Sprawdzian.kt` – porównuje zaznaczonego ptaka z kółkiem i liczy pomyłkę
- `Silnik.kt` – rozpoznaje, kto śpiewa, i zalicza tylko śpiewy szukanego ptaka
- `Model.kt`, `Gatunki.kt` – modele BirdNET i lista gatunków
- `Sluch.kt`, `Mikrofon.kt`, `Kamera.kt` – mikrofon, ustawienie telefonu, kamera
- `Okolica.kt` – położenie, eBird i ptaki typowe dla miejsca i pory roku
- `Ekran*.kt`, `MainActivity.kt`, `Nakladka.kt`, `Wyglad.kt` – ekrany
- `SprawdzenieActivity.kt`, `Proba.kt` – „Sprawdź mikrofony” w ustawieniach
- `Symulacja.kt` – udawany telefon i ptak, do testów
- `ptaki.txt` – ptaki ze zdjęciem i podpowiedzią, czego szukać

## Budowanie

```bash
node aplikacja/scripts/pobierz-modele.mjs   # modele BirdNET, ok. 77 MB
pip install pillow && python3 android/zasoby.py   # lista gatunków i zdjęcia z Wikimedia Commons
cd android && ./gradlew testReleaseUnitTest assembleRelease
```

GitHub buduje plik, uruchamia aplikację na emulatorze (`ekrany.sh`) i dopiero wtedy publikuje. Klucza eBird nie zapisuj w repozytorium: wpisuje się go w telefonie.
