package pl.skadspiewa

import java.util.Locale
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Przejście kilku kroków w bok. [kolko] to kierunek ptaka z pierwszego miejsca, [metry] przebyta droga, [strona] to 1 w prawo i -1 w lewo.
 * Ptak blisko przesuwa się po takim przejściu bardzo, a daleki prawie wcale. Nie trzeba iść dokładnie w bok:
 * odchylenie o 20 stopni zmienia odległość od nowego miejsca tylko o 6%.
 */
class Przejscie(val kolko: Wektor, val metry: Double, val strona: Int) {
    private val az = atan2(kolko[0], kolko[1]); private val wznos = kolko[2] / hypot(kolko[0], kolko[1])

    /** Ptak, którego z nowego miejsca widać o [zmiana] radianów w prawo od poprzedniego kierunku. */
    inner class Miejsce(val zmiana: Double) {
        /** Kąt, pod którym z miejsca ptaka widać całe przejście. Ujemny znaczy, że ptak jest nie po tej stronie, po której powinien. */
        val kat = -strona * zmiana
        private val tg = wznos * if (kat > 0) cos(kat) else 1.0
        val kierunek: Wektor = norm(doubleArrayOf(sin(az + zmiana), cos(az + zmiana), tg))
        /** Bardzo daleki ptak nie przesuwa się wcale, a przez pomyłkę pomiaru może się wydawać, że trochę w złą stronę. */
        val mozliwe get() = kat > -1.5 * KAT

        fun odleglosc(): Odleglosc {
            val a = maxOf(kat, 1e-3); val m = metry / sin(a)
            // Pomyłka kąta (oba kółka i czujnik obrotu) oraz długości kroków.
            val z = 1 + ZAPAS * sqrt((KAT / tan(a)).let { it * it } + KROKI * KROKI)
            return if (kat > 3 * KAT) Odleglosc(m, m / z, m * z, 1.5 + m * tg) else Odleglosc(m, metry / sin(maxOf(kat, 0.0) + 1.5 * KAT), null, 1.5 + m * tg)
        }
    }

    /** Gdzie mniej więcej szukać ptaka po przejściu: tam, gdzie byłby ptak oddalony o 15 m. */
    val okolo: Wektor get() = Miejsce(-strona * atan2(metry, 15.0)).kierunek

    /** Do raportu. */
    val opis get() = String.format(Locale.US, "przejście %.1f m w %s, kółko było na %.0f° w poziomie i %.0f° w górę", metry, if (strona > 0) "prawo" else "lewo", Math.toDegrees(az), Math.toDegrees(atan(wznos)))

    companion object {
        /** Zwykła pomyłka kąta, 3 stopnie. */
        private val KAT = Math.toRadians(3.0)
        /** Zwykła pomyłka od długości i kierunku przejścia. */
        private const val KROKI = .15
        /** Przy takim zapasie w symulowanym lesie prawdziwa odległość mieściła się w podanym zakresie w 8–9 próbach na 10. */
        private const val ZAPAS = 1.3
    }
}

/**
 * Jak daleko jest ptak od miejsca, w którym użytkownik teraz stoi: najpewniej [metry], zwykle między [od] a [dod].
 * Bardzo daleki ptak ma tylko [od]. [wysokosc] liczy się od ziemi, na płaskim terenie.
 */
class Odleglosc(val metry: Double, val od: Double, val dod: Double?, val wysokosc: Double) {
    /** Do raportu. */
    val opis get() = String.format(Locale.US, "%.1f m, od %.1f do %s, wysokość %.1f m", metry, od, dod?.let { String.format(Locale.US, "%.1f", it) } ?: "?", wysokosc)

    /** Tytuł i zdanie na kartę. */
    fun slowami(): Pair<String, String> =
        if (dod == null) "Daleko, ponad ${(od / 10).toInt() * 10} m" to "Przy tak dalekim ptaku 10 kroków to za mało, żeby policzyć dokładniej."
        else "Około ${metry.roundToInt()} m stąd" to "Raczej między ${od.roundToInt()} a ${dod.roundToInt()} m, ${if (wysokosc < .75) "przy ziemi" else "ok. ${wysokosc.roundToInt()} m nad ziemią"}, jeśli ptak nie zmienił miejsca."
}
