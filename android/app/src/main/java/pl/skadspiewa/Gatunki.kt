package pl.skadspiewa

import kotlin.math.exp
import kotlin.math.ln

class Gatunek(val id: Int, val nazwa: String, val lacina: String, val ebird: String, val poprawka: Double)

/** Lista z modelu BirdNET: numer wiersza to numer wyniku modelu, pusty wiersz to nie ptak. */
class Gatunki(tekst: Sequence<String>) {
    val lista: List<Gatunek?> = tekst.mapIndexed { i, w ->
        val p = w.split('\t')
        if (p.size < 4) null else Gatunek(i, p[0].replaceFirstChar { it.uppercase() }, p[1], p[2], p[3].toDoubleOrNull() ?: 0.0)
    }.toList()
    private val kody by lazy { lista.filterNotNull().filter { it.ebird.isNotEmpty() }.associateBy { it.ebird } }
    fun zKodu(kod: String) = kody[kod]
    fun zLaciny(l: String) = lista.firstOrNull { it?.lacina == l }

    /** Wynik modelu po poprawce dla gatunków, które model widzi zbyt chętnie. */
    fun p(wynik: FloatArray, id: Int): Double {
        val g = lista[id] ?: return 0.0
        val v = wynik[id].toDouble().coerceIn(1e-6, 1 - 1e-6)
        return if (g.poprawka == 0.0) v else 1 / (1 + exp(-(ln(v / (1 - v)) + g.poprawka)))
    }

    private class Szukany(val g: Gatunek) { val nazwa = prosto(g.nazwa); val lacina = g.lacina.lowercase() }
    /** Ptaków jest 10 tysięcy, więc ich nazwy upraszczamy raz, a nie przy każdej wpisanej literze: wtedy ekran by się zacinał. */
    private val szukane by lazy { lista.filterNotNull().map(::Szukany) }
    fun przygotuj() { szukane }

    fun szukaj(q: String, miejsce: FloatArray?): List<Gatunek> {
        val n = prosto(q.trim())
        if (n.length < 2) return emptyList()
        return szukane.filter { it.nazwa.contains(n) || it.lacina.contains(n) }
            .sortedWith(compareByDescending<Szukany> { (miejsce?.getOrNull(it.g.id) ?: 0f) > .03f }
                .thenByDescending { it.nazwa.startsWith(n) }.thenByDescending { miejsce?.getOrNull(it.g.id) ?: 0f }.thenBy { it.nazwa.length })
            .take(30).map { it.g }
    }

    private companion object {
        val ZNAKI = Regex("\\p{M}")
        fun prosto(s: String) = java.text.Normalizer.normalize(s.lowercase().replace('ł', 'l'), java.text.Normalizer.Form.NFD).replace(ZNAKI, "")
    }
}
