package pl.skadspiewa

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** Zaliczony kawałek śpiewu, do ok. 1 s: zgodność mikrofonów i ustawienie telefonu w tej chwili. */
class Slad(val zg: Zgodnosc, val os: Wektor, val kamera: Wektor, val czas: Long, val waga: Double) {
    /** Telefon pionowo daje wysokość, telefon na boku daje kierunek w poziomie. */
    val pionowo get() = abs(os[2]) > .75
    val poziomo get() = abs(os[2]) < .5
    val uklad get() = if (pionowo) 0 else if (poziomo) 1 else 2
}

/** Kawałki jednego śpiewu, w kolejności. */
typealias Spiew = List<Slad>

enum class Etap { CZEKAM, OBROC_NA_BOK, OBROC_PIONOWO, PRAWIE, JEST, PRZENIOSL, ECHO, ROZNE }

/** Wszystko, co wiadomo po ostatnim śpiewie. Nigdy się nie zmienia, bo ekran czyta go z innego wątku. */
class Stan(
    val etap: Etap = Etap.CZEKAM,
    /** Kółko; puste, gdy aplikacja nie jest pewna. */
    val miejsce: Wektor? = null,
    /** Najlepsze miejsce, także gdy jeszcze nie jest pewne. */
    val przypuszczenie: Wektor? = null,
    /** Przewaga najlepszego miejsca nad następnym, tym ważniejsza, im więcej było śpiewów. */
    val pewnosc: Double = 0.0,
    val pasPion: Pasek? = null, val pasBok: Pasek? = null,
    val slady: List<Slad> = emptyList(),
    /** Osobne śpiewy usłyszane z telefonem pionowo i na boku. */
    val pion: List<Spiew> = emptyList(), val bok: List<Spiew> = emptyList(),
    /** Znana dopiero po przejściu kilku kroków w bok. */
    val odleglosc: Odleglosc? = null,
    /** Ptak zaśpiewał już z innej strony, a tu było przedtem kółko. */
    val skad: Wektor? = null,
    /** Użytkownik przeszedł kilka kroków w bok i stoi już w nowym miejscu. */
    val przejscie: Przejscie? = null,
    /** Odległości nie będzie, bo ptak zmienił miejsce w czasie przejścia. */
    val uciekl: Boolean = false,
)

/**
 * Składa kolejne śpiewy jednego ptaka w jedno miejsce. Kółko pokazuje się dopiero wtedy, gdy zgadzają się na nie
 * co najmniej dwa śpiewy usłyszane pionowo i dwa na boku. Inaczej wysokość jednego ptaka i kierunek drugiego,
 * tego samego gatunku, dałyby miejsce, w którym nie ma żadnego.
 *
 * Gdy kółko już jest, a ptak zaśpiewa z innej strony, od razu wiadomo, w którą stronę obrócić telefon. Drugi taki
 * śpiew kasuje wszystko, co było przedtem, bo inaczej nowe kółko stałoby na starej wysokości.
 */
class Szukanie(private val kierunek: Kierunek, przejscie: Przejscie? = null) {
    @Volatile var stan = if (przejscie == null) Stan() else Stan(Etap.OBROC_NA_BOK, przejscie = przejscie); private set
    /** Wszystkie kawałki, także sprzed przelotu, dopóki nie jest on pewny. */
    private var slady = emptyList<Slad>()
    /** Ostatnie kółko, także to, które przed chwilą zniknęło. */
    private var kolko: Wektor? = null
    /** Początek pierwszego śpiewu z innej strony niż kółko i ustawienie telefonu w tej chwili; 0, gdy ptak się nie przeniósł. */
    private var przelot = 0L
    private var przelotUklad = 0
    /** Po przejściu w bok: skąd ptak śpiewał przedtem. Wtedy wystarczą śpiewy na boku, bo wysokość już jest znana. */
    private var przejscie = przejscie
    private var uciekl = false

    fun dodaj(s: Slad) {
        val bylo = stan.miejsce != null || przelot > 0
        // Każde ustawienie telefonu ma własny limit, żeby długie słuchanie na boku nie wymazało wysokości.
        val zbedny = slady.filter { it.uklad == s.uklad }.takeIf { it.size >= 16 }?.first()
        slady = slady.filter { it !== zbedny } + s
        kolko?.let { if (s.uklad != 2) sledz(s, it) }
        // Dopóki przelot nie jest pewny, liczą się tylko nowe śpiewy. Gdy alarm był fałszywy, wraca wszystko, co było przedtem.
        stan = if (przelot > 0) policz(slady.filter { it.czas >= przelot }, false) else policz(slady, bylo && kolko != null)
        if (stan.miejsce != null) { kolko = stan.miejsce; uciekl = false }
    }

    /** Czy najnowszy śpiew przyszedł z okolicy kółka [u]. Pierwszy z innej strony to jeszcze tylko podejrzenie, drugi z tej samej je potwierdza. */
    private fun sledz(s: Slad, u: Wektor) {
        val l = spiewy(slady.filter { it.uklad == s.uklad }); val n = l.last(); val od = n.first().czas
        if (!obok(n, u)) { if (przelotUklad == s.uklad && od >= przelot) przelot = 0; return }
        val skad = kierunekPaska(n)!!; val p = l.getOrNull(l.size - 2)
        val pewny = when {
            p != null && obok(p, u) -> if (pasuje(p, skad)) p.first().czas else od
            przelot in 1 until od -> przelot
            else -> 0
        }
        when {
            pewny > 0 -> { slady = slady.filter { it.czas >= pewny }; kolko = null; przelot = 0; przejscie = null }
            // Z tamtej strony już raz śpiewał, a potem znów z kółka: to raczej drugi ptak albo echo.
            przelot == 0L && l.dropLast(1).none { obok(it, u) && pasuje(it, skad) } -> { przelot = od; przelotUklad = s.uklad }
        }
    }

    private fun policz(slady: List<Slad>, bylo: Boolean): Stan {
        val p = slady.filter { it.pionowo }; val b = slady.filter { it.poziomo }
        val sp = spiewy(p); val sb = spiewy(b); val kp = kierunekPaska(p); val kb = kierunekPaska(b)
        val gotP = kp != null && zgodne(sp, kp); val gotB = kb != null && zgodne(sb, kb)
        val zBoku = przejscie?.let { if (gotB || bylo) zBoku(slady, it) else null }
        // Dźwięk nie pasuje do przejścia, więc ptak zmienił miejsce. Szukamy go od nowa, już bez odległości.
        if (zBoku != null && !(zBoku.first.mozliwe && (bylo || zgodne(sb, zBoku.first.kierunek)))) { przejscie = null; uciekl = true }
        val wynik = if (przejscie != null) zBoku?.let { it.first.kierunek to it.second } else if (kp != null && kb != null) najlepsze(slady) else null
        val pewnosc = (wynik?.second ?: 0.0) * slady.sumOf { it.waga }.pow(.7)
        // Raz pokazane kółko nie znika od byle wahania ani od jednego śpiewu z innej strony.
        val miejsce = wynik?.first?.takeIf { u ->
            if (bylo) pewnosc >= ZNIKA && zgoda(sb, u) >= .5 && (przejscie != null || zgoda(sp, u) >= .5)
            else pewnosc >= PEWNE && (przejscie != null || gotP && gotB && zgodne(sp, u) && zgodne(sb, u))
        }
        val etap = when {
            miejsce != null -> Etap.JEST
            !gotP && sp.size >= OSTATNIE || !gotB && sb.size >= OSTATNIE -> Etap.ROZNE
            p.size >= 6 && b.size >= 6 && pewnosc < ZNIKA -> Etap.ECHO
            przejscie != null && przelot == 0L -> if (gotB) Etap.PRAWIE else Etap.OBROC_NA_BOK
            gotP && !gotB -> Etap.OBROC_NA_BOK
            gotB && !gotP -> Etap.OBROC_PIONOWO
            przelot > 0 -> Etap.PRZENIOSL
            !gotP -> Etap.CZEKAM
            // Gdy w jednym ustawieniu śpiewów jest dużo więcej, kolejne niewiele wnoszą: brakuje drugiego.
            p.size - b.size >= 3 -> Etap.OBROC_NA_BOK
            b.size - p.size >= 3 -> Etap.OBROC_PIONOWO
            else -> Etap.PRAWIE
        }
        return Stan(etap, miejsce, wynik?.first, pewnosc, kp?.let { pasek(p, it) }, kb?.let { pasek(b, it) }, slady, sp, sb,
            if (miejsce != null && przejscie != null) zBoku?.first?.odleglosc() else null, if (przelot > 0) kolko else null, przejscie, uciekl && miejsce == null)
    }

    private fun pasek(l: List<Slad>, u: Wektor) = l.last().os.let { Pasek(it, iloczyn(it, u)) }

    /** Osobny pasek jednego śpiewu, niezależnie od innych. */
    fun pasek(s: Spiew) = s.maxBy { it.waga }.let { Pasek(it.os, kierunek.rzut(it.zg)) }

    /** Długi śpiew przychodzi w kilku kawałkach. Kawałki bliskie w czasie to nadal jeden śpiew. */
    private fun spiewy(l: List<Slad>): List<Spiew> {
        val w = ArrayList<ArrayList<Slad>>()
        for (s in l) {
            val o = w.lastOrNull()
            if (o == null || s.czas - o.last().czas > PRZERWA || s.czas - o.first().czas > DLUGI) w += arrayListOf(s) else o += s
        }
        return w
    }

    /** Czy ten kawałek mógł przyjść z kierunku [u], z dokładnością do [luz]: mikrofony zgadzają się tam prawie tak dobrze jak w swoim najlepszym miejscu. */
    private fun pasuje(s: Slad, u: Wektor, luz: Double): Boolean {
        val r = iloczyn(s.os, u); var tu = -1.0; var naj = 1e-9
        for (j in -100..100) { val o = kierunek.ocena(s.zg, j * .01); naj = maxOf(naj, o); if (abs(j * .01 - r) < luz) tu = maxOf(tu, o) }
        for (j in -1..1) tu = maxOf(tu, kierunek.ocena(s.zg, (r + j * luz).coerceIn(-1.0, 1.0)))
        return tu >= .8 * naj
    }

    /** Czy większa część śpiewu mogła przyjść z kierunku [u]. */
    fun pasuje(s: Spiew, u: Wektor, luz: Double = LUZ) = s.sumOf { if (pasuje(it, u, luz)) it.waga else -it.waga } > 0

    /** Czy śpiew na pewno nie przyszedł z kierunku [u] ani z najbliższych gałęzi. */
    private fun obok(s: Spiew, u: Wektor) = !pasuje(s, u, ODSKOK)

    /** Jaka część ostatnich śpiewów, od 0 do 1, pasuje do kierunku [u]; najnowsze liczą się bardziej. */
    private fun zgoda(l: List<Spiew>, u: Wektor): Double {
        val o = l.takeLast(OSTATNIE); val w = o.indices.map { STARZENIE.pow(o.size - 1 - it) }
        return o.indices.sumOf { if (pasuje(o[it], u)) w[it] else 0.0 } / w.sum()
    }

    private fun zgodne(l: List<Spiew>, u: Wektor) = l.size >= 2 && l.takeLast(OSTATNIE).all { pasuje(it, u) }

    /** Starsze śpiewy liczą się mniej, bo ptak mógł zmienić gałąź. Wiek liczy się osobno dla telefonu pionowo i na boku. */
    private fun wagi(l: List<Slad>): DoubleArray {
        val ile = IntArray(3); val w = DoubleArray(l.size)
        for (i in l.indices.reversed()) w[i] = l[i].waga * STARZENIE.pow(ile[l[i].uklad]++)
        return w
    }

    /** Kierunek, na który najlepiej zgadzają się śpiewy z jednego ustawienia telefonu; leży w płaszczyźnie osi mikrofonów i kamery. */
    private fun kierunekPaska(l: List<Slad>): Wektor? {
        if (l.isEmpty()) return null
        val o = l.last(); val w = wagi(l)
        val e = norm(plus(o.kamera, 1.0, o.os, -iloczyn(o.kamera, o.os)))
        var naj = -1e9; var n = e
        for (j in -150..150) {
            val k = Math.toRadians(j * .5); val u = plus(e, cos(k), o.os, sin(k))
            var q = 0.0
            for (i in l.indices) q += w[i] * kierunek.ocena(l[i].zg, iloczyn(l[i].os, u))
            if (q > naj) { naj = q; n = u }
        }
        return n
    }

    /** Miejsce na półprostej z poprzedniego kółka, na które najlepiej zgadzają się śpiewy z nowego miejsca, i przewaga nad innymi. */
    private fun zBoku(slady: List<Slad>, p: Przejscie): Pair<Przejscie.Miejsce, Double> {
        val w = wagi(slady); val suma = w.sum()
        val m = (-160..160).map { p.Miejsce(Math.toRadians(it * .5)) }.filter { it.kat > -.6 }
        val o = m.map { x -> slady.indices.sumOf { w[it] * kierunek.ocena(slady[it].zg, iloczyn(slady[it].os, x.kierunek)) } / suma }
        val i = o.indices.maxBy { o[it] }
        return m[i] to o[i] - (o.indices.filter { abs(m[it].zmiana - m[i].zmiana) > .2 }.maxOfOrNull { o[it] } ?: 0.0)
    }

    private fun kier(az: Double, el: Double) = doubleArrayOf(sin(az) * cos(el), cos(az) * cos(el), sin(el))

    /** Przeszukuje cały widnokrąg; zwraca kierunek i przewagę nad najlepszym miejscem oddalonym o ponad 12 stopni. */
    private fun najlepsze(slady: List<Slad>): Pair<Wektor, Double> {
        val w = wagi(slady); val suma = w.sum()
        var m = doubleArrayOf(0.0, 0.0, 1e-9)
        for (s in slady) m = plus(m, 1.0, s.kamera, 1.0)
        m = norm(m)
        fun ocena(u: Wektor): Double {
            var q = 0.0
            for (i in slady.indices) q += w[i] * kierunek.ocena(slady[i].zg, iloczyn(slady[i].os, u))
            // Dwa mikrofony nie odróżniają przodu od tyłu, a użytkownik stoi mniej więcej przodem do głosu.
            return q / suma * if (iloczyn(u, m) < .4) .85 else 1.0
        }
        val st = 2.0; val kierunki = ArrayList<Wektor>(); val oceny = ArrayList<Double>()
        var el = -30.0
        while (el <= 80) {
            val n = (360 * cos(Math.toRadians(el)) / st).toInt()
            for (i in 0 until n) { val u = kier(2 * PI * i / n, Math.toRadians(el)); kierunki += u; oceny += ocena(u) }
            el += st
        }
        val i = oceny.indices.maxBy { oceny[it] }
        var u = kierunki[i]; var q = oceny[i]
        val az0 = atan2(u[0], u[1]); val el0 = asin(u[2])
        for (a in -4..4) for (b in -4..4) {
            val e = el0 + Math.toRadians(b * .4)
            val v = kier(az0 + Math.toRadians(a * .4) / cos(e), e); val o = ocena(v)
            if (o > q) { q = o; u = v }
        }
        val dalej = cos(Math.toRadians(12.0)); var drugi = -1.0
        for (j in kierunki.indices) if (oceny[j] > drugi && iloczyn(kierunki[j], u) < dalej) drugi = oceny[j]
        return u to q - drugi
    }

    companion object {
        /** Dobrane na symulowanym lesie: przy tym progu ok. 95% kółek mijało ptaka najwyżej o 6 stopni. */
        const val PEWNE = .15
        const val ZNIKA = .09
        const val STARZENIE = .88
        /** Tyle ostatnich śpiewów w każdym ustawieniu telefonu musi się ze sobą zgadzać. */
        const val OSTATNIE = 4
        /** O tyle (sinus kąta, na wprost ok. 4 stopni) ptak może się przesunąć między śpiewami. */
        const val LUZ = .07
        /** O tyle (sinus kąta, na wprost ok. 9 stopni) ptak musi się przesunąć, żeby kółko zastąpiła strzałka. */
        const val ODSKOK = .15
        const val PRZERWA = 1_600_000_000L
        const val DLUGI = 3_000_000_000L
    }
}
