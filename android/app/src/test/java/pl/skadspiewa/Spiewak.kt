package pl.skadspiewa

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** Kierunek [az] stopni w prawo od północy i [el] stopni nad poziomem. */
fun kier(az: Double, el: Double): Wektor { val a = Math.toRadians(az); val e = Math.toRadians(el); return doubleArrayOf(sin(a) * cos(e), cos(a) * cos(e), sin(e)) }

/** Śpiewy zmierzone bez zakłóceń, co 4 sekundy, do testów składania ich w jedno miejsce. */
class Spiewak(przejscie: Przejscie? = null) {
    val szukanie = Szukanie(Kierunek(.14, 0.0), przejscie)
    val stan get() = szukanie.stan
    var czas = 0L; private set

    /** Ptak śpiewa z kierunku [u], a telefon, pionowo albo na boku, patrzy [przodem] stopni w prawo od północy. */
    fun spiew(u: Wektor, bok: Boolean, przodem: Double = 0.0) {
        val k = kier(przodem, 0.0); val os = if (bok) doubleArrayOf(-k[1], k[0], 0.0) else doubleArrayOf(0.0, 0.0, 1.0); val t = .14 * iloczyn(os, u) / PREDKOSC
        czas += 4_000_000_000L
        szukanie.dodaj(Slad(Zgodnosc(DoubleArray(2 * Zgodnosc.POL + 1) { val x = ((it - Zgodnosc.POL) * Zgodnosc.DT - t) / 3e-5; exp(-x * x / 2) }), os, k, czas, .9))
    }

    /** Dwa śpiewy pionowo i dwa na boku, po których widać kółko. */
    fun kolko(u: Wektor) = apply { repeat(2) { spiew(u, false) }; repeat(2) { spiew(u, true) } }
}
