package pl.skadspiewa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot

/** Rusza się ptak albo użytkownik. */
class RuchTest : ZeSpiewem() {
    @Test fun strzalkaPokazujeDokadPtakPrzelecial() {
        val nowe = kier(40.0, 12.0); var odlot = 1e9; var przodem = 0.0; val etapy = ArrayList<Etap>(); var strona = ""
        val s = szukaj(0, gatunki.lista[0], 45, swiat = { s, t ->
            val st = s.cel!!.szukanie.stan
            // Ptak przelatuje między śpiewami, a te zaczynają się co 2,2 s.
            if (st.etap == Etap.JEST && odlot == 1e9) odlot = 2.2 * (ceil(t / 2.2) + 1)
            // Użytkownik obraca się dopiero wtedy, gdy przelot jest pewny.
            if (t > odlot && st.etap != Etap.JEST && st.etap != Etap.PRZENIOSL) przodem = Math.toRadians(40.0)
            Swiat(if (t > odlot - .3) nowe else null, przodem)
        }) {
            if (etapy.lastOrNull() != it.etap) etapy += it.etap
            if (it.etap == Etap.PRZENIOSL) strona = it.pasBok!!.strona(it.skad!!)
        }.cel!!.szukanie.stan
        println("przelot: $etapy, strzałka $strona, nowe kółko minęło ptaka o %.1f st.".format(odstep(s.miejsce!!, nowe)))
        assertEquals("w prawo", strona)
        assertEquals(listOf(Etap.JEST, Etap.PRZENIOSL, Etap.OBROC_PIONOWO, Etap.JEST), etapy.takeLast(4))
        assertTrue(odstep(s.miejsce!!, nowe) < 5)
    }

    @Test fun dziesiecKrokowWBok() {
        for (strona in listOf(-1, 1)) {
            // Ptak jest 14 m na północ. Przejście trwa 8 sekund, a telefon obraca się wtedy razem z użytkownikiem.
            var kolko: Wektor? = null; var start = 0.0; var stoi = false; val gdzie = norm(doubleArrayOf(-7.0 * strona, 14.0, 0.0))
            val s = szukaj(0, gatunki.lista[0], 40, swiat = { s, t ->
                val m = s.cel!!.szukanie.stan.miejsce
                if (kolko == null && m != null) { kolko = m; start = t; s.idzie(true) }
                if (kolko != null && !stoi && t > start + 8) { stoi = true; s.stoi(Przejscie(kolko!!, 7.0, strona)) }
                if (kolko == null) Swiat() else if (stoi) Swiat(gdzie, atan2(gdzie[0], gdzie[1])) else Swiat(null, strona * 1.5)
            }) { if (kolko != null && !stoi) assertEquals(4, it.pion.size + it.bok.size) }.cel!!
            val o = s.szukanie.stan.odleglosc!!
            println("10 kroków ${if (strona > 0) "w prawo" else "w lewo"}: ${o.opis}; ${o.slowami()}")
            assertEquals(hypot(7.0, 14.0), o.metry, 2.0); assertEquals(1.5, o.wysokosc, 1.0)
            assertTrue(s.dziennik.any { it.startsWith("przejście 7.0 m") })
            assertNull(s.szukanie.stan.pasPion); assertTrue(odstep(s.szukanie.stan.miejsce!!, gdzie) < 5)
        }
    }

    /** Kto zrezygnuje z przejścia, ma z powrotem to samo kółko. */
    @Test fun rezygnacjaZPrzejscia() {
        var od = 0.0; var koniec = false
        val s = szukaj(0, gatunki.lista[0], 30, swiat = { s, t ->
            if (od == 0.0 && s.cel!!.szukanie.stan.miejsce != null) { od = t; s.idzie(true) }
            if (od > 0 && t > od + 5 && !koniec) { koniec = true; s.idzie(false) }
            Swiat()
        }).cel!!.szukanie.stan
        assertEquals(Etap.JEST, s.etap); assertNull(s.przejscie); assertTrue(s.pion.size + s.bok.size > 4)
    }
}
