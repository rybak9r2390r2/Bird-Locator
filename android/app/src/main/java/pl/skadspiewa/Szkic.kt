package pl.skadspiewa

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.view.View

/** Rysunek do „Jak daleko?”: ptak u góry, użytkownik u dołu i 10 kroków w lewo albo w prawo. */
class Szkic(context: Context) : View(context) {
    private val gest = resources.displayMetrics.density
    private val ptak = context.getDrawable(R.drawable.zarys)!!
    private val pelny = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linia = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * gest; color = SZARY; pathEffect = DashPathEffect(floatArrayOf(6 * gest, 6 * gest), 0f) }
    private val napis = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CIEMNY; textAlign = Paint.Align.CENTER; typeface = Czcionki.tekst(context, true); textSize = 15 * resources.displayMetrics.scaledDensity }

    init {
        background = context.tlo(Color.WHITE, 22)
        contentDescription = "Rysunek: ptak jest przed Tobą, a Ty idziesz 10 kroków w lewo albo w prawo."
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val x = w / 2; val y = h - 62 * gest; val r = 15 * gest; val bok = w / 2 - 34 * gest
        val pw = 60 * gest; val ph = pw * .9f; val py = 14 * gest
        // Z trzech miejsc na ptaka patrzy się pod innym kątem: właśnie z tego wychodzi odległość.
        for (d in floatArrayOf(-bok, 0f, bok)) { val s = (r + 6 * gest) / (y - py - ph); c.drawLine(x + d * (1 - s), y - r - 6 * gest, x + d * .12f, py + ph + 6 * gest, linia) }
        ptak.setBounds((x - pw / 2).toInt(), py.toInt(), (x + pw / 2).toInt(), (py + ph).toInt()); ptak.draw(c)
        // Dziesięć kropek to dziesięć kroków.
        for (strona in intArrayOf(-1, 1)) {
            for (i in 1..9) { pelny.color = SZARY; c.drawCircle(x + strona * (r + (bok - 2 * r) * i / 10), y, 2.5f * gest, pelny) }
            pelny.color = CIEMNY; c.drawCircle(x + strona * bok, y, r, pelny); pelny.color = ZOLTY; c.drawCircle(x + strona * bok, y, r - 3 * gest, pelny)
            c.drawText("10 kroków", x + strona * (bok - 24 * gest), y + r + 24 * gest, napis)
        }
        pelny.color = CIEMNY; c.drawCircle(x, y, r, pelny); c.drawText("Ty", x, y + r + 24 * gest, napis)
    }
}
