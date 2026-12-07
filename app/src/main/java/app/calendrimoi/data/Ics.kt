package app.calendrimoi.data

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Fichiers iCalendar (.ics) : ce qu'exportent et lisent Google Agenda, Proton Calendar et Calendrier d'Apple.
 * Les heures sont ramenées au fuseau du téléphone.
 */
object Ics {
    data class Result(val name: String?, val color: Int?, val events: List<Event>, val skipped: Int)

    private val BASIC_DT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val BASIC_D = DateTimeFormatter.BASIC_ISO_DATE

    private class Prop(val name: String, val params: Map<String, String>, val value: String)

    /** Lignes « dépliées » (une ligne qui commence par une espace continue la précédente). */
    private fun unfold(text: String): List<String> {
        val out = ArrayList<String>()
        for (raw in text.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            if ((raw.startsWith(" ") || raw.startsWith("\t")) && out.isNotEmpty()) out[out.lastIndex] = out.last() + raw.substring(1)
            else if (raw.isNotEmpty()) out += raw
        }
        return out
    }

    private fun prop(line: String): Prop? {
        // Le « : » qui sépare la valeur est le premier hors guillemets
        var inQuotes = false
        var colon = -1
        for (i in line.indices) {
            val ch = line[i]
            if (ch == '"') inQuotes = !inQuotes
            else if (ch == ':' && !inQuotes) { colon = i; break }
        }
        if (colon <= 0) return null
        val head = line.substring(0, colon)
        val parts = head.split(';')
        val params = parts.drop(1).mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].uppercase() to it[1].trim('"') } }.toMap()
        return Prop(parts[0].uppercase(), params, line.substring(colon + 1))
    }

    fun unescape(s: String) = s.replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")
    fun escape(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\\n").replace("\n", "\\n")

    private fun zoneOf(tzid: String?, zone: ZoneId): ZoneId {
        if (tzid.isNullOrBlank()) return zone
        val id = tzid.trim('/').let { if (it.contains("/") && it.count { c -> c == '/' } > 1) it.substringAfter('/').let { s -> if (runCatching { ZoneId.of(s) }.isSuccess) s else it } else it }
        runCatching { return ZoneId.of(id) }
        // Noms Windows (Outlook) les plus courants
        return when {
            tzid.contains("Romance") || tzid.contains("W. Europe") || tzid.contains("Central Europe") -> ZoneId.of("Europe/Paris")
            tzid.contains("GMT Standard") -> ZoneId.of("Europe/London")
            tzid.contains("UTC", true) -> ZoneOffset.UTC
            else -> zone
        }
    }

    /** Lit une date ou date-heure iCal ; renvoie (heure locale, journée entière ?). */
    private fun dateTime(p: Prop, zone: ZoneId): Pair<LocalDateTime, Boolean>? {
        val v = p.value.trim()
        return runCatching {
            if (p.params["VALUE"] == "DATE" || (v.length == 8 && v.all { it.isDigit() })) LocalDate.parse(v.take(8), BASIC_D).atStartOfDay() to true
            else if (v.endsWith("Z")) Instant.from(BASIC_DT.withZone(ZoneOffset.UTC).parse(v.removeSuffix("Z").take(15))).atZone(zone).toLocalDateTime() to false
            else LocalDateTime.parse(v.take(15), BASIC_DT).atZone(zoneOf(p.params["TZID"], zone)).withZoneSameInstant(zone).toLocalDateTime() to false
        }.getOrNull()
    }

    /** Durée iCal : « PT1H30M », « P1D », « -PT15M », « P1W ». */
    fun duration(s: String): Duration? {
        val m = Regex("""([+-])?P(?:(\d+)W)?(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?""").matchEntire(s.trim().uppercase()) ?: return null
        fun g(i: Int) = m.groups[i]?.value?.toLong() ?: 0
        val d = Duration.ofDays(g(2) * 7 + g(3)).plusHours(g(4)).plusMinutes(g(5)).plusSeconds(g(6))
        return if (m.groups[1]?.value == "-") d.negated() else d
    }

    fun parse(text: String, zone: ZoneId = ZoneId.systemDefault()): Result {
        var calName: String? = null
        var calColor: Int? = null
        val events = ArrayList<Event>()
        /** Occurrences modifiées à part (RECURRENCE-ID) : on retire leur date de la série. */
        val overridden = HashMap<String, MutableSet<LocalDate>>()
        var skipped = 0

        var inEvent = false
        var inAlarm = false
        var props = ArrayList<Prop>()
        val alarms = ArrayList<Int>()
        var depth = 0

        fun finish() {
            val get = { n: String -> props.firstOrNull { it.name == n } }
            val startP = get("DTSTART") ?: run { skipped++; return }
            val (start, allDay) = dateTime(startP, zone) ?: run { skipped++; return }
            if (get("STATUS")?.value?.uppercase() == "CANCELLED") { skipped++; return }
            val end = get("DTEND")?.let { dateTime(it, zone)?.first }
                ?: get("DURATION")?.let { duration(it.value) }?.let { start.plus(it) }
                ?: if (allDay) start.plusDays(1) else start
            val uid = get("UID")?.value?.trim().orEmpty().ifEmpty { Event.newUid() }
            val recurrenceId = get("RECURRENCE-ID")?.let { dateTime(it, zone)?.first }
            val exdates = props.filter { it.name == "EXDATE" }.flatMap { p ->
                p.value.split(',').mapNotNull { v -> dateTime(Prop("EXDATE", p.params, v), zone)?.first?.toLocalDate() }
            }.toSet()
            if (recurrenceId != null) overridden.getOrPut(uid) { HashSet() } += recurrenceId.toLocalDate()
            events += Event(
                calendarId = 0,
                uid = if (recurrenceId != null) "$uid#${recurrenceId}" else uid,
                title = unescape(get("SUMMARY")?.value.orEmpty()).trim(),
                location = unescape(get("LOCATION")?.value.orEmpty()).trim(),
                notes = unescape(get("DESCRIPTION")?.value.orEmpty()).trim(),
                allDay = allDay,
                start = start,
                end = if (end <= start) (if (allDay) start.plusDays(1) else start) else end,
                rrule = if (recurrenceId == null) get("RRULE")?.value?.trim().orEmpty().takeIf { Rrule.parse(it) != null }.orEmpty() else "",
                exdates = exdates,
                reminders = alarms.distinct().sorted(),
                color = get("COLOR")?.value?.let(::cssColor),
            )
        }

        for (line in unfold(text)) {
            val p = prop(line) ?: continue
            when {
                p.name == "BEGIN" && p.value.equals("VEVENT", true) -> { inEvent = true; props = ArrayList(); alarms.clear() }
                p.name == "END" && p.value.equals("VEVENT", true) -> { if (inEvent) finish(); inEvent = false }
                p.name == "BEGIN" && p.value.equals("VALARM", true) -> inAlarm = true
                p.name == "END" && p.value.equals("VALARM", true) -> inAlarm = false
                p.name == "BEGIN" -> depth++
                p.name == "END" -> depth--
                inAlarm -> if (p.name == "TRIGGER" && p.params["VALUE"] != "DATE-TIME" && p.params["RELATED"] != "END") {
                    duration(p.value)?.let { alarms += (-it.toMinutes()).toInt() }
                }
                inEvent -> props += p
                p.name == "X-WR-CALNAME" || (p.name == "NAME" && calName == null) -> calName = unescape(p.value).trim()
                p.name == "X-APPLE-CALENDAR-COLOR" || p.name == "COLOR" -> calColor = cssColor(p.value)
            }
        }
        val out = events.map { e ->
            val ov = overridden[e.uid]
            if (ov != null && e.recurring) e.copy(exdates = e.exdates + ov) else e
        }
        return Result(calName, calColor, out, skipped)
    }

    /** « #RRGGBB » ou un nom de couleur CSS courant. */
    fun cssColor(v: String): Int? {
        val s = v.trim().lowercase()
        if (Regex("#[0-9a-f]{6}([0-9a-f]{2})?").matches(s)) return (0xFF000000 or s.substring(1, 7).toLong(16)).toInt()
        return when (s) {
            "red" -> CalColors.all[6]; "orange" -> CalColors.all[5]; "yellow", "gold" -> CalColors.all[4]; "green" -> CalColors.all[3]
            "blue" -> CalColors.all[1]; "purple" -> CalColors.all[8]; "teal" -> CalColors.all[2]; "brown" -> CalColors.all[9]
            else -> null
        }
    }

    /** Écrit un fichier .ics (pour Proton Calendar, Apple, Google, ou l'envoyer à quelqu'un). */
    fun write(name: String, events: List<Event>, zone: ZoneId = ZoneId.systemDefault(), color: Int? = null): String {
        val sb = StringBuilder()
        fun line(s: String) {
            // Lignes de 75 octets au plus, repliées
            val bytes = s.toByteArray()
            if (bytes.size <= 75) { sb.append(s).append("\r\n"); return }
            var cur = StringBuilder(); var size = 0; var first = true
            for (ch in s) {
                val n = ch.toString().toByteArray().size
                if (size + n > (if (first) 75 else 74)) { sb.append(if (first) "" else " ").append(cur).append("\r\n"); cur = StringBuilder(); size = 0; first = false }
                cur.append(ch); size += n
            }
            sb.append(if (first) "" else " ").append(cur).append("\r\n")
        }
        val stamp = LocalDateTime.now(ZoneOffset.UTC).format(BASIC_DT) + "Z"
        line("BEGIN:VCALENDAR")
        line("VERSION:2.0")
        line("PRODID:-//Calendrimoi//FR")
        line("CALSCALE:GREGORIAN")
        line("METHOD:PUBLISH")
        line("X-WR-CALNAME:" + escape(name))
        line("X-WR-TIMEZONE:" + zone.id)
        if (color != null) line("X-APPLE-CALENDAR-COLOR:" + String.format("#%06X", color and 0xFFFFFF))
        for (e in events) {
            line("BEGIN:VEVENT")
            line("UID:" + e.uid)
            line("DTSTAMP:$stamp")
            if (e.allDay) {
                line("DTSTART;VALUE=DATE:" + e.start.toLocalDate().format(BASIC_D))
                line("DTEND;VALUE=DATE:" + e.end.toLocalDate().let { if (it <= e.start.toLocalDate()) e.start.toLocalDate().plusDays(1) else it }.format(BASIC_D))
            } else {
                line("DTSTART;TZID=${zone.id}:" + e.start.format(BASIC_DT))
                line("DTEND;TZID=${zone.id}:" + e.end.format(BASIC_DT))
            }
            line("SUMMARY:" + escape(e.title))
            if (e.location.isNotBlank()) line("LOCATION:" + escape(e.location))
            if (e.notes.isNotBlank()) line("DESCRIPTION:" + escape(e.notes))
            if (e.rrule.isNotBlank()) line("RRULE:" + e.rrule)
            if (e.exdates.isNotEmpty()) {
                if (e.allDay) line("EXDATE;VALUE=DATE:" + e.exdates.sorted().joinToString(",") { it.format(BASIC_D) })
                else line("EXDATE;TZID=${zone.id}:" + e.exdates.sorted().joinToString(",") { it.atTime(e.start.toLocalTime()).format(BASIC_DT) })
            }
            for (r in e.reminders) {
                line("BEGIN:VALARM")
                line("ACTION:DISPLAY")
                line("DESCRIPTION:" + escape(e.title))
                line("TRIGGER:" + trigger(r))
                line("END:VALARM")
            }
            line("END:VEVENT")
        }
        line("END:VCALENDAR")
        return sb.toString()
    }

    /** Minutes avant → « -PT15M », « -P1D », « PT9H » (après le début). */
    fun trigger(minutesBefore: Int): String {
        val neg = minutesBefore > 0
        var m = kotlin.math.abs(minutesBefore)
        if (m == 0) return "PT0M"
        val d = m / (24 * 60); m %= 24 * 60
        val h = m / 60; val mi = m % 60
        val sb = StringBuilder(if (neg) "-P" else "P")
        if (d > 0) sb.append(d).append('D')
        if (h > 0 || mi > 0) { sb.append('T'); if (h > 0) sb.append(h).append('H'); if (mi > 0) sb.append(mi).append('M') }
        return sb.toString()
    }

    /** Petite fiche texte d'un évènement (à coller dans un message). */
    fun text(o: Occ): String = buildString {
        append(o.title)
        append("\n").append(Fmt.full(o.allDay, o.start, o.end))
        if (o.event.location.isNotBlank()) append("\n").append(o.event.location)
        o.event.rule?.let { append("\n").append(it.describe(o.event.start.toLocalDate())) }
        if (o.event.notes.isNotBlank()) append("\n\n").append(o.event.notes)
    }
}
