package app.calendrimoi.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** Habitude tirée des évènements passés : pour proposer un titre, une heure, une durée, un lieu. */
data class Habit(
    val title: String,
    val count: Int,
    val last: LocalDateTime,
    val durationMin: Int,
    val allDay: Boolean,
    val location: String,
    val calendarId: Long,
    val reminders: List<Int>,
    /** Heure la plus fréquente (null si toujours en journée entière). */
    val usualTime: LocalTime?,
    val weekdays: Map<DayOfWeek, Int>,
    /** Titre simplifié (sans accents ni majuscules), calculé une fois pour les recherches. */
    val key: String = fold(title),
) {
    /** Mots du titre simplifié (« cours de piano » → cours, de, piano). */
    val words: List<String> by lazy { key.split(' ', '-', '\'') }

    /** Jour habituel, seulement s'il revient nettement (au moins 3 fois, et 6 fois sur 10). */
    val usualWeekday: DayOfWeek?
        get() {
            val top = weekdays.maxByOrNull { it.value } ?: return null
            return top.key.takeIf { top.value >= 3 && top.value * 10 >= weekdays.values.sum() * 6 }
        }
}

/**
 * Complète une saisie avec l'habitude [h] : l'heure habituelle si aucune n'est donnée,
 * et le jour habituel si aucune date n'est donnée. Renvoie aussi ce qui a été ajouté (pour le dire).
 */
fun Parsed.withHabit(h: Habit?, now: LocalDateTime): Pair<Parsed, List<String>> {
    if (h == null) return this to emptyList()
    var p = this
    val from = ArrayList<String>()
    val time = p.time ?: h.usualTime?.takeIf { !h.allDay && p.endDate == null }
    val day = h.usualWeekday
    if (p.date == null && p.rrule == null && day != null) {
        var d = now.toLocalDate()
        // Aujourd'hui seulement si l'heure n'est pas passée
        while (d.dayOfWeek != day || (d == now.toLocalDate() && time != null && !time.isAfter(now.toLocalTime()))) d = d.plusDays(1)
        p = p.copy(date = d)
        from += "le " + Fmt.weekdayName(day)
    }
    if (p.time == null && time != null) {
        // Comme une heure tapée sans date : demain si elle est déjà passée
        p = p.copy(time = time, date = p.date ?: if (time.isAfter(now.toLocalTime())) null else now.toLocalDate().plusDays(1))
        from += Fmt.time(time)
    }
    return p to from
}

/** Mots cherchés, sans accents ni majuscules ; vide si moins de deux lettres (« Jour de l'an » → jour, de, l, an). */
fun searchWords(q: String): List<String> {
    val words = fold(q).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.distinct()
    return if (words.sumOf { it.length } < 2) emptyList() else words
}

/** Tous les mots sont dans le titre, le lieu ou les notes, dans n'importe quel ordre (« nice dentiste »). */
fun Event.matches(words: List<String>): Boolean {
    val all = fold("$title\n$location\n$notes")
    return words.all { it in all }
}

/**
 * Accès aux données pour l'interface : cache des évènements, occurrences d'une période, suggestions,
 * et chaque modification prévient [onChanged] (rappels, widgets, sauvegarde, synchronisation).
 */
class Repo(private val db: Db, private val prefs: Prefs, private val onChanged: (calendarIds: Set<Long>) -> Unit) {
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    // Deux caches : les calendriers (quelques lignes, lus partout dans l'interface) et les évènements
    // (lus en arrière-plan pour les vues) ; ainsi l'interface ne recharge jamais toute la base.
    @Volatile private var calCache: List<Cal>? = null
    @Volatile private var eventCache: List<Event>? = null

    private fun data(): Pair<List<Cal>, List<Event>> = calendars() to events()

    /** À appeler après toute écriture directe dans la base (synchronisation, restauration…). */
    fun changed(calendarIds: Set<Long> = emptySet(), notify: Boolean = true) {
        generation++
        calCache = null
        eventCache = null
        _version.value = _version.value + 1
        if (notify) onChanged(calendarIds)
    }

    // Une lecture commencée avant une modification ne doit pas remettre d'anciennes données en cache
    @Volatile private var generation = 0L
    private val eventLock = Any()

    fun calendars(): List<Cal> = calCache ?: synchronized(this) {
        calCache ?: run { val g = generation; db.calendars().also { if (g == generation) calCache = it } }
    }
    fun calendar(id: Long): Cal? = calendars().firstOrNull { it.id == id }
    fun event(id: Long): Event? = events().firstOrNull { it.id == id }
    fun events(): List<Event> = eventCache ?: synchronized(eventLock) {
        eventCache ?: run { val g = generation; db.events().also { if (g == generation) eventCache = it } }
    }

    /** Calendrier pour un nouvel évènement : celui choisi, sinon le premier modifiable. */
    fun defaultCalendar(): Cal? {
        val cals = calendars().filter { it.canEdit }
        return cals.firstOrNull { it.id == prefs.defaultCalendar && it.visible } ?: cals.firstOrNull { it.visible } ?: cals.firstOrNull()
    }

    /** Crée le calendrier de départ si aucun ne permet d'écrire. */
    fun ensureLocalCalendar(): Cal {
        defaultCalendar()?.let { return it }
        val id = db.save(Cal(name = "Personnel", color = CalColors.all[0]))
        prefs.defaultCalendar = id
        changed(notify = false)
        return calendar(id)!!
    }

    // ---------- Occurrences ----------

    private val holidayCal = Cal(id = -1, name = "Jours fériés", color = 0xFF8D93A6.toInt(), readOnly = true)

    /** Occurrences des calendriers visibles qui touchent [from]..[to], triées (journées entières d'abord). */
    fun occurrences(from: LocalDate, to: LocalDate, includeHidden: Boolean = false): List<Occ> {
        val (cals, events) = data()
        val byId = cals.associateBy { it.id }
        val out = ArrayList<Occ>()
        for (e in events) {
            val cal = byId[e.calendarId] ?: continue
            if (!cal.visible && !includeHidden) continue
            val dur = Duration.between(e.start, e.end).let { if (it.isNegative) Duration.ZERO else it }
            for (s in e.occurrenceStarts(from, to)) out += Occ(e, cal, s, s.plus(dur))
        }
        if (prefs.showHolidays) for ((d, name) in Holidays.between(from, to))
            out += Occ(Event(id = -d.toEpochDay(), calendarId = -1, uid = "ferie-$d", title = name, allDay = true, start = d.atStartOfDay(), end = d.plusDays(1).atStartOfDay()), holidayCal, d.atStartOfDay(), d.plusDays(1).atStartOfDay())
        return out.sortedWith(compareBy<Occ>({ it.start.toLocalDate() }, { !it.allDay }, { it.start }, { it.title.lowercase() }))
    }

    /** Occurrences de chaque jour de [from]..[to]. */
    fun byDay(from: LocalDate, to: LocalDate): Map<LocalDate, List<Occ>> {
        val occ = occurrences(from, to)
        val out = LinkedHashMap<LocalDate, MutableList<Occ>>()
        var d = from
        while (!d.isAfter(to)) { out[d] = ArrayList(); d = d.plusDays(1) }
        for (o in occ) {
            var day = maxOf(o.start.toLocalDate(), from)
            val last = minOf(o.lastDay, to)
            while (!day.isAfter(last)) { out[day]?.add(o); day = day.plusDays(1) }
        }
        return out
    }

    /** Prochains évènements (en cours compris), jusqu'à [limit], sur [days] jours. */
    fun upcoming(now: LocalDateTime = LocalDateTime.now(), limit: Int = 20, days: Long = 400, withHolidays: Boolean = false): List<Occ> =
        occurrences(now.toLocalDate(), now.toLocalDate().plusDays(days))
            .filter { it.end > now && (withHolidays || it.cal.id != -1L) }
            // Le même jour, vos évènements avant le jour férié
            .sortedWith(compareBy<Occ>({ it.start.toLocalDate() }, { it.cal.id == -1L }, { !it.allDay }, { it.start }))
            .take(limit)

    /** Recherche dans les titres, lieux et notes, jours fériés affichés compris (passé récent et avenir). */
    fun search(q: String, today: LocalDate = LocalDate.now()): List<Occ> {
        val words = searchWords(q)
        if (words.isEmpty()) return emptyList()
        val found = occurrences(today.minusYears(2), today.plusYears(2)).filter { it.event.matches(words) }
        // À venir d'abord (le plus proche en premier), puis le passé (le plus récent en premier)
        val (future, past) = found.partition { it.end.toLocalDate() >= today }
        return (future.sortedBy { it.start } + past.sortedByDescending { it.start }).take(200)
    }

    // ---------- Habitudes et suggestions ----------

    private class Habits(val version: Long, val list: List<Habit>, val byKey: Map<String, Habit>)
    @Volatile private var habitsCache: Habits? = null

    fun habits(): List<Habit> = habitIndex().list

    /** Habitudes de la version actuelle (calculées une fois, puis gardées ; préparées en arrière-plan par l'appli). */
    private fun habitIndex(): Habits {
        val v = version.value
        habitsCache?.let { if (it.version == v) return it }
        val now = LocalDateTime.now()
        val editable = calendars().filter { it.kind != CalKind.SUBSCRIPTION }.map { it.id }.toSet()
        val list = events().filter { it.calendarId in editable && it.title.isNotBlank() }
            .groupBy { fold(it.title.trim()) }
            .map { (key, l) ->
                val sorted = l.sortedByDescending { it.start }
                val lastPast = sorted.firstOrNull { it.start <= now } ?: sorted.first()
                val timed = l.filter { !it.allDay }
                Habit(
                    title = lastPast.title.trim(),
                    count = l.size + l.count { it.recurring } * 3,
                    last = sorted.first().start,
                    durationMin = (if (timed.isNotEmpty()) timed.map { Duration.between(it.start, it.end).toMinutes() }.groupingBy { it }.eachCount().maxBy { it.value }.key else 0L).toInt(),
                    allDay = timed.size * 2 < l.size,
                    location = l.map { it.location }.filter { it.isNotBlank() }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key.orEmpty(),
                    calendarId = lastPast.calendarId,
                    reminders = lastPast.reminders,
                    usualTime = timed.map { it.start.toLocalTime() }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key,
                    weekdays = l.groupingBy { it.start.dayOfWeek }.eachCount(),
                    key = key,
                )
            }
        return Habits(v, list, list.associateBy { it.key }).also { habitsCache = it }
    }

    fun habitFor(title: String): Habit? {
        val f = fold(title.trim())
        if (f.isEmpty()) return null
        return habitIndex().byKey[f]
    }

    /**
     * Titres à proposer : si rien n'est tapé (« Mardi à 9h30 »), les habitudes qui collent au jour et à l'heure ;
     * sinon les titres qui commencent comme ce qui est tapé.
     */
    fun suggest(p: Parsed, now: LocalDateTime = LocalDateTime.now(), limit: Int = 5): List<Habit> {
        val all = habits()
        if (all.isEmpty()) return emptyList()
        val typed = fold(p.title.trim())
        fun recency(h: Habit) = (1.0 - ChronoUnit.DAYS.between(h.last.toLocalDate(), now.toLocalDate()).coerceIn(0, 120) / 120.0) * 3
        if (typed.isEmpty()) {
            return all.map { h ->
                var s = h.count.coerceAtMost(12) * 0.5 + recency(h)
                p.date?.let { d -> val n = h.weekdays[d.dayOfWeek] ?: 0; if (n > 0) s += 2.0 * n / h.weekdays.values.sum() + 1 }
                if (p.time != null && h.usualTime != null && kotlin.math.abs(ChronoUnit.MINUTES.between(h.usualTime, p.time)) <= 60) s += 2.5
                if (p.time == null && h.allDay && p.date != null) s += 1
                h to s
            }.sortedByDescending { it.second }.take(limit).map { it.first }
        }
        return all.filter { h ->
            val t = h.key
            t != typed && (t.startsWith(typed) || h.words.any { it.startsWith(typed) })
        }.sortedByDescending { it.count.coerceAtMost(12) * 0.5 + recency(it) + if (it.key.startsWith(typed)) 3 else 0 }.take(limit)
    }

    // ---------- Modifications ----------

    private fun markDirty(e: Event): Event {
        val cal = calendar(e.calendarId)
        return e.copy(dirty = cal?.kind == CalKind.DEVICE, updated = System.currentTimeMillis())
    }

    fun save(e: Event): Long {
        val old = if (e.id != 0L) event(e.id) else null
        var n = markDirty(e)
        // Changement de calendrier lié : l'ancien est supprimé là-bas, le nouveau sera créé
        if (old != null && old.calendarId != e.calendarId) {
            db.delete(old)
            n = n.copy(id = 0, externalId = null)
        }
        val id = db.save(n)
        changed(setOfNotNull(e.calendarId, old?.calendarId))
        return id
    }

    fun delete(e: Event) { db.delete(e); changed(setOf(e.calendarId)) }

    /** Retire une seule date d'une série. */
    fun deleteOccurrence(e: Event, day: LocalDate) {
        if (!e.recurring) { delete(e); return }
        db.save(markDirty(e.copy(exdates = e.exdates + day))); changed(setOf(e.calendarId))
    }

    /** Arrête la série avant [day] (« cet évènement et les suivants »). */
    fun deleteFollowing(e: Event, day: LocalDate) {
        val r = e.rule ?: run { delete(e); return }
        if (!day.isAfter(e.start.toLocalDate())) { delete(e); return }
        db.save(markDirty(e.copy(rrule = r.copy(until = day.minusDays(1), count = null).format()))); changed(setOf(e.calendarId))
    }

    /** Modifie une seule date d'une série : elle sort de la série et devient un évènement à part. */
    fun saveOccurrence(series: Event, day: LocalDate, edited: Event): Long {
        db.save(markDirty(series.copy(exdates = series.exdates + day)))
        val id = db.save(markDirty(edited.copy(id = 0, uid = Event.newUid(), rrule = "", exdates = emptySet(), externalId = null)))
        changed(setOf(series.calendarId, edited.calendarId))
        return id
    }

    fun saveCalendar(c: Cal): Long { val id = db.save(c); changed(setOf(id)); return id }

    fun deleteCalendar(id: Long) {
        db.deleteCalendar(id)
        if (prefs.defaultCalendar == id) prefs.defaultCalendar = 0
        changed()
    }
}
