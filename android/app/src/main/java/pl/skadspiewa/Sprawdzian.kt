package pl.skadspiewa

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan
import kotlin.math.roundToInt

/** Rozmiary na obrazie z kamery, jako tangens kąta. */
const val PROMIEN_KOLKA = .1 // ok. 6 stopni
const val SZEROKOSC_PASKA = .14 // ok. 8 stopni, tyle co pole widzenia lornetki

/** Co aplikacja pokazywała, gdy użytkownik zobaczył ptaka. [znak] trafia do pamięci telefonu. */
enum class Wskazowka(val znak: String) { KOLKO("k"), PASEK("p"), NIC("n") }

/** Kąt między dwoma kierunkami w stopniach. */
fun odstep(a: Wektor, b: Wektor) = Math.toDegrees(acos(iloczyn(a, b).coerceIn(-1.0, 1.0)))

fun slownie(stopnie: Double) = if (stopnie < 1) "mniej niż 1°" else "${stopnie.roundToInt()}°"

/**
 * Porównuje miejsce, w którym użytkownik widzi ptaka, z tym, co aplikacja pokazywała, gdy nacisnął „Widzę go!”.
 * Późniejsze śpiewy już niczego tu nie zmieniają.
 */
class Sprawdzian(private val szukanie: Szukanie, teraz: Long) {
    val stan = szukanie.stan
    val paski = listOfNotNull(stan.pasPion, stan.pasBok)
    val wskazowka = when {
        stan.miejsce != null -> Wskazowka.KOLKO
        paski.isEmpty() || stan.etap == Etap.ROZNE || stan.etap == Etap.ECHO -> Wskazowka.NIC
        else -> Wskazowka.PASEK
    }
    private val sekund = stan.slady.lastOrNull()?.let { (teraz - it.czas) / 1e9 } ?: 0.0

    private fun odPaska(p: Pasek, u: Wektor) = abs(stopnie(iloczyn(p.os, u)) - stopnie(p.rzut))

    /** O ile stopni aplikacja się pomyliła, gdy ptak jest w kierunku [u]; puste, gdy nic nie wskazywała. */
    fun pomylka(u: Wektor): Double? = when (wskazowka) {
        Wskazowka.KOLKO -> odstep(stan.miejsce!!, u)
        Wskazowka.PASEK -> paski.maxOf { odPaska(it, u) }
        Wskazowka.NIC -> null
    }

    /** Ile z usłyszanych śpiewów przyszło z kierunku [u]. */
    private fun stad(u: Wektor) = (stan.pion + stan.bok).let { l -> "${l.count { szukanie.pasuje(it, u) }} z ${l.size}" }

    /** Wynik jako tytuł i jedno lub dwa zdania. */
    fun slowami(u: Wektor): Pair<String, String> {
        val x = pomylka(u) ?: return "Zaznaczone" to "Śpiewy z tego miejsca: ${stad(u)}."
        val ile = slownie(x); val dwa = paski.size == 2
        val dawno = if (sekund < 20) "" else " Ostatni śpiew był ${if (sekund < 90) "${sekund.roundToInt()} s" else "${(sekund / 60).roundToInt()} min"} temu, więc ptak mógł się przenieść."
        return when {
            wskazowka == Wskazowka.KOLKO -> if (x <= Math.toDegrees(atan(PROMIEN_KOLKA))) "Ptak był w kółku" to "Kółko pomyliło się o $ile." else "Kółko było obok" to "Pomyliło się o $ile.$dawno"
            x <= Math.toDegrees(atan(SZEROKOSC_PASKA / 2)) -> (if (dwa) "Ptak był na obu paskach" else "Ptak był na pasku") to "Kółka jeszcze nie było. ${if (dwa) "Gorszy pasek" else "Pasek"} pomylił się o $ile."
            else -> (if (dwa) "Paski były obok" else "Pasek był obok") to "${if (dwa) "Gorszy" else "Żółty pasek"} pomylił się o $ile.$dawno"
        }
    }

    /** Do raportu. Ostatni wiersz to prawdziwy kąt ptaka względem mikrofonów przy kolejnych zaliczonych kawałkach śpiewu. */
    fun raport(u: Wektor?, dotkniec: Int): String {
        fun l(x: Double?) = if (x == null) "-" else String.format(Locale.US, "%.1f", x)
        val poczatek = "ZNALEZIONY przy etapie ${stan.etap}, ${sekund.roundToInt()} s po ostatnim śpiewie"
        if (u == null) return "$poczatek, bez zaznaczania"
        return "$poczatek, dotknięć $dotkniec\nPomyłka w stopniach: kółko ${l(stan.miejsce?.let { odstep(it, u) })}, przypuszczenie ${l(stan.przypuszczenie?.let { odstep(it, u) })}, " +
            "pasek pionowo ${l(stan.pasPion?.let { odPaska(it, u) })}, pasek na boku ${l(stan.pasBok?.let { odPaska(it, u) })}; śpiewy z tego miejsca ${stad(u)}\n" +
            "Kąt ptaka przy kolejnych: " + stan.slady.joinToString(" ") { stopnie(iloczyn(it.os, u)).roundToInt().toString() }
    }
}

/** Jak kółko trafiało do tej pory; puste, dopóki przy kółku nie zaznaczono żadnego ptaka. */
fun celnosc(l: List<Znaleziony>): List<String> {
    val k = l.filter { it.wskazowka == Wskazowka.KOLKO }.mapNotNull { it.pomylka }.sorted()
    if (k.isEmpty()) return emptyList()
    val bez = l.count { it.wskazowka == Wskazowka.PASEK || it.wskazowka == Wskazowka.NIC }
    return listOf("Ptak w kółku: ${k.count { it <= Math.toDegrees(atan(PROMIEN_KOLKA)) }} z ${k.size}", "Zwykła pomyłka: ${slownie((k[(k.size - 1) / 2] + k[k.size / 2]) / 2)}") +
        if (bez > 0) listOf("Znalezione, zanim pokazało się kółko: $bez") else emptyList()
}

/** Do raportu: znalezione ptaki i pomyłki, bez położenia. */
fun spisPomylek(l: List<Znaleziony>) = l.filter { it.wskazowka != null }.take(40).joinToString("") {
    "\n" + DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").format(Instant.ofEpochMilli(it.czas).atZone(ZoneId.systemDefault())) + " ${it.nazwa}: ${it.wskazowka}" + (it.pomylka?.let { x -> String.format(Locale.US, " %.1f", x) } ?: "")
}
