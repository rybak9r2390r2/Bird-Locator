package pl.skadspiewa

import java.util.Locale
import kotlin.math.asin
import kotlin.math.min

/** Ptak usłyszany w tej chwili lub przed chwilą (czasy w ns, zegar nagrania). */
class Slyszany(val g: Gatunek, val pierwszy: Long) {
    var ostatnio = pierwszy
    var spiewal = pierwszy
    var pewnosc = 0.0
}

/**
 * Słucha: rozpoznaje ptaki, a po wybraniu jednego zbiera jego śpiewy do szukania miejsca.
 * [ramka] woła wątek mikrofonu, [krok] osobny wątek, bo rozpoznawanie trwa ułamek sekundy.
 */
class Silnik(private val model: Model, private val gatunki: Gatunki) {
    @Volatile var miejsceIPora: FloatArray? = null
    @Volatile var teraz = 0L; private set
    /** Ostatnia chwila, w której było słychać coś ponad szumem. */
    @Volatile var slychac = 0L; private set

    // ---------- Dźwięk
    private var analiza = Analiza()
    private val pamiec = FloatArray(FS * 5)
    private var zapisane = 0L
    private var energia = DoubleArray(2)

    private class Kandydat(val zg: Zgodnosc, val os: Wektor, val kamera: Wektor, val czas: Long, val dzwiek: FloatArray)
    private val grupa = ArrayList<Ramka>()
    private var grupaPoza: Poza? = null
    private var cichych = 0
    private val doSprawdzenia = ArrayDeque<Kandydat>()

    @Synchronized fun ramka(l: FloatArray, r: FloatArray, poza: Poza?, czas: Long) {
        teraz = czas
        val x = analiza.ramka(l, r)
        // Do rozpoznawania bierzemy głośniejszy mikrofon, na wypadek gdyby drugi był zasłonięty.
        for (i in OKNO - KROK until OKNO) { energia[0] += (l[i] * l[i]).toDouble(); energia[1] += (r[i] * r[i]).toDouble() }
        val z = if (energia[1] > 2 * energia[0]) r else l
        for (k in 0..1) energia[k] *= .99
        for (i in OKNO - KROK until OKNO) pamiec[(zapisane++ % pamiec.size).toInt()] = z[i]
        if (x.aktywna) slychac = czas
        if (cel?.idzie == false && poza != null) grupuj(x, poza, czas)
    }

    /** Ostatnie [n] próbek, z pominięciem [koniec] najnowszych. */
    private fun wytnij(n: Int, koniec: Int): FloatArray {
        val k = zapisane - koniec
        return FloatArray(n) { val i = k - n + it; if (i < 0 || i < zapisane - pamiec.size) 0f else pamiec[(i % pamiec.size).toInt()] }
    }

    // ---------- Szukanie jednego ptaka
    class Cel(val gatunek: Gatunek?, val mikrofony: Wejscie, val szukanie: Szukanie) {
        /** Użytkownik idzie kilka kroków w bok. Po drodze kierunek ciągle się zmienia, więc śpiewy się nie liczą. */
        @Volatile var idzie = false
        var odrzucone = 0
        val dziennik = ArrayDeque<String>()
    }
    @Volatile var cel: Cel? = null; private set

    /** [g] puste oznacza dowolny głos. */
    @Synchronized fun szukaj(g: Gatunek?, mikrofony: Wejscie) {
        val k = mikrofony.kierunek ?: return
        grupa.clear(); grupaPoza = null; doSprawdzenia.clear()
        analiza = Analiza(if (g != null && g.lacina in NISKIE) 450 else 1500)
        cel = Cel(g, mikrofony, Szukanie(k))
    }

    /** Początek przejścia w bok albo rezygnacja z niego. */
    @Synchronized fun idzie(tak: Boolean) { cel?.idzie = tak; grupa.clear(); grupaPoza = null; doSprawdzenia.clear() }

    /** Użytkownik stoi w nowym miejscu. Zamiast śpiewów sprzed przejścia zostaje tylko kierunek, z którego przyszły. */
    @Synchronized fun stoi(p: Przejscie) {
        val c = cel ?: return; val k = c.mikrofony.kierunek ?: return
        idzie(false)
        cel = Cel(c.gatunek, c.mikrofony, Szukanie(k, p)).apply { odrzucone = c.odrzucone; dziennik += c.dziennik; dziennik += p.opis }
    }

    @Synchronized fun przestanSzukac() { cel = null; grupa.clear(); doSprawdzenia.clear(); analiza = Analiza() }

    /** Dzieli dźwięk na kawałki do 1 s, w których telefon się nie ruszał. */
    private fun grupuj(x: Ramka, poza: Poza, czas: Long) {
        val g = grupaPoza
        if (x.aktywna) {
            if (g != null && (iloczyn(g.dlugiBok, poza.dlugiBok) < .9986 || iloczyn(g.kamera, poza.kamera) < .9986)) zamknij(czas, 0)
            if (grupa.isEmpty()) grupaPoza = poza
            grupa += x; cichych = 0
            if (grupa.size >= 24) zamknij(czas, 0)
        } else if (grupa.isNotEmpty() && ++cichych >= 6) zamknij(czas, cichych)
    }

    private fun zamknij(czas: Long, cisza: Int) {
        val p = grupaPoza; val c = cel
        if (grupa.size >= 4 && p != null && c != null) {
            val zg = Zgodnosc.z(grupa)
            doSprawdzenia += Kandydat(zg, c.mikrofony.os(p), p.kamera, czas - cisza * 42_666_667L, wytnij(FS * 11 / 10, (cisza - 2).coerceAtLeast(0) * KROK))
            if (doSprawdzenia.size > 6) doSprawdzenia.removeFirst()
        }
        grupa.clear(); grupaPoza = null; cichych = 0
    }

    // ---------- Rozpoznawanie
    val slyszane = ArrayList<Slyszany>()
    private val moze = HashMap<Int, Long>()
    private var pelne = 0L
    private var krotkie = 0L

    /** Ile trwa jedno rozpoznanie na tym telefonie, w ns. Wolniejszy telefon rozpoznaje rzadziej, żeby nadążyć. */
    @Volatile var czasPracy = 0L; private set

    /** Krótki kawałek dźwięku na końcu trzysekundowego okna; reszta to cisza. */
    private fun rozpoznaj(x: FloatArray): FloatArray {
        val y = Zageszczanie.do32(x); val o = FloatArray(96000); val n = min(y.size, o.size)
        System.arraycopy(y, y.size - n, o, o.size - n, n)
        if (n < o.size) for (i in 0 until 320) o[o.size - n + i] *= i / 320f
        val t = System.nanoTime(); val w = model.glos(o)
        czasPracy = if (czasPracy == 0L) System.nanoTime() - t else (czasPracy * 4 + System.nanoTime() - t) / 5
        return w
    }

    /** Wykonuje najpilniejszą pracę; zwraca false, gdy nie ma nic do zrobienia. */
    fun krok(): Boolean {
        val k: Kandydat?; val c: Cel?; var x: FloatArray? = null; var cale = false; val t: Long
        synchronized(this) {
            c = cel; k = doSprawdzenia.removeFirstOrNull(); t = teraz
            if (k == null) {
                if (t - pelne > maxOf(if (c == null) 1_000_000_000L else 3_000_000_000L, 2 * czasPracy) && t - slychac < 2_000_000_000L && zapisane > FS) { pelne = t; cale = true; x = wytnij(FS * 3, 0) }
                else if (c == null && slyszane.isNotEmpty() && t - krotkie > maxOf(400_000_000L, 2 * czasPracy) && t - slychac < 600_000_000L) { krotkie = t; x = wytnij(FS, 0) }
            }
        }
        if (k != null && c != null) { sprawdz(k, c); return true }
        val d = x ?: return false
        val p = rozpoznaj(d)
        if (cale) uslyszane(p, t) else zapal(p, t)
        return true
    }

    private fun sprawdz(k: Kandydat, c: Cel) {
        var waga = 1.0; var opis = ""
        if (c.gatunek != null) {
            val w = rozpoznaj(k.dzwiek)
            val p = gatunki.p(w, c.gatunek.id)
            var inny = 0.0; var kto: Gatunek? = null
            for (g in gatunki.lista) if (g != null && g.id != c.gatunek.id) { val q = gatunki.p(w, g.id); if (q > inny) { inny = q; kto = g } }
            waga = if (p < PROG) 0.0 else min(1.0, p / .5) * p / (p + inny)
            opis = String.format(Locale.US, " p%.2f/%.2f %s", p, inny, kto?.nazwa)
            if (p >= PROG) synchronized(slyszane) { slyszane.firstOrNull { it.g.id == c.gatunek.id }?.let { it.spiewal = k.czas; it.ostatnio = k.czas } }
        }
        synchronized(this) {
            if (cel !== c) return
            if (waga < .15) c.odrzucone++ else c.szukanie.dodaj(Slad(k.zg, k.os, k.kamera, k.czas, waga))
            val s = c.szukanie.stan
            c.dziennik += String.format(Locale.US, "%s%.0f/%.0f %s%s", if (waga < .15) "-" else "+", stopnie(k.os[2]), stopnie(k.kamera[2]), k.zg.szczyty(c.mikrofony.kierunek!!), opis) +
                if (waga < .15) "" else String.format(Locale.US, " =%s %.2f %d+%d", s.etap, s.pewnosc, s.pion.size, s.bok.size)
            if (c.dziennik.size > 60) c.dziennik.removeFirst()
        }
    }

    private fun uslyszane(w: FloatArray, t: Long) = synchronized(slyszane) {
        val m = miejsceIPora
        for (g in gatunki.lista) {
            if (g == null || w[g.id] < .1f) continue
            val p = gatunki.p(w, g.id)
            val s = slyszane.firstOrNull { it.g.id == g.id }
            // Ptaka, którego tu o tej porze nie ma, nie pokazujemy wcale, bo to prawie zawsze pomyłka. Rzadki musi być naprawdę wyraźny.
            val szansa = if (m == null) 1f else m.getOrElse(g.id) { 0f }
            if (szansa < .03f || szansa < .1f && p < .85 && s == null) continue
            if (s != null) {
                if (p >= .25) { s.ostatnio = t; s.pewnosc = maxOf(s.pewnosc, p) }
                continue
            }
            val wczesniej = moze[g.id]
            if (p >= .65 || (p >= .35 && wczesniej != null && t - wczesniej in 900_000_000L..12_000_000_000L)) {
                slyszane += Slyszany(g, t).apply { pewnosc = p }
            } else if (p >= .35) moze[g.id] = t
        }
    }

    /** Które z usłyszanych ptaków śpiewają właśnie teraz. */
    private fun zapal(w: FloatArray, t: Long) = synchronized(slyszane) {
        for (s in slyszane) if (gatunki.p(w, s.g.id) >= .2) { s.spiewal = t; s.ostatnio = t }
    }

    fun spiewaTeraz(s: Slyszany) = teraz - s.spiewal < 1_300_000_000L

    companion object {
        const val PROG = .15
        /** Ptaki, których głos leży prawie cały poniżej 1,5 kHz. */
        val NISKIE = setOf(
            "Cuculus canorus", "Columba palumbus", "Columba oenas", "Columba livia", "Streptopelia decaocto", "Streptopelia turtur", "Strix aluco", "Strix uralensis",
            "Asio otus", "Asio flammeus", "Bubo bubo", "Upupa epops", "Botaurus stellaris", "Aegolius funereus", "Otus scops", "Corvus corax", "Grus grus", "Tetrao urogallus", "Lyrurus tetrix",
            "Dryocopus martius", "Ardea cinerea", "Anser anser",
        )
    }
}

/** Trzy najsilniejsze zgodności jako stopnie względem osi mikrofonów, do raportu. */
fun Zgodnosc.szczyty(k: Kierunek): String {
    val m = k.rozstaw / PREDKOSC; val l = ArrayList<Pair<Double, Double>>()
    var r = -.98
    while (r <= .98) {
        val x = w(k.przes + m * r)
        if (x > w(k.przes + m * (r - .02)) && x >= w(k.przes + m * (r + .02))) l += Math.toDegrees(asin(r)) to x
        r += .02
    }
    return l.sortedByDescending { it.second }.take(3).joinToString(",") { String.format(Locale.US, "%.0f:%.2f", it.first, it.second) }
}
