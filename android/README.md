# Skąd śpiewa – aplikacja na Androida

Słucha, sama rozpoznaje ptaki (BirdNET, w telefonie) i na obrazie z kamery pokazuje, gdzie szukać wybranego ptaka. Kierunek liczy z różnicy czasu, z jaką śpiew dochodzi do dwóch mikrofonów telefonu. Telefon pionowo daje wysokość, telefon na boku daje kierunek w poziomie.

## Uczciwie o dokładności

Próg, od którego pokazuje się kółko, dobrano na symulowanym lesie z prawdziwymi śpiewami. Na 28 innych scenach (po ok. 70 s) kółko pokazało się w 15 i za każdym razem pojawiło się najwyżej 6 stopni od ptaka: zwykły las 5 z 7, gęsty 4 z 7, ptak zmieniający gałęzie 4 z 7, ptak zasłonięty pniami 2 z 7. W pozostałych aplikacja nie zgadywała. **W prawdziwym lesie jeszcze tego nie sprawdzono.** Mikrofony sprawdzono na jednym telefonie (OnePlus CPH2465) w pokoju, z ok. 1 m.

## Pliki

- `Dzwiek.kt` – porównanie dwóch mikrofonów
- `Szukanie.kt` – składa śpiewy w jedno miejsce i decyduje, kiedy pokazać kółko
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
