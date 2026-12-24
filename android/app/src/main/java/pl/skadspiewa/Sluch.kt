package pl.skadspiewa

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.atan2

/** Jak telefon jest ustawiony, z krótką historią, żeby dobrać ustawienie do chwili nagrania. */
class Ustawienie(c: Context) : SensorEventListener {
    private val m = c.getSystemService(SensorManager::class.java)!!
    private val czujnik = m.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: m.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val pozy = ArrayDeque<Pair<Long, Poza>>()
    val jest get() = czujnik != null
    /** Udawane ustawienie, tylko do sprawdzania na emulatorze. */
    @Volatile var udawane: Poza? = null

    fun start() { czujnik?.let { m.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) } }
    fun stop() = m.unregisterListener(this)
    fun teraz(): Poza? = udawane ?: synchronized(pozy) { pozy.lastOrNull()?.second }
    fun wChwili(t: Long): Poza? = udawane ?: synchronized(pozy) { pozy.lastOrNull { it.first <= t }?.second ?: pozy.firstOrNull()?.second }
    override fun onSensorChanged(e: SensorEvent) {
        val r = FloatArray(9); SensorManager.getRotationMatrixFromVector(r, e.values)
        synchronized(pozy) { pozy.addLast(e.timestamp to Poza(r)); while (pozy.size > 200) pozy.removeFirst() }
    }
    override fun onAccuracyChanged(s: Sensor?, d: Int) {}
}

/** Mikrofon i rozpoznawanie: wybiera wejście z dwoma prawdziwymi mikrofonami i karmi [silnik]. */
class Sluch(private val c: Context, private val pamiec: Pamiec, val gatunki: Gatunki, val ustawienie: Ustawienie, private val udawanyPlik: File?, private val udawanyPrzelot: Boolean = false) {
    enum class Stan { WCZYTUJE, SLUCHA, CISZA, BLAD }
    @Volatile var stan = Stan.WCZYTUJE; private set
    @Volatile var silnik: Silnik? = null; private set
    @Volatile var prawdopodobne: FloatArray? = null; private set
    /** Głośność ostatniej chwili, od 0 do 1, do rysowania. */
    @Volatile var poziom = 0f; private set
    /** Wejście, z którego można liczyć kierunek; puste, gdy telefon daje jeden mikrofon lub nie wiadomo, gdzie są. */
    @Volatile var wejscie: Wejscie? = null; private set
    @Volatile var jedenMikrofon = false; private set
    @Volatile var opis = ""; private set

    private var mikrofon: Mikrofon? = null
    private var praca: Thread? = null
    @Volatile private var dziala = false
    /** Numer uruchomienia: po szybkim wyjściu i powrocie stary wątek musi się skończyć, nawet gdy wczytywał model. */
    @Volatile private var bieg = 0
    @Volatile private var model: Model? = null
    private val zamek = Any()

    val zrodla: List<Pair<String, Int>> by lazy {
        val surowe = c.getSystemService(AudioManager::class.java)!!.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        // Wejście „bez obróbki” jest najlepsze, ale tylko gdy telefon naprawdę je ma.
        if (surowe) Mikrofon.WEJSCIA else Mikrofon.WEJSCIA.drop(1) + Mikrofon.WEJSCIA[0]
    }

    private fun zasob(n: String): ByteBuffer = c.assets.openFd(n).use { d -> FileInputStream(d.fileDescriptor).use { it.channel.map(FileChannel.MapMode.READ_ONLY, d.startOffset, d.length) } }

    fun start(okolica: Okolica) {
        if (dziala) return
        dziala = true; kandydat = 0; jedenMikrofon = false; bezDzwieku = 0
        if (udawanyPlik == null) otworz() else udawaj()
        val moj = ++bieg
        praca = Thread({
            try {
                val m = synchronized(zamek) { model ?: ModelOnnx(zasob("glos.onnx"), zasob("miejsce.onnx")).also { model = it } }
                val (x, y) = okolica.miejsce
                prawdopodobne = m.miejsce(x, y, okolica.tydzien)
                if (bieg != moj) return@Thread
                val s = silnik ?: Silnik(m, gatunki).also { silnik = it }
                s.miejsceIPora = prawdopodobne
                if (stan == Stan.WCZYTUJE) stan = Stan.SLUCHA
                while (bieg == moj) if (!s.krok()) Thread.sleep(40)
            } catch (e: Throwable) { if (bieg == moj) { stan = Stan.BLAD; opis = "rozpoznawanie: $e" } }
        }, "rozpoznawanie").apply { priority = Thread.NORM_PRIORITY - 1; start() }
    }

    /** Po zmianie położenia lista prawdopodobnych ptaków liczy się od nowa. Woła z osobnego wątku. */
    fun noweMiejsce(okolica: Okolica) {
        val m = model ?: return
        prawdopodobne = okolica.miejsce.let { m.miejsce(it.first, it.second, okolica.tydzien) }
        silnik?.miejsceIPora = prawdopodobne
    }

    fun stop() {
        dziala = false; bieg++
        mikrofon?.zakoncz(); mikrofon?.join(700); mikrofon = null
        praca?.join(1500); praca = null
        stan = Stan.WCZYTUJE
    }

    // ---------- Wybór wejścia
    private var kandydat = 0
    private var ramek = 0
    private var bezDzwieku = 0
    private val suma = DoubleArray(3)

    private fun otworz() {
        val zapis = pamiec.mikrofony
        // Najpierw wejście, które przeszło sprawdzenie w ustawieniach.
        val kolejnosc = zrodla.sortedBy { if (zapis != null && it.second == zapis[0].toInt()) 0 else 1 }
        val (nazwa, zr) = kolejnosc.getOrElse(kandydat) { kolejnosc[0] }
        ramek = 0; suma.fill(0.0); wejscie = null
        val w = Wejscie(nazwa)
        if (zapis != null && zr == zapis[0].toInt()) { w.kierunek = Kierunek(zapis[1], zapis[2]); w.znak = zapis[3] }
        lateinit var m: Mikrofon
        m = Mikrofon(zr, { l, r, t -> if (mikrofon === m) ramka(w, l, r, t) }, { powod -> if (mikrofon === m) { opis = "$nazwa: $powod"; nastepne() } }, { v ->
            if (v != null && mikrofon === m) {
                w.ustaw(v)
                val znany = w.znanyRozstaw
                if (znany != null) w.kierunek = Kierunek(znany, w.kierunek?.przes ?: 0.0)
            }
        })
        mikrofon = m; m.start()
    }

    private fun nastepne() {
        mikrofon?.zakoncz()
        if (++kandydat < zrodla.size) return otworz()
        if (!jedenMikrofon) { jedenMikrofon = true; otworz() } else { mikrofon = null; stan = Stan.BLAD }
    }

    private fun ramka(w: Wejscie, l: FloatArray, r: FloatArray, t: Long) {
        var g = 0.0
        for (i in OKNO - KROK until OKNO) { suma[0] += (l[i] * l[i]).toDouble(); suma[1] += (r[i] * r[i]).toDouble(); suma[2] += (l[i] * r[i]).toDouble(); g += (l[i] * l[i] + r[i] * r[i]).toDouble() }
        // Same zera oznaczają zwykle mikrofon wyłączony w ustawieniach telefonu albo zajęty przez rozmowę.
        if (g == 0.0) { if (++bezDzwieku > 60) stan = Stan.CISZA } else { bezDzwieku = 0; if (stan == Stan.CISZA) stan = Stan.SLUCHA }
        poziom = ((10 * Math.log10(g / KROK + 1e-12) + 85) / 55).toFloat().coerceIn(0f, 1f)
        if (g > 0 && ++ramek == 25 && !jedenMikrofon) {
            val rozne = 1 - suma[2] * suma[2] / (suma[0] * suma[1] + 1e-30)
            val opisWejscia = "${w.nazwa}: %.5f, L/P %.1f dB".format(java.util.Locale.US, rozne, 10 * Math.log10((suma[0] + 1e-30) / (suma[1] + 1e-30)))
            opis = opisWejscia + "; " + (mikrofon?.opis ?: "")
            if (rozne < 1e-4 || suma[0] < 1e-6 * suma[1] || suma[1] < 1e-6 * suma[0]) return nastepne()
            wejscie = w
        }
        silnik?.ramka(l, r, ustawienie.wChwili(t), t)
    }

    /** Nagranie z pliku i udawany telefon, żeby sprawdzić całą aplikację na emulatorze. */
    private fun udawaj() = Thread {
        val b = ByteBuffer.wrap(udawanyPlik!!.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer(); val x = FloatArray(b.remaining()).also { b.get(it) }
        val s = Symulacja(rozstaw = .143, przes = 0.0, reka = 0.0, nagranie = x); val l = FloatArray(OKNO); val r = FloatArray(OKNO); var t = 0.0
        wejscie = Wejscie("udawane").apply { ustaw(doubleArrayOf(0.0, .143, 0.0)); kierunek = Kierunek(.143, 0.0) }
        val moj = bieg + 1 // numer nadany zaraz po starcie
        var bok = false; var cel: Silnik.Cel? = null; var kolkoOd = 0.0; var ciszaDo = 0.0; var idzieOd = 0.0; var wynikOd = 0.0; var ptak = doubleArrayOf(0.0, 1.0, 0.0); var przodem = 0.0
        while (dziala && bieg <= moj) {
            // Udawany użytkownik zaczyna pionowo i obraca telefon, gdy aplikacja o to prosi.
            val c = silnik?.cel; if (c !== cel) { cel = c; bok = false }
            val st = c?.szukanie?.stan
            when (st?.etap) { Etap.OBROC_NA_BOK -> bok = true; Etap.OBROC_PIONOWO -> bok = false; else -> {} }
            // Ptak siedzi 14 m dalej, na wysokości oczu. Po przejściu w bok widać go w innym kierunku.
            st?.przejscie?.let { ptak = norm(doubleArrayOf(-it.strona * it.metry, 14.0, 0.0)); przodem = atan2(ptak[0], ptak[1]) }
            // Zdjęcia ekranów potrzebują prawdziwych sekund, bo udawany czas płynie na emulatorze wolniej.
            val zegar = System.nanoTime() / 1e9
            // Ekrany przejścia i odległości widać raz pionowo, raz na boku.
            if (c?.idzie == true) { if (idzieOd == 0.0) idzieOd = zegar; bok = zegar > idzieOd + 10 }
            if (st?.odleglosc != null) { if (wynikOd == 0.0) wynikOd = zegar; bok = zegar < wynikOd + 10 }
            if (udawanyPrzelot) {
                if (st?.etap == Etap.JEST && kolkoOd == 0.0) kolkoOd = t
                // Kilkanaście sekund po kółku, w przerwie między śpiewami, ptak przelatuje w prawo. Śpiewa raz i milknie na chwilę, żeby było widać strzałkę.
                val cicho = silnik?.let { it.teraz - it.slychac > 400_000_000L } == true
                if (kolkoOd > 0 && t > kolkoOd + (if (cicho) 15 else 30)) ptak = PRZELOT
                if (st?.etap == Etap.PRZENIOSL && ciszaDo == 0.0) ciszaDo = zegar + 15
                if (ciszaDo > 0 && zegar > ciszaDo) przodem = atan2(PRZELOT[0], PRZELOT[1])
            }
            val p = s.poza(Faza.PASKI, bok, t, przodem)
            ustawienie.udawane = p; s.ramka(t, p, false, l, r, ptak); poziom = .6f
            if (zegar < ciszaDo) for (i in l.indices) { l[i] *= .001f; r[i] *= .001f }
            silnik?.ramka(l, r, p, (t * 1e9).toLong() + 1); t += KROK / FS.toDouble()
            Thread.sleep(30)
        }
    }.start()

    /** Dokąd przelatuje udawany ptak: 42 stopnie w prawo i trochę wyżej. */
    private companion object { val PRZELOT = norm(doubleArrayOf(.9, 1.0, .3)) }
}
