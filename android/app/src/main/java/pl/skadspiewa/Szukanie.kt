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

enum class Etap { CZEKAM, OBROC_NA_BOK, OBROC_PIONOWO, PRAWIE, JEST, ECHO, ROZNE }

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
)

/**
 * Składa kolejne śpiewy jednego ptaka w jedno miejsce. Kółko pokazuje się dopiero wtedy, gdy zgadzają się na nie
 * co najmniej dwa śpiewy usłyszane pionowo i dwa na boku. Inaczej wysokość jednego ptaka i kierunek drugiego,
 * tego samego gatunku, dałyby miejsce, w którym nie ma żadnego.
 */
class Szukanie(private val kierunek: Kierunek) {
    @Volatile var stan = Stan(); private set

    fun dodaj(s: Slad) {
        // Każde ustawienie telefonu ma własny limit, żeby długie słuchanie na boku nie wymazało wysokości.
        val zbedny = stan.slady.filter { it.uklad == s.uklad }.takeIf { it.size >= 16 }?.first()
        val slady = stan.slady.filter { it !== zbedny } + s
        val p = slady.filter { it.pionowo }; val b = slady.filter { it.poziomo }
        val sp = spiewy(p); val sb = spiewy(b); val kp = kierunekPaska(p); val kb = kierunekPaska(b)
        val gotP = kp != null && zgodne(sp, kp); val gotB = kb != null && zgodne(sb, kb)
        val wynik = if (kp != null && kb != null) najlepsze(slady) else null
        val pewnosc = (wynik?.second ?: 0.0) * slady.sumOf { it.waga }.pow(.7)
        // Raz pokazane kółko nie znika od byle wahania ani od jednego śpiewu z innej strony.
        val miejsce = wynik?.first?.takeIf { u ->
            if (stan.miejsce == null) pewnosc >= PEWNE && gotP && gotB && zgodne(sp, u) && zgodne(sb, u)
            else pewnosc >= ZNIKA && zgoda(sp, u) >= .5 && zgoda(sb, u) >= .5
        }
        val etap = when {
            miejsce != null -> Etap.JEST
            !gotP && sp.size >= OSTATNIE || !gotB && sb.size >= OSTATNIE -> Etap.ROZNE
            p.size >= 6 && b.size >= 6 && pewnosc < ZNIKA -> Etap.ECHO
            gotP && !gotB -> Etap.OBROC_NA_BOK
            gotB && !gotP -> Etap.OBROC_PIONOWO
            !gotP -> Etap.CZEKAM
            // Gdy w jednym ustawieniu śpiewów jest dużo więcej, kolejne niewiele wnoszą: brakuje drugiego.
            p.size - b.size >= 3 -> Etap.OBROC_NA_BOK
            b.size - p.size >= 3 -> Etap.OBROC_PIONOWO
            else -> Etap.PRAWIE
        }
        stan = Stan(etap, miejsce, wynik?.first, pewnosc, kp?.let { pasek(p, it) }, kb?.let { pasek(b, it) }, slady, sp, sb)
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

    /** Czy ten kawałek mógł przyjść z kierunku [u]: mikrofony zgadzają się tam prawie tak dobrze jak w swoim najlepszym miejscu. */
    private fun pasuje(s: Slad, u: Wektor): Boolean {
        val r = iloczyn(s.os, u); var tu = -1.0; var naj = 1e-9
        for (j in -3..3) tu = maxOf(tu, kierunek.ocena(s.zg, (r + j * LUZ / 3).coerceIn(-1.0, 1.0)))
        for (j in -100..100) naj = maxOf(naj, kierunek.ocena(s.zg, j * .01))
        return tu >= .8 * naj
    }

    /** Czy większa część śpiewu mogła przyjść z kierunku [u]. */
    fun pasuje(s: Spiew, u: Wektor) = s.sumOf { if (pasuje(it, u)) it.waga else -it.waga } > 0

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
        const val PRZERWA = 1_600_000_000L
        const val DLUGI = 3_000_000_000L
    }
}
