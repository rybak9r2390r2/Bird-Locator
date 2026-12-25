package pl.skadspiewa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SilnikTest : ZeSpiewem() {
    @Test fun kolkoTrafiaWPtaka() {
        for (g in listOf(gatunki.lista[0], null)) {
            var pierwsze: Stan? = null
            val s = szukaj(0, g) { if (pierwsze == null && it.miejsce != null) pierwsze = it }.cel!!.szukanie.stan
            assertEquals(Etap.JEST, s.etap); assertNotNull(s.miejsce)
            val blad = odstep(s.miejsce!!, doubleArrayOf(0.0, 1.0, 0.0))
            println("kółko minęło ptaka o %.1f st.; pojawiło się po %d śpiewach pionowo i %d na boku".format(blad, pierwsze!!.pion.size, pierwsze!!.bok.size))
            assertTrue("błąd $blad", blad < 5)
            assertTrue(pierwsze!!.pion.size >= 2 && pierwsze!!.bok.size >= 2)
        }
    }

    /** Wysokość jednego ptaka i kierunek drugiego dałyby kółko w miejscu, w którym nie ma żadnego. */
    @Test fun dwaPtakiNaZmianeNieDajaKolka() {
        val drugi = norm(doubleArrayOf(.8, .6, .5))
        // Najpierw użytkownik słucha poleceń, potem sam obraca telefon co dwa śpiewy i co trzy.
        for (naBoku in listOf(null, { t: Double -> (t / 4.4).toInt() % 2 == 1 }, { t: Double -> (t / 6.6).toInt() % 2 == 1 })) {
            val etapy = ArrayList<Etap>()
            szukaj(0, gatunki.lista[0], 50, drugi, naBoku) { if (etapy.lastOrNull() != it.etap) etapy += it.etap }
            println("dwa ptaki: $etapy")
            assertFalse(Etap.JEST in etapy); assertEquals(Etap.ROZNE, etapy.last())
        }
    }

    @Test fun innyPtakNieRysujePaska() {
        val s = szukaj(0, gatunki.lista[3], 20).cel!!
        assertTrue(s.odrzucone > 3); assertEquals(0, s.szukanie.stan.slady.size); assertNull(s.szukanie.stan.miejsce)
    }

    @Test fun samRozpoznajeKtoSpiewa() {
        val s = szukaj(2, null, 12)
        assertEquals(listOf("Łozówka"), s.slyszane.map { it.g.nazwa })
    }

    @Test fun niePokazujePtakowNieNaTePore() {
        fun lista(szansa: Float, pewnosc: Float) = szukaj(2, null, 12, pewnosc = pewnosc, szansa = szansa).slyszane.size
        assertEquals(0, lista(.02f, .99f)) // tu go teraz nie ma, więc nie pomaga nawet wyraźny głos
        assertEquals(0, lista(.05f, .8f)); assertEquals(1, lista(.05f, .9f)) // rzadki
        assertEquals(1, lista(.2f, .7f)) // zwykły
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
