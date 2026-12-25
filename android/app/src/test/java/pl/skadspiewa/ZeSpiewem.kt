package pl.skadspiewa

/** Wspólne dla testów, w których udawany ptak śpiewa, a dźwięk przechodzi przez cały silnik. */
abstract class ZeSpiewem {
    protected val gatunki = Gatunki(sequenceOf("bogatka\tParus major\tgretit1\t0", "", "łozówka\tAcrocephalus palustris\tmarwar1\t0", "żołna\tMerops apiaster\teubeat1\t0"))

    /** Rozpoznaje [ptak], gdy w końcówce nagrania coś słychać. */
    private class Atrapa(private val ptak: Int, private val pewnosc: Float) : Model {
        override fun glos(dzwiek: FloatArray): FloatArray {
            var g = 0.0; for (i in dzwiek.size - 32000 until dzwiek.size) g += dzwiek[i] * dzwiek[i]
            return FloatArray(4).also { if (g / 32000 > 1e-4) it[ptak] = pewnosc }
        }
        override fun miejsce(szer: Double, dlug: Double, tydzien: Int) = FloatArray(4) { 1f }
    }

    /** Skąd śpiewa ptak (pusty: z północy) i o ile radianów w prawo od północy obrócony jest użytkownik. */
    protected class Swiat(val ptak: Wektor? = null, val przodem: Double = 0.0)

    /** Udawany telefon obraca się, gdy aplikacja o to poprosi, chyba że podano [naBoku]. [co] dostaje stan po każdej ramce dźwięku. */
    protected fun szukaj(spiewa: Int, szukany: Gatunek?, sekund: Int = 40, drugi: Wektor? = null, naBoku: ((Double) -> Boolean)? = null, swiat: (Silnik, Double) -> Swiat = { _, _ -> Swiat() }, pewnosc: Float = .9f, szansa: Float = 1f, co: (Stan) -> Unit = {}): Silnik {
        val s = Silnik(Atrapa(spiewa, pewnosc), gatunki).apply { miejsceIPora = FloatArray(4) { szansa } }; val y = Symulacja(rozstaw = .143, przes = 0.0, reka = 0.0, drugi = drugi)
        val w = Wejscie("test").apply { ustaw(doubleArrayOf(0.0, .143, 0.0)); kierunek = Kierunek(.143, 0.0) }
        s.szukaj(szukany, w)
        val l = FloatArray(OKNO); val r = FloatArray(OKNO); var bok = false; var t = 0.0
        while (t < sekund) {
            val g = swiat(s, t)
            when (s.cel!!.szukanie.stan.etap) { Etap.OBROC_NA_BOK -> bok = true; Etap.OBROC_PIONOWO -> bok = false; else -> {} }
            if (naBoku != null) bok = naBoku(t)
            val p = y.poza(Faza.PASKI, bok, t, g.przodem); y.ramka(t, p, false, l, r, g.ptak)
            s.ramka(l, r, p, (t * 1e9).toLong()); while (s.krok()) {}
            co(s.cel!!.szukanie.stan)
            t += KROK / FS.toDouble()
        }
        return s
    }
}
