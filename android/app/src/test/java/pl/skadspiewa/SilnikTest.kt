package pl.skadspiewa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.acos

class SilnikTest {
    private val gatunki = Gatunki(sequenceOf("bogatka\tParus major\tgretit1\t0", "", "łozówka\tAcrocephalus palustris\tmarwar1\t0", "żołna\tMerops apiaster\teubeat1\t0"))

    /** Rozpoznaje [ptak], gdy w końcówce nagrania coś słychać. */
    private class Atrapa(private val ptak: Int) : Model {
        override fun glos(dzwiek: FloatArray): FloatArray {
            var g = 0.0; for (i in dzwiek.size - 32000 until dzwiek.size) g += dzwiek[i] * dzwiek[i]
            return FloatArray(4).also { if (g / 32000 > 1e-4) it[ptak] = .9f }
        }
        override fun miejsce(szer: Double, dlug: Double, tydzien: Int) = FloatArray(4) { 1f }
    }

    /** Udawany telefon obraca się dopiero wtedy, gdy aplikacja o to poprosi. */
    private fun szukaj(spiewa: Int, szukany: Gatunek?, sekund: Int = 40): Silnik {
        val s = Silnik(Atrapa(spiewa), gatunki); val y = Symulacja(rozstaw = .143, przes = 0.0, reka = 0.0)
        val w = Wejscie("test").apply { ustaw(doubleArrayOf(0.0, .143, 0.0)); kierunek = Kierunek(.143, 0.0) }
        s.szukaj(szukany, w)
        val l = FloatArray(OKNO); val r = FloatArray(OKNO); var bok = false; var t = 0.0
        while (t < sekund) {
            when (s.cel!!.szukanie.etap) { Etap.OBROC_NA_BOK -> bok = true; Etap.OBROC_PIONOWO -> bok = false; else -> {} }
            val p = y.poza(Faza.PASKI, bok, t); y.ramka(t, p, false, l, r)
            s.ramka(l, r, p, (t * 1e9).toLong()); while (s.krok()) {}
            t += KROK / FS.toDouble()
        }
        return s
    }

    @Test fun kolkoTrafiaWPtaka() {
        for (g in listOf(gatunki.lista[0], null)) {
            val s = szukaj(0, g).cel!!.szukanie
            assertEquals(Etap.JEST, s.etap); assertNotNull(s.miejsce)
            val blad = Math.toDegrees(acos(iloczyn(s.miejsce!!, doubleArrayOf(0.0, 1.0, 0.0)).coerceIn(-1.0, 1.0)))
            println("kółko minęło ptaka o %.1f st. po %d śpiewach".format(blad, s.slady.size))
            assertTrue("błąd $blad", blad < 5)
        }
    }

    @Test fun innyPtakNieRysujePaska() {
        val s = szukaj(0, gatunki.lista[3], 20).cel!!
        assertTrue(s.odrzucone > 3); assertEquals(0, s.szukanie.slady.size); assertNull(s.szukanie.miejsce)
    }

    @Test fun samRozpoznajeKtoSpiewa() {
        val s = szukaj(2, null, 12)
        assertEquals(listOf("Łozówka"), s.slyszane.map { it.g.nazwa })
    }

    @Test fun nazwyIDaty() {
        assertEquals("Żołna", gatunki.szukaj("zol", null).first().nazwa)
        assertTrue(gatunki.szukaj("x", null).isEmpty())
        assertEquals("Bogatka", gatunki.zKodu("gretit1")!!.nazwa)
        assertTrue(gatunki.lista[0]!!.zenski)
        val d = LocalDate.of(2027, 1, 2)
        assertEquals(listOf("dzisiaj", "wczoraj", "4 dni temu", "20 grudnia 2026"), listOf(d, d.minusDays(1), d.minusDays(4), LocalDate.of(2026, 12, 20)).map { data(it, d) })
    }
}
