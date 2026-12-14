package app.calendrimoi.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.calendrimoi.data.Event
import app.calendrimoi.data.Freq
import app.calendrimoi.data.Rrule
import app.calendrimoi.data.WeekDay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Choix de répétition proposés dans le formulaire. */
enum class Repeat(val label: String) {
    NONE("Jamais"), DAILY("Tous les jours"), WEEKDAYS("En semaine"), WEEKLY("Toutes les semaines"), BIWEEKLY("Toutes les 2 semaines"),
    MONTHLY("Tous les mois"), YEARLY("Tous les ans"), CUSTOM("Personnalisée"),
}

/**
 * Formulaire d'évènement en cours de saisie (garde son état si l'on passe par un autre écran).
 * [occurrenceDay] : on modifie une seule date d'une série.
 */
class EventDraft(val original: Event?, val occurrenceDay: LocalDate? = null) {
    val id: Long = original?.id ?: 0L
    var title by mutableStateOf(original?.title.orEmpty())
    var location by mutableStateOf(original?.location.orEmpty())
    var departure by mutableStateOf(original?.departure.orEmpty())
    var travelMode by mutableStateOf(original?.travelMode.orEmpty())
    var notes by mutableStateOf(original?.notes.orEmpty())
    var allDay by mutableStateOf(original?.allDay ?: false)
    var calendarId by mutableStateOf(original?.calendarId ?: 0L)
    var color by mutableStateOf(original?.color)
    var startDate by mutableStateOf(LocalDate.now())
    var startTime by mutableStateOf(LocalTime.of(9, 0))
    var endDate by mutableStateOf(LocalDate.now())
    var endTime by mutableStateOf(LocalTime.of(10, 0))
    val reminders = mutableStateListOf<Int>()
    var repeat by mutableStateOf(Repeat.NONE)
    /** Jours d'une répétition hebdomadaire. */
    val weekdays = mutableStateListOf<DayOfWeek>()
    /** Mensuel : « le 4e mardi » plutôt que « le 22 ». */
    var monthlyByWeekday by mutableStateOf(false)
    var until by mutableStateOf<LocalDate?>(null)
    /** Dates ou heures changées à la main (alors on ne les remplace plus par ce qui est écrit dans le titre). */
    var whenEdited = false
    /** Règle d'origine qu'on ne sait pas montrer telle quelle (gardée si l'on ne touche pas à la répétition). */
    private var customRule: String = ""

    init {
        val o = original
        if (o != null) {
            val dur = java.time.Duration.between(o.start, o.end)
            val s = occurrenceDay?.atTime(o.start.toLocalTime()) ?: o.start
            val e = s.plus(dur)
            startDate = s.toLocalDate(); startTime = s.toLocalTime()
            if (o.allDay) { endDate = e.toLocalDate().minusDays(1).coerceAtLeast(startDate); endTime = startTime.plusHours(1) }
            else { endDate = e.toLocalDate(); endTime = e.toLocalTime() }
            reminders.addAll(o.reminders)
            if (occurrenceDay == null) setRule(o.rule, o.start.toLocalDate(), o.rrule)
        }
    }

    private fun setRule(r: Rrule?, start: LocalDate, raw: String) {
        if (r == null) { repeat = Repeat.NONE; return }
        until = r.until
        val days = r.byDay.filter { it.n == 0 }.map { it.day }
        repeat = when {
            r.count != null -> Repeat.CUSTOM
            r.freq == Freq.DAILY && r.interval == 1 && r.byDay.isEmpty() -> Repeat.DAILY
            r.freq == Freq.WEEKLY && r.interval == 1 && days.toSet() == (1..5).map { DayOfWeek.of(it) }.toSet() -> Repeat.WEEKDAYS
            r.freq == Freq.WEEKLY && r.interval in 1..2 && r.byDay.all { it.n == 0 } -> if (r.interval == 1) Repeat.WEEKLY else Repeat.BIWEEKLY
            r.freq == Freq.MONTHLY && r.interval == 1 && r.byMonthDay.isEmpty() && r.byDay.size <= 1 -> { monthlyByWeekday = r.byDay.isNotEmpty(); Repeat.MONTHLY }
            r.freq == Freq.MONTHLY && r.interval == 1 && r.byMonthDay == listOf(start.dayOfMonth) -> Repeat.MONTHLY
            r.freq == Freq.YEARLY && r.interval == 1 && r.byDay.isEmpty() -> Repeat.YEARLY
            else -> Repeat.CUSTOM
        }
        weekdays.clear(); weekdays.addAll(days.ifEmpty { listOf(start.dayOfWeek) })
        if (repeat == Repeat.CUSTOM) customRule = raw
    }

    /**
     * Reprend ce qui est écrit dans le titre (« Dentiste mardi 9h30 à Nice depuis Hyères ») :
     * date, heure, répétition, lieu, départ, rappel. [reminders] : rappels par défaut si l'on passe en journée entière ou non.
     */
    fun applyParsed(p: app.calendrimoi.data.Parsed, defaultMin: Int, reminders: (allDay: Boolean) -> List<Int>) {
        title = p.title
        if (p.date != null || p.time != null || p.rrule != null) {
            val (s, e) = p.range(LocalDateTime.now(), defaultMin)
            val wasAllDay = allDay
            allDay = p.time == null
            startDate = s.toLocalDate(); startTime = s.toLocalTime()
            if (allDay) endDate = e.toLocalDate().minusDays(1).coerceAtLeast(startDate) else { endDate = e.toLocalDate(); endTime = e.toLocalTime() }
            if (wasAllDay != allDay) { this.reminders.clear(); this.reminders.addAll(reminders(allDay)) }
            weekdays.clear(); weekdays.add(startDate.dayOfWeek)
        }
        p.rrule?.let { setRule(it, startDate, it.format()) }
        p.reminderMin?.let { if (it !in this.reminders) this.reminders += it }
        if (p.location.isNotBlank()) location = p.location
        if (p.departure.isNotBlank()) departure = p.departure
        if (p.travelMode.isNotBlank()) travelMode = p.travelMode
    }

    val start: LocalDateTime get() = if (allDay) startDate.atStartOfDay() else startDate.atTime(startTime)
    val end: LocalDateTime get() = if (allDay) endDate.coerceAtLeast(startDate).plusDays(1).atStartOfDay() else endDate.atTime(endTime)

    /** Erreur à afficher avant d'enregistrer (null si tout va bien). */
    fun problem(): String? = when {
        title.isBlank() -> "Donnez un titre à l'évènement."
        calendarId == 0L -> "Choisissez un calendrier."
        !allDay && end <= start -> "La fin doit être après le début."
        else -> null
    }

    /** Le 4e mardi du mois (ou le dernier) pour la date de début. */
    fun nthWeekday(d: LocalDate = startDate): WeekDay {
        val n = (d.dayOfMonth - 1) / 7 + 1
        val last = d.plusWeeks(1).month != d.month
        return WeekDay(if (n >= 5 || (n == 4 && last)) -1 else n, d.dayOfWeek)
    }

    fun rule(): String {
        val base = when (repeat) {
            Repeat.NONE -> return ""
            Repeat.CUSTOM -> return customRule
            Repeat.DAILY -> Rrule(Freq.DAILY)
            Repeat.WEEKDAYS -> Rrule(Freq.WEEKLY, byDay = (1..5).map { WeekDay(0, DayOfWeek.of(it)) })
            Repeat.WEEKLY, Repeat.BIWEEKLY -> Rrule(Freq.WEEKLY, interval = if (repeat == Repeat.BIWEEKLY) 2 else 1,
                byDay = weekdays.ifEmpty { listOf(startDate.dayOfWeek) }.distinct().sortedBy { it.value }.map { WeekDay(0, it) })
            Repeat.MONTHLY -> if (monthlyByWeekday) Rrule(Freq.MONTHLY, byDay = listOf(nthWeekday())) else Rrule(Freq.MONTHLY)
            Repeat.YEARLY -> Rrule(Freq.YEARLY)
        }
        return base.copy(until = until).format()
    }

    private var snapshot: Event? = null
    /** Le formulaire tel qu'il s'ouvre : sert à savoir s'il a été modifié (une seule fois par brouillon). */
    fun markClean() { if (snapshot == null) snapshot = comparable(build()) }
    /** Quelque chose a changé depuis l'ouverture (pour demander avant de tout perdre). */
    fun isChanged(): Boolean = snapshot?.let { it != comparable(build()) } ?: false
    private fun comparable(e: Event) = e.copy(uid = "", updated = 0)

    fun build(): Event {
        val base = original ?: Event(calendarId = calendarId, title = "", start = start, end = end)
        return base.copy(
            calendarId = calendarId, title = title.trim(), location = location.trim(), departure = departure.trim(), travelMode = travelMode, notes = notes.trim(), allDay = allDay,
            start = start, end = end, rrule = if (occurrenceDay != null) "" else rule(),
            exdates = if (occurrenceDay != null) emptySet() else base.exdates.filter { it >= start.toLocalDate() }.toSet(),
            reminders = reminders.distinct().sorted(), color = color,
        )
    }

    companion object {
        /** Nouveau formulaire, rempli depuis la saisie rapide ou un jour choisi. */
        fun new(calendarId: Long, start: LocalDateTime, end: LocalDateTime, allDay: Boolean, reminders: List<Int>, title: String = ""): EventDraft =
            EventDraft(null).apply {
                this.calendarId = calendarId
                this.title = title
                this.allDay = allDay
                startDate = start.toLocalDate(); startTime = start.toLocalTime()
                if (allDay) { endDate = end.toLocalDate().minusDays(1).coerceAtLeast(startDate); endTime = startTime.plusHours(1) }
                else { endDate = end.toLocalDate(); endTime = end.toLocalTime() }
                this.reminders.addAll(reminders)
                weekdays.add(startDate.dayOfWeek)
            }

        fun fromEvent(e: Event, rrule: String, calendarId: Long): EventDraft = EventDraft(null).apply {
            this.calendarId = calendarId
            title = e.title; location = e.location; departure = e.departure; travelMode = e.travelMode; notes = e.notes; allDay = e.allDay
            startDate = e.start.toLocalDate(); startTime = e.start.toLocalTime()
            if (e.allDay) { endDate = e.end.toLocalDate().minusDays(1).coerceAtLeast(startDate); endTime = startTime.plusHours(1) }
            else { endDate = e.end.toLocalDate(); endTime = e.end.toLocalTime() }
            reminders.addAll(e.reminders)
            setRule(Rrule.parse(rrule), e.start.toLocalDate(), rrule)
            if (weekdays.isEmpty()) weekdays.add(startDate.dayOfWeek)
        }
    }
}
