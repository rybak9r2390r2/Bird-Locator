package pl.skadspiewa

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import java.time.LocalDate

/** Słupki pokazujące, że mikrofon naprawdę słyszy. */
class Fala(c: Context, private val poziom: () -> Float) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CIEMNY; strokeCap = Paint.Cap.ROUND }
    private val h = FloatArray(24)
    fun krok() { System.arraycopy(h, 1, h, 0, h.size - 1); h[h.size - 1] = poziom(); invalidate() }
    override fun onDraw(c: Canvas) {
        val s = width / h.size.toFloat(); p.strokeWidth = s * .5f
        for (i in h.indices) { val x = (i + .5f) * s; val d = (height - s) / 2 * h[i].coerceAtLeast(.02f); c.drawLine(x, height / 2 - d, x, height / 2 + d, p) }
    }
}

/** Pierwszy ekran: kto śpiewa teraz, kto śpiewał przed chwilą i jakie ptaki tu bywają. */
class EkranLista(private val a: MainActivity) : Ekran {
    override val kolorGory = POMARANCZ
    private val tytul = a.naglowek("Słucham", 26f)
    private val zdjecie = ImageView(a)
    private val kiedy = a.tekst("", 16f, true)
    private val nazwa = a.naglowek("", 44f).dopasuj(22, 44).apply { gravity = Gravity.BOTTOM }
    private val znajdz = a.guzik("Znajdź go", CIEMNY, 18f, 28) { glowny?.let { a.szukaj(it) } }
    private val fala = Fala(a) { a.sluch.poziom }
    private val pustyTytul = a.naglowek("Czekam na śpiew", 34f)
    private val pustyOpis = a.tekst("Stań spokojnie. Gdy ptak zaśpiewa, pokażę, kto to.", 18f)
    private val pusty = a.pion(pustyTytul).apply { gravity = Gravity.BOTTOM; setPadding(a.dp(20), 0, a.dp(20), a.dp(20)) }
    private val pelny = a.pion()
    private val kafle = List(6) { Kafel() }
    private val rzedy = List(3) { i -> a.poziom().apply { addView(kafle[2 * i].w, lp(0, a.dp(124), waga = 1f)); addView(kafle[2 * i + 1].w, lp(0, a.dp(124), waga = 1f)) } }
    private val nowaWersja = a.poziom().apply {
        background = a.tlo(ZIELONY, 18); setPadding(a.dp(18), a.dp(14), a.dp(14), a.dp(14)); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        addView(a.pion(a.naglowek("Jest nowa wersja aplikacji", 20f)).apply { addView(a.tekst("Najlepiej pobrać ją przez Wi-Fi.", 15f), lp(-1, -2, a.dp(4))) }, lp(0, -2, waga = 1f))
        addView(a.guzik("Pobierz", CIEMNY, 16f, 24) { a.otworzStrone() }, lp(-2, a.dp(48), lewo = a.dp(12)))
    }
    private val okolicaTytul = a.naglowek("", 21f)
    private val okolicaOpis = a.tekst("", 15f, kolor = SZARY)
    private val zgoda = a.guzik("Pokaż ptaki z mojej okolicy", ZOLTY, 17f) { a.zapytajOMiejsce() }
    private val spis = a.pion()
    private val przewijak = ScrollView(a)
    private val dolny = a.pion()
    private val nag = a.poziom()
    private val pole = EditText(a).apply {
        hint = "Nazwa ptaka"; textSize = 17f; setTextColor(CIEMNY); setHintTextColor(SZARY); typeface = Czcionki.tekst(a, false); isSingleLine = true; visibility = View.GONE
        setPadding(a.dp(14), 0, a.dp(14), 0); background = a.tlo(Color.WHITE, 12).apply { setStroke(a.dp(2), CIEMNY) }
        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = wypelnij()
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
    }
    override val widok: View
    private var glowny: Gatunek? = null
    private var glownyCicho = 0L
    private var wersja = -1
    private val widziane = a.pamiec.znalezione().map { it.lacina }.toSet()

    private inner class Kafel {
        val foto = ImageView(a); val n = a.naglowek("", 20f).dopasuj(13, 20, 2); val k = a.tekst("", 14f, true)
        var g: Gatunek? = null
        val w = FrameLayout(a).apply {
            addView(foto, FrameLayout.LayoutParams(a.dp(96), -1, Gravity.END))
            addView(a.pion().apply { addView(n, lp(-1, a.dp(48))); addView(k, lp(-1, -2, a.dp(4))) }, FrameLayout.LayoutParams(-1, -1).apply { setMargins(a.dp(14), a.dp(12), a.dp(104), 0) })
            setOnClickListener { g?.let { a.szukaj(it) } }
        }
        fun pokaz(s: Slyszany?, kolor: Int, tekst: String) {
            (if (s == null) View.GONE else View.VISIBLE).let { if (w.visibility != it) w.visibility = it }
            if (s != null && s.g !== g) { g = s.g; n.text = s.g.nazwa; a.zdjecia.pokaz(foto, s.g, true, kolor); w.setBackgroundColor(kolor) }
            if (k.text != tekst) k.text = tekst
        }
    }

    init {
        val okraglosc = lp(a.dp(48), a.dp(44), lewo = a.dp(8))
        val ustaw = ImageButton(a).apply { setImageResource(R.drawable.suwaki); contentDescription = "Ustawienia"; background = a.klikalne(Color.WHITE, 22); setOnClickListener { a.ustawienia() } }
        val gora = a.poziom().apply { setBackgroundColor(POMARANCZ); setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(10)) }
        gora.addView(tytul, lp(0, -2, waga = 1f)); gora.addView(a.guzik("Moje ptaki", Color.WHITE, 15f, 22) { a.moje() }, lp(-2, a.dp(44))); gora.addView(ustaw, okraglosc)
        pusty.addView(pustyOpis, lp(-1, -2, a.dp(8))); pusty.addView(fala, 0, lp(-1, 0, waga = 1f).apply { setMargins(0, a.dp(16), 0, a.dp(16)) })
        val dol = a.poziom().apply { setPadding(a.dp(20), a.dp(12), a.dp(20), a.dp(16)) }
        val napisy = a.pion(kiedy).apply { addView(nazwa, lp(-1, a.dp(52), a.dp(2))) }
        dol.addView(napisy, lp(0, -2, waga = 1f)); dol.addView(znajdz, lp(-2, a.dp(56), lewo = a.dp(12)))
        zdjecie.setOnClickListener { glowny?.let { a.szukaj(it) } }
        pelny.addView(zdjecie, lp(-1, 0, waga = 1f)); pelny.addView(dol)
        val srodek = FrameLayout(a).apply { setBackgroundColor(POMARANCZ); addView(pusty); addView(pelny) }
        val wys = (a.resources.displayMetrics.heightPixels * .42).toInt()
        val lupa = ImageButton(a).apply { setImageResource(R.drawable.lupa); contentDescription = "Szukaj ptaka po nazwie"; background = a.klikalne(JASNY, 22); setOnClickListener {
            if (pole.visibility == View.VISIBLE) { a.ukryjKlawiature(); pole.visibility = View.GONE; pole.setText(""); spis.minimumHeight = 0 }
            else { Thread { a.gatunki.przygotuj() }.start(); doGory(); pole.visibility = View.VISIBLE; pole.requestFocus(); a.getSystemService(android.view.inputmethod.InputMethodManager::class.java)!!.showSoftInput(pole, 0) }
        } }
        val dolny = dolny.apply { setBackgroundColor(Color.WHITE); setPadding(a.dp(20), a.dp(16), a.dp(20), a.dp(28)) }
        dolny.addView(a.guzik("Szukaj dowolnego głosu", JASNY, 17f) { a.szukaj(null) }, lp(-1, a.dp(56)))
        // Pod tym przyciskiem, a nie nad nim, bo odpowiedź ze strony przychodzi po chwili i nic nie może uciec spod palca.
        dolny.addView(nowaWersja, lp(-1, -2, a.dp(14)))
        nag.addView(okolicaTytul, lp(0, -2, waga = 1f)); nag.addView(lupa, lp(a.dp(48), a.dp(44)))
        dolny.addView(nag, lp(-1, -2, a.dp(18))); dolny.addView(okolicaOpis); dolny.addView(pole, lp(-1, a.dp(48), a.dp(10)))
        dolny.addView(zgoda, lp(-1, a.dp(56), a.dp(12))); dolny.addView(spis, lp(-1, -2, a.dp(6)))
        val calosc = a.pion().apply { addView(srodek, lp(-1, wys)); rzedy.forEach { addView(it) }; addView(dolny) }
        widok = a.pion().apply { addView(gora); addView(przewijak.apply { setBackgroundColor(Color.WHITE); addView(calosc) }, lp(-1, 0, waga = 1f)) }
        a.odswiezOkolice()
    }

    /** Przesuwa listę tak, żeby wyniki wyszukiwania było widać nad klawiaturą. */
    private fun doGory() {
        spis.minimumHeight = a.resources.displayMetrics.heightPixels
        przewijak.postDelayed({ przewijak.smoothScrollTo(0, dolny.top + nag.top) }, 350)
    }

    private fun ileTemu(s: Slyszany, t: Long): String = (t - s.ostatnio).let { r -> kiedy(0, r / 1_000_000) }

    override fun odswiez() {
        fala.krok()
        val s = a.sluch.silnik; val t = s?.teraz ?: 0L
        val l = if (s == null) emptyList() else synchronized(s.slyszane) { s.slyszane.filter { t - it.ostatnio < 1_800_000_000_000L } } // ostatnie pół godziny
        val spiewaja = l.filter { s!!.spiewaTeraz(it) }
        val teraz = l.firstOrNull { it.g === glowny }
        // Duże zdjęcie nie skacze: zmienia się dopiero, gdy ten ptak zamilknie na 7 sekund.
        if (teraz == null || (teraz !in spiewaja && t - teraz.spiewal > 7_000_000_000L && spiewaja.isNotEmpty()))
            (spiewaja.maxByOrNull { it.pewnosc } ?: l.maxByOrNull { it.ostatnio })?.let {
                glowny = it.g; nazwa.text = it.g.nazwa; a.zdjecia.pokaz(zdjecie, it.g, false, POMARANCZ)
                zdjecie.contentDescription = it.g.nazwa; znajdz.text = if (it.g.zenski) "Znajdź ją" else "Znajdź go"
            }
        val g = l.firstOrNull { it.g === glowny }
        pelny.visibility = if (g == null) View.GONE else View.VISIBLE
        pusty.visibility = if (g == null) View.VISIBLE else View.GONE
        if (g != null) (if (g in spiewaja) "Śpiewa teraz" else "Słychać było ${ileTemu(g, t)}").let { if (kiedy.text != it) kiedy.text = it }
        else {
            val (n, o) = when (a.sluch.stan) {
                Sluch.Stan.WCZYTUJE -> "Uruchamiam rozpoznawanie" to "To potrwa parę sekund."
                Sluch.Stan.SLUCHA -> "Czekam na śpiew" to "Stań spokojnie. Gdy ptak zaśpiewa, pokażę, kto to."
                Sluch.Stan.CISZA -> "Mikrofon nic nie słyszy" to "Sprawdź, czy mikrofon nie jest wyłączony w szybkich ustawieniach telefonu i czy nie trwa rozmowa."
                Sluch.Stan.BLAD -> "Słuchanie nie działa" to "Zamknij aplikację i otwórz ją jeszcze raz. Szczegóły są w ustawieniach, w raporcie."
            }
            if (pustyTytul.text != n) { pustyTytul.text = n; pustyOpis.text = o }
        }
        // Kafelki mają stałą kolejność, żeby nie uciekały spod palca.
        val inne = l.filter { it.g !== glowny }.sortedByDescending { it.ostatnio }.take(6).sortedBy { it.pierwszy }
        val kolory = intArrayOf(ZOLTY, NIEBIESKI, NIEBIESKI, ZOLTY, ZOLTY, NIEBIESKI)
        kafle.forEachIndexed { i, k -> val x = inne.getOrNull(i); k.pokaz(x, kolory[i], if (x == null) "" else if (x in spiewaja) "Śpiewa teraz" else ileTemu(x, t)) }
        rzedy.forEachIndexed { i, r -> (if (inne.size > 2 * i) View.VISIBLE else View.GONE).let { if (r.visibility != it) r.visibility = it } }
        (if (a.okolica.zgoda) View.GONE else View.VISIBLE).let { if (zgoda.visibility != it) zgoda.visibility = it }
        (if (a.wydanie.jestNowsze) View.VISIBLE else View.GONE).let { if (nowaWersja.visibility != it) nowaWersja.visibility = it }
        if (wersja != a.okolica.wersja) { wersja = a.okolica.wersja; wypelnij() }
        // Model wczytuje się parę sekund, więc przy pierwszym uruchomieniu lista przychodzi później.
        else if (!czeka && a.okolica.lista.isEmpty() && a.sluch.prawdopodobne != null) { czeka = true; a.odswiezOkolice() }
    }
    private var czeka = false

    private fun wypelnij() {
        val o = a.okolica
        okolicaTytul.text = if (o.zEbird) "Widziane w okolicy" else "Typowe o tej porze"
        val b = o.blad
        okolicaOpis.text = when {
            b != null -> b
            o.zEbird -> "Dane z eBird, ostatnie 14 dni, do 15 km stąd."
            a.pamiec.klucz.isEmpty() -> if (a.pamiec.miejsce == null) "Dla całej Polski." else "Dla Twojej okolicy. Z kluczem eBird zobaczysz, co ludzie tu ostatnio widzieli."
            else -> "Klucz eBird jest wpisany. Brakuje jeszcze Twojego położenia."
        }
        val q = pole.text.toString()
        val wiersze = if (q.trim().length >= 2) a.gatunki.szukaj(q, a.sluch.prawdopodobne).take(12).map { g -> o.lista.firstOrNull { it.g === g } ?: Widziany(g, null) } else o.lista.take(30)
        spis.removeAllViews()
        if (wiersze.isEmpty() && q.trim().length >= 2) spis.addView(a.tekst("Nie znam takiego ptaka. Sprawdź pisownię.", 16f), lp(-1, -2, a.dp(14)))
        val dzis = LocalDate.now()
        for (x in wiersze) {
            val w = a.poziom().apply { minimumHeight = a.dp(52); background = a.klikalne(Color.WHITE, 8); setOnClickListener { a.szukaj(x.g) } }
            w.addView(a.tekst(x.g.nazwa, 17f, true), lp(0, -2, waga = 1f))
            // Znaczek ma sens dopiero wtedy, gdy coś już jest na liście „Moje ptaki”.
            if (widziane.isNotEmpty() && x.g.lacina !in widziane) w.addView(a.tekst("nowy dla Ciebie", 14f, true).apply { background = a.tlo(ZOLTY, 10); setPadding(a.dp(9), a.dp(3), a.dp(9), a.dp(3)) })
            if (x.kiedy != null) w.addView(a.tekst(data(x.kiedy, dzis), 15f, kolor = SZARY), lp(-2, -2, lewo = a.dp(10)))
            spis.addView(w); spis.addView(View(a).apply { setBackgroundColor(LINIA) }, lp(-1, a.dp(1)))
        }
    }
}
