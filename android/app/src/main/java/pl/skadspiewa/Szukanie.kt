package pl.skadspiewa

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** Jeden zaliczony śpiew: zgodność mikrofonów i ustawienie telefonu w tej chwili. */
class Slad(val zg: Zgodnosc, val os: Wektor, val kamera: Wektor, val czas: Long, val waga: Double) {
    /** Telefon pionowo daje wysokość, telefon na boku daje kierunek w poziomie. */
    val pionowo get() = abs(os[2]) > .75
    val poziomo get() = abs(os[2]) < .5
    val uklad get() = if (pionowo) 0 else if (poziomo) 1 else 2
}

enum class Etap { CZEKAM, OBROC_NA_BOK, OBROC_PIONOWO, PRAWIE, JEST, ECHO }

/** Składa kolejne śpiewy jednego ptaka w jedno miejsce. */
class Szukanie(private val kierunek: Kierunek) {
    /** Za każdym razem nowa lista, bo ekran czyta ją z innego wątku. */
    @Volatile var slady: List<Slad> = emptyList(); private set
    @Volatile var pasPion: Pasek? = null; private set
    @Volatile var pasBok: Pasek? = null; private set
    @Volatile var miejsce: Wektor? = null; private set
    /** Przewaga najlepszego miejsca nad następnym, tym ważniejsza, im więcej było śpiewów. */
    @Volatile var pewnosc = 0.0; private set
    @Volatile var etap = Etap.CZEKAM; private set
    /** Najlepsze miejsce, także gdy jeszcze nie jest pewne. */
    @Volatile var przypuszczenie: Wektor? = null; private set

    fun dodaj(s: Slad) {
        // Każde ustawienie telefonu ma własny limit, żeby długie słuchanie na boku nie wymazało wysokości.
        val zbedny = slady.filter { it.uklad == s.uklad }.takeIf { it.size >= 16 }?.first()
        slady = slady.filter { it !== zbedny } + s
        val p = slady.filter { it.pionowo }; val b = slady.filter { it.poziomo }
        pasPion = pasek(p); pasBok = pasek(b)
        val wynik = if (p.isNotEmpty() && b.isNotEmpty()) najlepsze() else null
        pewnosc = (wynik?.second ?: 0.0) * slady.sumOf { it.waga }.pow(.7); przypuszczenie = wynik?.first
        // Raz pokazane kółko nie znika od byle wahania.
        val pewne = wynik != null && pewnosc >= if (miejsce == null) PEWNE else ZNIKA
        miejsce = if (pewne) wynik!!.first else null
        etap = when {
            pewne -> Etap.JEST
            p.size >= 6 && b.size >= 6 && pewnosc < ZNIKA -> Etap.ECHO
            b.isEmpty() && dosc(p) -> Etap.OBROC_NA_BOK
            p.isEmpty() && dosc(b) -> Etap.OBROC_PIONOWO
            // Gdy w jednym ustawieniu śpiewów jest dużo więcej, kolejne niewiele wnoszą: brakuje drugiego.
            p.size - b.size >= 3 && b.isNotEmpty() -> Etap.OBROC_NA_BOK
            b.size - p.size >= 3 && p.isNotEmpty() -> Etap.OBROC_PIONOWO
            p.isNotEmpty() && b.isNotEmpty() -> Etap.PRAWIE
            else -> Etap.CZEKAM
        }
    }

    /** Dwa śpiewy albo jeden bardzo wyraźny wystarczą, żeby obrócić telefon. */
    private fun dosc(l: List<Slad>) = l.sumOf { it.waga } >= 1.2 || l.size >= 3

    /** Starsze śpiewy liczą się mniej, bo ptak mógł zmienić gałąź. Wiek liczy się osobno dla telefonu pionowo i na boku. */
    private fun wagi(l: List<Slad>): DoubleArray {
        val ile = IntArray(3); val w = DoubleArray(l.size)
        for (i in l.indices.reversed()) w[i] = l[i].waga * STARZENIE.pow(ile[l[i].uklad]++)
        return w
    }

    private fun pasek(l: List<Slad>): Pasek? {
        if (l.isEmpty()) return null
        val o = l.last(); val w = wagi(l)
        val e = norm(plus(o.kamera, 1.0, o.os, -iloczyn(o.kamera, o.os)))
        var naj = -1e9; var r = 0.0
        for (j in -150..150) {
            val k = Math.toRadians(j * .5); val u = plus(e, cos(k), o.os, sin(k))
            var q = 0.0
            for (i in l.indices) q += w[i] * kierunek.ocena(l[i].zg, iloczyn(l[i].os, u))
            if (q > naj) { naj = q; r = sin(k) }
        }
        return Pasek(o.os, r)
    }

    private fun kier(az: Double, el: Double) = doubleArrayOf(sin(az) * cos(el), cos(az) * cos(el), sin(el))

    /** Przeszukuje cały widnokrąg; zwraca kierunek i przewagę nad najlepszym miejscem oddalonym o ponad 12 stopni. */
    private fun najlepsze(): Pair<Wektor, Double> {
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
    }
}
