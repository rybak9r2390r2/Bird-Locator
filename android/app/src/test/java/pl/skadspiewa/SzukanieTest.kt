package pl.skadspiewa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** Co aplikacja robi, gdy ptak się przeniesie albo gdy użytkownik przejdzie 10 kroków w bok. */
class SzukanieTest {
    private val stare = kier(-5.0, 25.0)

    @Test fun poPrzelocieStrzalkaANiePorzuconeKolko() {
        for ((nowe, strona) in listOf(kier(40.0, 5.0) to "w prawo", kier(-50.0, 5.0) to "w lewo", kier(20.0, 25.0) to "w prawo")) {
            val s = Spiewak().kolko(stare)
            assertEquals(Etap.JEST, s.stan.etap)
            // Wystarczy jeden śpiew z nowego miejsca.
            s.spiew(nowe, true)
            assertEquals(Etap.PRZENIOSL, s.stan.etap); assertNull(s.stan.miejsce)
            assertTrue(odstep(s.stan.skad!!, stare) < 1.5)
            assertEquals(strona, s.stan.pasBok!!.strona(s.stan.skad!!)); assertNull(s.stan.pasPion)
            // Drugi kasuje starą wysokość: aplikacja prosi o nową.
            s.spiew(nowe, true)
            assertEquals(Etap.OBROC_PIONOWO, s.stan.etap); assertTrue(s.stan.pion.isEmpty())
            s.spiew(nowe, false); assertNull(s.stan.miejsce) // jeden śpiew pionowo to za mało
            s.spiew(nowe, false); assertEquals(Etap.JEST, s.stan.etap)
            assertTrue(odstep(s.stan.miejsce!!, nowe) < 1.5)
        }
    }

    @Test fun przelotWidacTezPionowo() {
        val s = Spiewak().kolko(stare)
        s.spiew(kier(-5.0, 50.0), false)
        assertEquals(Etap.PRZENIOSL, s.stan.etap); assertEquals("wyżej", s.stan.pasPion!!.strona(s.stan.skad!!))
        // Potem użytkownik obraca telefon na bok i słyszy, że ptak jest też w innym kierunku.
        s.spiew(kier(30.0, 50.0), true)
        assertNull(s.stan.miejsce); assertEquals(1, s.stan.pion.size); assertEquals(1, s.stan.bok.size)
    }

    @Test fun jedenObcySpiewNieKasujeKolka() {
        val s = Spiewak().kolko(stare); val przedtem = s.stan.miejsce!!
        s.spiew(kier(45.0, 25.0), true); assertEquals(Etap.PRZENIOSL, s.stan.etap)
        s.spiew(stare, true); assertEquals(Etap.JEST, s.stan.etap); assertTrue(odstep(s.stan.miejsce!!, przedtem) < 2)
        // Drugi ptak, który śpiewa co jakiś czas, nie wywołuje strzałki za każdym razem.
        s.spiew(stare, true); s.spiew(kier(45.0, 25.0), true); assertFalse(s.stan.etap == Etap.PRZENIOSL)
    }

    @Test fun zmianaGaleziToNiePrzelot() {
        val s = Spiewak().kolko(stare)
        repeat(4) { s.spiew(kier(1.0, 25.0), true); assertEquals(Etap.JEST, s.stan.etap) }
        assertTrue(odstep(s.stan.miejsce!!, kier(1.0, 25.0)) < 4)
    }

    /** Jeden śpiew na boku i jeden pionowo z nowego miejsca to jeszcze nie kółko, nawet gdy wysokość się zgadza ze starą. */
    @Test fun poPrzelocieTezTrzebaDwochIDwoch() {
        val s = Spiewak().kolko(stare); val nowe = kier(40.0, 25.0)
        s.spiew(nowe, true); s.spiew(nowe, false); assertNull(s.stan.miejsce)
        s.spiew(nowe, false); assertNull(s.stan.miejsce)
        s.spiew(nowe, true); assertEquals(Etap.JEST, s.stan.etap); assertTrue(odstep(s.stan.miejsce!!, nowe) < 1.5)
    }

    /** Ptak [dal] metrów od pierwszego miejsca, na wysokości [wys] nad telefonem; przejście ma [metry] i skręca o [skos] stopni od kierunku „dokładnie w bok”. */
    private fun przejdz(dal: Double, wys: Double, strona: Int, metry: Double = 7.0, skos: Double = 0.0, spiewow: Int = 2, ptak: (Wektor) -> Wektor = { it }): Pair<Spiewak, Double> {
        val az = 20.0; val p = kier(az, 0.0); val b = kier(az + strona * (90 - skos), 0.0)
        val skad = norm(doubleArrayOf(p[0] * dal, p[1] * dal, wys)); val kolko = Spiewak().kolko(skad).stan.miejsce!!
        val teraz = doubleArrayOf(p[0] * dal - b[0] * metry, p[1] * dal - b[1] * metry, wys)
        val s = Spiewak(Przejscie(kolko, 7.0, strona))
        assertEquals(Etap.OBROC_NA_BOK, s.stan.etap)
        repeat(spiewow) { s.spiew(ptak(norm(teraz)), true, az) }
        return s to hypot(teraz[0], teraz[1])
    }

    @Test fun dziesiecKrokowDajeOdleglosc() {
        for (strona in listOf(-1, 1)) for ((dal, wys) in listOf(5.0 to 2.0, 9.0 to 6.0, 14.0 to 4.0, 25.0 to 12.0)) {
            val (s, d) = przejdz(dal, wys, strona); val o = s.stan.odleglosc!!
            assertEquals(Etap.JEST, s.stan.etap)
            assertEquals(d, o.metry, .08 * d); assertEquals(1.5 + wys, o.wysokosc, .1 * wys + .3)
            assertTrue(d in o.od..o.dod!!)
        }
    }

    /** Nikt nie idzie dokładnie w bok i dokładnie 7 metrów. Zakres musi to obejmować. */
    @Test fun krzywePrzejscieMiesciSieWZakresie() {
        for (strona in listOf(-1, 1)) for (dal in listOf(8.0, 14.0, 22.0)) for (skos in listOf(-15.0, 15.0)) for (metry in listOf(6.3, 7.7)) {
            val (s, d) = przejdz(dal, 4.0, strona, metry, skos); val o = s.stan.odleglosc!!
            assertTrue("$dal m, skos $skos, $metry m: ${o.opis}, naprawdę $d", d in o.od..o.dod!!)
        }
    }

    @Test fun bardzoDalekiPtakNieDostajeZmyslonejLiczby() {
        for (dal in listOf(90.0, 400.0)) {
            val o = przejdz(dal, 10.0, 1).first.stan.odleglosc!!
            assertNull(o.dod); assertTrue(o.od in 30.0..dal); assertTrue(o.slowami().first.startsWith("Daleko, ponad "))
        }
    }

    @Test fun ptakKtoryOdlecialWCzasiePrzejsciaNieMaOdleglosci() {
        // Po przejściu w prawo ptak musi być bardziej w lewo. Jest w prawo, więc to już inne miejsce.
        val s = przejdz(14.0, 4.0, 1) { kier(55.0, 10.0) }.first
        assertTrue(s.stan.uciekl); assertNull(s.stan.odleglosc); assertNull(s.stan.miejsce); assertEquals(Etap.OBROC_PIONOWO, s.stan.etap)
        repeat(2) { s.spiew(kier(55.0, 10.0), false, 20.0) }
        assertEquals(Etap.JEST, s.stan.etap); assertFalse(s.stan.uciekl); assertNull(s.stan.odleglosc)
    }

    @Test fun poPodaniuOdleglosciDzialaStrzalka() {
        val s = przejdz(14.0, 4.0, -1).first; assertNotNull(s.stan.odleglosc)
        s.spiew(kier(-30.0, 10.0), true, 20.0); assertEquals(Etap.PRZENIOSL, s.stan.etap); assertNull(s.stan.odleglosc)
        s.spiew(kier(-30.0, 10.0), true, 20.0); assertEquals(Etap.OBROC_PIONOWO, s.stan.etap); assertFalse(s.stan.uciekl)
    }

    @Test fun slowa() {
        assertEquals("Około 16 m stąd" to "Raczej między 12 a 20 m, ok. 6 m nad ziemią, jeśli ptak nie zmienił miejsca.", Odleglosc(15.65, 12.4, 19.8, 5.7).slowami())
        assertEquals("Raczej między 4 a 6 m, przy ziemi, jeśli ptak nie zmienił miejsca.", Odleglosc(5.0, 4.1, 6.2, .4).slowami().second)
        assertEquals("Daleko, ponad 30 m", Odleglosc(62.0, 38.8, null, 9.0).slowami().first)
    }
}
