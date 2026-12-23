package pl.skadspiewa

import android.graphics.Color
import android.os.Build
import android.view.Gravity
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.math.asin

/** Szukanie jednego ptaka na obrazie z kamery. */
class EkranCeluj(private val a: MainActivity, private val g: Gatunek?) : Ekran {
    override val kolorGory = CIEMNY
    override val plynnie = true
    private val obraz = TextureView(a)
    private val kamera = if (a.udawane) null else Kamera(a, obraz)
    private var rysunek: Rysunek? = null
    private val nakladka = Nakladka(a, { rysunek }, { a.ustawienie.teraz() }, { kamera?.ogniskowa ?: 0f })
    private val obrot = FrameLayout(a)
    private val stan = a.tekst("", 16f, true).apply { setPadding(a.dp(18), 0, a.dp(18), 0); gravity = Gravity.CENTER; background = a.tlo(Color.WHITE, 22) }
    private val tytul = a.naglowek("", 28f); private val opis = a.tekst("", 17f)
    private val zdjecie = ImageView(a).apply { clipToOutline = true; outlineProvider = zaokraglenie(a.dp(16)) }
    private val karta = a.poziom().apply { setPadding(a.dp(20), a.dp(16), a.dp(16), a.dp(16)) }
    private val gora = a.poziom()
    private val widze = a.guzik(if (g == null) "Widzę ptaka!" else if (g.zenski) "Widzę ją!" else "Widzę go!", ZOLTY, 24f) { znaleziony() }
    private val dalej = a.guzik("Szukaj dalej", Color.WHITE, 17f, 18) { odNowa() }
    private val nowe = a.guzik("Jestem w nowym miejscu", CIEMNY, 21f) { odNowa() }
    private val dol = a.pion()
    override val widok = FrameLayout(a)
    private var kat = 0
    /** Na boku karty stoją po tej stronie, po której nie ma kółka. */
    private var zPrawej = false
    private var poprzedni: Etap? = null

    init {
        widok.setBackgroundColor(if (a.udawane) Color.rgb(139, 171, 118) else Color.BLACK)
        widok.addView(obraz); widok.addView(nakladka); widok.addView(obrot)
        gora.addView(a.guzik("Wróć", Color.WHITE, 16f, 22) { a.lista() }, lp(-2, a.dp(44))); gora.addView(View(a), lp(0, 1, waga = 1f)); gora.addView(stan, lp(-2, a.dp(44)))
        karta.addView(a.pion(tytul).apply { addView(opis, lp(-1, -2, a.dp(6))) }, lp(0, -2, waga = 1f))
        karta.addView(zdjecie, lp(a.dp(84), a.dp(84), lewo = a.dp(12)))
        if (g == null) zdjecie.visibility = View.GONE else { zdjecie.contentDescription = g.nazwa; a.zdjecia.pokaz(zdjecie, g, true) }
        // Zmiany tekstu czyta też czytnik ekranu.
        tytul.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        dol.addView(widze, lp(-1, a.dp(72))); dol.addView(dalej, lp(-1, a.dp(52), a.dp(10))); dol.addView(nowe, lp(-1, a.dp(72)))
        obrot.addView(gora); obrot.addView(karta); obrot.addView(dol)
        widok.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, orr, ob -> if (r - l != orr - ol || b - t != ob - ot) widok.post { uloz() } }
        kamera?.start()
        odNowa()
    }

    /** Napisy obracają się razem z telefonem, choć ekran na stałe jest pionowy. */
    private fun uloz() {
        val w = widok.width; val h = widok.height; if (w == 0) return
        val pionowo = kat == 0; val m = a.dp(16); val bok = a.dp(if (pionowo) 16 else 40)
        obrot.layoutParams = FrameLayout.LayoutParams(if (pionowo) w else h, if (pionowo) h else w, Gravity.CENTER)
        obrot.rotation = kat.toFloat()
        gora.layoutParams = FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(bok, m, bok, 0) }
        val szer = if (pionowo) -1 else a.dp(285); val strona = if (!pionowo && zPrawej) Gravity.END else Gravity.START
        karta.layoutParams = FrameLayout.LayoutParams(szer, -2, Gravity.TOP or strona).apply { setMargins(bok, m + a.dp(56), bok, 0) }
        dol.layoutParams = FrameLayout.LayoutParams(szer, -2, Gravity.BOTTOM or strona).apply { setMargins(bok, 0, bok, a.dp(20)) }
        tytul.textSize = if (pionowo) 28f else 24f
        if (g != null) zdjecie.visibility = if (pionowo) View.VISIBLE else View.GONE
    }

    private fun odNowa() { zapiszRaport(); a.sluch.silnik?.przestanSzukac(); rysunek = null }
    fun wznow() { kamera?.start() }
    fun wstrzymaj() { kamera?.stop(); zapiszRaport(); a.sluch.silnik?.przestanSzukac() }

    override fun odswiez() {
        val s = a.sluch.silnik; val w = a.sluch.wejscie
        val brak = a.brakKierunku()
        if (brak != null) { a.szukaj(g); return } // telefon dopiero teraz okazał się bez drugiego mikrofonu
        // Zaczyna, gdy mikrofon i rozpoznawanie są gotowe, i zaczyna od nowa, gdy telefon zmieni wejście.
        if (s != null && w?.kierunek != null && s.cel?.mikrofony !== w) s.szukaj(g, w)
        val c = s?.cel; val sz = c?.szukanie
        val poza = a.ustawienie.teraz(); val naBoku = poza?.naBoku == true
        poza?.gora?.let { q ->
            val n = when { q[0] > .75 -> 90; q[0] < -.75 -> -90; q[1] > .75 -> 0; else -> kat }
            if (n != kat) { kat = n; uloz() }
        }
        val e = sz?.etap ?: Etap.CZEKAM; val m = sz?.miejsce
        if (sz != null) rysunek = Rysunek(listOfNotNull(sz.pasPion, sz.pasBok), emptyList(), m, m != null)
        if (m != null && poza != null && kat != 0) {
            // Położenie kółka wzdłuż dłuższego boku ekranu: 0 to lewy brzeg czytanego tekstu, 1 to prawy.
            val x = nakladka.wzdluz(poza, m)?.let { if (kat == 90) it else 1 - it }
            if (x != null && (if (zPrawej) x > .53 else x < .47)) { zPrawej = !zPrawej; uloz() }
        }
        val n = sz?.slady?.size ?: 0
        val (t, o) = when {
            c == null -> "Włączam mikrofon" to "To potrwa parę sekund."
            a.sluch.stan == Sluch.Stan.CISZA -> "Mikrofon nic nie słyszy" to "Sprawdź, czy nie jest wyłączony w szybkich ustawieniach telefonu."
            e == Etap.ECHO -> "Za dużo echa" to "Nie chcę zgadywać. Przejdź kilka kroków w bok i spróbuj jeszcze raz."
            e == Etap.JEST -> gdzie(m!!) to (a.zdjecia.karty[g?.lacina]?.opis?.ifEmpty { null } ?: "Patrz tam, gdzie jest kółko.")
            e == Etap.OBROC_NA_BOK && !naBoku -> "Jest na tej wysokości" to "Teraz obróć telefon na bok i poczekaj na następny śpiew."
            e == Etap.OBROC_PIONOWO && naBoku -> "Jest w tym kierunku" to "Teraz obróć telefon pionowo i poczekaj na następny śpiew."
            e == Etap.OBROC_NA_BOK || e == Etap.OBROC_PIONOWO -> "Czekam na następny śpiew" to "Trzymaj tak telefon i nie zasłaniaj jego brzegów."
            e == Etap.PRAWIE -> "Prawie mam" to if (n < 6) "Jeszcze jeden śpiew dla pewności." else "Trudne miejsce, słychać echo. Czekaj na kolejne śpiewy albo podejdź bliżej."
            n > 0 -> "Słyszę!" to "Trzymaj tak dalej. Jeszcze jeden śpiew."
            else -> "Czekam na śpiew" to "Trzymaj telefon jak do zdjęcia, w stronę głosu."
        }
        if (tytul.text != t) tytul.text = t
        if (opis.text != o) opis.text = o
        if (e != poprzedni) {
            if (poprzedni != null && e in ZMIANY) widok.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            poprzedni = e
            karta.background = a.tlo(if (e == Etap.JEST) POMARANCZ else Color.WHITE, 22)
            widze.visibility = if (e == Etap.JEST) View.VISIBLE else View.GONE
            dalej.visibility = widze.visibility
            nowe.visibility = if (e == Etap.ECHO) View.VISIBLE else View.GONE
        }
        val spiewa = s != null && if (g == null) s.teraz - s.slychac < 400_000_000L else maxOf(sz?.slady?.lastOrNull()?.czas ?: 0L, synchronized(s.slyszane) { s.slyszane.firstOrNull { it.g === g }?.spiewal ?: 0L }).let { it > 0 && s.teraz - it < 2_000_000_000L + 2 * s.czasPracy }
        val st = if (spiewa) "Śpiewa teraz" else "Cisza"
        if (stan.text != st) { stan.text = st; stan.background = a.tlo(if (spiewa) ZOLTY else Color.WHITE, 22) }
        nakladka.invalidate()
    }

    private fun gdzie(m: Wektor) = Math.toDegrees(asin(m[2].coerceIn(-1.0, 1.0))).let {
        when { it < -8 -> "Nisko, przy ziemi"; it < 8 -> "Na wysokości oczu"; it < 30 -> "Wyżej, w gałęziach"; else -> "Wysoko nad Tobą" }
    }

    private fun znaleziony() {
        // Bez zgody na położenie zapisujemy tylko datę.
        val m = if (a.okolica.zgoda) a.pamiec.miejsce else null
        val z = Znaleziony(g?.lacina ?: "", g?.nazwa ?: "Nieznany ptak", System.currentTimeMillis(), m?.first, m?.second)
        a.pamiec.dodaj(z); a.moje(z)
    }

    private fun zapiszRaport() {
        val c = a.sluch.silnik?.cel ?: return
        val d = synchronized(a.sluch.silnik!!) { c.dziennik.toList() }
        if (d.isEmpty()) return
        val m = c.szukanie.miejsce
        a.pamiec.raport = "SKĄD ŚPIEWA ${a.packageManager.getPackageInfo(a.packageName, 0).versionName}\n${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n" +
            "Ptak: ${g?.nazwa ?: "dowolny"}. Etap: ${c.szukanie.etap}, pewność ${"%.2f".format(c.szukanie.pewnosc)}, zaliczone ${c.szukanie.slady.size}, odrzucone ${c.odrzucone}\n" +
            (if (m != null) "Wysokość kółka: ${"%.0f".format(Math.toDegrees(asin(m[2])))}°\n" else "") + "Słuch: ${a.sluch.opis}\nRozpoznanie: ${(a.sluch.silnik?.czasPracy ?: 0) / 1_000_000} ms\nKamera: ${kamera?.opis}\n" + d.joinToString("\n")
        android.util.Log.i("skad", a.pamiec.raport)
    }

    override fun koniec() { zapiszRaport(); a.sluch.silnik?.przestanSzukac(); kamera?.stop() }

    companion object { private val ZMIANY = setOf(Etap.OBROC_NA_BOK, Etap.OBROC_PIONOWO, Etap.JEST) }
}
