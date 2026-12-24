package pl.skadspiewa

import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.TextureView
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import kotlin.math.asin

/** Szukanie jednego ptaka na obrazie z kamery, a gdy użytkownik go zobaczy, zaznaczenie go dotknięciem. */
class EkranCeluj(private val a: MainActivity, private val g: Gatunek?) : Ekran {
    override val kolorGory = CIEMNY
    override val plynnie = true
    private val obraz = TextureView(a)
    private val kamera = if (a.udawane) null else Kamera(a, obraz)
    private var rysunek: Rysunek? = null
    private val nakladka = Nakladka(a, { rysunek }, { a.ustawienie.teraz() }, { kamera?.ogniskowa ?: 0f }) { u, _ -> dotkniety(u) }
    private val obrot = FrameLayout(a)
    private val stan = a.tekst("", 16f, true).apply { setPadding(a.dp(18), 0, a.dp(18), 0); gravity = Gravity.CENTER; background = a.tlo(Color.WHITE, 22) }
    private val tytul = a.naglowek("", 28f); private val opis = a.tekst("", 17f)
    private val zdjecie = ImageView(a).apply { clipToOutline = true; outlineProvider = zaokraglenie(a.dp(16)) }
    private val karta = a.poziom().apply { setPadding(a.dp(20), a.dp(16), a.dp(16), a.dp(16)) }
    private val gora = a.poziom()
    /** „Widzę go!” jest od początku i zawsze w tym samym miejscu: na samym dole, a na boku w prawym dolnym rogu. */
    private val glowny = a.guzik("", ZOLTY, 24f) { if (sprawdzian == null) widze() else zapisz() }
    private val drugi = a.guzik("", Color.WHITE, 17f) { if (idzie != null) stoi(-1) else if (sprawdzian == null) odNowa() else zapisz() }
    private val trzeci = a.guzik("", Color.WHITE, 17f) { if (idzie != null) stoi(1) else jakDaleko() }
    private val para = a.poziom(drugi, trzeci).apply { isBaselineAligned = false }
    private val dol = a.pion(para, glowny).apply { isBaselineAligned = false }
    private val szkic = Szkic(a).apply { visibility = View.GONE }
    override val widok = FrameLayout(a)
    private var kat = 0
    /** Na boku karta stoi po tej stronie, po której nie ma kółka ani zaznaczonego ptaka. */
    private var zPrawej = false
    private var poprzedni: Etap? = null

    /** Po naciśnięciu „Widzę go!”: co aplikacja wtedy pokazywała. Podczas szukania puste. */
    private var sprawdzian: Sprawdzian? = null
    /** Miejsce, którego użytkownik dotknął. */
    private var znak: Wektor? = null
    private var dotkniec = 0
    private var odKiedy = 0L
    private var zapisany = false
    /** Po naciśnięciu „Jak daleko?”: kierunek kółka z miejsca, z którego użytkownik idzie w bok. */
    private var idzie: Wektor? = null

    init {
        widok.setBackgroundColor(if (a.udawane) Color.rgb(139, 171, 118) else Color.BLACK)
        widok.addView(obraz); widok.addView(nakladka); widok.addView(obrot)
        gora.addView(a.guzik("Wróć", Color.WHITE, 16f, 22) { wroc() }, lp(-2, a.dp(44))); gora.addView(View(a), lp(0, 1, waga = 1f)); gora.addView(stan, lp(-2, a.dp(44)))
        karta.addView(a.pion(tytul).apply { addView(opis, lp(-1, -2, a.dp(6))) }, lp(0, -2, waga = 1f))
        karta.addView(zdjecie, lp(a.dp(84), a.dp(84), lewo = a.dp(12)))
        if (g == null) zdjecie.visibility = View.GONE else { zdjecie.contentDescription = g.nazwa; a.zdjecia.pokaz(zdjecie, g, true) }
        // Zmiany tekstu czyta też czytnik ekranu.
        tytul.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        obrot.addView(szkic); obrot.addView(gora); obrot.addView(karta); obrot.addView(dol)
        widok.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, orr, ob -> if (r - l != orr - ol || b - t != ob - ot) widok.post { uloz() } }
        kamera?.start()
        odNowa()
    }

    /** Napisy obracają się razem z telefonem, choć ekran na stałe jest pionowy. */
    private fun uloz() {
        val w = widok.width; val h = widok.height; if (w == 0) return
        val pionowo = kat == 0; val m = a.dp(16); val bok = a.dp(if (pionowo) 16 else 24)
        obrot.layoutParams = FrameLayout.LayoutParams(if (pionowo) w else h, if (pionowo) h else w, Gravity.CENTER)
        obrot.rotation = kat.toFloat()
        gora.layoutParams = FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(bok, m, bok, 0) }
        // Szersza karta zasłaniałaby na boku kółko na środku ekranu.
        val szer = if (pionowo) -1 else a.dp(275); val strona = if (!pionowo && zPrawej) Gravity.END else Gravity.START
        karta.layoutParams = FrameLayout.LayoutParams(szer, -2, Gravity.TOP or strona).apply { setMargins(bok, m + a.dp(56), bok, 0) }
        // Na boku przyciski stoją obok siebie, żeby karta zmieściła się też nad nimi. Nie przeskakują razem z kartą, bo wtedy łatwo nie trafić.
        dol.orientation = if (pionowo) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        dol.layoutParams = FrameLayout.LayoutParams(if (pionowo) -1 else -2, -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(bok, 0, bok, a.dp(if (pionowo) 20 else 16)) }
        para.layoutParams = lp(if (pionowo) -1 else -2, -2)
        for (b in listOf(drugi, trzeci)) {
            b.layoutParams = if (pionowo) lp(0, a.dp(56), waga = 1f, lewo = if (b === trzeci) a.dp(8) else 0) else lp(-2, a.dp(58), lewo = if (b === trzeci) a.dp(8) else 0)
            a.dp(if (pionowo) 8 else 18).let { b.setPadding(it, 0, it, 0) }
        }
        glowny.layoutParams = if (pionowo) lp(-1, a.dp(72), a.dp(10)) else lp(-2, a.dp(58), lewo = a.dp(8))
        szkic.layoutParams = if (pionowo) FrameLayout.LayoutParams(-1, a.dp(230), Gravity.CENTER).apply { setMargins(bok, a.dp(90), bok, 0) }
            else FrameLayout.LayoutParams(-1, -1).apply { setMargins(bok + szer + a.dp(12), m, bok, a.dp(84)) }
        glowny.minWidth = a.dp(if (pionowo) 0 else 160)
        tytul.textSize = if (pionowo) 28f else 24f
    }

    private fun odNowa() { zapiszRaport(); a.sluch.silnik?.przestanSzukac(); rysunek = null; idzie = null }
    fun wznow() { kamera?.start() }
    /** Po powrocie telefon może inaczej liczyć strony świata, więc wszystko zaczyna się od nowa. */
    fun wstrzymaj() { kamera?.stop(); odNowa(); sprawdzian = null; znak = null }
    fun wroc() {
        if (idzie != null) { idzie = null; a.sluch.silnik?.idzie(false) }
        else if (sprawdzian == null) a.lista() else { sprawdzian = null; znak = null }
    }

    override fun odswiez() {
        val s = a.sluch.silnik; val w = a.sluch.wejscie
        val brak = a.brakKierunku()
        if (brak != null) { a.szukaj(g); return } // telefon dopiero teraz okazał się bez drugiego mikrofonu
        // Zaczyna, gdy mikrofon i rozpoznawanie są gotowe, i zaczyna od nowa, gdy telefon zmieni wejście.
        if (s != null && w?.kierunek != null && s.cel?.mikrofony !== w) { s.szukaj(g, w); idzie = null }
        val poza = a.ustawienie.teraz()
        poza?.gora?.let { q ->
            val n = when { q[0] > .75 -> 90; q[0] < -.75 -> -90; q[1] > .75 -> 0; else -> kat }
            if (n != kat) { kat = n; uloz() }
        }
        val sp = sprawdzian
        if (sp != null) zaznaczanie(sp, poza) else if (idzie != null) przejscie() else szukanie(s, poza)
        val szukam = sprawdzian == null && idzie == null
        stan.visibility = if (szukam) View.VISIBLE else View.INVISIBLE
        zdjecie.visibility = if (g != null && kat == 0 && szukam) View.VISIBLE else View.GONE
        szkic.visibility = if (idzie != null) View.VISIBLE else View.GONE
        // Dotknięcie karty to nie dotknięcie obrazu pod nią.
        karta.isClickable = sprawdzian != null
        nakladka.odGory = if (kat == 0) karta.bottom else 0; nakladka.odDolu = if (kat == 0) widok.height - dol.top else 0
        nakladka.invalidate()
    }

    private fun szukanie(s: Silnik?, poza: Poza?) {
        val sz = s?.cel?.szukanie; val st = sz?.stan ?: Stan(); val e = st.etap; val m = st.miejsce; val naBoku = poza?.naBoku == true
        val spiewy = if (naBoku) st.bok else st.pion
        val paski = listOfNotNull(st.pasPion, st.pasBok)
        // Gdy śpiewy sobie przeczą, wspólny pasek byłby zmyślony. Zamiast niego widać pasek każdego śpiewu.
        rysunek = if (sz != null && e == Etap.ROZNE) Rysunek(emptyList(), spiewy.takeLast(Szukanie.OSTATNIE).map(sz::pasek)) else Rysunek(paski, emptyList(), m, m != null, strzalka = if (m == null) poza?.let { strzalka(st, paski, it) } else null)
        omin(poza, m ?: rysunek?.strzalka)
        val go = if (g?.zenski == true) "ją" else "go"
        fun poczekaj(l: List<Spiew>) = if (l.isEmpty()) "poczekaj na dwa śpiewy" else "poczekaj na następny śpiew"
        val (t, o) = when {
            sz == null -> "Włączam mikrofon" to "To potrwa parę sekund."
            a.sluch.stan == Sluch.Stan.CISZA -> "Mikrofon nic nie słyszy" to "Sprawdź, czy nie jest wyłączony w szybkich ustawieniach telefonu."
            st.odleglosc != null -> st.odleglosc.slowami()
            // Pionowo karta jest nad obrazem, więc musi być niska. Jak ptak wygląda, widać wtedy na zdjęciu.
            m != null -> gdzie(m) to if (naBoku) a.zdjecia.karty[g?.lacina]?.opis?.ifEmpty { null } ?: "Patrz tam, gdzie jest kółko." else "Obróć telefon na bok, a zauważę, gdy odleci."
            e == Etap.PRZENIOSL && st.skad != null -> "${if (g == null) "Głos przeniósł się" else if (g.zenski) "Przeniosła się" else "Przeniósł się"} ${paski.maxBy { odstep(it.najblizej(st.skad), st.skad) }.strona(st.skad)}" to
                "Skieruj telefon w tę stronę, aż zobaczysz żółty pasek. Jeszcze jeden śpiew dla pewności."
            e == Etap.ROZNE && g == null -> "Głosy z różnych stron" to "Śpiewa kilka ptaków naraz. Wróć i wybierz jednego z listy."
            e == Etap.ROZNE -> "Słyszę $go z różnych stron" to "Pewnie śpiewają dwa takie ptaki albo ten się przeniósł. Podejdź bliżej jednego i zacznij od nowa."
            e == Etap.ECHO -> "Za dużo echa" to "Nie chcę zgadywać. Przejdź kilka kroków w bok i spróbuj jeszcze raz."
            // Po przejściu w bok wysokość jest już znana.
            e == Etap.OBROC_NA_BOK && st.przejscie != null && st.bok.isEmpty() -> "Stań przodem do ptaka" to "${if (naBoku) "Trzymaj telefon na boku" else "Obróć telefon na bok"} i poczekaj na dwa śpiewy."
            e == Etap.OBROC_NA_BOK && st.przejscie != null && !naBoku -> "Słyszę!" to "Obróć telefon na bok i ${poczekaj(st.bok)}."
            e == Etap.OBROC_NA_BOK && !naBoku -> "Jest na tej wysokości" to "Teraz obróć telefon na bok i ${poczekaj(st.bok)}."
            e == Etap.OBROC_PIONOWO && naBoku -> "Jest w tym kierunku" to "Teraz obróć telefon pionowo i ${poczekaj(st.pion)}."
            e == Etap.PRAWIE -> "Prawie mam" to if (st.pion.size + st.bok.size < 6) "Jeszcze jeden śpiew dla pewności." else "Trudne miejsce, słychać echo. Czekaj na kolejne śpiewy albo podejdź bliżej."
            spiewy.isNotEmpty() -> "Słyszę!" to "Trzymaj tak dalej. Jeszcze jeden śpiew."
            e == Etap.OBROC_NA_BOK || e == Etap.OBROC_PIONOWO -> "Czekam na następny śpiew" to "Trzymaj tak telefon i nie zasłaniaj jego brzegów."
            else -> "Czekam na śpiew" to "Trzymaj telefon jak do zdjęcia, w stronę głosu."
        }
        if (e != poprzedni) {
            if (poprzedni != null && e in ZMIANY) widok.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            poprzedni = e
        }
        napisz(t, if (st.uciekl) "Ptak zmienił miejsce, więc odległości nie podam. $o" else o, if (m != null) POMARANCZ else if (e == Etap.PRZENIOSL) ZOLTY else Color.WHITE)
        ustaw(glowny, if (g == null) "Widzę ptaka!" else "Widzę $go!", ZOLTY)
        ustaw(drugi, when { m != null -> "Szukaj dalej"; e == Etap.ROZNE && g != null -> "Zacznij od nowa"; e == Etap.ECHO -> "Jestem w nowym miejscu"; else -> null }, if (m != null) Color.WHITE else CIEMNY)
        ustaw(trzeci, if (m != null && st.odleglosc == null) "Jak daleko?" else null, Color.WHITE)
        val spiewa = s != null && if (g == null) s.teraz - s.slychac < 400_000_000L else maxOf(st.slady.lastOrNull()?.czas ?: 0L, synchronized(s.slyszane) { s.slyszane.firstOrNull { it.g === g }?.spiewal ?: 0L }).let { it > 0 && s.teraz - it < 2_000_000_000L + 2 * s.czasPracy }
        if (stan.text != (if (spiewa) "Śpiewa teraz" else "Cisza")) { stan.text = if (spiewa) "Śpiewa teraz" else "Cisza"; stan.background = a.tlo(if (spiewa) ZOLTY else Color.WHITE, 22) }
    }

    /** Dokąd obrócić telefon, gdy paska nie widać na ekranie. Po przelocie strzałka jest od razu, nawet gdy pasek widać przy brzegu. */
    private fun strzalka(st: Stan, paski: List<Pasek>, p: Poza): Wektor? {
        if (paski.isEmpty()) return st.przejscie?.okolo?.takeIf { odstep(it, p.kamera) > 35 }
        val u = paski.map { it.najblizej(p.kamera) }.maxBy { odstep(it, p.kamera) }
        return u.takeIf { if (st.etap == Etap.PRZENIOSL) odstep(it, p.kamera) > 10 else !nakladka.widac(p, it) }
    }

    private fun jakDaleko() {
        idzie = a.sluch.silnik?.cel?.szukanie?.stan?.miejsce ?: return
        a.sluch.silnik?.idzie(true); odKiedy = SystemClock.uptimeMillis()
        // Rysunek zajmuje prawą stronę.
        if (zPrawej) { zPrawej = false; uloz() }
    }

    /** Użytkownik idzie w bok. Kółka już nie widać, bo z nowego miejsca do ptaka patrzy się w inną stronę. */
    private fun przejscie() {
        rysunek = null
        napisz("Przejdź 10 kroków w bok", "W lewo albo w prawo, prosto i zwykłym krokiem. Nie wyłączaj ekranu.", Color.WHITE)
        ustaw(glowny, null, ZOLTY); ustaw(drugi, "Jestem po lewej", ZOLTY); ustaw(trzeci, "Jestem po prawej", ZOLTY)
    }

    private fun stoi(strona: Int) {
        // Podwójne naciśnięcie „Jak daleko?” to jeszcze nie koniec przejścia.
        val od = idzie ?: return; if (SystemClock.uptimeMillis() - odKiedy < 1500) return
        idzie = null; a.sluch.silnik?.stoi(Przejscie(od, a.pamiec.dziesiecKrokow, strona))
    }

    /** Na boku przenosi kartę na tę stronę ekranu, po której nie ma miejsca [u]. */
    private fun omin(poza: Poza?, u: Wektor?) {
        if (poza == null || u == null || kat == 0) return
        // Położenie wzdłuż dłuższego boku ekranu: 0 to lewy brzeg czytanego tekstu, 1 to prawy.
        val x = nakladka.wzdluz(poza, u).let { if (kat == 90) it else 1 - it }
        if (if (zPrawej) x > .53 else x < .47) { zPrawej = !zPrawej; uloz() }
    }

    /** Dopóki ptak nie jest zaznaczony, kółka i pasków nie widać, żeby nie podpowiadały. */
    private fun zaznaczanie(sp: Sprawdzian, poza: Poza?) {
        val u = znak
        omin(poza, u)
        if (u == null) {
            rysunek = null
            napisz("Dotknij ptaka na obrazie", "Jeśli jest za mały, dotknij miejsca, w którym siedzi. Sprawdzę, o ile się mylę.", Color.WHITE)
        } else {
            rysunek = Rysunek(if (sp.wskazowka == Wskazowka.NIC) emptyList() else sp.paski, emptyList(), sp.stan.miejsce, sp.stan.miejsce != null, u)
            val (t, o) = sp.slowami(u)
            napisz(t, "$o Nie tu był ptak? Dotknij jeszcze raz.", Color.WHITE)
        }
        ustaw(glowny, if (u == null) null else "Zapisz", ZOLTY)
        ustaw(drugi, if (u == null) "Zapisz bez zaznaczania" else null, Color.WHITE); ustaw(trzeci, null, Color.WHITE)
    }

    private var kolorKarty = 0
    private fun napisz(t: String, o: String, kolor: Int) {
        if (tytul.text != t) tytul.text = t
        if (opis.text != o) opis.text = o
        if (kolorKarty != kolor) { kolorKarty = kolor; karta.background = a.tlo(kolor, 22) }
    }

    /** Bez napisu przycisk znika. */
    private fun ustaw(b: Button, t: String?, kolor: Int) {
        b.visibility = if (t == null) View.GONE else View.VISIBLE
        if (t == null || b.text == t && b.tag == kolor) return
        b.text = t; b.tag = kolor; b.background = a.klikalne(kolor, 20); b.setTextColor(if (kolor == CIEMNY) Color.WHITE else CIEMNY)
    }

    private fun gdzie(m: Wektor) = Math.toDegrees(asin(m[2].coerceIn(-1.0, 1.0))).let {
        when { it < -8 -> "Nisko, przy ziemi"; it < 8 -> "Na wysokości oczu"; it < 30 -> "Wyżej, w gałęziach"; else -> "Wysoko nad Tobą" }
    }

    private fun widze() {
        val s = a.sluch.silnik; val sz = s?.cel?.szukanie
        // Dopóki nie było ani jednego śpiewu, nie ma czego sprawdzać.
        if (s == null || sz == null || sz.stan.slady.isEmpty()) return zapisz()
        sprawdzian = Sprawdzian(sz, s.teraz); znak = null; dotkniec = 0; odKiedy = SystemClock.uptimeMillis()
    }

    private fun dotkniety(u: Wektor) {
        // Podwójne naciśnięcie „Widzę go!” to jeszcze nie zaznaczenie.
        if (sprawdzian == null || SystemClock.uptimeMillis() - odKiedy < 500) return
        znak = u; dotkniec++
        widok.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private fun zapisz() {
        // Bez zgody na położenie zapisujemy tylko datę.
        val m = if (a.okolica.zgoda) a.pamiec.miejsce else null; val sp = sprawdzian
        val z = Znaleziony(g?.lacina ?: "", g?.nazwa ?: "Nieznany ptak", System.currentTimeMillis(), m?.first, m?.second, sp?.wskazowka ?: Wskazowka.NIC, znak?.let { sp?.pomylka(it) })
        zapisany = true
        a.pamiec.dodaj(z); a.moje(z)
    }

    private fun zapiszRaport() {
        val c = a.sluch.silnik?.cel ?: return
        val d = synchronized(a.sluch.silnik!!) { c.dziennik.toList() }
        if (d.isEmpty()) return
        val st = c.szukanie.stan
        a.pamiec.raport = "SKĄD ŚPIEWA ${a.packageManager.getPackageInfo(a.packageName, 0).versionName}\n${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n" +
            "Ptak: ${g?.nazwa ?: "dowolny"}. Etap: ${st.etap}, pewność ${"%.2f".format(st.pewnosc)}, zaliczone ${st.slady.size}, odrzucone ${c.odrzucone}, śpiewów pionowo ${st.pion.size}, na boku ${st.bok.size}\n" +
            (if (st.miejsce != null) "Wysokość kółka: ${"%.0f".format(Math.toDegrees(asin(st.miejsce[2])))}°\n" else "") + (st.odleglosc?.let { "Odległość: ${it.opis}\n" } ?: "") + (if (zapisany) (sprawdzian?.raport(znak, dotkniec) ?: "ZNALEZIONY przed pierwszym zaliczonym śpiewem") + "\n" else "") +
            "Słuch: ${a.sluch.opis}\nRozpoznanie: ${(a.sluch.silnik?.czasPracy ?: 0) / 1_000_000} ms\nKamera: ${kamera?.opis}\n" + d.joinToString("\n")
        android.util.Log.i("skad", a.pamiec.raport)
    }

    override fun koniec() { zapiszRaport(); a.sluch.silnik?.przestanSzukac(); kamera?.stop() }

    companion object { private val ZMIANY = setOf(Etap.OBROC_NA_BOK, Etap.OBROC_PIONOWO, Etap.JEST, Etap.PRZENIOSL) }
}
