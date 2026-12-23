package pl.skadspiewa

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

val CIEMNY = Color.rgb(22, 36, 29)
val SZARY = Color.rgb(77, 92, 84)
val JASNY = Color.rgb(233, 238, 234)
val LINIA = Color.rgb(221, 227, 223)
val ZOLTY = Color.rgb(255, 217, 59)
val ZIELONY = Color.rgb(207, 230, 184)
val POMARANCZ = Color.rgb(255, 138, 76)
val NIEBIESKI = Color.rgb(188, 211, 230)

object Czcionki {
    private var g: Typeface? = null
    private var f = HashMap<Int, Typeface>()
    private fun wczytaj(c: Context, plik: String, waga: Int) =
        runCatching { Typeface.Builder(c.assets, plik).setFontVariationSettings("'wght' $waga").build() }.getOrNull() ?: Typeface.DEFAULT_BOLD
    fun naglowek(c: Context) = g ?: wczytaj(c, "Gabarito.ttf", 700).also { g = it }
    fun tekst(c: Context, gruby: Boolean): Typeface { val w = if (gruby) 700 else 400; return f.getOrPut(w) { wczytaj(c, "Figtree.ttf", w) } }
}

fun Context.dp(x: Int) = (x * resources.displayMetrics.density + .5f).toInt()

fun Context.tekst(t: CharSequence, rozmiar: Float = 16f, gruby: Boolean = false, kolor: Int = CIEMNY) = TextView(this).apply {
    text = t; textSize = rozmiar; setTextColor(kolor); typeface = Czcionki.tekst(this@tekst, gruby); setLineSpacing(0f, 1.12f); includeFontPadding = false
}

fun Context.naglowek(t: CharSequence, rozmiar: Float, kolor: Int = CIEMNY) = TextView(this).apply {
    text = t; textSize = rozmiar; setTextColor(kolor); typeface = Czcionki.naglowek(this@naglowek); setLineSpacing(0f, 1f); includeFontPadding = false
    if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
}

/** Nagłówek w jednym lub dwóch wierszach, który zmniejsza się, gdy nazwa ptaka jest długa. */
fun TextView.dopasuj(od: Int, dod: Int, wiersze: Int = 2) = apply {
    maxLines = wiersze
    setAutoSizeTextTypeUniformWithConfiguration(od, dod, 1, TypedValue.COMPLEX_UNIT_SP)
}

fun Context.tlo(kolor: Int, promien: Int) = GradientDrawable().apply { setColor(kolor); cornerRadius = dp(promien).toFloat() }
fun Context.klikalne(kolor: Int, promien: Int): Drawable = RippleDrawable(ColorStateList.valueOf(Color.argb(50, 0, 0, 0)), tlo(kolor, promien), tlo(Color.WHITE, promien))

fun Context.guzik(t: String, kolor: Int = CIEMNY, rozmiar: Float = 20f, promien: Int = 20, co: () -> Unit) = Button(this).apply {
    text = t; isAllCaps = false; textSize = rozmiar; typeface = Czcionki.tekst(this@guzik, true); stateListAnimator = null; includeFontPadding = false
    setTextColor(if (kolor == CIEMNY) Color.WHITE else CIEMNY); background = klikalne(kolor, promien); setPadding(dp(18), 0, dp(18), 0); minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
    setOnClickListener { co() }
}

fun Context.pion(vararg w: View) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; w.forEach { addView(it) } }
fun Context.poziom(vararg w: View) = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; w.forEach { addView(it) } }
fun lp(w: Int, h: Int, gora: Int = 0, waga: Float = 0f, lewo: Int = 0) = LinearLayout.LayoutParams(w, h, waga).apply { topMargin = gora; leftMargin = lewo }

/** Dane o ptakach z listy w aplikacji: zdjęcie, jego autor i po czym poznać ptaka. */
class Karta(val opis: String, val autor: String, val licencja: String, val strona: String)

class Zdjecia(private val c: Context) {
    val karty: Map<String, Karta> = c.assets.open("ptaki.tsv").bufferedReader().readLines().map { it.split('\t') }.filter { it.size >= 5 }.associate { it[0] to Karta(it[1], it[2], it[3], it[4]) }
    private val pamiec = object : LruCache<String, Bitmap>(24 * 1024) { override fun sizeOf(k: String, b: Bitmap) = b.byteCount / 1024 }
    private val watek = Executors.newFixedThreadPool(2)
    private val glowny = Handler(Looper.getMainLooper())

    /** Pokazuje zdjęcie ptaka, a gdy go nie ma, jego zarys na kolorowym tle. */
    fun pokaz(v: ImageView, g: Gatunek?, male: Boolean, kolor: Int = ZIELONY) {
        val k = karty[g?.lacina]; val klucz = "${g?.lacina}$male"
        v.tag = klucz
        val jest = pamiec[klucz]
        if (jest != null) { v.scaleType = ImageView.ScaleType.CENTER_CROP; v.setImageBitmap(jest); return }
        v.background = ColorDrawable(kolor)
        v.scaleType = ImageView.ScaleType.FIT_CENTER
        v.setImageResource(if (k == null || k.autor.isEmpty()) R.drawable.zarys else 0)
        if (k == null || k.autor.isEmpty()) return
        watek.execute {
            val b = runCatching {
                c.assets.open("zdjecia/${g!!.lacina.replace(' ', '_')}.webp").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = if (male) 4 else 1 }) }
            }.getOrNull() ?: return@execute
            pamiec.put(klucz, b)
            glowny.post { if (v.tag == klucz) { v.scaleType = ImageView.ScaleType.CENTER_CROP; v.setImageBitmap(b) } }
        }
    }
}
