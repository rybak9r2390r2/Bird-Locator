package pl.skadspiewa

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Co narysować na obrazie z kamery: grube paski (wszystkie śpiewy razem), cienkie (pojedyncze), kółko, znak w miejscu, którego dotknął użytkownik,
 * i strzałka w stronę, w którą trzeba obrócić telefon.
 */
class Rysunek(val grube: List<Pasek>, val cienkie: List<Pasek> = emptyList(), val kolko: Wektor? = null, val wyrazny: Boolean = false, val znak: Wektor? = null, val strzalka: Wektor? = null)

class Nakladka(
    context: Context, private val co: () -> Rysunek?, private val poza: () -> Poza?, private val ognisko: () -> Float,
    private val dotyk: ((Wektor, Boolean) -> Unit)? = null,
) : View(context) {
    private val gest = resources.displayMetrics.density
    private fun kreska(kolor: Int, grubosc: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = kolor; strokeWidth = grubosc * gest; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val zolty = kreska(ZOLTY, 1f)
    private val bialy = kreska(Color.WHITE, 6f)
    private val ciemny = kreska(CIEMNY, 12f)
    private val srodek = Paint().apply { color = Color.argb(50, 255, 255, 255) }
    private val pelny = Paint(Paint.ANTI_ALIAS_FLAG)
    /** Ile pikseli u góry i u dołu ekranu zasłaniają karta i przyciski. */
    var odGory = 0; var odDolu = 0
    private val f get() = ognisko().let { if (it > 0) it else height * .75f }

    override fun onDraw(c: Canvas) {
        val p = poza() ?: return; val r = co() ?: return
        zolty.strokeWidth = f * .025f; zolty.strokeCap = Paint.Cap.BUTT
        r.cienkie.forEachIndexed { i, b -> zolty.alpha = 80 + 120 * (i + 1) / r.cienkie.size; pasek(c, p, b) }
        zolty.strokeWidth = f * SZEROKOSC_PASKA.toFloat()
        zolty.alpha = if (r.wyrazny) 90 else 158
        for (b in r.grube) pasek(c, p, b)
        r.kolko?.let { kolko(c, p, it, r.wyrazny) }
        r.strzalka?.let { strzalka(c, p.naTelefon(it)) }
        r.znak?.let { z -> punkt(p, z)?.let { (x, y) -> for ((promien, kolor) in ZNAK) { pelny.color = kolor; c.drawCircle(x, y, promien * gest, pelny) } } }
    }

    private fun kolko(c: Canvas, p: Poza, k: Wektor, wyrazne: Boolean) {
        val q = punkt(p, k); val r = f * PROMIEN_KOLKA.toFloat()
        if (q != null && widac(p, k)) {
            c.drawCircle(q.first, q.second, r, srodek)
            c.drawCircle(q.first, q.second, r, ciemny); c.drawCircle(q.first, q.second, r, bialy)
        } else if (wyrazne) strzalka(c, p.naTelefon(k))
    }

    /** Strzałka przy brzegu ekranu, w stronę kierunku [d] w układzie telefonu. */
    private fun strzalka(c: Canvas, d: Wektor) {
        val kat = atan2(-d[1], d[0]); val x = cos(kat); val y = sin(kat)
        val gora = maxOf(150 * gest, odGory + 50 * gest); val dol = height - maxOf(150 * gest, odDolu + 50 * gest)
        val s = minOf((width / 2 - 56 * gest) / maxOf(abs(x), 1e-6), (dol - gora) / 2 / maxOf(abs(y), 1e-6))
        c.save(); c.translate((width / 2 + x * s).toFloat(), ((gora + dol) / 2 + y * s).toFloat()); c.rotate(Math.toDegrees(kat).toFloat())
        pelny.color = ZOLTY; c.drawCircle(0f, 0f, 38 * gest, pelny)
        val a = 14 * gest; val g = Path().apply { moveTo(-a, 0f); lineTo(a, 0f); moveTo(a * .1f, -a * .85f); lineTo(a, 0f); lineTo(a * .1f, a * .85f) }
        ciemny.strokeWidth = 6 * gest; c.drawPath(g, ciemny); ciemny.strokeWidth = 12 * gest
        c.restore()
    }

    /** Czy kierunek [w] jest na ekranie, w części, której nic nie zasłania. */
    fun widac(p: Poza, w: Wektor): Boolean { val q = punkt(p, w) ?: return false; val m = 34 * gest; return q.first in m..width - m && q.second in maxOf(m, odGory.toFloat())..height - maxOf(m, odDolu.toFloat()) }

    /** Miejsce w pionie ekranu: 0 to góra, 1 to dół, a kierunek poza ekranem jest poniżej 0 albo powyżej 1. */
    fun wzdluz(p: Poza, w: Wektor): Float = punkt(p, w)?.let { it.second / height } ?: if (p.naTelefon(w)[1] > 0) -1f else 2f

    private fun punkt(p: Poza, w: Wektor): Pair<Float, Float>? {
        val d = p.naTelefon(w)
        if (-d[2] < .15) return null
        return (width / 2 + f * d[0] / -d[2]).toFloat() to (height / 2 - f * d[1] / -d[2]).toFloat()
    }

    /** Wszystkie kierunki, z których dźwięk dałby takie samo opóźnienie między mikrofonami. */
    private fun pasek(c: Canvas, p: Poza, b: Pasek) {
        val a = b.os
        val pom = if (abs(a[2]) < .8) doubleArrayOf(0.0, 0.0, 1.0) else doubleArrayOf(1.0, 0.0, 0.0)
        val e = norm(doubleArrayOf(a[1] * pom[2] - a[2] * pom[1], a[2] * pom[0] - a[0] * pom[2], a[0] * pom[1] - a[1] * pom[0]))
        val g = doubleArrayOf(a[1] * e[2] - a[2] * e[1], a[2] * e[0] - a[0] * e[2], a[0] * e[1] - a[1] * e[0])
        val sinus = sqrt(1 - b.rzut * b.rzut)
        val s = Path(); var rysuje = false
        for (i in 0..120) {
            val k = 2 * PI * i / 120
            val u = DoubleArray(3) { b.rzut * a[it] + sinus * (cos(k) * e[it] + sin(k) * g[it]) }
            val q = punkt(p, u)
            if (q == null) { rysuje = false; continue }
            if (rysuje) s.lineTo(q.first, q.second) else s.moveTo(q.first, q.second)
            rysuje = true
        }
        c.drawPath(s, zolty)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val d = dotyk ?: return false
        if (e.action == MotionEvent.ACTION_UP) {
            val p = poza() ?: return true
            d(p.naSwiat(norm(doubleArrayOf((e.x - width / 2.0) / f, (height / 2.0 - e.y) / f, -1.0))), p.naBoku)
        }
        return true
    }

    companion object { private val ZNAK = listOf(16f to CIEMNY, 12f to Color.WHITE, 8f to POMARANCZ) }
}
