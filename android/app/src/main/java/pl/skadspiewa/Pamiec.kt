package pl.skadspiewa

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** Ptak, którego użytkownik zobaczył. [pomylka] to stopnie między ptakiem a [wskazowka]; oba puste w zapisach z wersji 1. */
class Znaleziony(val lacina: String, val nazwa: String, val czas: Long, val szer: Double?, val dlug: Double?, val wskazowka: Wskazowka? = null, val pomylka: Double? = null)

/** Wszystko, co aplikacja zapamiętuje. Zostaje tylko w telefonie. */
class Pamiec(c: Context) {
    private val p = c.getSharedPreferences("skad-spiewa", Context.MODE_PRIVATE)

    var klucz: String
        get() = p.getString("ebird", "")!!
        set(v) = p.edit().putString("ebird", v.trim()).apply()
    var raport: String
        get() = p.getString("raport", "")!!
        set(v) = p.edit().putString("raport", v).apply()
    /** Ostatnie znane położenie, bo w lesie GPS może nie działać. */
    var miejsce: Pair<Double, Double>?
        get() = p.getString("miejsce", null)?.split(' ')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 2 }?.let { it[0] to it[1] }
        set(v) = p.edit().putString("miejsce", v?.let { "${it.first} ${it.second}" }).apply()
    /** Wynik sprawdzenia mikrofonów: numer wejścia, rozstaw, przesunięcie, znak. */
    var mikrofony: DoubleArray?
        get() = p.getString("mikrofony", null)?.split(' ')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 4 }?.toDoubleArray()
        set(v) = p.edit().putString("mikrofony", v?.joinToString(" ")).apply()

    /** Ile metrów ma 10 zwykłych kroków użytkownika. */
    var dziesiecKrokow: Double
        get() = p.getInt("kroki", 70) / 10.0
        set(v) = p.edit().putInt("kroki", (v * 10).roundToInt().coerceIn(40, 100)).apply()

    fun znalezione(): List<Znaleziony> = runCatching {
        val a = JSONArray(p.getString("znalezione", "[]"))
        List(a.length()) {
            val o = a.getJSONObject(it); fun liczba(k: String) = o.optDouble(k).takeIf { d -> !d.isNaN() }
            Znaleziony(o.getString("l"), o.getString("n"), o.getLong("t"), liczba("x"), liczba("y"), Wskazowka.entries.firstOrNull { w -> w.znak == o.optString("w") }, liczba("p"))
        }
    }.getOrDefault(emptyList())

    private fun zapisz(l: List<Znaleziony>) = p.edit().putString("znalezione", JSONArray(l.map { z ->
        // Pustych wartości JSONObject nie zapisuje.
        JSONObject().put("l", z.lacina).put("n", z.nazwa).put("t", z.czas).put("x", z.szer).put("y", z.dlug).put("w", z.wskazowka?.znak).put("p", z.pomylka)
    }).toString()).apply()

    fun dodaj(z: Znaleziony) = zapisz(listOf(z) + znalezione())
    fun usun(z: Znaleziony) = zapisz(znalezione().filterNot { it.czas == z.czas && it.lacina == z.lacina })
}
