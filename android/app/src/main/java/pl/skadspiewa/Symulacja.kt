package pl.skadspiewa

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Udawany telefon i udawany ptak metr przed nim. Obracając telefon, ręka przesuwa go po łuku o promieniu [reka].
 * Gdy podany jest kierunek [drugi], co drugi śpiew należy do drugiego takiego ptaka.
 * Do testów i do sprawdzania ekranów na emulatorze.
 */
class Symulacja(private val rozstaw: Double = .145, private val przes: Double = 2e-5, private val echo: Double = .35, ziarno: Long = 1, private val reka: Double = .3, private val nagranie: FloatArray? = null, private val drugi: Wektor? = null) {
    private val los = Random(ziarno)
    private val odbicia = List(6) {
        Triple(norm(doubleArrayOf(los.nextGaussian(), los.nextGaussian(), los.nextGaussian())), .003 + .02 * los.nextDouble(), echo * (.4 + .6 * los.nextDouble()) * if (los.nextBoolean()) 1 else -1)
    }

    /** Śpiew: krótkie zmienne gwizdy, trochę ponad sekunda, potem przerwa. */
    private fun spiew(t: Double): Double {
        if (t < 0) return 0.0
        if (nagranie != null) {
            val p = t * FS; val i = p.toLong(); val q = p - i
            fun x(k: Long) = nagranie[((i + k) % nagranie.size + nagranie.size).toInt() % nagranie.size].toDouble()
            // Wygładzona interpolacja przez cztery próbki.
            return x(0) + .5 * q * (x(1) - x(-1) + q * (2 * x(-1) - 5 * x(0) + 4 * x(1) - x(2) + q * (3 * (x(0) - x(1)) + x(2) - x(-1))))
        }
        val w = t % CO_ILE
        if (w > 1.4) return 0.0
        val nr = (w / .14).toInt(); val q = w - nr * .14
        if (q > .11) return 0.0
        val f0 = 2600 + 700 * ((nr * 7) % 5); val df = if (nr % 2 == 0) 14000 else -9000
        val ob = sin(PI * q / .11)
        val faza = 2 * PI * (f0 * q + df * q * q / 2)
        return .1 * ob * (sin(faza) + .3 * sin(2 * faza))
    }

    /** [azymut] to kąt w radianach, o który użytkownik jest obrócony w prawo od północy. */
    fun poza(faza: Faza, bokiem: Boolean, t: Double, azymut: Double = 0.0): Poza {
        val ruch = if (faza == Faza.POCHYLAJ) .45 * sin(t * .9) else .12 * sin(t * .7)
        // Kamera patrzy mniej więcej na północ (0,1,0): pionowo pochyla się w górę i w dół, na boku w lewo i w prawo.
        val c = cos(ruch); val s = sin(ruch)
        val k = if (bokiem) doubleArrayOf(s, c, 0.0) else doubleArrayOf(0.0, c, s)
        val x = if (bokiem) doubleArrayOf(0.0, 0.0, 1.0) else doubleArrayOf(1.0, 0.0, 0.0)
        val y = if (bokiem) doubleArrayOf(-c, s, 0.0) else doubleArrayOf(0.0, -s, c)
        val ca = cos(azymut); val sa = sin(azymut)
        fun obroc(v: Wektor) = doubleArrayOf(v[0] * ca + v[1] * sa, v[1] * ca - v[0] * sa, v[2])
        val m = listOf(obroc(x), obroc(y), obroc(k))
        return Poza(FloatArray(9) { i -> (m[i % 3][i / 3] * if (i % 3 == 2) -1 else 1).toFloat() })
    }

    /** [ptak] to kierunek śpiewu; pusty oznacza ptaka na północy. */
    fun ramka(t0: Double, poza: Poza, kopia: Boolean, l: FloatArray, r: FloatArray, ptak: Wektor? = null) {
        val a = poza.dlugiBok
        val d = if (kopia) 0.0 else rozstaw / PREDKOSC / 2
        val k = poza.kamera
        val wprost = norm(doubleArrayOf(-reka * k[0], 1 - reka * (k[1] - 1), -reka * k[2]))
        for (i in l.indices) {
            val t = t0 + i / FS.toDouble()
            val skad = ptak ?: if (drugi != null && (t / CO_ILE).toInt() % 2 == 1) drugi else wprost
            fun mik(znak: Double, op: Double): Double {
                var s = spiew(t - op + znak * d * iloczyn(a, skad))
                for ((u, o, g) in odbicia) s += g * spiew(t - op - o + znak * d * iloczyn(a, u))
                return s
            }
            val x = mik(1.0, 0.0) + .0008 * los.nextGaussian()
            l[i] = x.toFloat()
            r[i] = if (kopia) (x * .8).toFloat() else (mik(-1.0, przes) + .0008 * los.nextGaussian()).toFloat()
        }
    }

    companion object { private const val CO_ILE = 2.2 }
}
