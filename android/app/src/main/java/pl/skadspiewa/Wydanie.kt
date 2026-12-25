package pl.skadspiewa

import java.net.URL

/** Stąd użytkownik pobiera aplikację. Obok leży `wersja.txt` z numerem najnowszej wersji, zapisywany przy budowaniu. */
const val STRONA = "https://rybak9r2390r2.github.io/Bird-Locator/apka/"

/** Sam numer i nic więcej. Czego innego (strona błędu, logowanie do Wi-Fi w hotelu) nie zgadujemy. */
fun numerWersji(t: String): Int? = t.trim().takeIf { it.length in 1..6 && it.all { c -> c in '0'..'9' } }?.toInt()

/** Sprawdza na stronie, czy jest wersja nowsza niż [moje]. Sama niczego nie pobiera ani nie instaluje. */
class Wydanie(val moje: Int, private val adres: String = STRONA + "wersja.txt") {
    /** Numer ze strony; null, dopóki nie udało się go przeczytać. */
    @Volatile var najnowsze: Int? = null; private set
    @Volatile var trwa = false; private set
    @Volatile private var ostatnio = 0L

    val jestNowsze get() = (najnowsze ?: 0) > moje

    /** Zdanie do ustawień. */
    val opis get() = "Masz wersję $moje. " + when {
        jestNowsze -> "Na stronie jest już nowsza."
        najnowsze != null -> "To najnowsza."
        trwa -> "Sprawdzam, czy jest nowsza…"
        else -> "Nie udało się sprawdzić, czy jest nowsza. Potrzebny jest internet."
    }

    /** Pyta w tle. Strona i tak odświeża się co 10 minut, więc częściej tylko [naSile]. Bez internetu nic się nie zmienia. */
    fun sprawdz(naSile: Boolean = false) {
        if (trwa || !naSile && System.currentTimeMillis() - ostatnio < 10 * 60_000) return
        trwa = true
        Thread {
            runCatching { przeczytaj() }.getOrNull()?.let { najnowsze = it; ostatnio = System.currentTimeMillis() }
            trwa = false
        }.start()
    }

    private fun przeczytaj(): Int? {
        val p = URL(adres).openConnection()
        p.connectTimeout = 10_000; p.readTimeout = 10_000; p.useCaches = false
        p.setRequestProperty("User-Agent", "skad-spiewa") // zamiast domyślnego, w którym jest model telefonu
        return numerWersji(p.getInputStream().bufferedReader().use { r -> CharArray(32).let { String(it, 0, r.read(it).coerceAtLeast(0)) } })
    }
}
