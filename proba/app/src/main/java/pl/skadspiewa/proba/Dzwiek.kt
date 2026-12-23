package pl.skadspiewa.proba

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

const val FS = 48000
const val OKNO = 4096
const val KROK = 2048
const val PREDKOSC = 343.0

/** FFT o długości będącej potęgą dwójki, liczona w miejscu. */
class Fft(private val n: Int) {
    private val c = DoubleArray(n / 2) { cos(2 * PI * it / n) }
    private val s = DoubleArray(n / 2) { -sin(2 * PI * it / n) }

    fun licz(re: DoubleArray, im: DoubleArray) {
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j or bit
            if (i < j) {
                val a = re[i]; re[i] = re[j]; re[j] = a
                val b = im[i]; im[i] = im[j]; im[j] = b
            }
        }
        var len = 2
        while (len <= n) {
            val pol = len / 2
            val co = n / len
            for (p in 0 until n step len) for (k in 0 until pol) {
                val wr = c[k * co]; val wi = s[k * co]
                val x = p + k; val y = x + pol
                val tr = re[y] * wr - im[y] * wi
                val ti = re[y] * wi + im[y] * wr
                re[y] = re[x] - tr; im[y] = im[x] - ti
                re[x] += tr; im[x] += ti
            }
            len *= 2
        }
    }
}

/** Jedna ramka dźwięku po analizie. [aktywna] = słychać coś wyraźnie ponad tłem. */
class Ramka(
    val aktywna: Boolean,
    val re: DoubleArray, val im: DoubleArray, val waga: Double,
    val eL: Double, val eR: Double, val iloczyn: Double,
)

/** Porównuje oba kanały w paśmie śpiewu ptaków. */
class Analiza {
    private val fft = Fft(OKNO)
    private val okno = DoubleArray(OKNO) { .5 - .5 * cos(2 * PI * it / OKNO) }
    private var tlo: DoubleArray? = null
    private var ramek = 0
    private var ogon = 0.0

    fun ramka(l: FloatArray, r: FloatArray): Ramka {
        // Dwa rzeczywiste sygnały w jednym przekształceniu.
        val x = DoubleArray(OKNO) { l[it] * okno[it] }
        val y = DoubleArray(OKNO) { r[it] * okno[it] }
        fft.licz(x, y)
        val lr = DoubleArray(PRAZKI); val li = DoubleArray(PRAZKI)
        val rr = DoubleArray(PRAZKI); val ri = DoubleArray(PRAZKI)
        val moc = DoubleArray(PRAZKI)
        for (i in 0 until PRAZKI) {
            val k = OD + i; val m = OKNO - k
            lr[i] = (x[k] + x[m]) / 2; li[i] = (y[k] - y[m]) / 2
            rr[i] = (y[k] + y[m]) / 2; ri[i] = (x[m] - x[k]) / 2
            moc[i] = (lr[i] * lr[i] + li[i] * li[i] + rr[i] * rr[i] + ri[i] * ri[i]) / 2
        }
        val gladka = DoubleArray(PRAZKI) { i ->
            var s = 0.0; var n = 0
            for (q in max(0, i - 2)..minOf(PRAZKI - 1, i + 2)) { s += moc[q]; n++ }
            s / n
        }
        val t = tlo ?: gladka.copyOf().also { tlo = it }
        // Tło: ok. 30. centyl mocy w każdym prążku, śledzony powoli.
        val mi = if (ramek++ < 25) .1 else .02
        val re = DoubleArray(PRAZKI); val im = DoubleArray(PRAZKI)
        var ile = 0; var energia = 0.0; var eL = 0.0; var eR = 0.0; var il = 0.0; var waga = 0.0
        for (i in 0 until PRAZKI) {
            if (gladka[i] > 6 * t[i] && gladka[i] > 1e-7) {
                ile++
                energia += moc[i]
                eL += lr[i] * lr[i] + li[i] * li[i]
                eR += rr[i] * rr[i] + ri[i] * ri[i]
                val a = lr[i] * rr[i] + li[i] * ri[i]
                val b = li[i] * rr[i] - lr[i] * ri[i]
                il += a
                val mod = sqrt(a * a + b * b) + 1e-30
                re[i] = a / mod.pow(.8); im[i] = b / mod.pow(.8)
                waga += mod.pow(.2)
            }
            t[i] = max(1e-9, t[i] * if (gladka[i] > t[i]) exp(mi * .3) else exp(-mi * .7))
        }
        // Początek dźwięku liczy się bardziej niż ogon: echo przychodzi później.
        val z = energia / (energia + 2 * ogon + 1e-30)
        ogon = max(ogon * .6, energia)
        for (i in 0 until PRAZKI) { re[i] *= z; im[i] *= z }
        return Ramka(ile >= 5, re, im, waga * z, eL, eR, il)
    }

    companion object {
        val OD = 1500 * OKNO / FS
        val PRAZKI = 10000 * OKNO / FS - OD
    }
}

/** Dopasowanie dwóch kanałów dla opóźnień od -[MAX] do +[MAX]; szczyt przy t oznacza, że prawy kanał spóźnia się o t. */
class Zgodnosc(val v: DoubleArray) {
    fun w(t: Double): Double {
        val p = t / DT + POL
        val i = p.toInt()
        if (p < 0 || i >= v.size - 1) return 0.0
        return v[i] + (v[i + 1] - v[i]) * (p - i)
    }

    /** Opóźnienie o najlepszej zgodności w podanym przedziale. */
    fun szczyt(od: Double, dod: Double): Double {
        var naj = -1e9; var kt = 0.0
        var t = od
        while (t <= dod) { val x = w(t); if (x > naj) { naj = x; kt = t }; t += DT / 2 }
        return kt
    }

    companion object {
        const val DT = 4e-6
        const val POL = 260
        const val MAX = DT * POL

        fun z(ramki: List<Ramka>): Zgodnosc {
            val re = DoubleArray(Analiza.PRAZKI); val im = DoubleArray(Analiza.PRAZKI); var w = 0.0
            for (r in ramki) { for (i in re.indices) { re[i] += r.re[i]; im[i] += r.im[i] }; w += r.waga }
            val v = DoubleArray(2 * POL + 1)
            for (i in re.indices) {
                if (re[i] == 0.0 && im[i] == 0.0) continue
                val f = 2 * PI * (Analiza.OD + i) * FS / OKNO
                // e^{-jωt} liczone kolejnymi obrotami
                var c = cos(f * MAX); var s = sin(f * MAX)
                val dc = cos(f * DT); val ds = -sin(f * DT)
                for (q in v.indices) {
                    v[q] += re[i] * c - im[i] * s
                    val n = c * dc - s * ds; s = c * ds + s * dc; c = n
                }
            }
            for (q in v.indices) v[q] /= w + 1e-30
            return Zgodnosc(v)
        }

        fun srednia(z: List<Zgodnosc>) = Zgodnosc(DoubleArray(2 * POL + 1) { i -> z.sumOf { it.v[i] } / z.size })
    }
}

/** Pomiar przy znanym położeniu laptopa: [rzut] = cosinus kąta między długim bokiem telefonu a laptopem. */
class Pomiar(val rzut: Double, val zg: Zgodnosc)

/**
 * Wynik strojenia. [rozstaw] to odległość mikrofonów w metrach ze znakiem
 * (dodatni: lewy kanał to mikrofon u góry), [przes] stałe przesunięcie kanałów w sekundach.
 */
class Strojenie(val rozstaw: Double, val przes: Double, val ocena: Double, val bezKierunku: Double) {
    /** Czy opóźnienie naprawdę zmienia się razem z pochyleniem telefonu. */
    val dobre get() = abs(rozstaw) in .05.. .2 && ocena > .12 && ocena > 1.25 * bezKierunku

    /** Cosinus kąta do źródła dźwięku na podstawie zgodności kanałów. */
    fun rzut(z: Zgodnosc): Double {
        val m = abs(rozstaw) / PREDKOSC
        return ((z.szczyt(przes - m, przes + m) - przes) * PREDKOSC / rozstaw).coerceIn(-1.0, 1.0)
    }

    companion object {
        fun z(p: List<Pomiar>): Strojenie {
            // Przy czystych gwizdach zgodność powtarza się co okres dźwięku, więc wolimy małe przesunięcie.
            fun ocena(s: Double, o: Double) = p.sumOf { it.zg.w(s * it.rzut / PREDKOSC + o) } / p.size * (1 - .2 * abs(o) / 350e-6)
            var naj = -1.0; var ns = 0.0; var no = 0.0; var bez = -1.0
            for (is_ in -44..44) for (io in -70..70) {
                val s = is_ * .005; val o = io * 5e-6
                val q = ocena(s, o)
                if (q > naj) { naj = q; ns = s; no = o }
                if (abs(s) < .021 && q > bez) bez = q
            }
            val s0 = ns; val o0 = no
            for (a in -4..4) for (b in -4..4) {
                val q = ocena(s0 + a * .00125, o0 + b * 1.25e-6)
                if (q > naj) { naj = q; ns = s0 + a * .00125; no = o0 + b * 1.25e-6 }
            }
            return Strojenie(ns, no, naj, bez)
        }
    }
}
