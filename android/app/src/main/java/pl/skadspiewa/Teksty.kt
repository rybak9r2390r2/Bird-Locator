package pl.skadspiewa

/** „go” albo „ją”: polskie nazwy ptaków na -a i „gęś” są żeńskie. */
val Gatunek.zenski get() = nazwa.substringBefore(' ').lowercase().let { it.endsWith("a") || it == "gęś" }

fun kiedy(ms: Long, teraz: Long = System.currentTimeMillis()): String {
    val s = (teraz - ms) / 1000
    return when { s < 60 -> "przed chwilą"; s < 3600 -> "${s / 60} min temu"; else -> "ponad godzinę temu" }
}

private val MIESIACE = listOf("stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca", "lipca", "sierpnia", "września", "października", "listopada", "grudnia")
fun data(d: java.time.LocalDate, dzis: java.time.LocalDate = java.time.LocalDate.now()): String = when (val n = dzis.toEpochDay() - d.toEpochDay()) {
    0L -> "dzisiaj"; 1L -> "wczoraj"; in 2..6 -> "$n dni temu"
    else -> "${d.dayOfMonth} ${MIESIACE[d.monthValue - 1]}" + if (d.year != dzis.year) " ${d.year}" else ""
}
