package app.calendrimoi.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class Freq { DAILY, WEEKLY, MONTHLY, YEARLY }

/** Jour de la semaine d'une règle ; [n] ≠ 0 : « le 2ᵉ mardi » (2), « le dernier vendredi » (-1). */
data class WeekDay(val n: Int, val day: DayOfWeek)

/**
 * Règle de répétition iCal (RFC 5545), la partie que les agendas utilisent vraiment :
 * FREQ, INTERVAL, COUNT, UNTIL, BYDAY, BYMONTHDAY, BYMONTH.
 */
data class Rrule(
    val freq: Freq,
    val interval: Int = 1,
    val count: Int? = null,
    val until: LocalDate? = null,
    val byDay: List<WeekDay> = emptyList(),
    val byMonthDay: List<Int> = emptyList(),
    val byMonth: List<Int> = emptyList(),
) {
    fun format(): String = buildString {
        append("FREQ=").append(freq.name)
        if (interval > 1) append(";INTERVAL=").append(interval)
        if (byDay.isNotEmpty()) append(";BYDAY=").append(byDay.joinToString(",") { (if (it.n != 0) it.n.toString() else "") + CODES[it.day.value - 1] })
        if (byMonthDay.isNotEmpty()) append(";BYMONTHDAY=").append(byMonthDay.joinToString(","))
        if (byMonth.isNotEmpty()) append(";BYMONTH=").append(byMonth.joinToString(","))
        if (count != null) append(";COUNT=").append(count)
        if (until != null) append(";UNTIL=").append(until.toString().replace("-", "")).append("T235959Z")
    }

    /**
     * Dates de la série qui commence le [start], de [from] à [to] inclus, dans l'ordre.
     * COUNT compte depuis le début de la série (comme iCal), même avant [from].
     */
    fun dates(start: LocalDate, from: LocalDate, to: LocalDate): List<LocalDate> {
        val out = ArrayList<LocalDate>()
        var produced = 0
        // Sans COUNT, on saute directement près de [from] (séries anciennes : pas besoin de tout recompter)
        var period = if (count == null && from > start) (periodsBetween(start, from) / interval - 1).coerceAtLeast(0) else 0L
        var guard = 0
        while (guard++ < 100_000) {
            val cands = candidates(start, period)
            var beyond = false
            for (d in cands) {
                if (d < start) continue
                if (until != null && d > until) return out
                if (count != null && produced >= count) return out
                if (d > to) { beyond = true; break }
                produced++
                if (d >= from) out += d
            }
            if (beyond) return out
            // Période sans date du tout (31 dans un mois de 30 jours) : on continue
            period++
            if (candidatesStart(start, period) > to) return out
        }
        return out
    }

    private fun periodsBetween(a: LocalDate, b: LocalDate): Long = when (freq) {
        Freq.DAILY -> ChronoUnit.DAYS.between(a, b)
        Freq.WEEKLY -> ChronoUnit.WEEKS.between(a.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), b)
        Freq.MONTHLY -> ChronoUnit.MONTHS.between(YearMonth.from(a), YearMonth.from(b))
        Freq.YEARLY -> (b.year - a.year).toLong()
    }

    /** Premier jour de la période n° [period] (pour savoir quand s'arrêter). */
    private fun candidatesStart(start: LocalDate, period: Long): LocalDate = when (freq) {
        Freq.DAILY -> start.plusDays(period * interval)
        Freq.WEEKLY -> start.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(period * interval)
        Freq.MONTHLY -> YearMonth.from(start).plusMonths(period * interval).atDay(1)
        Freq.YEARLY -> LocalDate.of(start.year + (period * interval).toInt(), 1, 1)
    }

    private fun candidates(start: LocalDate, period: Long): List<LocalDate> = when (freq) {
        Freq.DAILY -> {
            val d = start.plusDays(period * interval)
            if ((byMonth.isEmpty() || d.monthValue in byMonth) && (byDay.isEmpty() || byDay.any { it.day == d.dayOfWeek })) listOf(d) else emptyList()
        }
        Freq.WEEKLY -> {
            val monday = start.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(period * interval)
            val days = if (byDay.isEmpty()) listOf(start.dayOfWeek) else byDay.map { it.day }.distinct()
            days.sortedBy { it.value }.map { monday.plusDays(it.value - 1L) }
        }
        Freq.MONTHLY -> inMonth(YearMonth.from(start).plusMonths(period * interval), start)
        Freq.YEARLY -> {
            val y = start.year + (period * interval).toInt()
            val months = byMonth.ifEmpty { listOf(start.monthValue) }
            months.sorted().flatMap { m ->
                val ym = YearMonth.of(y, m)
                if (byDay.isEmpty() && byMonthDay.isEmpty()) listOfNotNull(dayOf(ym, start.dayOfMonth)) else inMonth(ym, start)
            }
        }
    }

    private fun inMonth(ym: YearMonth, start: LocalDate): List<LocalDate> = when {
        byDay.isNotEmpty() -> byDay.flatMap { nth(ym, it) }.let { l ->
            if (byMonthDay.isNotEmpty()) l.filter { d -> byMonthDay.any { dayOf(ym, it) == d } } else l
        }.distinct().sorted()
        byMonthDay.isNotEmpty() -> byMonthDay.mapNotNull { dayOf(ym, it) }.distinct().sorted()
        else -> listOfNotNull(dayOf(ym, start.dayOfMonth))
    }

    /** Le [n]ᵉ jour [wd] du mois (n = 0 : tous ; n < 0 : en partant de la fin). */
    private fun nth(ym: YearMonth, wd: WeekDay): List<LocalDate> {
        val all = generateSequence(ym.atDay(1).with(TemporalAdjusters.nextOrSame(wd.day))) { it.plusWeeks(1) }.takeWhile { it.month == ym.month }.toList()
        return when {
            wd.n == 0 -> all
            wd.n > 0 -> listOfNotNull(all.getOrNull(wd.n - 1))
            else -> listOfNotNull(all.getOrNull(all.size + wd.n))
        }
    }

    /** Jour [d] du mois (négatif : depuis la fin) ; null s'il n'existe pas (31 avril). */
    private fun dayOf(ym: YearMonth, d: Int): LocalDate? = when {
        d > 0 && d <= ym.lengthOfMonth() -> ym.atDay(d)
        d < 0 && -d <= ym.lengthOfMonth() -> ym.atDay(ym.lengthOfMonth() + d + 1)
        else -> null
    }

    /** En français : « Toutes les semaines le lundi et le jeudi », « Tous les mois le 2ᵉ mardi »… */
    fun describe(start: LocalDate): String {
        val base = when (freq) {
            Freq.DAILY -> if (interval == 1) "Tous les jours" else "Tous les $interval jours"
            Freq.WEEKLY -> {
                val days = byDay.map { it.day }.ifEmpty { listOf(start.dayOfWeek) }.distinct().sortedBy { it.value }
                val every = when (interval) { 1 -> "Toutes les semaines"; 2 -> "Une semaine sur deux"; else -> "Toutes les $interval semaines" }
                if (days.size == 5 && days.all { it.value <= 5 } && interval == 1) "Du lundi au vendredi"
                else if (days.size == 7) every
                else "$every le " + list(days.map { Fmt.weekdayName(it) })
            }
            Freq.MONTHLY -> {
                val every = if (interval == 1) "Tous les mois" else "Tous les $interval mois"
                when {
                    byDay.isNotEmpty() -> "$every le " + list(byDay.map { ordinal(it.n) + Fmt.weekdayName(it.day) })
                    byMonthDay.isNotEmpty() -> "$every le " + list(byMonthDay.map { if (it == -1) "dernier jour" else if (it == 1) "1er" else "$it" })
                    else -> "$every le ${if (start.dayOfMonth == 1) "1er" else start.dayOfMonth.toString()}"
                }
            }
            Freq.YEARLY -> {
                val every = if (interval == 1) "Tous les ans" else "Tous les $interval ans"
                "$every le ${if (start.dayOfMonth == 1) "1er" else start.dayOfMonth.toString()} ${Fmt.month(start)}"
            }
        }
        return base + when {
            until != null -> ", jusqu'au ${Fmt.date(until)}"
            count != null -> ", $count fois"
            else -> ""
        }
    }

    private fun ordinal(n: Int) = when (n) { 0 -> ""; 1 -> "1er "; -1 -> "dernier "; else -> if (n > 0) "${n}e " else "" }
    private fun list(l: List<String>) = if (l.size <= 1) l.joinToString() else l.dropLast(1).joinToString(", ") + " et " + l.last()

    companion object {
        private val CODES = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

        fun parse(s: String): Rrule? {
            val parts = s.removePrefix("RRULE:").split(';').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim().uppercase() to it[1].trim() } }.toMap()
            val freq = when (parts["FREQ"]?.uppercase()) {
                "DAILY" -> Freq.DAILY; "WEEKLY" -> Freq.WEEKLY; "MONTHLY" -> Freq.MONTHLY; "YEARLY" -> Freq.YEARLY
                else -> return null
            }
            val byDay = parts["BYDAY"]?.split(',')?.mapNotNull { t ->
                val m = Regex("""([+-]?\d{0,2})(MO|TU|WE|TH|FR|SA|SU)""").matchEntire(t.trim().uppercase()) ?: return@mapNotNull null
                WeekDay(m.groupValues[1].toIntOrNull() ?: 0, DayOfWeek.of(CODES.indexOf(m.groupValues[2]) + 1))
            }.orEmpty()
            // BYSETPOS=1 / -1 avec BYDAY (« le premier lundi », Outlook) : on le reporte sur le jour
            val setPos = parts["BYSETPOS"]?.toIntOrNull()
            val days = if (setPos != null && byDay.size == 1 && byDay[0].n == 0) listOf(WeekDay(setPos, byDay[0].day)) else byDay
            return Rrule(
                freq = freq,
                interval = parts["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                count = parts["COUNT"]?.toIntOrNull(),
                until = parts["UNTIL"]?.let { u -> runCatching { LocalDate.parse(u.take(8), java.time.format.DateTimeFormatter.BASIC_ISO_DATE) }.getOrNull() },
                byDay = days,
                byMonthDay = parts["BYMONTHDAY"]?.split(',')?.mapNotNull { it.trim().toIntOrNull() }.orEmpty(),
                byMonth = parts["BYMONTH"]?.split(',')?.mapNotNull { it.trim().toIntOrNull() }.orEmpty(),
            )
        }

        fun code(d: DayOfWeek) = CODES[d.value - 1]
    }
}
