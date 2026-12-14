package app.calendrimoi.data

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.util.Log
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Agendas du téléphone (Google Agenda par le compte Google, iCloud ou autre CalDAV par DAVx5…).
 * Calendrimoi en garde une copie (utilisable hors ligne, comprise dans la sauvegarde) et renvoie ses
 * changements : Android les transmet ensuite à Google ou au serveur.
 */
class DeviceCalendars(private val context: Context, private val db: Db) {
    data class Device(val id: Long, val name: String, val account: String, val accountType: String, val color: Int, val writable: Boolean, val visible: Boolean)

    fun hasPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun list(): List<Device> {
        if (!hasPermission()) return emptyList()
        val cols = arrayOf(
            CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.Calendars.CALENDAR_COLOR, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.VISIBLE,
        )
        return context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, cols, null, null, null)?.use { c ->
            val out = ArrayList<Device>()
            while (c.moveToNext()) out += Device(
                c.getLong(0), c.getString(1) ?: "Agenda", c.getString(2) ?: "", c.getString(3) ?: "", c.getInt(4),
                c.getInt(5) >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR, c.getInt(6) == 1,
            )
            out
        }.orEmpty().filter { !it.accountType.contains("holiday", true) }
    }

    /** Nom de compte lisible : « prenom@gmail.com (Google) ». */
    fun accountLabel(d: Device): String = when {
        d.accountType == "com.google" -> d.account
        d.accountType.contains("davx5", true) || d.accountType.contains("bitfire", true) -> d.account + " (DAVx5)"
        d.accountType == CalendarContract.ACCOUNT_TYPE_LOCAL -> "Sur le téléphone"
        else -> d.account
    }

    /** Lie un agenda du téléphone : crée le calendrier dans Calendrimoi et copie ses évènements. */
    fun link(d: Device, color: Int? = null): Long {
        db.calendars().firstOrNull { it.kind == CalKind.DEVICE && it.source == d.id.toString() }?.let { return it.id }
        val id = db.save(Cal(name = d.name, color = color ?: (d.color or 0xFF000000.toInt()), kind = CalKind.DEVICE, source = d.id.toString(),
            account = accountLabel(d), readOnly = !d.writable, position = db.calendars().size))
        sync(db.calendar(id)!!)
        return id
    }

    /**
     * Après restauration sur un nouveau téléphone : retrouve l'agenda du même compte et du même nom.
     * Les évènements sont alors relus depuis le téléphone (ceux pas encore envoyés sont gardés).
     */
    fun relink(): Int {
        if (!hasPermission()) return 0
        val devices = list()
        var n = 0
        for (cal in db.calendars().filter { it.kind == CalKind.DEVICE }) {
            val stillThere = devices.any { it.id.toString() == cal.source && it.name == cal.name }
            if (stillThere) continue
            val match = devices.firstOrNull { it.name == cal.name && accountLabel(it) == cal.account } ?: continue
            // Les évènements déjà envoyés sont sur le compte : on les relira
            for (e in db.events(cal.id)) {
                if (e.dirty) db.save(e.copy(externalId = null)) else db.delete(e.copy(externalId = null))
            }
            db.save(cal.copy(source = match.id.toString(), syncError = ""))
            n++
        }
        return n
    }

    /** Envoie les changements de Calendrimoi puis relit l'agenda du téléphone. */
    fun sync(cal: Cal): Boolean {
        if (cal.kind != CalKind.DEVICE) return false
        if (!hasPermission()) { db.save(cal.copy(syncError = "Autorisation d'accès à l'agenda retirée.")); return false }
        val devId = cal.source.toLongOrNull() ?: return false
        if (list().none { it.id == devId }) { db.save(cal.copy(syncError = "Cet agenda n'existe plus sur le téléphone (compte retiré ?).")); return false }
        return try {
            if (!cal.readOnly) push(cal, devId)
            pull(cal, devId)
            db.save(cal.copy(lastSync = System.currentTimeMillis(), syncError = ""))
            true
        } catch (t: Throwable) {
            Log.w(TAG, "sync ${cal.name}", t)
            db.save(cal.copy(syncError = t.message ?: t.javaClass.simpleName))
            false
        }
    }

    // ---------- Lecture ----------

    private fun pull(cal: Cal, devId: Long) {
        val zone = ZoneId.systemDefault()
        val cr = context.contentResolver
        val cols = arrayOf(
            CalendarContract.Events._ID, CalendarContract.Events.TITLE, CalendarContract.Events.EVENT_LOCATION, CalendarContract.Events.DESCRIPTION,
            CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND, CalendarContract.Events.DURATION, CalendarContract.Events.ALL_DAY,
            CalendarContract.Events.RRULE, CalendarContract.Events.EXDATE, CalendarContract.Events.ORIGINAL_ID, CalendarContract.Events.ORIGINAL_INSTANCE_TIME,
            CalendarContract.Events.STATUS, CalendarContract.Events.UID_2445, CalendarContract.Events.EVENT_COLOR,
        )
        class Row(val id: Long, val e: Event, val originalId: Long?, val originalTime: Long?, val cancelled: Boolean)
        val rows = cr.query(CalendarContract.Events.CONTENT_URI, cols, "${CalendarContract.Events.CALENDAR_ID}=? AND ${CalendarContract.Events.DELETED}=0", arrayOf(devId.toString()), null)?.use { c ->
            val out = ArrayList<Row>()
            while (c.moveToNext()) {
                val allDay = c.getInt(7) == 1
                val startMs = c.getLong(4)
                val start = if (allDay) Instant.ofEpochMilli(startMs).atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay()
                    else Instant.ofEpochMilli(startMs).atZone(zone).toLocalDateTime()
                val end = when {
                    !c.isNull(5) && c.getLong(5) > 0 -> if (allDay) Instant.ofEpochMilli(c.getLong(5)).atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay() else Instant.ofEpochMilli(c.getLong(5)).atZone(zone).toLocalDateTime()
                    !c.isNull(6) -> Ics.duration(c.getString(6))?.let { start.plus(it) } ?: start.plusHours(1)
                    else -> if (allDay) start.plusDays(1) else start.plusHours(1)
                }
                val id = c.getLong(0)
                out += Row(
                    id,
                    Event(
                        calendarId = cal.id, uid = c.getString(13)?.takeIf { it.isNotBlank() } ?: "android-$id@calendrimoi",
                        title = c.getString(1).orEmpty(), location = c.getString(2).orEmpty(), notes = c.getString(3).orEmpty(),
                        allDay = allDay, start = start, end = if (end <= start) (if (allDay) start.plusDays(1) else start) else end,
                        rrule = c.getString(8).orEmpty().takeIf { Rrule.parse(it) != null }.orEmpty(),
                        exdates = parseExdates(c.getString(9), allDay, zone), externalId = id,
                        color = if (c.isNull(14)) null else c.getInt(14),
                    ),
                    if (c.isNull(10)) null else c.getLong(10), if (c.isNull(11)) null else c.getLong(11),
                    c.getInt(12) == CalendarContract.Events.STATUS_CANCELED,
                )
            }
            out
        }.orEmpty()

        // Occurrences modifiées ou annulées à part : on retire leur date de la série
        val exceptions = HashMap<Long, MutableSet<LocalDate>>()
        for (r in rows) if (r.originalId != null && r.originalTime != null) {
            val day = if (r.e.allDay) Instant.ofEpochMilli(r.originalTime).atZone(ZoneOffset.UTC).toLocalDate() else Instant.ofEpochMilli(r.originalTime).atZone(zone).toLocalDate()
            exceptions.getOrPut(r.originalId) { HashSet() } += day
        }
        val reminders = reminders(rows.map { it.id })
        val incoming = rows.filter { !it.cancelled }.map { r ->
            var e = r.e.copy(reminders = reminders[r.id].orEmpty())
            exceptions[r.id]?.let { e = e.copy(exdates = e.exdates + it) }
            if (r.originalId != null) e = e.copy(uid = e.uid + "#" + r.id)
            e
        }.associateBy { it.externalId!! }

        val local = db.events(cal.id)
        val byExt = local.filter { it.externalId != null }.associateBy { it.externalId!! }
        db.transaction { merge(local, byExt, incoming) }
    }

    private fun merge(local: List<Event>, byExt: Map<Long, Event>, incoming: Map<Long, Event>) {
        for ((ext, e) in incoming) {
            val old = byExt[ext]
            if (old == null) db.save(e)
            else if (!old.dirty) {
                val n = e.copy(id = old.id, color = e.color ?: old.color, updated = old.updated, departure = old.departure, travelMode = old.travelMode)
                if (n != old) db.save(n.copy(updated = System.currentTimeMillis()))
            }
        }
        // Supprimés sur le compte : supprimés ici aussi (sauf changements pas encore envoyés)
        for (old in local) if (old.externalId != null && old.externalId !in incoming && !old.dirty) db.delete(old.copy(externalId = null))
    }

    private fun reminders(eventIds: List<Long>): Map<Long, List<Int>> {
        if (eventIds.isEmpty()) return emptyMap()
        val out = HashMap<Long, MutableList<Int>>()
        for (chunk in eventIds.chunked(400)) {
            context.contentResolver.query(
                CalendarContract.Reminders.CONTENT_URI, arrayOf(CalendarContract.Reminders.EVENT_ID, CalendarContract.Reminders.MINUTES),
                "${CalendarContract.Reminders.EVENT_ID} IN (${chunk.joinToString(",")})", null, null,
            )?.use { c -> while (c.moveToNext()) { val m = c.getInt(1); if (m >= 0) out.getOrPut(c.getLong(0)) { ArrayList() } += m } }
        }
        return out.mapValues { it.value.distinct().sorted() }
    }

    private fun parseExdates(s: String?, allDay: Boolean, zone: ZoneId): Set<LocalDate> {
        if (s.isNullOrBlank()) return emptySet()
        return s.split(',', '\n').mapNotNull { raw ->
            val v = raw.trim().substringAfter(':')
            runCatching {
                when {
                    v.length == 8 -> LocalDate.parse(v, DateTimeFormatter.BASIC_ISO_DATE)
                    v.endsWith("Z") -> LocalDateTime.parse(v.removeSuffix("Z").take(15), BASIC_DT).atZone(ZoneOffset.UTC).let { if (allDay) it.toLocalDate() else it.withZoneSameInstant(zone).toLocalDate() }
                    else -> LocalDateTime.parse(v.take(15), BASIC_DT).toLocalDate()
                }
            }.getOrNull()
        }.toSet()
    }

    // ---------- Envoi ----------

    private fun push(cal: Cal, devId: Long) {
        val cr = context.contentResolver
        for (ext in db.tombstones(cal.id)) {
            runCatching { cr.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, ext), null, null) }
            db.clearTombstone(cal.id, ext)
        }
        val zone = ZoneId.systemDefault()
        for (e in db.dirtyEvents(cal.id)) {
            val v = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, devId)
                put(CalendarContract.Events.TITLE, e.title)
                put(CalendarContract.Events.EVENT_LOCATION, e.location)
                put(CalendarContract.Events.DESCRIPTION, e.notes)
                put(CalendarContract.Events.ALL_DAY, if (e.allDay) 1 else 0)
                if (e.allDay) {
                    put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
                    put(CalendarContract.Events.DTSTART, e.start.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
                } else {
                    put(CalendarContract.Events.EVENT_TIMEZONE, zone.id)
                    put(CalendarContract.Events.DTSTART, e.start.atZone(zone).toInstant().toEpochMilli())
                }
                if (e.recurring) {
                    // Évènement répété : une durée et pas de fin
                    putNull(CalendarContract.Events.DTEND)
                    val days = java.time.temporal.ChronoUnit.DAYS.between(e.start.toLocalDate(), e.end.toLocalDate())
                    put(CalendarContract.Events.DURATION, if (e.allDay) "P${days.coerceAtLeast(1)}D" else "PT${e.duration.seconds}S")
                    put(CalendarContract.Events.RRULE, e.rrule)
                    put(CalendarContract.Events.EXDATE, if (e.exdates.isEmpty()) null else e.exdates.sorted().joinToString(",") { d ->
                        if (e.allDay) d.format(DateTimeFormatter.BASIC_ISO_DATE)
                        else d.atTime(e.start.toLocalTime()).atZone(zone).withZoneSameInstant(ZoneOffset.UTC).format(BASIC_DT) + "Z"
                    })
                } else {
                    put(CalendarContract.Events.DTEND, if (e.allDay) e.end.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() else e.end.atZone(zone).toInstant().toEpochMilli())
                    putNull(CalendarContract.Events.DURATION)
                    putNull(CalendarContract.Events.RRULE)
                    putNull(CalendarContract.Events.EXDATE)
                }
                put(CalendarContract.Events.HAS_ALARM, if (e.reminders.any { it >= 0 }) 1 else 0)
            }
            var ext = e.externalId
            if (ext != null) {
                val n = cr.update(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, ext), v, null, null)
                if (n == 0) ext = null // supprimé entre-temps sur le compte : on le recrée
            }
            if (ext == null) {
                v.put(CalendarContract.Events.UID_2445, e.uid)
                ext = cr.insert(CalendarContract.Events.CONTENT_URI, v)?.let { ContentUris.parseId(it) } ?: error("L'agenda du téléphone a refusé l'évènement « ${e.title} ».")
            } else {
                cr.delete(CalendarContract.Reminders.CONTENT_URI, "${CalendarContract.Reminders.EVENT_ID}=?", arrayOf(ext.toString()))
            }
            for (m in e.reminders.filter { it >= 0 }.distinct()) {
                cr.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, ext)
                    put(CalendarContract.Reminders.MINUTES, m)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                })
            }
            db.save(e.copy(externalId = ext, dirty = false))
        }
    }

    companion object {
        private const val TAG = "Calendrimoi"
        private val BASIC_DT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    }
}
