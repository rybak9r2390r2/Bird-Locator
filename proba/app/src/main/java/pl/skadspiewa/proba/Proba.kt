package pl.skadspiewa.proba

import java.util.Locale
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.log10
import kotlin.math.sqrt

enum class Faza { SZUKAM, CELUJ, POCHYLAJ, PASKI, WYNIK }
enum class Kanaly { NIEZNANE, DWA, KOPIA, CISZA, BLAD }

/** Kierunki i osie w układzie świata; wszystkie wektory mają długość 1. */
typealias Wektor = DoubleArray

fun iloczyn(a: Wektor, b: Wektor) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
fun norm(a: Wektor): Wektor { val n = sqrt(iloczyn(a, a)); return doubleArrayOf(a[0] / n, a[1] / n, a[2] / n) }

/** Obrót telefonu w zapisie Androida (macierz 3x3 wierszami): świat = R * telefon. */
class Poza(val r: FloatArray) {
    val dlugiBok: Wektor get() = doubleArrayOf(r[1].toDouble(), r[4].toDouble(), r[7].toDouble())
    val kamera: Wektor get() = doubleArrayOf(-r[2].toDouble(), -r[5].toDouble(), -r[8].toDouble())
    /** Kierunek „w górę” widziany z telefonu. */
    val gora: Wektor get() = doubleArrayOf(r[6].toDouble(), r[7].toDouble(), r[8].toDouble())
    val naBoku get() = abs(gora[0]) > .75
    val pionowo get() = abs(gora[1]) > .75
    fun naSwiat(d: Wektor): Wektor = DoubleArray(3) { r[3 * it] * d[0] + r[3 * it + 1] * d[1] + r[3 * it + 2] * d[2] }
    fun naTelefon(w: Wektor): Wektor = DoubleArray(3) { r[it] * w[0] + r[3 + it] * w[1] + r[6 + it] * w[2] }
}

class Pasek(val os: Wektor, val rzut: Double, val czas: Long)
class Trafienie(val prawda: Double, val wynik: Double) {
    val blad get() = Math.toDegrees(asin(wynik.coerceIn(-1.0, 1.0)) - asin(prawda.coerceIn(-1.0, 1.0)))
    val dobre get() = abs(blad) <= 8
}

class Wejscie(val nazwa: String) {
    var kanaly = Kanaly.NIEZNANE
    var opis = ""
    var strojenie: Strojenie? = null
}

/** Przebieg próby bez niczego z Androida, dzięki czemu da się go sprawdzić testem. */
class Proba(val wejscia: List<Wejscie>, private val zmienWejscie: (Int) -> Unit) {
    var faza = Faza.SZUKAM; private set
    var wejscie = 0; private set
    var laptop: Wektor? = null; private set
    var postep = 0.0; private set
    var cichoOd = 0L; private set
    /** Ostatnio słychać było dźwięk (czas w ns). */
    var slychac = 0L; private set
    val paski = ArrayList<Pasek>()
    val pion = ArrayList<Trafienie>()
    val bok = ArrayList<Trafienie>()
    var bokiem = false; private set

    private var analiza = Analiza()
    private var pierwsza = true
    private val badane = ArrayList<Ramka>()
    private val kawalek = ArrayList<Pair<Ramka, Poza>>()
    private val pomiary = ArrayList<Pomiar>()
    private val spiew = ArrayList<Pomiar>()
    private var spiewPoza: Poza? = null
    private var spiewCzas = 0L

    @Synchronized fun ramka(l: FloatArray, r: FloatArray, poza: Poza?, czas: Long) {
        if (pierwsza) { pierwsza = false; cichoOd = czas }
        val x = analiza.ramka(l, r)
        if (x.aktywna) { slychac = czas; cichoOd = czas }
        when (faza) {
            Faza.SZUKAM -> szukam(x)
            Faza.POCHYLAJ, Faza.PASKI -> if (poza != null) kawalki(x, poza, czas)
            else -> {}
        }
    }

    private fun szukam(x: Ramka) {
        if (x.aktywna) badane += x
        postep = (wejscie + badane.size / 14.0) / wejscia.size
        if (badane.size < 14) return
        val l = badane.sumOf { it.eL }; val r = badane.sumOf { it.eR }; val i = badane.sumOf { it.iloczyn }
        val roznica = 1 - i * i / (l * r + 1e-30)
        val w = wejscia[wejscie]
        w.kanaly = when {
            l < 1e-4 * r || r < 1e-4 * l -> Kanaly.CISZA
            roznica < 1e-3 -> Kanaly.KOPIA
            else -> Kanaly.DWA
        }
        w.opis = String.format(Locale.US, "%s L/P %.1f dB, różnica %.4f", w.kanaly, 10 * log10((l + 1e-30) / (r + 1e-30)), roznica)
        nastepneSzukanie()
    }

    /** Telefon nie pozwolił otworzyć tego wejścia. */
    @Synchronized fun wejscieNieDziala(i: Int, powod: String) {
        if (i != wejscie) return
        wejscia[i].kanaly = Kanaly.BLAD; wejscia[i].opis = "BLAD $powod"
        if (faza == Faza.SZUKAM) nastepneSzukanie() else inneWejscie()
    }

    private fun nastepneSzukanie() {
        badane.clear()
        if (wejscie + 1 < wejscia.size) return przelacz(wejscie + 1)
        val i = wejscia.indexOfFirst { it.kanaly == Kanaly.DWA }
        if (i < 0) { faza = Faza.WYNIK; return }
        faza = Faza.CELUJ; postep = 0.0
        przelacz(i)
    }

    private fun przelacz(i: Int) {
        analiza = Analiza(); kawalek.clear(); spiew.clear(); spiewPoza = null
        if (i != wejscie || faza != Faza.SZUKAM) { wejscie = i; zmienWejscie(i) }
    }

    /** Użytkownik dotknął laptopa na obrazie z kamery. */
    @Synchronized fun wskazLaptopa(kierunek: Wektor) {
        if (faza == Faza.SZUKAM || faza == Faza.WYNIK) return
        laptop = norm(kierunek)
        kawalek.clear(); spiew.clear(); spiewPoza = null
        when (faza) {
            Faza.CELUJ -> { faza = Faza.POCHYLAJ; pomiary.clear(); postep = 0.0 }
            Faza.POCHYLAJ -> { pomiary.clear(); postep = 0.0 }
            else -> { (if (bokiem) bok else pion).clear(); paski.clear() }
        }
    }

    private fun kawalki(x: Ramka, poza: Poza, czas: Long) {
        if (!x.aktywna) { kawalek.clear(); if (czas - spiewCzas > 300_000_000L) koniecSpiewu(czas); return }
        kawalek += x to poza
        if (kawalek.size < 4) return
        val u = laptop ?: return
        val r = kawalek.map { iloczyn(it.second.dlugiBok, u) }
        val srodek = kawalek[1].second
        val ruch = r.max() - r.min()
        val z = Zgodnosc.z(kawalek.map { it.first })
        kawalek.clear()
        if (ruch > .12) return
        val p = Pomiar(r.average(), z)
        if (faza == Faza.POCHYLAJ) pochylanie(p) else spiew(p, srodek, czas)
    }

    private fun pochylanie(p: Pomiar) {
        pomiary += p
        if (pomiary.size > 160) pomiary.removeAt(0)
        val s = pomiary.map { it.rzut }.sorted()
        val zakres = s[(s.size * .9).toInt()] - s[(s.size * .1).toInt()]
        postep = minOf(pomiary.size / 28.0, zakres / .42).coerceAtMost(1.0)
        if (postep < 1) return
        val w = Strojenie.z(pomiary)
        // Słaby wynik może wynikać z echa, więc przed zmianą wejścia zbieramy trzy razy więcej.
        if (!w.dobre && pomiary.size < 84) { postep = .5 + .5 * pomiary.size / 84; return }
        wejscia[wejscie].strojenie = w
        if (w.dobre) { faza = Faza.PASKI; postep = 0.0 } else inneWejscie()
    }

    private fun inneWejscie() {
        val i = (wejscie + 1 until wejscia.size).firstOrNull { wejscia[it].kanaly == Kanaly.DWA }
        pomiary.clear(); postep = 0.0
        if (i == null) { faza = Faza.WYNIK; return }
        // Nowe wejście to inne mikrofony: strojenie od początku, stare trafienia się nie liczą.
        if (faza == Faza.PASKI) { faza = Faza.POCHYLAJ; bokiem = false; pion.clear(); bok.clear(); paski.clear() }
        przelacz(i)
    }

    private fun spiew(p: Pomiar, poza: Poza, czas: Long) {
        // Pasek liczymy z kawałka śpiewu, przy którym telefon był w miarę nieruchomy.
        if (spiew.isNotEmpty() && abs(spiew[0].rzut - p.rzut) > .05) koniecSpiewu(czas)
        if (spiew.isEmpty()) spiewPoza = poza
        spiew += p; spiewCzas = czas
        if (spiew.size >= 5) koniecSpiewu(czas)
    }

    private fun koniecSpiewu(czas: Long) {
        val s = wejscia[wejscie].strojenie; val poza = spiewPoza
        if (spiew.size >= 2 && s != null && poza != null && (if (bokiem) poza.naBoku else poza.pionowo)) {
            val r = s.rzut(Zgodnosc.srednia(spiew.map { it.zg }))
            paski += Pasek(poza.dlugiBok, r, czas)
            if (paski.size > 4) paski.removeAt(0)
            val lista = if (bokiem) bok else pion
            lista += Trafienie(spiew.map { it.rzut }.average(), r)
            postep = lista.size / ILE.toDouble()
            if (lista.size >= ILE) { if (bokiem) faza = Faza.WYNIK else { bokiem = true; postep = 0.0 } }
        }
        spiew.clear(); spiewPoza = null
    }

    enum class Werdykt { DZIALA, CZESCIOWO, SLABO, JEDEN, NIEZGODNE }

    val werdykt: Werdykt get() {
        fun ok(l: List<Trafienie>) = l.size >= ILE && l.count { it.dobre } >= .6 * l.size
        return when {
            wejscia.none { it.kanaly == Kanaly.DWA } -> Werdykt.JEDEN
            pion.isEmpty() -> Werdykt.NIEZGODNE
            ok(pion) && ok(bok) -> Werdykt.DZIALA
            ok(pion) || ok(bok) -> Werdykt.CZESCIOWO
            else -> Werdykt.SLABO
        }
    }

    @Synchronized fun raport(): String = buildString {
        appendLine("Wynik: $werdykt")
        wejscia.forEachIndexed { i, w ->
            append("${i + 1}. ${w.nazwa}: ${w.opis}")
            w.strojenie?.let { append(String.format(Locale.US, " | rozstaw %.1f cm, przes %.0f us, ocena %.2f / %.2f", it.rozstaw * 100, it.przes * 1e6, it.ocena, it.bezKierunku)) }
            appendLine()
        }
        fun lista(n: String, l: List<Trafienie>) = appendLine("$n ${l.count { it.dobre }}/${l.size}: " + l.joinToString(" ") { String.format(Locale.US, "%.0f>%+.0f", Math.toDegrees(asin(it.prawda.coerceIn(-1.0, 1.0))), it.blad) })
        lista("Pionowo", pion); lista("Na boku", bok)
    }

    companion object { const val ILE = 8 }
}
