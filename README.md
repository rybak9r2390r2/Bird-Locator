# Skąd śpiewa

Rozpoznaje ptaka po głosie i pokazuje, gdzie go szukać.

**Aplikacja na telefon z Androidem** (folder `android`): trzymasz telefon jak do zdjęcia, a śpiew rysuje na obrazie z kamery pasek. Po obróceniu telefonu na bok pojawia się drugi pasek, a na ich przecięciu kółko. Gdy ptak przeleci, strzałka pokazuje dokąd, a po przejściu 10 kroków w bok widać też odległość w metrach. Działa bez internetu i GPS. Do pobrania: <https://rybak9r2390r2.github.io/Bird-Locator/apka/>. Szczegóły są w [`android/README.md`](android/README.md).

Starsza wersja w przeglądarce (folder `aplikacja`) jest opisana niżej.

## Trzy sposoby użycia

| Czym | Co dostajesz | Stan |
|---|---|---|
| Jeden telefon | Gatunek i kierunek. Drugi kierunek, zmierzony ok. 25 m w bok, daje miejsce. | działa, do sprawdzenia w terenie |
| Kilka telefonów | Każdy mierzy ze swojego miejsca i wysyła kierunek linkiem albo kodem QR. | działa, do sprawdzenia w terenie |
| Urządzenie z 4 mikrofonami | Kierunek i wysokość z pliku WAV z czterema kanałami. | działa z pliku; połączenia na żywo jeszcze nie ma |

## Jak mierzyć telefonem

1. Dotknij „Słuchaj” i wybierz ptaka.
2. Gdy śpiewa, trzymaj telefon płasko przy klatce piersiowej i zrób powolny, pełny obrót (ok. 40 sekund).
3. Zapisz kierunek, przejdź ok. 25 m w bok i powtórz.

Jeśli telefon udostępnia dwa mikrofony, liczy się różnica czasu dotarcia dźwięku. Gdy jest jeden, zostaje głośność, bo ciało zasłania dźwięk z tyłu. To mniej dokładne. Możesz też wycelować telefonem na słuch („Celuję sam”).

## Uczciwie o dokładności

Obliczenia sprawdzono na symulacjach i na nagraniach ptaków odtwarzanych „z wybranej strony” w komputerze, **nie w lesie**. Echo, wiatr, liście, błąd kompasu i GPS pogorszą wynik. Pierwszy test w terenie: puść głos ptaka z głośnika z 10 m i porównaj.

## Prywatność

Dźwięk nie opuszcza telefonu. Link i kod QR z kierunkiem zawierają Twoje położenie. Klucz eBird jest zapisany tylko w przeglądarce telefonu; do eBird trafia położenie zaokrąglone do ok. 1 km. **Nie wpisuj klucza do plików w tym repozytorium.**

## Foldery

- `android` – aplikacja na telefon
- `aplikacja` – starsza wersja w przeglądarce, skrypt pobierający modele i strona z plikiem do pobrania
- `plytka` – ustalenia dla programu na ESP32-S3
- `obudowa` – miejsce na wymiary i model

## Dla programisty

```bash
cd aplikacja
npm install
npm run modele   # pobiera modele BirdNET, ok. 77 MB
npm test
npm run dev
```

Mikrofon i kompas działają tylko przez HTTPS albo na `localhost`. Po zmianie w gałęzi `main` stronę publikuje GitHub Actions; w ustawieniach repozytorium trzeba raz wybrać **Settings → Pages → Source: GitHub Actions**.

## Źródła

Modele i nazwy gatunków: [BirdNET Live](https://github.com/birdnet-team/birdnet-live-app) (Cornell Lab of Ornithology i Politechnika w Chemnitz; modele na licencji Apache 2.0). Projekt jest niezależny i niezwiązany z BirdNET, Merlin ani eBird.
