# Próba mikrofonów

Mała aplikacja na Androida, która sprawdza jedno: czy telefon ma dwa mikrofony nadające się do ustalania, skąd śpiewa ptak. Druga komórka albo głośnik gra ptaka, telefon jest około metra dalej, a na obrazie z kamery żółty pasek ma trafiać w to, co gra. Odległość mikrofonów aplikacja bierze z danych telefonu, jeśli je podaje.

- `Dzwiek.kt` – porównanie dwóch kanałów i strojenie (odległość i kolejność mikrofonów)
- `Proba.kt` – przebieg próby i wynik, bez niczego z Androida
- `Symulacja.kt` – udawany telefon i ptak, do testów i do sprawdzania ekranów: `adb shell am start -n pl.skadspiewa.proba/.MainActivity --ez udawany true`

Plik do instalacji buduje GitHub: `./gradlew testReleaseUnitTest assembleRelease`.
