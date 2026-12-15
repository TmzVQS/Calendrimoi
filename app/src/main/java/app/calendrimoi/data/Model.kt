package app.calendrimoi.data

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

/** D'où vient un calendrier. */
enum class CalKind {
    /** Calendrier de Calendrimoi, sur ce téléphone seulement. */
    LOCAL,
    /** Lié à un agenda du téléphone (compte Google, iCloud par DAVx5…) : synchronisé dans les deux sens. */
    DEVICE,
    /** Abonnement à une adresse iCal (Google, Proton, iCloud) : lecture seule, rafraîchi tout seul. */
    SUBSCRIPTION,
}

data class Cal(
    val id: Long = 0,
    val name: String,
    val color: Int,
    val kind: CalKind = CalKind.LOCAL,
    /** DEVICE : identifiant de l'agenda Android ; SUBSCRIPTION : adresse https. */
    val source: String = "",
    /** Compte d'origine (« prenom@gmail.com », « Proton », « iCloud »…), pour l'affichage et pour relier après restauration. */
    val account: String = "",
    val visible: Boolean = true,
    val readOnly: Boolean = false,
    val lastSync: Long = 0,
    val syncError: String = "",
    val position: Int = 0,
) {
    val canEdit: Boolean get() = !readOnly && kind != CalKind.SUBSCRIPTION
    val origin: String get() = when (kind) {
        CalKind.LOCAL -> "Sur ce téléphone"
        CalKind.DEVICE -> account.ifBlank { "Agenda du téléphone" }
        CalKind.SUBSCRIPTION -> "Abonnement" + if (account.isNotBlank()) " · $account" else ""
    }
}

/**
 * Un évènement. Les heures sont celles du téléphone (fuseau local).
 * Journée entière : [start] à minuit, [end] = minuit du lendemain du dernier jour (exclu, comme dans iCal).
 */
data class Event(
    val id: Long = 0,
    val calendarId: Long,
    val uid: String = newUid(),
    val title: String,
    val location: String = "",
    val notes: String = "",
    val allDay: Boolean = false,
    val start: LocalDateTime,
    val end: LocalDateTime,
    /** Règle de répétition au format iCal (« FREQ=WEEKLY;BYDAY=MO »), vide sinon. */
    val rrule: String = "",
    /** Jours retirés d'une série (occurrence supprimée ou modifiée à part). */
    val exdates: Set<LocalDate> = emptySet(),
    /** Rappels, en minutes avant le début (négatif = après, utile en journée entière : -540 = le jour même à 9 h). */
    val reminders: List<Int> = emptyList(),
    /** Identifiant dans l'agenda du téléphone (calendriers liés). */
    val externalId: Long? = null,
    /** Modifié ici et pas encore envoyé à l'agenda du téléphone. */
    val dirty: Boolean = false,
    val updated: Long = System.currentTimeMillis(),
    /** Couleur propre (sinon celle du calendrier). */
    val color: Int? = null,
    /** Lieu de départ, pour estimer le temps de trajet jusqu'à [location] (propre à Calendrimoi). */
    val departure: String = "",
    /** Façon d'y aller : « car », « bike », « foot » (vide = celle des Réglages). */
    val travelMode: String = "",
) {
    val duration: Duration get() = Duration.between(start, end).let { if (it.isNegative) Duration.ZERO else it }
    val recurring: Boolean get() = rrule.isNotBlank()
    val rule: Rrule? get() = if (rrule.isBlank()) null else Rrule.parse(rrule)

    /** Débuts des occurrences qui touchent la période [from]..[to] (jours inclus). */
    fun occurrenceStarts(from: LocalDate, to: LocalDate): List<LocalDateTime> {
        val spanDays = ChronoUnit.DAYS.between(start.toLocalDate(), (if (allDay) end.minusDays(1) else end.minusNanos(1)).toLocalDate()).coerceAtLeast(0)
        val r = rule
        if (r == null) {
            val last = start.toLocalDate().plusDays(spanDays)
            return if (start.toLocalDate() <= to && last >= from) listOf(start) else emptyList()
        }
        return r.dates(start.toLocalDate(), from.minusDays(spanDays), to)
            .filter { it !in exdates }
            .map { it.atTime(start.toLocalTime()) }
    }

    companion object {
        fun newUid(): String = UUID.randomUUID().toString() + "@calendrimoi"
    }
}

/** Une occurrence affichée (une date précise d'un évènement, répété ou non). */
data class Occ(val event: Event, val cal: Cal, val start: LocalDateTime, val end: LocalDateTime) {
    val allDay: Boolean get() = event.allDay
    val color: Int get() = event.color ?: cal.color
    val title: String get() = event.title.ifBlank { "(Sans titre)" }
    /** Dernier jour touché (inclus). */
    val lastDay: LocalDate get() = if (allDay) end.toLocalDate().minusDays(1).coerceAtLeast(start.toLocalDate()) else end.minusNanos(1).toLocalDate().coerceAtLeast(start.toLocalDate())
    fun touches(d: LocalDate) = !d.isBefore(start.toLocalDate()) && !d.isAfter(lastDay)
    /** Identifiant stable de l'occurrence (pour les rappels, les widgets…). */
    val key: String get() = "${event.id}@${start}"
    /** Évènement de plusieurs jours. */
    val multiDay: Boolean get() = lastDay != start.toLocalDate()
}

/** Couleurs proposées pour les calendriers et les évènements. */
object CalColors {
    val all = listOf(
        0xFF4A55D6.toInt(), // indigo
        0xFF1E88E5.toInt(), // bleu
        0xFF00897B.toInt(), // sarcelle
        0xFF43A047.toInt(), // vert
        0xFFF4B400.toInt(), // jaune
        0xFFF57C00.toInt(), // orange
        0xFFE53935.toInt(), // rouge
        0xFFD81B60.toInt(), // framboise
        0xFF8E24AA.toInt(), // violet
        0xFF6D4C41.toInt(), // brun
        0xFF546E7A.toInt(), // ardoise
    )
    val names = listOf("Indigo", "Bleu", "Sarcelle", "Vert", "Jaune", "Orange", "Rouge", "Framboise", "Violet", "Brun", "Ardoise")
}

object Fmt {
    val fr: Locale = Locale.FRANCE
    private val dayFmt = DateTimeFormatter.ofPattern("d MMM yyyy", fr)
    private val dayShort = DateTimeFormatter.ofPattern("EEE d MMM", fr)
    private val dayLong = DateTimeFormatter.ofPattern("EEEE d MMMM", fr)
    private val dayLongYear = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", fr)
    private val monthYearFmt = DateTimeFormatter.ofPattern("MMMM yyyy", fr)
    private val monthFmt = DateTimeFormatter.ofPattern("MMMM", fr)

    fun date(d: LocalDate): String = d.format(dayFmt)
    fun dayShort(d: LocalDate): String = d.format(dayShort).replaceFirstChar { it.uppercase() }
    /** « Mardi 8 décembre » (avec l'année si ce n'est pas celle d'aujourd'hui). */
    fun dayLong(d: LocalDate, today: LocalDate = LocalDate.now()): String =
        (if (d.year == today.year) d.format(dayLong) else d.format(dayLongYear)).replaceFirstChar { it.uppercase() }
    fun monthYear(d: LocalDate): String = d.format(monthYearFmt).replaceFirstChar { it.uppercase() }
    fun month(d: LocalDate): String = d.format(monthFmt)
    fun time(t: LocalTime): String = if (t.minute == 0) "${t.hour}h" else "%dh%02d".format(t.hour, t.minute)
    fun time(t: LocalDateTime): String = time(t.toLocalTime())
    fun weekdayName(d: DayOfWeek): String = listOf("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche")[d.value - 1]

    /** « Aujourd'hui », « Demain », « Hier », sinon le jour en toutes lettres. */
    fun dayTitle(d: LocalDate, today: LocalDate = LocalDate.now()): String = when (ChronoUnit.DAYS.between(today, d)) {
        0L -> "Aujourd'hui"
        1L -> "Demain"
        -1L -> "Hier"
        else -> dayLong(d, today)
    }

    /** « 9h30 – 10h30 », « Toute la journée », « 9h30 – mar. 9 déc. 11h »… */
    fun range(o: Occ): String = range(o.allDay, o.start, o.end)

    fun range(allDay: Boolean, start: LocalDateTime, end: LocalDateTime): String {
        if (allDay) {
            val last = end.toLocalDate().minusDays(1)
            return if (!last.isAfter(start.toLocalDate())) "Toute la journée" else "Du ${dayShort(start.toLocalDate()).lowercase()} au ${dayShort(last).lowercase()}"
        }
        if (end.toLocalDate() == start.toLocalDate() || (end.toLocalTime() == LocalTime.MIDNIGHT && end.toLocalDate() == start.toLocalDate().plusDays(1)))
            return if (end == start) time(start) else "${time(start)} – ${time(end)}"
        return "${time(start)} – ${dayShort(end.toLocalDate()).lowercase()} ${time(end)}"
    }

    /** Date et heure complètes d'une occurrence : « Mardi 8 décembre · 9h30 – 10h30 ». */
    fun full(allDay: Boolean, start: LocalDateTime, end: LocalDateTime): String {
        val head = dayLong(start.toLocalDate())
        return if (allDay) {
            val last = end.toLocalDate().minusDays(1)
            if (!last.isAfter(start.toLocalDate())) "$head · toute la journée" else "Du ${dayLong(start.toLocalDate()).lowercase()} au ${dayLong(last).lowercase()}"
        } else "$head · ${range(false, start, end)}"
    }

    /** « dans 3 jours », « dans 2 h », « en cours », « demain »… */
    fun relative(start: LocalDateTime, end: LocalDateTime, allDay: Boolean, now: LocalDateTime = LocalDateTime.now()): String {
        if (!now.isBefore(start) && now.isBefore(end)) return "En cours"
        if (!now.isBefore(end)) return "Terminé"
        val days = ChronoUnit.DAYS.between(now.toLocalDate(), start.toLocalDate())
        if (allDay || days >= 1) return when (days) {
            0L -> "Aujourd'hui"
            1L -> "Demain"
            in 2..13 -> "Dans $days jours"
            in 14..60 -> "Dans ${days / 7} semaines"
            else -> "Dans ${ChronoUnit.MONTHS.between(now.toLocalDate().withDayOfMonth(1), start.toLocalDate().withDayOfMonth(1))} mois"
        }
        // Arrondi au-dessus : à 4 min 57 s du début, on lit « Dans 5 min » (le rappel « 5 min avant » part juste après l'heure pile)
        val sec = ChronoUnit.SECONDS.between(now, start)
        val min = (sec + 59) / 60
        return when {
            sec < 30 -> "Maintenant"
            min < 60 -> "Dans $min min"
            min % 60 == 0L || min >= 180 -> "Dans ${(min + 30) / 60} h"
            else -> "Dans ${min / 60} h ${"%02d".format(min % 60)}"
        }
    }

    fun duration(min: Long): String = when {
        min < 60 -> "$min min"
        min % 60 == 0L && min < 24 * 60 -> "${min / 60} h"
        min < 24 * 60 -> "${min / 60} h ${"%02d".format(min % 60)}"
        min % (24 * 60) == 0L -> { val d = min / (24 * 60); "$d jour" + (if (d > 1) "s" else "") }
        else -> "${min / (24 * 60)} j ${(min % (24 * 60)) / 60} h"
    }

    /** Texte d'un rappel : « 15 min avant », « La veille à 18h », « Au début »… */
    fun reminder(min: Int, allDay: Boolean): String {
        if (allDay) {
            // Journée entière : heure du rappel par rapport à minuit le jour même
            val dayOffset = Math.floorDiv(-min, 24 * 60) // 0 = le jour même, -1 = la veille
            val minuteOfDay = Math.floorMod(-min, 24 * 60)
            val t = time(LocalTime.of(minuteOfDay / 60, minuteOfDay % 60))
            return when (dayOffset) {
                0 -> "Le jour même à $t"
                -1 -> "La veille à $t"
                else -> "${-dayOffset} jours avant à $t"
            }
        }
        return when {
            min == 0 -> "Au début"
            min < 0 -> "${duration(-min.toLong())} après"
            min % (7 * 24 * 60) == 0 -> { val w = min / (7 * 24 * 60); if (w == 1) "1 semaine avant" else "$w semaines avant" }
            min % (24 * 60) == 0 -> { val d = min / (24 * 60); if (d == 1) "La veille (24 h avant)" else "$d jours avant" }
            else -> "${duration(min.toLong())} avant"
        }
    }

    val reminderChoices = listOf(0, 5, 10, 15, 30, 60, 120, 24 * 60, 2 * 24 * 60, 7 * 24 * 60)
    /** Rappels proposés d'un geste : 15 min, 30 min, 1 h, 1 jour, 2 jours avant. */
    val quickReminders = listOf(15, 30, 60, 24 * 60, 2 * 24 * 60)

    /** Texte court d'un rappel (avec une heure) : « 15 min avant », « 1 jour avant ». */
    fun reminderShort(min: Int): String = when {
        min == 0 -> "Au début"
        min > 0 && min % (24 * 60) == 0 -> (min / (24 * 60)).let { "$it jour" + (if (it > 1) "s" else "") + " avant" }
        else -> reminder(min, false)
    }
    /** Journée entière : le jour même à 9 h, la veille à 18 h, 2 jours avant à 9 h, une semaine avant à 9 h. */
    val reminderChoicesAllDay = listOf(-540, 360, 24 * 60 + 900, 6 * 24 * 60 + 900)
}

/** Simplifie un texte pour comparer ou chercher : minuscules, sans accents. Garde la même longueur. */
fun fold(s: String): String {
    val out = StringBuilder(s.length)
    for (ch in s) {
        val c = when (ch) {
            '’', 'ʼ', '`' -> '\''
            ' ', ' ' -> ' '
            'œ', 'Œ' -> 'o'
            'æ', 'Æ' -> 'a'
            else -> {
                val l = ch.lowercaseChar()
                if (l.code < 128) l else java.text.Normalizer.normalize(l.toString(), java.text.Normalizer.Form.NFD).firstOrNull() ?: l
            }
        }
        out.append(c)
    }
    return out.toString()
}
