package pl.skadspiewa

import java.util.Locale
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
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

fun plus(a: Wektor, x: Double, b: Wektor, y: Double): Wektor = DoubleArray(3) { a[it] * x + b[it] * y }

class Pasek(val os: Wektor, val rzut: Double) {
    /** Miejsce na pasku najbliższe kierunkowi [k]. */
    fun najblizej(k: Wektor): Wektor {
        val w = plus(k, 1.0, os, -iloczyn(k, os))
        return if (iloczyn(w, w) < 1e-9) k else plus(os, rzut, norm(w), sqrt(1 - rzut * rzut))
    }
    /** Po której stronie kierunku [k] leży pasek. */
    fun strona(k: Wektor): String {
        val n = najblizej(k)
        return if (abs(os[2]) > .75) { if (n[2] > k[2]) "wyżej" else "niżej" } else if (k[0] * n[1] < k[1] * n[0]) "w prawo" else "w lewo"
    }
}
/** Jeden śpiew: gdzie głośnik był naprawdę i co wyszło z dźwięku. */
class Trafienie(val prawda: Double, val wynik: Double, val zg: Zgodnosc, val os: Wektor, val kamera: Wektor) {
    val blad get() = stopnie(wynik) - stopnie(prawda)
    val dobre get() = abs(blad) <= DOBRZE
}

const val DOBRZE = 8.0
fun stopnie(rzut: Double) = Math.toDegrees(asin(rzut.coerceIn(-1.0, 1.0)))

class Wejscie(val nazwa: String) {
    var kanaly = Kanaly.NIEZNANE
    var opis = ""
    var strojenie: Strojenie? = null
    /** Od prawego do lewego mikrofonu w układzie telefonu, w metrach; null, gdy telefon tego nie podaje. */
    var mikrofony: Wektor? = null
    var kierunek: Kierunek? = null
    /** -1, gdy pomiar pokazał kolejność mikrofonów odwrotną niż podana. */
    var znak = 1.0
    /** Zapamiętuje położenie podane przez telefon. Zwraca false, gdy nic się nie zmieniło albo dane są bez sensu. */
    fun ustaw(wektor: Wektor?): Boolean {
        if (wektor == null || sqrt(iloczyn(wektor, wektor)) !in .04.. .3) return false
        val stary = mikrofony; val k = kierunek
        if (stary != null && plus(stary, 1.0, wektor, -1.0).all { abs(it) < .002 }) return false
        // Telefon zamienił kanały miejscami: stałe przesunięcie też zmienia wtedy znak.
        if (k != null && stary != null && iloczyn(stary, wektor) < 0) kierunek = Kierunek(k.rozstaw, -k.przes)
        mikrofony = wektor
        return true
    }
    val znanyRozstaw get() = mikrofony?.let { sqrt(iloczyn(it, it)) }
    fun os(poza: Poza): Wektor = mikrofony.let { m -> if (m == null) plus(poza.dlugiBok, znak, poza.dlugiBok, 0.0) else poza.naSwiat(plus(norm(m), znak, m, 0.0)) }
}

/** Przebieg próby bez niczego z Androida, dzięki czemu da się go sprawdzić testem. */
class Proba(val wejscia: List<Wejscie>, private val zmienWejscie: (Int) -> Unit) {
    var faza = Faza.SZUKAM; private set
    var wejscie = 0; private set
    var glosnik: Wektor? = null; private set
    private var glosnikPion: Wektor? = null
    var postep = 0.0; private set
    var cichoOd = 0L; private set
    /** Paski z ostatnich śpiewów oraz, osobno, paski wspólne z wszystkich śpiewów danego ustawienia. */
    val paski = ArrayList<Pasek>()
    var wspolnyPion: Pasek? = null; private set
    var wspolnyBok: Pasek? = null; private set
    val pion = ArrayList<Trafienie>()
    val bok = ArrayList<Trafienie>()
    var bokiem = false; private set
    /** Strojenie już się udało, teraz sprawdzamy paski. */
    var nastrojony = false; private set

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
        if (x.aktywna) cichoOd = czas
        when (faza) {
            Faza.SZUKAM -> szukam(x)
            Faza.POCHYLAJ, Faza.PASKI -> if (poza != null) kawalki(x, poza, czas)
            else -> {}
        }
    }

    /** Położenie mikrofonów podane przez telefon; może się zmienić po obróceniu telefonu. */
    @Synchronized fun mikrofony(i: Int, wektor: Wektor?) {
        val w = wejscia[i]
        // Kierunek ustalony bez danych telefonu zostaje, żeby nie mieszać dwóch sposobów w jednej próbie.
        if (w.mikrofony == null && w.kierunek != null || !w.ustaw(wektor)) return
        // Pomiary liczone po staremu nie pasują do nowych danych.
        pomiary.clear(); spiew.clear(); spiewPoza = null; kawalek.clear()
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
        if (i != wejscie || faza == Faza.WYNIK) return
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
        wejscie = i; zmienWejscie(i)
    }

    /** Użytkownik dotknął na obrazie tego, z czego gra ptak. */
    @Synchronized fun wskaz(kierunek: Wektor, naBoku: Boolean) {
        if (faza == Faza.SZUKAM || faza == Faza.WYNIK) return
        // Paski na boku sprawdzamy dopiero wtedy, gdy telefon rzeczywiście leży na boku.
        if (nastrojony && naBoku != bokiem) return
        glosnik = norm(kierunek); postep = 0.0
        kawalek.clear(); spiew.clear(); spiewPoza = null; paski.clear(); pomiary.clear()
        if (nastrojony) {
            faza = Faza.PASKI
            if (bokiem) { bok.clear(); wspolnyBok = null } else { pion.clear(); wspolnyPion = null; glosnikPion = glosnik }
        } else faza = Faza.POCHYLAJ
    }

    private fun kawalki(x: Ramka, poza: Poza, czas: Long) {
        if (!x.aktywna) { kawalek.clear(); if (czas - spiewCzas > 300_000_000L) koniecSpiewu(); return }
        kawalek += x to poza
        if (kawalek.size < 4) return
        val u = glosnik ?: return
        val r = kawalek.map { iloczyn(wejscia[wejscie].os(it.second), u) }
        val srodek = kawalek[1].second
        val z = Zgodnosc.z(kawalek.map { it.first })
        kawalek.clear()
        if (r.max() - r.min() > .12) return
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
        val w = wejscia[wejscie]
        val t = Strojenie.z(pomiary)
        val dobre = t.dobre(w.znanyRozstaw)
        // Słaby wynik może wynikać z echa, więc przed zmianą wejścia zbieramy trzy razy więcej.
        if (!dobre && pomiary.size < 84) { postep = .5 + .5 * pomiary.size / 84; return }
        w.strojenie = t
        if (!dobre) return inneWejscie()
        w.znak = if (t.rozstaw < 0) -1.0 else 1.0
        w.kierunek = Kierunek(w.znanyRozstaw ?: abs(t.rozstaw), t.przes)
        nastrojony = true; faza = Faza.CELUJ; postep = 0.0; pomiary.clear()
    }

    private fun inneWejscie() {
        val i = (wejscie + 1 until wejscia.size).firstOrNull { wejscia[it].kanaly == Kanaly.DWA }
        pomiary.clear(); postep = 0.0
        if (i == null) { faza = Faza.WYNIK; return }
        // Nowe wejście to inne mikrofony: strojenie od początku, stare trafienia się nie liczą.
        if (nastrojony) {
            nastrojony = false; bokiem = false; faza = Faza.CELUJ
            pion.clear(); bok.clear(); paski.clear(); wspolnyPion = null; wspolnyBok = null
        }
        przelacz(i)
    }

    private fun spiew(p: Pomiar, poza: Poza, czas: Long) {
        // Pasek liczymy z kawałka śpiewu, przy którym telefon był w miarę nieruchomy.
        if (spiew.isNotEmpty() && abs(spiew[0].rzut - p.rzut) > .05) koniecSpiewu()
        if (faza != Faza.PASKI) return
        if (spiew.isEmpty()) spiewPoza = poza
        spiew += p; spiewCzas = czas
        if (spiew.size >= 5) koniecSpiewu()
    }

    private fun koniecSpiewu() {
        val w = wejscia[wejscie]; val k = w.kierunek; val poza = spiewPoza
        if (spiew.size >= 2 && k != null && poza != null && (if (bokiem) poza.naBoku else poza.pionowo)) {
            val z = Zgodnosc.srednia(spiew.map { it.zg })
            val t = Trafienie(spiew.map { it.rzut }.average(), k.rzut(z), z, w.os(poza), poza.kamera)
            paski += Pasek(t.os, t.wynik)
            if (paski.size > 3) paski.removeAt(0)
            val lista = if (bokiem) bok else pion
            lista += t
            if (lista.size >= 3) wspolny(lista, k).let { if (bokiem) wspolnyBok = it else wspolnyPion = it }
            postep = lista.size / ILE.toDouble()
            if (lista.size >= ILE) {
                postep = 0.0; paski.clear()
                if (bokiem) faza = Faza.WYNIK else { bokiem = true; faza = Faza.CELUJ }
            }
        }
        spiew.clear(); spiewPoza = null
    }

    /** Jeden kierunek najlepiej zgodny ze wszystkimi śpiewami naraz; pojedyncze pomyłki się w nim gubią. */
    private fun wspolny(l: List<Trafienie>, k: Kierunek): Pasek {
        val a = l.last().os; val kam = l.last().kamera
        val e = norm(plus(kam, 1.0, a, -iloczyn(kam, a)))
        var naj = -1e9; var r = 0.0
        for (j in -120..120) {
            val kat = Math.toRadians(j * .5)
            val u = plus(e, cos(kat), a, sin(kat))
            val q = l.sumOf { k.ocena(it.zg, iloczyn(it.os, u)) }
            if (q > naj) { naj = q; r = sin(kat) }
        }
        return Pasek(a, r)
    }

    /** O ile stopni wspólny pasek minął głośnik. */
    fun bladWspolny(naBoku: Boolean): Double? {
        val p = (if (naBoku) wspolnyBok else wspolnyPion) ?: return null
        return stopnie(p.rzut) - stopnie(iloczyn(p.os, (if (naBoku) glosnik else glosnikPion) ?: return null))
    }

    enum class Werdykt { DZIALA, CZESCIOWO, SLABO, JEDEN, NIEZGODNE }

    val werdykt: Werdykt get() {
        fun ok(b: Boolean) = (if (b) bok else pion).let { l -> l.size >= ILE && l.count { it.dobre } * 2 >= l.size } && abs(bladWspolny(b) ?: 99.0) <= DOBRZE
        return when {
            wejscia.none { it.kanaly == Kanaly.DWA } -> Werdykt.JEDEN
            !nastrojony -> Werdykt.NIEZGODNE
            ok(false) && ok(true) -> Werdykt.DZIALA
            ok(false) || ok(true) -> Werdykt.CZESCIOWO
            else -> Werdykt.SLABO
        }
    }

    @Synchronized fun raport(): String = buildString {
        fun f(wzor: String, vararg x: Any?) = String.format(Locale.US, wzor, *x)
        appendLine("Wynik: $werdykt")
        wejscia.forEachIndexed { i, w ->
            append("${i + 1}. ${w.nazwa}: ${w.opis}")
            w.mikrofony?.let { append(f(" | podane %.1f cm (%.1f %.1f %.1f)", w.znanyRozstaw!! * 100, it[0] * 100, it[1] * 100, it[2] * 100)) }
            w.strojenie?.let { append(f(" | zmierzone %.1f cm, przes %.0f us, ocena %.2f / %.2f", it.rozstaw * 100, it.przes * 1e6, it.ocena, it.bezKierunku)) }
            appendLine()
        }
        for (b in listOf(false, true)) {
            val l = if (b) bok else pion
            append(if (b) "Na boku " else "Pionowo ").append("${l.count { it.dobre }}/${l.size}")
            bladWspolny(b)?.let { append(f(", razem %+.1f", it)) }
            append(": ").append(l.joinToString(" ") { f("%.0f>%+.0f", stopnie(it.prawda), it.blad) })
            // Osobne strojenie w każdym ustawieniu pokaże, czy telefon po obróceniu nie zamienia kanałów.
            if (l.size >= 3) Strojenie.z(l.map { Pomiar(it.prawda, it.zg) }).let { append(f(" | osobno %.1f cm, %.0f us, %.2f", it.rozstaw * 100, it.przes * 1e6, it.ocena)) }
            appendLine()
        }
    }

    companion object { const val ILE = 8 }
}
