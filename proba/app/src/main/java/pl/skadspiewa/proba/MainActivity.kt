package pl.skadspiewa.proba

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

private val CIEMNY = Color.rgb(22, 36, 29)
private val ZOLTY = Color.rgb(255, 217, 59)
private val ZIELONY = Color.rgb(207, 230, 184)

class MainActivity : Activity(), SensorEventListener {
    private lateinit var korzen: FrameLayout
    private lateinit var obrot: FrameLayout
    private lateinit var karta: LinearLayout
    private lateinit var tytul: TextView
    private lateinit var opis: TextView
    private lateinit var pasek: ProgressBar
    private lateinit var czujniki: SensorManager
    private var czujnik: Sensor? = null
    private var kamera: Kamera? = null
    private var nakladka: Nakladka? = null
    @Volatile private var proba: Proba? = null
    @Volatile private var mikrofon: Mikrofon? = null
    private var kat = 0
    /** Udawany telefon i ptak: tylko do sprawdzania ekranów na emulatorze. */
    private val udawany by lazy { intent.getBooleanExtra("udawany", false) }
    private val wejscia = ArrayList<Pair<String, Int>>()

    // Ostatnie ustawienia telefonu z czasem, żeby dobrać właściwe do chwili nagrania.
    private val pozy = ArrayDeque<Pair<Long, Poza>>()
    private fun poza(): Poza? = synchronized(pozy) { pozy.lastOrNull()?.second }
    private fun poza(t: Long): Poza? = synchronized(pozy) { pozy.lastOrNull { it.first <= t }?.second ?: pozy.firstOrNull()?.second }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        czujniki = getSystemService(SensorManager::class.java)!!
        czujnik = czujniki.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: czujniki.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        korzen = FrameLayout(this).apply { setBackgroundColor(ZIELONY) }
        setContentView(korzen)
        poczatek()
    }

    // ---------- Ekrany

    private fun poczatek() {
        ekranTekstowy(
            "Czy Twój telefon słyszy, skąd śpiewa ptak?",
            listOf(
                "1.  Włącz śpiew zięby z YouTube'a na drugiej komórce, laptopie albo głośniku. Daj głośno.",
                "2.  Stań około metra od tego, co gra. Zdejmij etui, jeśli zasłania brzegi telefonu.",
                "3.  Naciśnij Zaczynam i rób to, co telefon napisze. Trwa to parę minut.",
                "Telefon zapyta o zgodę na mikrofon i kamerę. Dźwięk i obraz nie są nigdzie zapisywane ani wysyłane.",
            ),
            "Zaczynam" to ::zacznij,
        )
    }

    private fun zacznij() {
        if (!udawany && czujnik == null) {
            ekranTekstowy("Ten telefon nie ma czujnika obrotu", listOf("Bez niego próba się nie uda. Napisz mi, jaki to model."), "Wróć" to ::poczatek)
            return
        }
        val brak = listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA).filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (brak.isEmpty() || udawany) ruszaj() else requestPermissions(brak.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(kod: Int, nazwy: Array<out String>, wyniki: IntArray) {
        if (wyniki.isEmpty()) return
        if (wyniki.all { it == PackageManager.PERMISSION_GRANTED }) return ruszaj()
        ekranTekstowy(
            "Potrzebna jest zgoda", listOf("Próba działa tylko z mikrofonem i kamerą. Wejdź w ustawienia, potem Uprawnienia, i zezwól na oba."),
            "Otwórz ustawienia" to { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) },
            "Wróć" to ::poczatek,
        )
    }

    private fun ruszaj() {
        wejscia.clear()
        val surowe = getSystemService(AudioManager::class.java)!!.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        // Wejście „bez obróbki” jest najlepsze, ale tylko gdy telefon naprawdę je ma.
        wejscia += if (udawany) listOf("udawane, jeden" to 0, "udawane, dwa" to 1) else if (surowe) Mikrofon.WEJSCIA else Mikrofon.WEJSCIA.drop(1) + Mikrofon.WEJSCIA[0]
        val p = Proba(wejscia.map { Wejscie(it.first) }) { i -> runOnUiThread { if (proba != null) sluchaj(i) } }
        proba = p
        korzen.removeAllViews()
        korzen.setPadding(0, 0, 0, 0)
        korzen.setBackgroundColor(Color.BLACK)
        val obraz = TextureView(this)
        korzen.addView(obraz)
        kamera = if (udawany) null else Kamera(this, obraz)
        nakladka = Nakladka(this, p, { poza() }, { kamera?.ogniskowa ?: 0f }) { w, naBoku -> p.wskaz(w, naBoku) }
        korzen.addView(nakladka)

        obrot = FrameLayout(this)
        karta = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = tlo(Color.WHITE, 22); setPadding(dp(20), dp(16), dp(20), dp(16)) }
        tytul = tekst("", 26f, true); opis = tekst("", 17f, false).apply { setPadding(0, dp(6), 0, 0) }
        pasek = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(CIEMNY)
        }
        karta.addView(tytul); karta.addView(opis)
        karta.addView(pasek, LinearLayout.LayoutParams(-1, dp(14)).apply { topMargin = dp(10) })
        obrot.addView(karta)
        korzen.addView(obrot)
        kat = 0; korzen.post { ulozKarte() }
        kamera?.start()
        sluchaj(0)
        odswiez(p)
    }

    /** Karta zostaje czytelna także wtedy, gdy telefon leży na boku. */
    private fun ulozKarte() {
        val w = korzen.width; val h = korzen.height
        obrot.layoutParams = FrameLayout.LayoutParams(if (kat == 0) w else h, if (kat == 0) h else w, Gravity.CENTER)
        obrot.rotation = kat.toFloat()
        val m = dp(16)
        karta.layoutParams = if (kat == 0) FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(m, dp(44), m, m) }
        else FrameLayout.LayoutParams(dp(290), -2, Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(44), m, m, m) }
    }

    private fun odswiez(p: Proba) {
        if (proba !== p) return
        if (p.faza == Faza.WYNIK) return wynik(p)
        val teraz = if (udawany) symCzas else SystemClock.elapsedRealtimeNanos()
        val (t, o) = synchronized(p) {
            val cisza = p.cichoOd > 0 && teraz - p.cichoOd > 7_000_000_000L
            when {
                cisza && p.faza != Faza.CELUJ -> "Nie słyszę ptaka" to "Podgłośnij śpiew i podejdź trochę bliżej."
                p.faza == Faza.SZUKAM -> "Sprawdzam mikrofony" to "Trzymaj telefon jak do zdjęcia, około metra od tego, co gra. Ptak ma śpiewać."
                p.faza == Faza.CELUJ && !p.nastrojony -> "Dotknij na obrazie tego, co gra" to "Ustaw to na środku. Potem stój już w tym samym miejscu."
                p.faza == Faza.CELUJ && !p.bokiem -> "Dotknij jeszcze raz" to "Tego, co gra. Telefon mógł się trochę przesunąć. Trzymaj go pionowo."
                p.faza == Faza.CELUJ && poza()?.naBoku != true -> "Teraz obróć telefon na bok" to "Tak jak do szerokiego zdjęcia."
                p.faza == Faza.CELUJ -> "Dotknij jeszcze raz" to "Tego, co gra. Nie zasłaniaj brzegów palcami."
                p.faza == Faza.POCHYLAJ -> "Pochylaj telefon" to "Powoli, w górę i w dół, żeby kółko jeździło po całym ekranie. Nie zasłaniaj brzegów telefonu."
                !p.bokiem -> "Patrz na żółty pasek" to "Powoli ruszaj telefonem w górę i w dół. Gruby pasek powinien zostać na tym, co gra."
                else -> "Patrz na żółty pasek" to "Powoli ruszaj telefonem w lewo i w prawo. Nie zasłaniaj brzegów."
            }
        }
        if (tytul.text != t) tytul.text = t
        if (opis.text != o) opis.text = o
        pasek.visibility = if (p.faza == Faza.CELUJ) View.GONE else View.VISIBLE
        pasek.progress = (p.postep * 1000).toInt()
        poza()?.gora?.let { g ->
            val n = when { g[0] > .75 -> 90; g[0] < -.75 -> -90; g[1] > .75 -> 0; else -> kat }
            if (n != kat) { kat = n; ulozKarte() }
        }
        nakladka?.invalidate()
        korzen.postOnAnimation { odswiez(p) }
    }

    private fun wynik(p: Proba) {
        val raport = "PRÓBA MIKROFONÓW ${packageManager.getPackageInfo(packageName, 0).versionName}\n" +
            "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}${if (udawany) ", UDAWANY" else ""}\n" +
            p.raport() + "Mikrofony: ${opisy.joinToString(" / ")}\nKamera: ${kamera?.opis}"
        zakoncz()
        android.util.Log.i("proba", raport)
        val obok = { b: Boolean -> p.bladWspolny(b)?.let { "${Math.round(Math.abs(it))}°" } ?: "brak" }
        val paski = "Gruby pasek minął cel o: pionowo ${obok(false)}, na boku ${obok(true)}. Do ${DOBRZE.toInt()}° to dobry wynik."
        val (t, o) = when (p.werdykt) {
            Proba.Werdykt.DZIALA -> "Działa! Telefon słyszy kierunek" to "$paski Telefon nadaje się do szukania ptaków."
            Proba.Werdykt.CZESCIOWO -> "Działa, ale tylko w jednym ustawieniu" to "$paski Zobaczę po wyniku, czy da się to naprawić."
            Proba.Werdykt.SLABO -> "Pasek za często chybia" to "$paski Może przeszkadzać echo. Spróbuj jeszcze raz bliżej, z dala od ścian."
            Proba.Werdykt.JEDEN -> "Ten telefon daje tylko jeden mikrofon" to "Kierunku z samego telefonu nie będzie. Zostają kilka telefonów albo przystawka."
            Proba.Werdykt.NIEZGODNE -> "Kierunku nie udało się ustalić" to "Dźwięk nie zmieniał się razem z ruchem telefonu. Spróbuj jeszcze raz bliżej i głośniej."
        }
        ekranTekstowy(t, listOf(o, "Skopiuj wynik i wklej go do naszej rozmowy. Jest w nim model telefonu i liczby z próby, nic więcej."),
            "Skopiuj wynik" to {
                getSystemService(ClipboardManager::class.java)!!.setPrimaryClip(ClipData.newPlainText("Próba mikrofonów", raport))
                Toast.makeText(this, "Skopiowane", Toast.LENGTH_SHORT).show()
            },
            "Jeszcze raz" to ::poczatek)
    }

    private fun ekranTekstowy(t: String, akapity: List<String>, vararg guziki: Pair<String, () -> Unit>) {
        korzen.removeAllViews()
        korzen.setBackgroundColor(ZIELONY)
        val k = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(56), dp(24), dp(40)) }
        k.addView(tekst(t, 34f, true))
        for (a in akapity) k.addView(tekst(a, 19f, false).apply { setPadding(0, dp(16), 0, 0) })
        guziki.forEachIndexed { i, (n, co) ->
            k.addView(Button(this).apply {
                text = n; isAllCaps = false; textSize = 21f; typeface = Typeface.DEFAULT_BOLD; stateListAnimator = null
                setTextColor(if (i == 0) Color.WHITE else CIEMNY); background = tlo(if (i == 0) CIEMNY else Color.WHITE, 20)
                setOnClickListener { co() }
            }, LinearLayout.LayoutParams(-1, dp(if (i == 0) 72 else 58)).apply { topMargin = dp(if (i == 0) 28 else 12) })
        }
        korzen.addView(ScrollView(this).apply { addView(k) })
    }

    private fun tekst(t: String, rozmiar: Float, gruby: Boolean) = TextView(this).apply {
        text = t; textSize = rozmiar; setTextColor(CIEMNY); if (gruby) typeface = Typeface.DEFAULT_BOLD
    }
    private fun tlo(kolor: Int, promien: Int) = GradientDrawable().apply { setColor(kolor); cornerRadius = dp(promien).toFloat() }
    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    // ---------- Dźwięk i ustawienie telefonu

    private val opisy = LinkedHashSet<String>()
    @Volatile private var symCzas = 0L

    private fun sluchaj(i: Int) {
        val p = proba ?: return
        if (udawany) { if (i == 0 && p.faza == Faza.SZUKAM) udawaj(p); return }
        val stary = mikrofon
        stary?.zakoncz()
        val (nazwa, zrodlo) = wejscia[i]
        lateinit var m: Mikrofon
        m = Mikrofon(zrodlo, { l, r, t ->
            if (mikrofon === m) { if (m.opis.isNotEmpty()) opisy += "$nazwa: ${m.opis}"; p.ramka(l, r, poza(t), t) }
        }, { powod -> if (mikrofon === m) p.wejscieNieDziala(i, powod) }, { w -> if (mikrofon === m) p.mikrofony(i, w) })
        mikrofon = m
        // Dwa nagrywania naraz mogłyby się pogryźć, więc nowe czeka, aż stare się skończy.
        Thread { stary?.join(1500); m.start() }.start()
    }

    private fun udawaj(p: Proba) = Thread {
        p.mikrofony(1, doubleArrayOf(0.0, .145, 0.0))
        val s = Symulacja(); val l = FloatArray(OKNO); val r = FloatArray(OKNO); var t = 0.0; var czekam = 0
        while (proba === p && p.faza != Faza.WYNIK) {
            val z = s.poza(p.faza, p.bokiem, t)
            synchronized(pozy) { pozy.clear(); pozy.add(0L to z) }
            s.ramka(t, z, p.wejscie == 0, l, r)
            symCzas = (t * 1e9).toLong()
            p.ramka(l, r, z, symCzas)
            if (p.faza == Faza.CELUJ) { if (++czekam > 60) { czekam = 0; p.wskaz(doubleArrayOf(0.0, 1.0, 0.0), z.naBoku) } }
            t += KROK / FS.toDouble()
            Thread.sleep(25)
        }
    }.start()

    private fun zakoncz() {
        proba = null
        mikrofon?.zakoncz(); mikrofon = null
        kamera?.stop(); kamera = null; nakladka = null
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (udawany) return
        val r = FloatArray(9)
        SensorManager.getRotationMatrixFromVector(r, e.values)
        synchronized(pozy) { pozy.addLast(e.timestamp to Poza(r)); while (pozy.size > 200) pozy.removeFirst() }
    }

    override fun onAccuracyChanged(s: Sensor?, d: Int) {}

    override fun onResume() {
        super.onResume()
        czujnik?.let { czujniki.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    override fun onPause() {
        super.onPause()
        czujniki.unregisterListener(this)
        // Po wyjściu z aplikacji nic nie nagrywa; po powrocie próba zaczyna się od nowa.
        if (proba != null) { zakoncz(); poczatek() }
    }
}
