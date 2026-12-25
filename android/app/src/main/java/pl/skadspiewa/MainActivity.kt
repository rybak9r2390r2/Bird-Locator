package pl.skadspiewa

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.Executors

/** Jeden ekran aplikacji. [odswiez] jest wołane kilka razy na sekundę albo co klatkę ([plynnie]). */
interface Ekran {
    val widok: View
    val kolorGory: Int
    val plynnie: Boolean get() = false
    fun odswiez() {}
    fun koniec() {}
}

class MainActivity : Activity() {
    lateinit var pamiec: Pamiec; private set
    lateinit var gatunki: Gatunki; private set
    lateinit var zdjecia: Zdjecia; private set
    lateinit var okolica: Okolica; private set
    lateinit var ustawienie: Ustawienie; private set
    lateinit var sluch: Sluch; private set
    lateinit var wydanie: Wydanie; private set
    val wTle = Executors.newSingleThreadExecutor()!!

    private lateinit var korzen: FrameLayout
    private var ekran: Ekran? = null
    private var powrot: (() -> Unit)? = null
    private var widoczna = false

    /** Podstawione dane, żeby sprawdzić ekrany: tylko na emulatorze. */
    private fun udaj(co: String) = intent.getStringExtra(co)?.takeIf { Build.SUPPORTED_ABIS[0].startsWith("x86") }
    /** Nagranie zamiast mikrofonu. */
    private val nagranie by lazy { udaj("nagranie")?.let { File(it) } }
    val udawane get() = nagranie != null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        pamiec = Pamiec(this)
        gatunki = Gatunki(assets.open("gatunki.tsv").bufferedReader().readLines().asSequence())
        zdjecia = Zdjecia(this)
        okolica = Okolica(this, pamiec, gatunki)
        ustawienie = Ustawienie(this)
        sluch = Sluch(this, pamiec, gatunki, ustawienie, nagranie, intent.getBooleanExtra("przelot", false))
        @Suppress("DEPRECATION") val moje = packageManager.getPackageInfo(packageName, 0).versionCode
        wydanie = udaj("wersja")?.let { Wydanie(moje, it) } ?: Wydanie(moje)
        korzen = FrameLayout(this).apply { setBackgroundColor(Color.WHITE) }
        setContentView(korzen)
        if (maMikrofon) lista() else powitanie()
        korzen.postOnAnimation { petla() }
    }

    fun ma(z: String) = checkSelfPermission(z) == PackageManager.PERMISSION_GRANTED
    private val maMikrofon get() = udawane || ma(Manifest.permission.RECORD_AUDIO)

    // ---------- Przełączanie ekranów

    fun pokaz(e: Ekran, wstecz: (() -> Unit)?) {
        ekran?.koniec()
        ukryjKlawiature()
        ekran = e; powrot = wstecz
        korzen.removeAllViews()
        // Paski systemowe w kolorze ekranu, z ciemnymi znakami na jasnym tle.
        window.statusBarColor = e.kolorGory
        window.navigationBarColor = if (e.kolorGory == CIEMNY) CIEMNY else Color.WHITE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (e.kolorGory == CIEMNY) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        korzen.addView(e.widok, FrameLayout.LayoutParams(-1, -1))
        e.odswiez()
    }

    fun ukryjKlawiature() { currentFocus?.let { getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(it.windowToken, 0); it.clearFocus() } }

    private var klatka = 0
    private fun petla() {
        val e = ekran
        if (widoczna && e != null && (e.plynnie || ++klatka % 12 == 0)) e.odswiez()
        if (!isDestroyed) korzen.postOnAnimation { petla() }
    }

    @Deprecated("Działa od Androida 8 bez dodatkowych bibliotek")
    override fun onBackPressed() {
        val p = powrot
        @Suppress("DEPRECATION") if (p != null) p() else super.onBackPressed()
    }

    fun lista() = pokaz(EkranLista(this), null)
    /** [g] puste: dowolny, najgłośniejszy głos. */
    fun szukaj(g: Gatunek?) {
        val brak = brakKierunku()
        if (brak != null) return tekstowy(brak.first, listOf(brak.second), *brak.third, "Wróć" to ::lista)
        if (!udawane && !ma(Manifest.permission.CAMERA)) { cel = g; czekaNaKamere = true; requestPermissions(arrayOf(Manifest.permission.CAMERA), KAMERA); return }
        val e = EkranCeluj(this, g); pokaz(e, e::wroc)
    }
    fun moje(nowy: Znaleziony? = null) = pokaz(EkranMoje(this, nowy), ::lista)
    fun ustawienia() = pokaz(EkranUstawienia(this), ::lista)

    private var cel: Gatunek? = null
    private var czekaNaKamere = false

    /** Dlaczego ten telefon nie pokaże kierunku; null, gdy pokaże. */
    fun brakKierunku(): Triple<String, String, Array<Pair<String, () -> Unit>>>? = when {
        udawane -> null
        !ustawienie.jest -> Triple("Ten telefon nie ma czujnika obrotu", "Aplikacja rozpozna ptaka, ale nie pokaże, skąd śpiewa.", emptyArray())
        sluch.jedenMikrofon -> Triple("Ten telefon daje tylko jeden mikrofon", "Aplikacja rozpozna ptaka, ale nie pokaże, skąd śpiewa. Do tego potrzebne są dwa mikrofony.", emptyArray())
        sluch.wejscie != null && sluch.wejscie?.kierunek == null -> Triple("Najpierw sprawdź mikrofony",
            "Telefon nie mówi, gdzie ma mikrofony. Trzeba to raz zmierzyć. Potrzebna jest druga komórka albo głośnik ze śpiewem ptaka. Trwa to parę minut.", arrayOf("Sprawdź mikrofony" to ::sprawdzMikrofony))
        else -> null
    }

    fun sprawdzMikrofony() = startActivity(Intent(this, SprawdzenieActivity::class.java))
    /** Pobranie i instalację użytkownik zatwierdza sam, w przeglądarce. */
    fun otworzStrone() { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(STRONA))) }.onFailure { Toast.makeText(this, "Nie masz przeglądarki", Toast.LENGTH_SHORT).show() } }

    fun tekstowy(t: String, akapity: List<String>, vararg guziki: Pair<String, () -> Unit>) {
        val k = pion(naglowek(t, 36f)).apply { setPadding(dp(24), dp(48), dp(24), dp(32)) }
        for (a in akapity) k.addView(tekst(a, 18f), lp(-1, -2, dp(14)))
        guziki.forEachIndexed { i, (n, co) -> k.addView(guzik(n, if (i == 0) CIEMNY else Color.WHITE) { co() }, lp(-1, dp(if (i == 0) 72 else 58), dp(if (i == 0) 28 else 12))) }
        val w = ScrollView(this).apply { setBackgroundColor(ZIELONY); addView(k) }
        pokaz(object : Ekran { override val widok = w; override val kolorGory = ZIELONY }, if (maMikrofon) ::lista else null)
    }

    // ---------- Zgody

    private fun powitanie() = tekstowy("Skąd śpiewa?", listOf(
        "Telefon słucha, rozpoznaje ptaka i pokazuje na obrazie z kamery, gdzie go szukać.",
        "Dźwięk nie opuszcza telefonu i nie jest nagrywany.",
    ), "Zacznij słuchać" to { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MIKROFON) })

    fun zapytajOMiejsce() = requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), MIEJSCE)

    override fun onRequestPermissionsResult(kod: Int, nazwy: Array<out String>, wyniki: IntArray) {
        if (wyniki.isEmpty()) return
        val tak = wyniki.any { it == PackageManager.PERMISSION_GRANTED }
        val otworz = "Otwórz ustawienia" to { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        when (kod) {
            MIKROFON -> if (tak) { sluch.start(okolica); lista() } else tekstowy("Bez mikrofonu nie usłyszę ptaka", listOf("W ustawieniach wybierz Uprawnienia i zezwól na mikrofon."), otworz)
            KAMERA -> { czekaNaKamere = false; if (tak) szukaj(cel) else tekstowy("Potrzebna jest kamera", listOf("Na obrazie z kamery pokazuję, gdzie szukać ptaka. Obraz nie jest zapisywany. W ustawieniach wybierz Uprawnienia i zezwól na aparat."), otworz, "Wróć" to ::lista) }
            MIEJSCE -> if (tak) namierz() else Toast.makeText(this, "Bez położenia zobaczysz ptaki typowe dla Polski", Toast.LENGTH_LONG).show()
        }
    }

    fun namierz() = okolica.namierz { odswiezOkolice() }
    fun odswiezOkolice(naSile: Boolean = false, potem: () -> Unit = {}) = wTle.execute {
        runCatching { sluch.noweMiejsce(okolica) }
        okolica.odswiez(sluch.prawdopodobne, naSile)
        runOnUiThread { if (!isDestroyed) potem() }
    }

    // ---------- Życie aplikacji

    override fun onResume() {
        super.onResume()
        widoczna = true
        ustawienie.start()
        if (maMikrofon) {
            sluch.start(okolica); wydanie.sprawdz()
            // Po powrocie z ustawień, w których użytkownik dał zgodę.
            if (ekran !is EkranLista && ekran !is EkranCeluj && ekran !is EkranMoje && ekran !is EkranUstawienia && !czekaNaKamere) lista()
        }
        (ekran as? EkranCeluj)?.wznow()
        if (okolica.zgoda) namierz()
    }

    override fun onPause() {
        super.onPause()
        widoczna = false
        (ekran as? EkranCeluj)?.wstrzymaj()
        ustawienie.stop()
        sluch.stop() // poza ekranem aplikacja nie słucha
    }

    override fun onDestroy() { super.onDestroy(); wTle.shutdown() }

    fun kopiuj(etykieta: String, t: String) {
        getSystemService(ClipboardManager::class.java)!!.setPrimaryClip(ClipData.newPlainText(etykieta, t))
        Toast.makeText(this, "Skopiowane", Toast.LENGTH_SHORT).show()
    }

    companion object { private const val MIKROFON = 1; private const val KAMERA = 2; private const val MIEJSCE = 3 }
}

/** „Moje ptaki”: to, co użytkownik zobaczył. */
class EkranMoje(private val a: MainActivity, nowy: Znaleziony?) : Ekran {
    override val kolorGory = if (nowy != null) ZOLTY else ZIELONY
    private val spis = a.pion()
    override val widok: View

    init {
        val g = nowy?.let { a.gatunki.zLaciny(it.lacina) }
        val gora = a.pion(a.poziom(a.guzik("Wróć", Color.WHITE, 16f, 22) { a.lista() }.also { it.layoutParams = lp(-2, a.dp(44)) })).apply { setBackgroundColor(kolorGory); setPadding(a.dp(20), a.dp(12), a.dp(20), a.dp(22)) }
        if (g != null) {
            val z = android.widget.ImageView(a).apply { contentDescription = g.nazwa; clipToOutline = true; outlineProvider = zaokraglenie(a.dp(22)) }
            gora.addView(z, lp(-1, a.dp(230), a.dp(16))); a.zdjecia.pokaz(z, g, false)
        }
        gora.addView(a.naglowek(if (nowy == null) "Moje ptaki" else "${nowy.nazwa}: ${if (g?.zenski == true) "znaleziona" else "znaleziony"}!", 38f), lp(-1, -2, a.dp(20)))
        gora.addView(a.tekst(when { nowy == null -> "Ptaki, które udało Ci się zobaczyć."; nowy.szer != null -> "Zapisany z dzisiejszą datą i miejscem."; else -> "Zapisany z dzisiejszą datą." }.let { if (g?.zenski == true) it.replace("Zapisany", "Zapisana") else it }, 18f), lp(-1, -2, a.dp(6)))
        spis.setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(16))
        widok = a.pion().apply {
            setBackgroundColor(Color.WHITE)
            addView(ScrollView(a).apply { addView(a.pion(gora, spis)) }, lp(-1, 0, waga = 1f))
            addView(a.guzik("Słuchaj dalej") { a.lista() }, lp(-1, a.dp(64)).apply { setMargins(a.dp(20), a.dp(8), a.dp(20), a.dp(20)) })
        }
        wypelnij()
    }

    private fun wypelnij() {
        spis.removeAllViews()
        val l = a.pamiec.znalezione()
        val c = celnosc(l)
        if (c.isNotEmpty()) spis.addView(a.pion(a.naglowek("Jak trafia kółko", 22f)).apply {
            background = a.tlo(JASNY, 18); setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(16))
            for (w in c) addView(a.tekst(w, 17f), lp(-1, -2, a.dp(6)))
            addView(a.tekst("Pięść wyciągniętej ręki to ok. 10°.", 15f, kolor = SZARY), lp(-1, -2, a.dp(8)))
        }, lp(-1, -2, a.dp(12)).apply { bottomMargin = a.dp(8) })
        if (l.isEmpty()) spis.addView(a.tekst("Jeszcze nic tu nie ma. Gdy zobaczysz ptaka, naciśnij „Widzę go!”.", 17f), lp(-1, -2, a.dp(14)))
        for (z in l) {
            val g = a.gatunki.zLaciny(z.lacina)
            val o = android.widget.ImageView(a).apply { clipToOutline = true; outlineProvider = zaokraglenie(a.dp(14)) }
            a.zdjecia.pokaz(o, g, true)
            val d = Instant.ofEpochMilli(z.czas).atZone(ZoneId.systemDefault())
            val opis = a.pion(a.tekst(z.nazwa, 18f, true), a.tekst("${data(d.toLocalDate())}, ${d.hour}:${"%02d".format(d.minute)}", 15f, kolor = SZARY))
            if (z.pomylka != null) opis.addView(a.tekst("${if (z.wskazowka == Wskazowka.KOLKO) "Kółko" else "Pasek"}: ${slownie(z.pomylka)} od ptaka", 15f, kolor = SZARY))
            val w = a.poziom().apply { minimumHeight = a.dp(80); isClickable = true; background = a.klikalne(Color.WHITE, 12); setOnClickListener { menu(z) } }
            w.addView(o, lp(a.dp(72), a.dp(60))); w.addView(opis, lp(0, -2, waga = 1f, lewo = a.dp(14)))
            spis.addView(w); spis.addView(View(a).apply { setBackgroundColor(LINIA) }, lp(-1, a.dp(1)))
        }
    }

    private fun menu(z: Znaleziony) {
        val co = ArrayList<Pair<String, () -> Unit>>()
        if (z.szer != null && z.dlug != null) co += "Pokaż na mapie" to {
            val p = String.format(java.util.Locale.US, "%.5f,%.5f", z.szer, z.dlug)
            runCatching { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$p?q=$p(${Uri.encode(z.nazwa)})"))) }.onFailure { Toast.makeText(a, "Nie masz aplikacji z mapą", Toast.LENGTH_SHORT).show() }
            Unit
        }
        co += "Usuń z listy" to { a.pamiec.usun(z); wypelnij() }
        AlertDialog.Builder(a).setTitle(z.nazwa).setItems(co.map { it.first }.toTypedArray()) { _, i -> co[i].second() }.setNegativeButton("Anuluj", null).show()
    }
}

fun zaokraglenie(r: Int) = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, r.toFloat()) }

class EkranUstawienia(private val a: MainActivity) : Ekran {
    override val kolorGory = Color.WHITE
    private val pole = EditText(a).apply {
        setText(a.pamiec.klucz); textSize = 18f; setTextColor(CIEMNY); typeface = Czcionki.tekst(a, false); isSingleLine = true
        setPadding(a.dp(14), 0, a.dp(14), 0); contentDescription = "Klucz eBird"; isSaveFromParentEnabled = false
        background = a.tlo(Color.WHITE, 14).apply { setStroke(a.dp(2), CIEMNY) }
    }
    private var widac = false
    private val wynik = a.pion().apply { visibility = View.GONE; setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(16)) }
    private val wersja = a.tekst("", 17f).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
    private val pobierz = a.guzik("Pobierz nową wersję", CIEMNY, 17f) { a.otworzStrone() }
    override val widok: View

    init {
        val oko = a.guzik("Pokaż", JASNY, 16f, 14) {}
        fun ustaw() {
            pole.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or if (widac) InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD else InputType.TYPE_TEXT_VARIATION_PASSWORD
            pole.typeface = Czcionki.tekst(a, false); pole.setSelection(pole.text.length); oko.text = if (widac) "Ukryj" else "Pokaż"
        }
        oko.setOnClickListener { widac = !widac; ustaw() }; ustaw()
        val k = a.pion().apply { setPadding(a.dp(20), a.dp(12), a.dp(20), a.dp(32)) }
        k.addView(a.guzik("Wróć", JASNY, 16f, 22) { a.lista() }, lp(-2, a.dp(44)))
        k.addView(a.naglowek("Klucz eBird", 36f), lp(-1, -2, a.dp(22)))
        k.addView(a.tekst("Z kluczem widzisz, jakie ptaki ludzie zapisali ostatnio w okolicy. Bez klucza zobaczysz ptaki typowe dla tej pory roku.", 17f), lp(-1, -2, a.dp(10)))
        val w = a.poziom(); w.addView(pole, lp(0, a.dp(56), waga = 1f)); w.addView(oko, lp(a.dp(92), a.dp(56), lewo = a.dp(8)))
        k.addView(w, lp(-1, -2, a.dp(18)))
        k.addView(a.guzik("Sprawdź klucz") { sprawdz() }, lp(-1, a.dp(64), a.dp(14)))
        k.addView(wynik, lp(-1, -2, a.dp(14)))
        k.addView(a.tekst("Klucz zostaje tylko w tym telefonie.", 15f, kolor = SZARY), lp(-1, -2, a.dp(12)))
        k.addView(a.naglowek("Twój krok", 26f), lp(-1, -2, a.dp(34)))
        k.addView(a.tekst("Od niego zależy odległość, którą podaje „Jak daleko?”. Przejdź 10 zwykłych kroków i zmierz je raz miarką.", 17f), lp(-1, -2, a.dp(8)))
        val kroki = a.tekst("", 18f, true).apply { gravity = Gravity.CENTER; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        fun zmien(o: Double) { a.pamiec.dziesiecKrokow += o; kroki.text = "10 kroków to %.1f m".format(java.util.Locale("pl"), a.pamiec.dziesiecKrokow) }
        val mniej = a.guzik("−", JASNY, 26f) { zmien(-.1) }.apply { contentDescription = "Krótsze kroki" }; val wiecej = a.guzik("+", JASNY, 26f) { zmien(.1) }.apply { contentDescription = "Dłuższe kroki" }
        zmien(0.0)
        k.addView(a.poziom().apply { addView(mniej, lp(a.dp(64), a.dp(56))); addView(kroki, lp(0, -2, waga = 1f)); addView(wiecej, lp(a.dp(64), a.dp(56))) }, lp(-1, -2, a.dp(12)))
        k.addView(a.naglowek("Telefon", 26f), lp(-1, -2, a.dp(34)))
        val stan = when {
            a.sluch.jedenMikrofon -> "Ten telefon daje tylko jeden mikrofon. Rozpozna ptaka, ale nie pokaże kierunku."
            a.pamiec.mikrofony != null -> "Mikrofony są sprawdzone."
            a.sluch.wejscie?.kierunek != null -> "Telefon ma dwa mikrofony i wiadomo, gdzie są. Sprawdzenie nie jest konieczne."
            else -> "Mikrofonów jeszcze nie sprawdzono."
        }
        k.addView(a.tekst(stan, 17f), lp(-1, -2, a.dp(8)))
        k.addView(a.guzik("Sprawdź mikrofony", JASNY, 17f) { a.sprawdzMikrofony() }, lp(-1, a.dp(56), a.dp(12)))
        k.addView(a.guzik("Skopiuj raport z ostatniego szukania", JASNY, 17f) { a.kopiuj("Raport", a.pamiec.raport.ifEmpty { "Jeszcze nic nie szukano. Słuch: ${a.sluch.opis}" } + "\nZNALEZIONE PTAKI" + spisPomylek(a.pamiec.znalezione())) }, lp(-1, a.dp(56), a.dp(10)))
        k.addView(a.tekst("Raport ma model telefonu, liczby z szukania i pomyłki przy znalezionych ptakach. Nie ma w nim nagrań ani Twojego położenia.", 15f, kolor = SZARY), lp(-1, -2, a.dp(8)))
        k.addView(a.naglowek("O aplikacji", 26f), lp(-1, -2, a.dp(34)))
        k.addView(wersja, lp(-1, -2, a.dp(8)))
        k.addView(pobierz, lp(-1, a.dp(56), a.dp(12)))
        k.addView(a.guzik("Zdjęcia i źródła", JASNY, 17f) { a.pokaz(EkranZrodla(a), a::ustawienia) }, lp(-1, a.dp(56), a.dp(12)))
        widok = ScrollView(a).apply { setBackgroundColor(Color.WHITE); addView(k) }
        a.wydanie.sprawdz(naSile = true)
    }

    override fun odswiez() {
        a.wydanie.opis.let { if (wersja.text != it) wersja.text = it }
        (if (a.wydanie.jestNowsze) View.VISIBLE else View.GONE).let { if (pobierz.visibility != it) pobierz.visibility = it }
    }

    private fun powiedz(kolor: Int, t: String, o: String, guzik: Pair<String, () -> Unit>? = null) {
        wynik.removeAllViews(); wynik.background = a.tlo(kolor, 18); wynik.visibility = View.VISIBLE
        wynik.addView(a.naglowek(t, 24f)); if (o.isNotEmpty()) wynik.addView(a.tekst(o, 16f), lp(-1, -2, a.dp(6)))
        if (guzik != null) wynik.addView(a.guzik(guzik.first, Color.WHITE, 16f) { guzik.second() }, lp(-1, a.dp(50), a.dp(12)))
    }

    private fun sprawdz() {
        a.ukryjKlawiature()
        val klucz = pole.text.toString().trim(); a.pamiec.klucz = klucz
        if (klucz.isEmpty()) { powiedz(JASNY, "Pole jest puste", "Wklej klucz i naciśnij jeszcze raz."); a.odswiezOkolice(true); return }
        powiedz(JASNY, "Sprawdzam…", "")
        a.wTle.execute {
            val r = runCatching { a.okolica.ebird(klucz).size }
            a.runOnUiThread {
                val n = r.getOrNull()
                when {
                    n == null -> powiedz(POMARANCZ, "Nie udało się", r.exceptionOrNull()?.message ?: "Spróbuj jeszcze raz.")
                    a.pamiec.miejsce == null -> powiedz(ZIELONY, "Klucz działa", "Żeby zobaczyć ptaki z okolicy, aplikacja musi wiedzieć, gdzie jesteś.", "Użyj mojego położenia" to a::zapytajOMiejsce)
                    else -> { powiedz(ZIELONY, "Klucz działa", "Gatunki widziane ostatnio w okolicy: $n."); a.odswiezOkolice(true) }
                }
            }
        }
    }

    override fun koniec() { a.pamiec.klucz = pole.text.toString() }
}

class EkranZrodla(a: MainActivity) : Ekran {
    override val kolorGory = Color.WHITE
    override val widok: View

    init {
        val k = a.pion().apply { setPadding(a.dp(20), a.dp(12), a.dp(20), a.dp(32)) }
        k.addView(a.guzik("Wróć", JASNY, 16f, 22) { a.ustawienia() }, lp(-2, a.dp(44)))
        k.addView(a.naglowek("Zdjęcia i źródła", 32f), lp(-1, -2, a.dp(20)))
        k.addView(a.tekst("Rozpoznawanie ptaków: modele i nazwy gatunków BirdNET (Cornell Lab of Ornithology i Politechnika w Chemnitz), licencja Apache 2.0. Obserwacje: eBird, Cornell Lab of Ornithology. Kroje pisma Gabarito i Figtree: licencja SIL OFL 1.1. Aplikacja jest niezależna i niezwiązana z BirdNET ani eBird.", 16f), lp(-1, -2, a.dp(12)))
        k.addView(a.tekst("Zdjęcia pochodzą z Wikimedia Commons i są zmniejszone. Dotknij wiersza, żeby zobaczyć oryginał.", 16f), lp(-1, -2, a.dp(12)))
        for ((l, z) in a.zdjecia.karty) if (z.autor.isNotEmpty()) k.addView(a.tekst("${a.gatunki.zLaciny(l)?.nazwa ?: l}: ${z.autor}, ${z.licencja}", 15f).apply {
            setPadding(0, a.dp(12), 0, a.dp(12))
            setOnClickListener { runCatching { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(z.strona))) } }
        })
        widok = ScrollView(a).apply { setBackgroundColor(Color.WHITE); addView(k) }
    }
}
