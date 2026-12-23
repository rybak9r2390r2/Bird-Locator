package pl.skadspiewa.proba

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ProbaTest {
    /** Cała próba od początku do wyniku na udawanym telefonie. [kopie] = numery wejść z jednym mikrofonem. */
    private fun przebieg(wejsc: Int, kopie: Set<Int>, s: Symulacja, sekund: Int = 240, obrotZly: Boolean = false): Proba {
        var akt = 0
        val p = Proba(List(wejsc) { Wejscie("w$it") }) { akt = it }
        val l = FloatArray(OKNO); val r = FloatArray(OKNO)
        var n = 0L
        while (p.faza != Faza.WYNIK && n * KROK < sekund * FS.toLong()) {
            val t = n * KROK / FS.toDouble()
            if (p.faza == Faza.CELUJ) p.wskazLaptopa(doubleArrayOf(0.0, 1.0, 0.0))
            val poza = s.poza(p.faza, p.bokiem, t)
            s.ramka(t, poza, akt in kopie, l, r)
            // „Zły obrót”: dźwięk nie ma związku z ruchem telefonu.
            p.ramka(l, r, if (obrotZly) s.poza(p.faza, p.bokiem, t * 2.7 + 1) else poza, (t * 1e9).toLong())
            n++
        }
        return p
    }

    @Test fun dobryTelefon() {
        val p = przebieg(3, setOf(0), Symulacja())
        println(p.raport())
        assertEquals(Proba.Werdykt.DZIALA, p.werdykt)
        assertEquals(Kanaly.KOPIA, p.wejscia[0].kanaly)
        assertEquals(.145, p.wejscia[1].strojenie!!.rozstaw, .02)
    }

    @Test fun mikrofonyZamienioneMiejscami() {
        val p = przebieg(1, emptySet(), Symulacja(rozstaw = -.15, przes = -6e-5))
        println(p.raport())
        assertEquals(Proba.Werdykt.DZIALA, p.werdykt)
        assertTrue(p.wejscia[0].strojenie!!.rozstaw < 0)
    }

    @Test fun jedenMikrofon() {
        val p = przebieg(2, setOf(0, 1), Symulacja())
        assertEquals(Proba.Werdykt.JEDEN, p.werdykt)
    }

    @Test fun dwaMikrofonyObokSiebieNieDajaKierunku() {
        val p = przebieg(1, emptySet(), Symulacja(rozstaw = .012))
        println(p.raport())
        assertEquals(Proba.Werdykt.NIEZGODNE, p.werdykt)
    }

    @Test fun dzwiekNiezgodnyZRuchem() {
        val p = przebieg(1, emptySet(), Symulacja(), obrotZly = true)
        println(p.raport())
        assertTrue(p.werdykt != Proba.Werdykt.DZIALA)
    }

    @Test fun wejsciePsujeSieWTrakcie() {
        var akt = 0
        val p = Proba(List(2) { Wejscie("w$it") }) { akt = it }
        val s = Symulacja(); val l = FloatArray(OKNO); val r = FloatArray(OKNO)
        var zepsute = false
        for (n in 0L until 6000L) {
            if (p.faza == Faza.WYNIK) break
            val t = n * KROK / FS.toDouble()
            if (p.faza == Faza.CELUJ) p.wskazLaptopa(doubleArrayOf(0.0, 1.0, 0.0))
            if (p.faza == Faza.PASKI && !zepsute) { zepsute = true; p.wejscieNieDziala(akt, "test") }
            val poza = s.poza(p.faza, p.bokiem, t)
            s.ramka(t, poza, false, l, r)
            p.ramka(l, r, poza, (t * 1e9).toLong())
        }
        assertTrue(zepsute)
        assertEquals(1, akt)
        assertEquals(Proba.Werdykt.DZIALA, p.werdykt)
    }

    @Test fun cisza() {
        val p = Proba(listOf(Wejscie("a"))) {}
        val los = java.util.Random(3)
        repeat(300) { n ->
            val l = FloatArray(OKNO) { (los.nextGaussian() * .001).toFloat() }
            val r = FloatArray(OKNO) { (los.nextGaussian() * .001).toFloat() }
            p.ramka(l, r, null, n * 42_000_000L)
        }
        assertEquals(Faza.SZUKAM, p.faza)
        assertTrue(p.postep < .3)
    }

    @Test fun pozaWDwieStrony() {
        val poza = Symulacja().poza(Faza.POCHYLAJ, true, 1.3)
        val w = doubleArrayOf(.1, .9, -.2)
        val z = poza.naSwiat(poza.naTelefon(w))
        for (i in 0..2) assertTrue(abs(z[i] - w[i]) < 1e-5)
        assertTrue(poza.naBoku)
    }
}
