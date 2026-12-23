# Skąd śpiewa

Pokazuje, z której strony śpiewa ptak. Działa w przeglądarce telefonu (Android i iPhone), a po pierwszym uruchomieniu także bez internetu.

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

- `aplikacja` – aplikacja
- `proba` – mała próbna aplikacja na Androida: czy telefon ma dwa dobre mikrofony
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
