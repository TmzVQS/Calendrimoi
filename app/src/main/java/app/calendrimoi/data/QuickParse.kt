package app.calendrimoi.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * Ce que l'on a compris d'une saisie libre : « Dentiste mardi à 9h30 », « Rendez-vous le 22 »,
 * « Réunion tous les lundis de 10h à 11h », « Anniversaire de Léa 14 juillet »…
 */
data class Parsed(
    val title: String,
    val date: LocalDate? = null,
    val time: LocalTime? = null,
    val endTime: LocalTime? = null,
    /** Dernier jour pour un évènement sur plusieurs jours (« du 3 au 5 mars »). */
    val endDate: LocalDate? = null,
    val durationMin: Int? = null,
    val rrule: Rrule? = null,
    val reminderMin: Int? = null,
    val location: String = "",
    /** Précisions à montrer (« Le 22 de ce mois-ci est un lundi : c'est le mardi 22 janvier »…). */
    val hints: List<String> = emptyList(),
    /** Morceaux du texte reconnus (positions), pour les souligner dans le champ. */
    val spans: List<IntRange> = emptyList(),
    /** Le texte sans le titre (seulement ce qui a été compris), pour remplacer le titre par une suggestion. */
    val rest: String = "",
    /** Départ pour le temps de trajet (« depuis Hyères ») ; « Ma position » pour la position du téléphone. */
    val departure: String = "",
    /** « car », « bike », « foot » (« en voiture », « à vélo », « à pied »). */
    val travelMode: String = "",
) {
    val hasWhen: Boolean get() = date != null || time != null || rrule != null
    val allDay: Boolean get() = time == null

    /** Début et fin proposés ([defaultMin] : durée par défaut, en minutes). */
    fun range(now: LocalDateTime, defaultMin: Int = 60): Pair<LocalDateTime, LocalDateTime> {
        val day = date ?: now.toLocalDate()
        if (time == null) {
            val last = endDate?.takeIf { it >= day } ?: day
            return day.atStartOfDay() to last.plusDays(1).atStartOfDay()
        }
        val start = day.atTime(time)
        val end = when {
            endDate != null && endTime != null -> endDate.atTime(endTime)
            endTime != null -> day.atTime(endTime).let { if (it <= start) it.plusDays(1) else it }
            durationMin != null -> start.plusMinutes(durationMin.toLong())
            endDate != null -> endDate.atTime(time).plusMinutes(defaultMin.toLong())
            else -> start.plusMinutes(defaultMin.toLong())
        }
        return start to end
    }
}

object QuickParse {
    private const val WD = "(lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche)"
    /** Abréviations : seulement suivies d'un numéro de jour (« mar 22 »), sinon trop ambiguës. */
    private const val WD_ABBR = "(lun|mar|mer|jeu|ven|sam|dim)\\.?"
    private const val MONTH = "(janvier|janv|jan|fevrier|fevr|fev|mars|avril|avr|mai|juin|juillet|juil|aout|septembre|sept|sep|octobre|oct|novembre|nov|decembre|dec)\\.?"
    private const val DAYNUM = "(1er|premier|\\d{1,2})"
    /** Petits mots devant une date ou une heure (« le », « pour le », « à », « vers »…), retirés avec elle. */
    private const val PRE = "(?:(?:pour|prevue?|prevus|ce|cet|cette|le|la|l'|a|au|vers|des|en|des le|jusqu'au|avant le)\\s+)*"
    private const val NUM_WORDS = "(\\d{1,4}|un|une|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|onze|douze|quinze|vingt|trente)"
    /** Heure : « 9h », « 9h30 », « 9 h 30 », « 09:30 », « 14h00 », « 15 heures », « 9 heures 30 ». */
    private const val T = "(\\d{1,2})\\s?(?:heures?|h|:)\\s?(\\d{2})?"
    private const val END = "(?![\\p{L}\\d])"
    /** Nom propre : « Nice », « Aix-en-Provence », « La Seyne-sur-Mer », « Gare de Nice-Ville », « Saint-Jean d'Angély ». */
    private const val NAME = "\\p{Lu}[\\p{L}'’-]*(?:\\s+(?:(?:de|du|des|la|le|les|sur|en|et)\\s+)?(?:d'|d’|l'|l’)?\\p{Lu}[\\p{L}'’-]*|\\s+(?:d'|d’|l'|l’)\\p{Lu}[\\p{L}'’-]*)*"
    private const val START = "(?<![\\p{L}\\d])"

    /** Expressions compilées une seule fois (l'analyse tourne à chaque lettre tapée). */
    private val compiled = java.util.concurrent.ConcurrentHashMap<String, Regex>()
    private fun re(p: String): Regex = compiled.getOrPut(p) { Regex(p) }

    private val months = listOf(
        listOf("janvier", "janv", "jan"), listOf("fevrier", "fevr", "fev"), listOf("mars"), listOf("avril", "avr"), listOf("mai"), listOf("juin"),
        listOf("juillet", "juil"), listOf("aout"), listOf("septembre", "sept", "sep"), listOf("octobre", "oct"), listOf("novembre", "nov"), listOf("decembre", "dec"),
    )

    private fun monthOf(s: String): Int = months.indexOfFirst { s.trimEnd('.') in it } + 1
    private fun weekdayOf(s: String): DayOfWeek {
        val k = s.trimEnd('.').take(3)
        return DayOfWeek.of(listOf("lun", "mar", "mer", "jeu", "ven", "sam", "dim").indexOf(k) + 1)
    }
    private fun dayNum(s: String) = if (s == "1er" || s == "premier") 1 else s.toInt()
    private fun numWord(s: String): Int = s.toIntOrNull() ?: when (s) {
        "un", "une" -> 1; "deux" -> 2; "trois" -> 3; "quatre" -> 4; "cinq" -> 5; "six" -> 6; "sept" -> 7; "huit" -> 8; "neuf" -> 9
        "dix" -> 10; "onze" -> 11; "douze" -> 12; "quinze" -> 15; "vingt" -> 20; "trente" -> 30; else -> 1
    }

    /** Mots que l'on retire au bord du titre quand ils restent seuls (« Rendez-vous le » → « Rendez-vous »). */
    private val dangling = setOf(
        "le", "la", "les", "l'", "a", "à", "au", "aux", "pour", "de", "du", "des", "ce", "cet", "cette", "en", "et", "vers", "dès", "prévu", "prevu", "prévue",
        "jusqu'au", "d'", ",", "-", "–", ":", ";", "·",
    )

    private class Ctx(val text: String, val folded: String) {
        val used = BooleanArray(text.length)
        val spans = ArrayList<IntRange>()
        fun free(r: IntRange) = r.all { !used[it] }
        fun take(r: IntRange) { for (i in r) used[i] = true; spans += r }

        /** Cherche [re] dans les parties encore libres ; [onMatch] renvoie false pour refuser la correspondance. */
        fun find(re: Regex, onMatch: (MatchResult) -> Boolean): Boolean {
            // Les parties déjà comprises sont masquées : « vendredi midi » trouve encore « vendredi » si « midi » est pris
            val masked = if (used.none { it }) folded else String(CharArray(folded.length) { if (used[it]) '\u0001' else folded[it] })
            var from = 0
            while (from <= masked.length) {
                val m = re.find(masked, from) ?: return false
                if (m.value.isNotBlank() && free(m.range) && onMatch(m)) { take(trimRange(m.range)); return true }
                from = m.range.first + 1
            }
            return false
        }

        private fun trimRange(r: IntRange): IntRange {
            var a = r.first; var b = r.last
            while (a < b && text[a].isWhitespace()) a++
            while (b > a && text[b].isWhitespace()) b--
            return a..b
        }
    }

    fun parse(input: String, now: LocalDateTime = LocalDateTime.now()): Parsed {
        val text = input
        val ctx = Ctx(text, fold(text))
        val today = now.toLocalDate()
        var date: LocalDate? = null
        var endDate: LocalDate? = null
        var time: LocalTime? = null
        var endTime: LocalTime? = null
        var duration: Int? = null
        var rrule: Rrule? = null
        var reminder: Int? = null
        var location = ""
        val hints = ArrayList<String>()
        /** Moment de la journée sans heure précise (« ce soir »…). */
        var partOfDay: LocalTime? = null
        var dateIsGuess = false


        // ---- Lieu : « @ Cabinet Dupont » (jusqu'à la fin ou une virgule)
        ctx.find(re("@\\s*([^,@]+)")) { m -> location = text.substring(m.groups[1]!!.range).trim(); location.isNotEmpty() }

        // ---- Rappel : « rappel 30 min avant », « me rappeler 1 h avant », « rappel la veille »
        ctx.find(re("$START(?:avec\\s+)?(?:un\\s+)?(?:rappel|me rappeler|rappelle[- ]moi|alerte|prevenir|previens[- ]moi)\\s*(?:de\\s+)?(?:$NUM_WORDS\\s*(min|minutes?|mn|h|heures?|j|jours?|semaines?)\\s*avant|(la veille))$END")) { m ->
            reminder = if (m.groups[3] != null) 24 * 60 else {
                val n = numWord(m.groupValues[1])
                when (m.groupValues[2].first()) { 'h' -> n * 60; 'j' -> n * 24 * 60; 's' -> n * 7 * 24 * 60; else -> n }
            }
            true
        }

        // ---- Répétitions
        fun weeklyFrom(m: String): List<DayOfWeek> = re(WD).findAll(m).map { weekdayOf(it.value) }.distinct().toList()
        // « tous les lundis (et jeudis) », « chaque lundi », « le lundi de chaque semaine »
        ctx.find(re("$START(?:tous les|chaque)\\s+$WD(?:s)?(?:\\s*(?:,|et)\\s*$WD(?:s)?)*(?:\\s+matins?|\\s+soirs?)?$END")) { m ->
            val days = weeklyFrom(m.value)
            rrule = Rrule(Freq.WEEKLY, byDay = days.map { WeekDay(0, it) })
            date = days.map { nextWeekday(today, it, allowToday = true) }.min()
            dateIsGuess = true
            if (m.value.contains("matin")) partOfDay = LocalTime.of(9, 0) else if (m.value.contains("soir")) partOfDay = LocalTime.of(19, 0)
            true
        } ||
        // « un week-end sur deux », « tous les week-ends » : samedi et dimanche, répétés
        ctx.find(re("$START(?:un\\s+week-?ends?\\s+sur\\s+(deux|2|trois|3)|(?:tous les|chaque)\\s+week-?ends?)$END")) { m ->
            val n = m.groups[1]?.value?.let(::numWord) ?: 1
            rrule = Rrule(Freq.WEEKLY, interval = n)
            val sat = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
            date = sat; endDate = sat.plusDays(1); dateIsGuess = true; true
        } ||
        // « un lundi sur deux »
        ctx.find(re("${START}un\\s+$WD\\s+sur\\s+(deux|2|trois|3)$END")) { m ->
            val d = weekdayOf(m.groupValues[1])
            rrule = Rrule(Freq.WEEKLY, interval = numWord(m.groupValues[2]), byDay = listOf(WeekDay(0, d)))
            date = nextWeekday(today, d, allowToday = true); dateIsGuess = true; true
        } ||
        // « le 15 de chaque mois », « tous les 15 du mois »
        ctx.find(re("$START(?:le|tous les)\\s+$DAYNUM\\s+(?:de chaque mois|du mois|de tous les mois|chaque mois)$END")) { m ->
            val d = dayNum(m.groupValues[1])
            rrule = Rrule(Freq.MONTHLY, byMonthDay = listOf(d))
            date = nextDayOfMonth(today, d); dateIsGuess = true; true
        } ||
        // « tous les jours », « toutes les 2 semaines », « chaque mois », « tous les ans »
        ctx.find(re("$START(?:(?:tous|toutes) les(?:\\s+$NUM_WORDS)?|chaque)\\s+(jours?|semaines?|mois|ans?|annees?)$END")) { m ->
            val n = m.groups[1]?.value?.let(::numWord) ?: 1
            val f = when (m.groupValues[2].take(2)) { "jo" -> Freq.DAILY; "se" -> Freq.WEEKLY; "mo" -> Freq.MONTHLY; else -> Freq.YEARLY }
            rrule = Rrule(f, interval = n); true
        } ||
        ctx.find(re("$START(quotidien(?:ne)?|hebdomadaire|mensuel(?:le)?|annuel(?:le)?)$END")) { m ->
            rrule = Rrule(when (m.value.take(3)) { "quo" -> Freq.DAILY; "heb" -> Freq.WEEKLY; "men" -> Freq.MONTHLY; else -> Freq.YEARLY }); true
        }
        // « pendant 3 semaines », « jusqu'au 20 juin » pour une répétition
        if (rrule != null) {
            ctx.find(re("${START}jusqu'(?:au|a)\\s+(?:le\\s+)?$DAYNUM(?:\\s+$MONTH)?(?:\\s+(\\d{4}))?$END")) { m ->
                val d = dayNum(m.groupValues[1])
                val mo = m.groups[2]?.value?.let(::monthOf)
                val u = if (mo != null) dateFrom(today, d, mo, m.groups[3]?.value?.toInt()) else nextDayOfMonth(today, d)
                if (u != null) { rrule = rrule!!.copy(until = u); true } else false
            }
            ctx.find(re("${START}pendant\\s+$NUM_WORDS\\s+(semaines?|mois|jours?|fois)$END")) { m ->
                val n = numWord(m.groupValues[1])
                val r = rrule!!
                val unit = m.groupValues[2]
                rrule = if (unit.startsWith("fois")) r.copy(count = n) else {
                    val startD = date ?: today
                    val u = when (unit.take(2)) { "se" -> startD.plusWeeks(n.toLong()); "mo" -> startD.plusMonths(n.toLong()); else -> startD.plusDays(n.toLong()) }.minusDays(1)
                    r.copy(until = u)
                }
                true
            }
        }

        // ---- « dans 2 h », « dans 30 min » : date et heure (avant les heures, sinon « 2 h » serait lu comme 2h00)
        ctx.find(re("${START}dans\\s+$NUM_WORDS\\s*(h|heures?|min|minutes?|mn)$END")) { m ->
            val n = numWord(m.groupValues[1]).toLong()
            val t = (if (m.groupValues[2].startsWith("h")) now.plusHours(n) else now.plusMinutes(n)).withSecond(0).withNano(0)
            date = t.toLocalDate(); time = t.toLocalTime(); true
        }

        // ---- Heures : plage « de 9h à 10h30 », « 14h-15h », « entre midi et 14h »
        fun timeOf(h: String, m: String?, suffix: String = ""): LocalTime? {
            var hh = h.toIntOrNull() ?: return null
            val mm = m?.toIntOrNull() ?: 0
            if (suffix.contains("soir") || suffix.contains("apres") || suffix.contains("aprem")) { if (hh in 1..11) hh += 12 }
            if (hh == 24) hh = 0
            if (hh !in 0..23 || mm !in 0..59) return null
            return LocalTime.of(hh, mm)
        }
        val TW = "(?:$T|(midi|minuit))"
        fun tw(m: MatchResult, i: Int): LocalTime? = when {
            m.groups[i + 2] != null -> if (m.groupValues[i + 2] == "midi") LocalTime.NOON else LocalTime.MIDNIGHT
            else -> timeOf(m.groupValues[i], m.groups[i + 1]?.value)
        }
        ctx.find(re("$START(?:de|entre|des)?\\s*$TW\\s*(?:a|-|–|jusqu'a|et)\\s*$TW$END")) { m ->
            val a = tw(m, 1); val b = tw(m, 4)
            if (a != null && b != null) { time = a; endTime = b; true } else false
        }
        // « pendant 2 h », « pour 30 min », « durée 1h30 », « (45 min) »
        ctx.find(re("$START(?:pendant|durant|pour|duree\\s*:?)\\s+(?:(une demi-heure|une heure et demie|une heure)|(\\d{1,2})\\s*(h|heures?|min|minutes?|mn)\\s*(\\d{2})?)$END")) { m ->
            duration = when {
                m.groups[1] != null -> when (m.groupValues[1]) { "une demi-heure" -> 30; "une heure et demie" -> 90; else -> 60 }
                m.groupValues[3].startsWith("h") -> m.groupValues[2].toInt() * 60 + (m.groups[4]?.value?.toInt() ?: 0)
                else -> m.groupValues[2].toInt()
            }
            true
        } || ctx.find(re("\\(\\s*(\\d{1,2})\\s*(h|min|mn)\\s*(\\d{2})?\\s*\\)")) { m ->
            duration = if (m.groupValues[2] == "h") m.groupValues[1].toInt() * 60 + (m.groups[3]?.value?.toInt() ?: 0) else m.groupValues[1].toInt()
            true
        }
        if (time == null) {
            // « à 9h30 », « 14:00 », « 8h du matin », « 3h de l'après-midi »
            ctx.find(re("$START(?:a|vers|des|pour|avant)?\\s*$T(\\s*(?:du matin|du soir|de l'apres[- ]midi|de l'aprem))?$END")) { m ->
                timeOf(m.groupValues[1], m.groups[2]?.value, m.groups[3]?.value.orEmpty())?.let { time = it; true } ?: false
            } ||
            ctx.find(re("$START(?:a|vers|pour)?\\s*(midi|minuit)(?:\\s+(et demi|trente|et quart|moins le quart))?$END")) { m ->
                val base = if (m.groupValues[1] == "midi") LocalTime.NOON else LocalTime.MIDNIGHT
                time = when (m.groups[2]?.value) { "et demi", "trente" -> base.plusMinutes(30); "et quart" -> base.plusMinutes(15); "moins le quart" -> base.minusMinutes(15); else -> base }
                true
            } ||
            // « à 9 » seulement en fin de phrase (sinon « à 2 rues d'ici »…)
            ctx.find(re("${START}a\\s+(\\d{1,2})\\s*$")) { m -> m.groupValues[1].toInt().takeIf { it in 7..22 }?.let { time = LocalTime.of(it, 0); true } ?: false }
        }

        // ---- Dates
        fun setDate(d: LocalDate?): Boolean { if (d == null) return false; date = d; return true }

        // « du 3 au 5 mars », « du lundi au mercredi »
        ctx.find(re("${START}du\\s+$DAYNUM(?:\\s+$MONTH)?\\s+au\\s+$DAYNUM\\s+$MONTH(?:\\s+(\\d{4}))?$END")) { m ->
            val m2 = monthOf(m.groupValues[4]); val y = m.groups[5]?.value?.toInt()
            val m1 = m.groups[2]?.value?.let(::monthOf) ?: m2
            val end = dateFrom(today, dayNum(m.groupValues[3]), m2, y) ?: return@find false
            val start = runCatching { LocalDate.of(end.year, m1, dayNum(m.groupValues[1])) }.getOrNull()?.let { if (it > end) it.minusYears(1) else it } ?: return@find false
            date = start; endDate = end; true
        } ||
        ctx.find(re("${START}du\\s+$WD\\s+au\\s+$WD(?:\\s+prochains?)?$END")) { m ->
            val a = nextWeekday(today, weekdayOf(m.groupValues[1]), allowToday = false)
            var b = a.with(TemporalAdjusters.nextOrSame(weekdayOf(m.groupValues[2])))
            if (b < a) b = b.plusWeeks(1)
            date = a; endDate = b; true
        }

        if (date == null) {
            // Jours relatifs
            ctx.find(re("$START${PRE}(aujourd'hui|aujourdhui|auj)$END")) { setDate(today) } ||
            ctx.find(re("$START${PRE}apres[- ]demain$END")) { setDate(today.plusDays(2)) } ||
            ctx.find(re("$START${PRE}demain$END")) { setDate(today.plusDays(1)) } ||
            // « dans 3 jours », « dans une semaine », « dans 2 mois »
            ctx.find(re("${START}dans\\s+$NUM_WORDS\\s+(jours?|semaines?|mois|ans?)$END")) { m ->
                val n = numWord(m.groupValues[1]).toLong()
                setDate(when (m.groupValues[2].take(2)) { "jo" -> today.plusDays(n); "se" -> today.plusWeeks(n); "mo" -> today.plusMonths(n); else -> today.plusYears(n) })
            } ||
            // Date complète : « 22/12 », « 22/12/2027 », « le 3.01 », « 16-12 »
            ctx.find(re("$START${PRE}(?:$WD\\s+)?(?:le\\s+)?(\\d{1,2})[/.-](\\d{1,2})(?:[/.-](\\d{2,4}))?$END")) { m ->
                val y = m.groups[4]?.value?.toInt()?.let { if (it < 100) 2000 + it else it }
                setDate(dateFrom(today, m.groupValues[2].toInt(), m.groupValues[3].toInt(), y))
            } ||
            // « 22 décembre », « mardi 1er avril 2027 », « le premier mai »
            ctx.find(re("$START${PRE}(?:$WD\\s+)?(?:le\\s+)?$DAYNUM\\s+$MONTH(?:\\s+(\\d{4}))?$END")) { m ->
                val d = dateFrom(today, dayNum(m.groupValues[2]), monthOf(m.groupValues[3]), m.groups[4]?.value?.toInt()) ?: return@find false
                m.groups[1]?.value?.let { wdName ->
                    val wd = weekdayOf(wdName)
                    if (d.dayOfWeek != wd) hints += "Attention : le ${Fmt.date(d)} est un ${Fmt.weekdayName(d.dayOfWeek)}, pas un $wdName."
                }
                setDate(d)
            } ||
            // « mardi 22 » : le prochain mardi qui tombe un 22
            ctx.find(re("$START${PRE}(?:$WD|$WD_ABBR)\\s+$DAYNUM$END(?!\\s*(?:h|:|/|\\.\\d|heures?|min))")) { m ->
                val wd = weekdayOf(m.groups[1]?.value ?: m.groupValues[2])
                val n = dayNum(m.groupValues[3])
                if (n !in 1..31) return@find false
                val plain = nextDayOfMonth(today, n)
                val match = generateSequence(YearMonth.from(today)) { it.plusMonths(1) }.take(28)
                    .mapNotNull { ym -> if (n <= ym.lengthOfMonth()) ym.atDay(n) else null }
                    .firstOrNull { it >= today && it.dayOfWeek == wd } ?: return@find false
                if (plain != null && plain != match)
                    hints += "Le prochain ${if (n == 1) "1er" else n.toString()} (${Fmt.dayShort(plain).lowercase()}) n'est pas un ${Fmt.weekdayName(wd)} : c'est donc le ${Fmt.dayLong(match, today).lowercase()}."
                setDate(match)
            } ||
            // « le 22 du mois prochain »
            ctx.find(re("$START${PRE}$DAYNUM\\s+du mois prochain$END")) { m ->
                val ym = YearMonth.from(today).plusMonths(1)
                val n = dayNum(m.groupValues[1])
                setDate(if (n <= ym.lengthOfMonth()) ym.atDay(n) else null)
            } ||
            // « le 22 » : le prochain 22
            ctx.find(re("$START(?:(?:pour|ce|des|jusqu'au|avant)\\s+)*le\\s+$DAYNUM$END(?!\\s*(?:h|:|/|heures?|min|\\d))")) { m ->
                setDate(nextDayOfMonth(today, dayNum(m.groupValues[1])))
            } ||
            // « lundi et jeudi » sans « tous les » : le premier, avec une précision
            ctx.find(re("$START${PRE}$WD\\s*(?:et|,|ou)\\s*(?:le\\s+)?$WD$END")) { m ->
                val a = weekdayOf(m.groupValues[1]); val b = weekdayOf(m.groupValues[2])
                val da = nextWeekday(today, a, allowToday = false); val db = nextWeekday(today, b, allowToday = false)
                val first = if (da <= db) m.groupValues[1] else m.groupValues[2]
                val second = if (da <= db) m.groupValues[2] else m.groupValues[1]
                hints += "Seul le $first est retenu. Pour chaque semaine, écrivez « tous les ${first}s et ${second}s »."
                setDate(minOf(da, db))
            } ||
            // Jours de la semaine : « lundi », « le lundi », « ce lundi », « lundi prochain », « lundi en huit »
            ctx.find(re("$START${PRE}$WD(?:\\s+(prochain|suivant|qui vient|d'apres|en huit|de la semaine prochaine))?(?:\\s+(matin|midi|apres[- ]midi|aprem|soir))?$END")) { m ->
                val wd = weekdayOf(m.groupValues[1])
                val thisWord = re("\\b(ce|cet|cette)\\s+$").containsMatchIn(ctx.folded.substring(0, m.groups[1]!!.range.first))
                var d = nextWeekday(today, wd, allowToday = thisWord)
                when (m.groups[2]?.value) {
                    "d'apres", "en huit" -> d = d.plusWeeks(1)
                    "de la semaine prochaine" -> d = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).with(TemporalAdjusters.nextOrSame(wd))
                }
                m.groups[3]?.value?.let { partOfDay = partTime(it) }
                setDate(d)
            } ||
            // « la semaine prochaine », « le mois prochain », « l'année prochaine », « ce week-end »
            ctx.find(re("$START${PRE}(semaine prochaine|mois prochain|annee prochaine|week-?end(?: prochain)?|we)$END")) { m ->
                val v = m.groupValues[1]
                when {
                    v.startsWith("semaine") -> { dateIsGuess = true; setDate(today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))) }
                    v.startsWith("mois") -> { dateIsGuess = true; setDate(today.plusMonths(1).withDayOfMonth(1)) }
                    v.startsWith("annee") -> { dateIsGuess = true; setDate(today.plusYears(1).withDayOfYear(1)) }
                    else -> { val sat = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)); date = sat; endDate = sat.plusDays(1); true }
                }
            } ||
            // « début janvier », « mi-mars », « fin juin », « en août »
            ctx.find(re("$START(debut|mi-?|fin|en|courant)\\s*$MONTH(?:\\s+(\\d{4}))?$END")) { m ->
                val mo = monthOf(m.groupValues[2])
                val y = m.groups[3]?.value?.toInt()
                val first = dateFrom(today.withDayOfMonth(1), 1, mo, y) ?: return@find false
                val ym = YearMonth.from(first)
                dateIsGuess = true
                setDate(when (m.groupValues[1].take(2)) { "mi" -> ym.atDay(15); "fi" -> ym.atEndOfMonth(); else -> first }.let { if (it < today && y == null) it.plusYears(1) else it })
            } ||
            // Fêtes
            ctx.find(re("$START${PRE}(noel|reveillon|nouvel an|jour de l'an|saint[- ]valentin|toussaint|fete de la musique|halloween|paques|lundi de paques|ascension|pentecote|fete nationale)$END")) { m ->
                setDate(holiday(m.groupValues[1], today))
            }
        }

        // ---- Moments de la journée : « ce soir », « demain matin », « le matin »
        if (time == null) {
            ctx.find(re("$START(?:ce|cet|cette|le|l'|en|dans l')?\\s*(matin|matinee|midi|apres[- ]midi|aprem|soir|soiree|nuit)$END")) { m ->
                val thisOne = re("^(ce|cet|cette)\\b").containsMatchIn(m.value.trim())
                if (thisOne && date == null) date = today
                partOfDay = partTime(m.groupValues[1])
                true
            }
            if (partOfDay != null) time = partOfDay
        } else {
            // Heure déjà donnée : « ce soir 20h45 », « ce soir à 8h » (= 20 h), « demain matin 9h »
            ctx.find(re("$START(?:ce|cet|cette)?\\s*(matin|apres[- ]midi|aprem|soir|nuit)$END")) { m ->
                if (date == null && re("^(ce|cet|cette)\\b").containsMatchIn(m.value.trim())) date = today
                val t = time!!
                if (m.groupValues[1] != "matin" && m.groupValues[1] != "nuit" && t.hour in 1..11) {
                    time = t.plusHours(12)
                    // « de 8h à 10h ce soir » : la fin aussi
                    endTime = endTime?.let { if (it.hour in 1..11) it.plusHours(12) else it }
                }
                true
            }
        }

        // ---- Heure sans date : aujourd'hui, ou demain si l'heure est passée
        if (date == null && time != null) {
            date = if (time!! > now.toLocalTime()) today else today.plusDays(1)
            dateIsGuess = true
        }
        // Répétition sans date : à partir d'aujourd'hui
        if (date == null && rrule != null) date = today
        if (endDate != null && date != null && endDate!! < date!!) endDate = null

        // ---- Précisions utiles
        val d = date
        if (d != null && d.year == today.year && d.month != today.month && ChronoUnit.DAYS.between(today, d) < 45 && hints.isEmpty() && !dateIsGuess)
            hints += if (YearMonth.from(d) == YearMonth.from(today).plusMonths(1)) "C'est le mois prochain : ${Fmt.dayLong(d, today).lowercase()}." else "En ${Fmt.month(d)}."
        if (d != null && d.year != today.year && hints.isEmpty() && ChronoUnit.DAYS.between(today, d) < 60)
            hints += "C'est l'année prochaine : ${Fmt.dayLong(d, today).lowercase()}."

        /** Cherche dans le texte d'origine (majuscules utiles), sans déborder sur ce qui est déjà compris. */
        fun findRaw(r: Regex, onMatch: (MatchResult) -> Boolean): Boolean {
            val masked = String(CharArray(text.length) { if (ctx.used[it]) '\u0001' else text[it] })
            for (m in r.findAll(masked)) if (ctx.free(m.range) && onMatch(m)) { ctx.take(m.range); return true }
            return false
        }

        // ---- Départ : « depuis Hyères », « au départ de Toulon », « en partant de la gare », « depuis ici »
        var departure = ""
        val fromWords = "(?i:depuis|au d[ée]part d[e']|d[ée]part d[e']|en partant d[e'])"
        val said = ctx.find(re("$START(?:depuis|au depart de|depart de|en partant de)\\s+(ma position|ici|chez moi|la maison|mon domicile)$END")) { m ->
            departure = if (m.groupValues[1] in setOf("ma position", "ici")) "Ma position" else ""
            true
        } || findRaw(re("(?<![\\p{L}\\d])$fromWords\\s*($NAME)")) { m -> departure = m.groupValues[1].trim(); true } ||
            findRaw(re("(?<![\\p{L}\\d])$fromWords\\s*([^,;\\u0001]+)")) { m ->
                departure = m.groupValues[1].trim().trimEnd('.', ' ')
                departure.isNotEmpty()
            }

        // ---- « de Lyon à Paris », « du Mans au Havre », « de chez moi à Nice » : départ et lieu d'un coup
        if (!said && location.isEmpty()) {
            val to = "(à|a|au|aux|jusqu'à|jusqu’à|jusqu'a|jusqu'au|jusqu’au|vers|→|->)"
            val trip = re("$START(?:${Villes.TRIP})$END").containsMatchIn(ctx.folded)
            fun refused(m: MatchResult) = ctx.folded.substring(0, m.range.first).trimEnd().takeLastWhile { it.isLetter() } in Villes.notFrom
            // De chez soi : le départ habituel (vide)
            ctx.find(re("${START}de\\s+(?:chez moi|la maison|mon domicile)(?=\\s+$to\\s)")) { true } ||
                ctx.find(re("$START(?:d'ici|de ma position)(?=\\s+$to\\s)")) { departure = "Ma position"; true } ||
                findRaw(re("(?<![\\p{L}\\d])([Dd]e|[Dd]u|[Dd]['’])\\s*($NAME)\\s+$to\\s+($NAME)")) { m ->
                    val a = Villes.placeName(m.groupValues[1], m.groupValues[2].trim())
                    if (refused(m) || !(trip || Villes.isPlace(a))) return@findRaw false
                    departure = a; location = Villes.placeName(m.groupValues[3], m.groupValues[4].trim()); true
                } ||
                // Tout en minuscules : seulement entre deux villes connues
                ctx.find(re("$START(de|du|d')\\s*${Villes.all}$END\\s+$to\\s+${Villes.all}$END(?!-)")) { m ->
                    if (refused(m)) return@find false
                    departure = Villes.placeName(m.groupValues[1], text.substring(m.groups[2]!!.range))
                    location = Villes.placeName(m.groupValues[3], text.substring(m.groups[4]!!.range)); true
                }
        }

        // ---- Lieu sans « @ » : « à Nice », « au Cabinet Martin » (un nom avec une majuscule)
        if (location.isEmpty()) findRaw(re("(?<![\\p{L}\\d])(à|a|au|aux|À|A|Au)\\s+($NAME)")) { m ->
            location = Villes.placeName(m.groupValues[1], m.groupValues[2].trim()); true
        } || ctx.find(re("$START(a|au|aux)\\s+${Villes.sure}$END(?!-)")) { m -> // « à paris » : une ville connue
            location = Villes.placeName(m.groupValues[1], text.substring(m.groups[2]!!.range)); true
        }

        // ---- Façon d'y aller : « à pied », « à vélo », « en voiture » (seulement avec un lieu ou un départ : « Course à pied » reste un titre)
        var travelMode = ""
        if (location.isNotEmpty() || departure.isNotEmpty()) ctx.find(re("$START(?:a|en)\\s+(pied|velo|bicyclette|voiture)$END")) { m ->
            travelMode = when (m.groupValues[1]) { "pied" -> "foot"; "voiture" -> "car"; else -> "bike" }; true
        }

        // ---- Titre : ce qui reste
        val title = cleanTitle(text, ctx.used)
        val rest = ctx.spans.sortedBy { it.first }.joinToString(" ") { text.substring(it).trim() }
        return Parsed(title, date, time, endTime, endDate, duration, rrule, reminder, location, hints, ctx.spans.sortedBy { it.first }, rest, departure, travelMode)
    }

    private fun partTime(s: String): LocalTime = when (s.take(3)) {
        "mat" -> LocalTime.of(9, 0)
        "mid" -> LocalTime.NOON
        "apr" -> LocalTime.of(14, 0)
        "soi" -> LocalTime.of(19, 0)
        "nui" -> LocalTime.of(22, 0)
        else -> LocalTime.of(9, 0)
    }

    /** Prochain [wd] ; aujourd'hui compris seulement si [allowToday] (« ce lundi »). */
    fun nextWeekday(today: LocalDate, wd: DayOfWeek, allowToday: Boolean): LocalDate =
        if (allowToday) today.with(TemporalAdjusters.nextOrSame(wd)) else today.with(TemporalAdjusters.next(wd))

    /** Prochain jour n° [n] (ce mois-ci s'il n'est pas passé, sinon le suivant qui l'a). */
    fun nextDayOfMonth(today: LocalDate, n: Int): LocalDate? {
        if (n !in 1..31) return null
        var ym = YearMonth.from(today)
        repeat(13) {
            if (n <= ym.lengthOfMonth()) { val d = ym.atDay(n); if (d >= today) return d }
            ym = ym.plusMonths(1)
        }
        return null
    }

    /** Jour [d]/[m] de l'année [y], ou la prochaine fois qu'il arrive. */
    private fun dateFrom(today: LocalDate, d: Int, m: Int, y: Int?): LocalDate? {
        if (m !in 1..12) return null
        if (y != null) return runCatching { LocalDate.of(y, m, d) }.getOrNull()
        for (k in 0..4) {
            val year = today.year + k
            val v = runCatching { LocalDate.of(year, m, d) }.getOrNull() ?: continue
            if (v >= today) return v
        }
        return null
    }

    private fun holiday(name: String, today: LocalDate): LocalDate? {
        fun next(f: (Int) -> LocalDate?): LocalDate? = (0..2).firstNotNullOfOrNull { k -> f(today.year + k)?.takeIf { it >= today } }
        return when (name) {
            "noel" -> next { LocalDate.of(it, 12, 25) }
            "reveillon" -> next { LocalDate.of(it, 12, 31) }
            "nouvel an", "jour de l'an" -> next { LocalDate.of(it, 1, 1) }
            "saint-valentin", "saint valentin" -> next { LocalDate.of(it, 2, 14) }
            "toussaint" -> next { LocalDate.of(it, 11, 1) }
            "fete de la musique" -> next { LocalDate.of(it, 6, 21) }
            "fete nationale" -> next { LocalDate.of(it, 7, 14) }
            "halloween" -> next { LocalDate.of(it, 10, 31) }
            "paques" -> next { Holidays.easter(it) }
            "lundi de paques" -> next { Holidays.easter(it).plusDays(1) }
            "ascension" -> next { Holidays.easter(it).plusDays(39) }
            "pentecote" -> next { Holidays.easter(it).plusDays(49) }
            else -> null
        }
    }

    /** Le titre : le texte sans les parties comprises, sans petits mots orphelins, avec une majuscule. */
    fun cleanTitle(text: String, used: BooleanArray): String {
        val sb = StringBuilder()
        for (i in text.indices) sb.append(if (used[i]) ' ' else text[i])
        // Petits mots orphelins là où l'on a retiré une date (« Dîner , avec Paul » → « Dîner avec Paul »)
        var words = sb.toString().split(re("\\s+")).filter { it.isNotEmpty() }
        fun isDangling(w: String) = fold(w) in dangling.map(::fold)
        var changed = true
        while (changed && words.isNotEmpty()) {
            changed = false
            if (isDangling(words.last())) { words = words.dropLast(1); changed = true }
            else if (words.size > 1 && isDangling(words.first()) && words.first() in setOf(",", "-", "–", ":", ";", "·")) { words = words.drop(1); changed = true }
        }
        // Ponctuation collée à la fin (« Dentiste, »)
        val t = words.joinToString(" ").trim().trimEnd(',', ';', ':', '-', '–', '·').trim()
        return t.replaceFirstChar { it.uppercase() }
    }
}
