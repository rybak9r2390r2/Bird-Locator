# Skąd śpiewa – aplikacja na Androida

Słucha, sama rozpoznaje ptaki (BirdNET, w telefonie) i na obrazie z kamery pokazuje, gdzie szukać wybranego ptaka. Kierunek liczy z różnicy czasu, z jaką śpiew dochodzi do dwóch mikrofonów telefonu. Telefon pionowo daje wysokość, telefon na boku daje kierunek w poziomie.

## Uczciwie o dokładności

Kółko pokazuje się dopiero wtedy, gdy zgadzają się na nie co najmniej dwa śpiewy usłyszane pionowo i dwa na boku. Gdy śpiewy sobie przeczą, bo na przykład śpiewają na zmianę dwa ptaki tego samego gatunku, aplikacja o tym mówi, zamiast zgadywać.

Zasady dobrano na 120 symulowanych scenach z prawdziwymi śpiewami i rozpoznawaniem BirdNET, a potem sprawdzono na 120 innych, po 40 w każdym lesie. Pierwsze kółko: na ptaku / w pustym miejscu / nie pokazało się przez 12 śpiewów.

| | zwykły las | gęsty las | ptak za pniami |
|---|---|---|---|
| jeden ptak | 38 / 0 / 2 | 39 / 0 / 1 | 21 / 5 / 14 |
| ptak, który zmienia gałęzie | 39 / 0 / 1 | 40 / 0 / 0 | 21 / 5 / 14 |
| dwa takie ptaki na zmianę | 1 / 0 / 39 | 2 / 0 / 38 | 1 / 1 / 38 |

„Na ptaku” znaczy najwyżej 6,5° od niego (10°, gdy zmienia gałęzie).

### Ptaki nie na tę porę

Model BirdNET podaje też szansę spotkania gatunku w danym miejscu i tygodniu. Gdy jest mniejsza niż 3%, ptak nie trafia na listę, choćby głos brzmiał wyraźnie; przy 3–10% rozpoznanie musi być bardzo pewne (co najmniej 0,85). Prawdziwa rzadkość może się więc nie pokazać, ale nadal można ją wybrać po nazwie. Bez zgody na położenie liczy się środek Polski.

### Gdy ptak przeleci

Gdy kółko już jest, a ptak zaśpiewa z innej strony, kółko od razu znika i strzałka pokazuje, dokąd obrócić telefon. Drugi taki śpiew kasuje wszystko, co było przedtem, bo inaczej nowe kółko stałoby na starej wysokości. Telefon na boku zauważa przelot w lewo i w prawo, a pionowo tylko w górę i w dół. Te same sceny, ptak przelatuje o 13–95° w bok:

| | zwykły las | gęsty las | ptak za pniami |
|---|---|---|---|
| strzałka już po pierwszym śpiewie | 35 z 37 | 35 z 37 | 11 z 14 |
| po czterech śpiewach nowe kółko: na ptaku / w pustym miejscu | 32 / 0 | 29 / 0 | 5 / 1 |
| to samo w wersji 2 | 5 / 20 | 15 / 5 | 2 / 5 |

W pozostałych próbach po czterech śpiewach nie było jeszcze kółka albo stało w starym miejscu.

### „Jak daleko?”

Po przejściu 10 kroków w bok wystarczą dwa śpiewy z telefonem na boku. Kierunek do bliskiego ptaka bardzo się przy tym zmienia, a do dalekiego prawie wcale, i z tego wychodzi odległość. Te same sceny, ptak 9–33 m dalej, kroki z typową pomyłką 10%, marsz nie całkiem w bok:

| | zwykły las | gęsty las | ptak za pniami |
|---|---|---|---|
| połowa pomiarów myli się najwyżej o | 1,7 m | 1,9 m | 2,7 m |
| pomyłka do 3 m | 76% | 68% | 57% |
| ptak był w podanym zakresie | 94% | 92% | 75% |

Ptak musi w tym czasie zostać na miejscu. Gdy przeleci w trakcie przejścia, aplikacja zauważa to mniej więcej w połowie prób, a w reszcie podaje złą odległość. Wysokość nad ziemią jest liczona dla płaskiego terenu.

**W prawdziwym lesie jeszcze tego nie sprawdzono.** Mikrofony sprawdzono na jednym telefonie (OnePlus CPH2465) w pokoju, z ok. 1 m. Dlatego aplikacja sprawdza się sama: po „Widzę go!” trzeba dotknąć ptaka na obrazie, a ona liczy, o ile stopni kółko albo pasek był obok. Wyniki są w „Moje ptaki” i w raporcie w ustawieniach. Dotknięcie palcem też nie jest dokładne, szacunkowo do 2–3°.

## Nowa wersja

Po otwarciu (najwyżej co 10 minut) aplikacja czyta ze strony plik `apka/wersja.txt`, w którym jest tylko numer najnowszej wersji. Gdy jest wyższy od jej własnego, na liście ptaków pojawia się kartka „Jest nowa wersja aplikacji” z przyciskiem, który otwiera stronę z plikiem. Pobranie i instalację zatwierdza użytkownik. Bez internetu nic się nie zmienia. Wersje 1–3 tego nie miały, więc trzeba je raz zaktualizować ręcznie.

Wydając nową wersję, podnieś `versionCode` i `versionName` w `app/build.gradle.kts` i dopisz „Nowe w wersji …” w `aplikacja/public/apka/index.html`. `wersja.txt` powstaje przy budowaniu z gotowego pliku aplikacji.

## Pliki

- `Dzwiek.kt` – porównanie dwóch mikrofonów
- `Szukanie.kt` – składa śpiewy w jedno miejsce i decyduje, kiedy pokazać kółko, a kiedy strzałkę
- `Odleglosc.kt` – odległość po przejściu 10 kroków w bok
- `Sprawdzian.kt` – porównuje zaznaczonego ptaka z kółkiem i liczy pomyłkę
- `Silnik.kt` – rozpoznaje, kto śpiewa, i zalicza tylko śpiewy szukanego ptaka
- `Model.kt`, `Gatunki.kt` – modele BirdNET i lista gatunków
- `Sluch.kt`, `Mikrofon.kt`, `Kamera.kt` – mikrofon, ustawienie telefonu, kamera
- `Okolica.kt` – położenie, eBird i ptaki typowe dla miejsca i pory roku
- `Wydanie.kt` – sprawdza na stronie, czy jest nowsza wersja
- `Ekran*.kt`, `MainActivity.kt`, `Nakladka.kt`, `Szkic.kt`, `Wyglad.kt` – ekrany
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
