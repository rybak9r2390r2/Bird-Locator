package pl.skadspiewa.proba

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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Rysuje na obrazie z kamery głośnik (kółko) i paski, z których dobiega dźwięk. */
class Nakladka(context: Context, private val proba: Proba, private val poza: () -> Poza?, private val ognisko: () -> Float, private val dotyk: (Wektor, Boolean) -> Unit) : View(context) {
    private val gest = resources.displayMetrics.density
    private val zolty = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.rgb(255, 217, 59); strokeJoin = Paint.Join.ROUND }
    private val bialy = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = 5 * gest }
    private val ciemny = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.rgb(22, 36, 29); strokeWidth = 9 * gest }
    private val f get() = ognisko().let { if (it > 0) it else height * .75f }

    override fun onDraw(c: Canvas) {
        val p = poza() ?: return
        val glosnik: Wektor?; val paski: List<Pasek>; val wspolne: List<Pasek>
        synchronized(proba) { glosnik = proba.glosnik; paski = proba.paski.toList(); wspolne = listOfNotNull(proba.wspolnyPion, proba.wspolnyBok) }
        // Cienkie paski to pojedyncze śpiewy, gruby to wszystkie razem.
        zolty.strokeWidth = f * .025f
        paski.forEachIndexed { i, b ->
            zolty.alpha = 80 + 120 * (i + 1) / paski.size
            pasek(c, p, b)
        }
        zolty.strokeWidth = f * .14f // ok. 8 stopni, tyle co pole widzenia lornetki
        zolty.alpha = 150
        for (b in wspolne) pasek(c, p, b)
        glosnik?.let { punkt(p, it) }?.let { (x, y) ->
            for (q in listOf(ciemny, bialy)) c.drawCircle(x, y, f * .1f, q)
        }
    }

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
        if (e.action == MotionEvent.ACTION_UP) {
            val p = poza() ?: return true
            dotyk(p.naSwiat(norm(doubleArrayOf((e.x - width / 2.0) / f, (height / 2.0 - e.y) / f, -1.0))), p.naBoku)
        }
        return true
    }
}
