package pl.skadspiewa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** Czy pomyłka liczona po dotknięciu ptaka na obrazie zgadza się z tym, gdzie ptak był naprawdę. */
class SprawdzianTest {
    private val polnoc = doubleArrayOf(0.0, 1.0, 0.0)
    private var czas = 0L

    /** Kierunek [az] stopni w prawo od północy i [el] stopni nad poziomem. */
    private fun kier(az: Double, el: Double): Wektor { val a = Math.toRadians(az); val e = Math.toRadians(el); return doubleArrayOf(sin(a) * cos(e), cos(a) * cos(e), sin(e)) }

    /** Śpiew ptaka z kierunku [u] zmierzony bez zakłóceń, telefonem pionowo albo na boku. */
    private fun Szukanie.spiew(u: Wektor, bok: Boolean) {
        val os = if (bok) doubleArrayOf(-1.0, 0.0, 0.0) else doubleArrayOf(0.0, 0.0, 1.0); val t = .14 * iloczyn(os, u) / PREDKOSC
        czas += 4_000_000_000L
        dodaj(Slad(Zgodnosc(DoubleArray(2 * Zgodnosc.POL + 1) { val x = ((it - Zgodnosc.POL) * Zgodnosc.DT - t) / 3e-5; exp(-x * x / 2) }), os, polnoc, czas, .9))
    }
    private fun szukanie(vararg pion: Wektor) = Szukanie(Kierunek(.14, 0.0)).apply { for (u in pion) spiew(u, false) }

    @Test fun pomylkaKolka() {
        val ptak = kier(12.0, 15.0); val sz = szukanie(ptak, ptak)
        assertEquals(Etap.OBROC_NA_BOK, sz.stan.etap)
        sz.spiew(ptak, true); assertNull(sz.stan.miejsce) // jeden śpiew na boku to za mało
        sz.spiew(ptak, true); assertEquals(Etap.JEST, sz.stan.etap)
        val s = Sprawdzian(sz, czas + 5_000_000_000L)
        assertEquals(Wskazowka.KOLKO, s.wskazowka)
        assertTrue(s.pomylka(ptak)!! < 1); assertEquals("Ptak był w kółku", s.slowami(ptak).first)
        val obok = kier(12.0, 27.0)
        assertEquals(12.0, s.pomylka(obok)!!, .7); assertEquals("Kółko było obok" to "Pomyliło się o 12°.", s.slowami(obok))
        assertTrue(Sprawdzian(sz, czas + 150_000_000_000L).slowami(obok).second.contains("3 min temu"))
        println(s.raport(obok, 1))
        // Późniejsze śpiewy nie zmieniają tego, co było widać w chwili „Widzę go!”.
        repeat(3) { sz.spiew(kier(80.0, 5.0), true) }
        assertEquals(Wskazowka.KOLKO, s.wskazowka); assertTrue(s.pomylka(ptak)!! < 1)
    }

    @Test fun pomylkaPaska() {
        val s = Sprawdzian(szukanie(kier(0.0, 10.0), kier(0.0, 10.0)), czas)
        assertEquals(Wskazowka.PASEK, s.wskazowka)
        // Telefon pionowo mierzy tylko wysokość, więc ptak daleko w bok też jest na pasku.
        assertEquals(3.0, s.pomylka(kier(40.0, 13.0))!!, .5); assertEquals("Ptak był na pasku", s.slowami(kier(40.0, 13.0)).first)
        assertEquals("Pasek był obok", s.slowami(kier(0.0, 25.0)).first)
    }

    @Test fun sprzeczneSpiewyNieSaWskazowka() {
        val nisko = kier(0.0, 5.0); val wysoko = kier(0.0, 40.0); val sz = szukanie(nisko, wysoko, nisko, wysoko)
        assertEquals(Etap.ROZNE, sz.stan.etap)
        val s = Sprawdzian(sz, czas)
        assertEquals(Wskazowka.NIC, s.wskazowka); assertNull(s.pomylka(nisko))
        assertEquals("Zaznaczone" to "Śpiewy z tego miejsca: 2 z 4.", s.slowami(nisko))
    }

    @Test fun podsumowanieZnalezionych() {
        fun z(w: Wskazowka?, p: Double?) = Znaleziony("Erithacus rubecula", "Rudzik", 0, null, null, w, p)
        assertTrue(celnosc(listOf(z(null, null), z(Wskazowka.PASEK, 3.0), z(Wskazowka.KOLKO, null))).isEmpty())
        assertEquals(listOf("Ptak w kółku: 2 z 3", "Zwykła pomyłka: 4°", "Znalezione, zanim pokazało się kółko: 2"),
            celnosc(listOf(z(Wskazowka.KOLKO, 4.2), z(Wskazowka.NIC, null), z(Wskazowka.KOLKO, 11.0), z(Wskazowka.KOLKO, .4), z(Wskazowka.PASEK, 3.0), z(null, null))))
        assertEquals("mniej niż 1°", slownie(.4))
    }
}
