package app.calendrimoi.data

import java.time.LocalDate

/** Jours fériés en France métropolitaine (calculés, sans Internet). */
object Holidays {
    /** Dimanche de Pâques (algorithme de Meeus / Butcher). */
    fun easter(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }

    fun of(year: Int): List<Pair<LocalDate, String>> {
        val e = easter(year)
        return listOf(
            LocalDate.of(year, 1, 1) to "Jour de l'an",
            e.plusDays(1) to "Lundi de Pâques",
            LocalDate.of(year, 5, 1) to "Fête du Travail",
            LocalDate.of(year, 5, 8) to "Victoire 1945",
            e.plusDays(39) to "Ascension",
            e.plusDays(50) to "Lundi de Pentecôte",
            LocalDate.of(year, 7, 14) to "Fête nationale",
            LocalDate.of(year, 8, 15) to "Assomption",
            LocalDate.of(year, 11, 1) to "Toussaint",
            LocalDate.of(year, 11, 11) to "Armistice 1918",
            LocalDate.of(year, 12, 25) to "Noël",
        ).sortedBy { it.first }
    }

    fun between(from: LocalDate, to: LocalDate): List<Pair<LocalDate, String>> =
        (from.year..to.year).flatMap { of(it) }.filter { !it.first.isBefore(from) && !it.first.isAfter(to) }
}
