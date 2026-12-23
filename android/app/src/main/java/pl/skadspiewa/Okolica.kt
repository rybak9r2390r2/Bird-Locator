package pl.skadspiewa

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.util.Locale

class Widziany(val g: Gatunek, val kiedy: LocalDate?)

/** Gdzie jesteśmy i jakie ptaki tu występują: z eBird, a bez klucza z modelu BirdNET. */
class Okolica(private val a: Activity, private val pamiec: Pamiec, private val gatunki: Gatunki) {
    private val lm = a.getSystemService(LocationManager::class.java)!!
    @Volatile var lista: List<Widziany> = emptyList(); private set
    @Volatile var zEbird = false; private set
    @Volatile var blad: String? = null; private set
    /** Rośnie, gdy lista się zmieni. */
    @Volatile var wersja = 0; private set
    private var ostatnio = 0L

    val zgoda get() = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).any { a.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    /** Bez położenia zakładamy środek Polski. */
    val miejsce get() = pamiec.miejsce ?: (52.1 to 19.4)
    val tydzien: Int get() = LocalDate.now().let { (it.monthValue - 1) * 4 + minOf(3, (it.dayOfMonth - 1) / 7) + 1 }

    @SuppressLint("MissingPermission")
    fun namierz(gotowe: () -> Unit) {
        if (!zgoda) return
        var zrobione = false
        fun jest(l: Location) { pamiec.miejsce = l.latitude to l.longitude; if (!zrobione) { zrobione = true; gotowe() } }
        val z = lm.getProviders(true)
        z.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }?.let { jest(it) }
        for (p in z) if (p != LocationManager.PASSIVE_PROVIDER) runCatching {
            @Suppress("DEPRECATION")
            lm.requestSingleUpdate(p, object : LocationListener {
                override fun onLocationChanged(l: Location) { zrobione = false; jest(l) }
                override fun onProviderDisabled(p: String) {}
                override fun onProviderEnabled(p: String) {}
                @Deprecated("Potrzebne na starszych telefonach") override fun onStatusChanged(p: String?, s: Int, b: Bundle?) {}
            }, Looper.getMainLooper())
        }
    }

    /** Woła z osobnego wątku. [prawdop] to wynik modelu dla tego miejsca i tygodnia. */
    fun odswiez(prawdop: FloatArray?, naSile: Boolean = false) {
        if (pamiec.klucz.isNotEmpty() && pamiec.miejsce != null) {
            if (!naSile && zEbird && System.currentTimeMillis() - ostatnio < 30 * 60_000) return
            try { lista = ebird(pamiec.klucz); zEbird = true; blad = null; ostatnio = System.currentTimeMillis(); wersja++; return }
            catch (e: BladEbird) { blad = e.message }
        } else blad = null
        if (prawdop != null) {
            lista = prawdop.indices.filter { prawdop[it] > .1f }.sortedByDescending { prawdop[it] }.mapNotNull { gatunki.lista[it] }.take(40).map { Widziany(it, null) }
            zEbird = false
        }
        wersja++
    }

    class BladEbird(t: String) : Exception(t)

    /** Ptaki widziane w promieniu 15 km w ostatnich 14 dniach. Do eBird idzie położenie zaokrąglone do ok. 1 km. */
    fun ebird(klucz: String): List<Widziany> {
        val (x, y) = miejsce
        val u = String.format(Locale.US, "https://api.ebird.org/v2/data/obs/geo/recent?lat=%.2f&lng=%.2f&dist=15&back=14&maxResults=300", x, y)
        val tekst: String
        try {
            val h = URL(u).openConnection() as HttpURLConnection
            try {
                h.connectTimeout = 12_000; h.readTimeout = 15_000; h.setRequestProperty("X-eBirdApiToken", klucz)
                when (val k = h.responseCode) {
                    200 -> tekst = h.inputStream.bufferedReader().readText()
                    401, 403 -> throw BladEbird("eBird nie przyjął tego klucza. Sprawdź, czy nie brakuje litery.")
                    else -> throw BladEbird("eBird odpowiedział błędem $k. Spróbuj później.")
                }
            } finally { h.disconnect() }
        } catch (e: BladEbird) { throw e } catch (e: Exception) { throw BladEbird("Nie ma połączenia z eBird. Sprawdź internet.") }
        val a = JSONArray(tekst)
        return List(a.length()) { a.getJSONObject(it) }.mapNotNull { o ->
            gatunki.zKodu(o.getString("speciesCode"))?.let { Widziany(it, runCatching { LocalDate.parse(o.getString("obsDt").take(10)) }.getOrNull()) }
        }
    }
}
