# Płytka ESP32-S3 z czterema mikrofonami

Programu na płytkę jeszcze nie ma. Tu jest ustalone, czego oczekuje aplikacja, żeby urządzenie pasowało do niej od razu.

## Format

- Plik WAV, 4 kanały, 48 kHz, 16 lub 24 bity, bez filtrów i automatycznej głośności.
- Kanały w kolejności mikrofonów 1, 2, 3, 4. Wszystkie muszą być nagrane równocześnie.

## Położenie mikrofonów

W aplikacji, w „Więcej → Nagranie z pliku”, wpisuje się po jednym mikrofonie w wierszu, w milimetrach: **w prawo, do przodu (strzałka), w górę**. Po złożeniu trzeba zmierzyć otworki mikrofonów co do milimetra. Domyślnie (czworościan o boku 22 cm):

| Mikrofon | w prawo | do przodu | w górę |
|---|---|---|---|
| 1 | 0 | 127 | 0 |
| 2 | 110 | -64 | 0 |
| 3 | -110 | -64 | 0 |
| 4 (maszt) | 0 | 0 | 180 |

## Do zrobienia

- Pary mikrofonów (1–2 i 3–4) mogą ruszać z małym przesunięciem w czasie. Aplikacja jeszcze go nie koryguje; trzeba je zmierzyć na pierwszym prototypie.
- Połączenie na żywo. Strona HTTPS nie połączy się wprost z płytką przez zwykłe Wi-Fi, a cztery kanały USB nie działają na każdym telefonie, więc sposób wybierzemy po teście konkretnego telefonu.
