package app.calendrimoi.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime

/** Base SQLite de Calendrimoi : calendriers, évènements, et suppressions à envoyer à l'agenda du téléphone. */
class Db(context: Context, name: String? = "calendrimoi.db") : SQLiteOpenHelper(context, name, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE calendars (
                id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, color INTEGER NOT NULL, kind TEXT NOT NULL,
                source TEXT NOT NULL DEFAULT '', account TEXT NOT NULL DEFAULT '', visible INTEGER NOT NULL DEFAULT 1,
                read_only INTEGER NOT NULL DEFAULT 0, last_sync INTEGER NOT NULL DEFAULT 0, sync_error TEXT NOT NULL DEFAULT '',
                position INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL(
            """CREATE TABLE events (
                id INTEGER PRIMARY KEY AUTOINCREMENT, calendar_id INTEGER NOT NULL, uid TEXT NOT NULL, title TEXT NOT NULL,
                location TEXT NOT NULL DEFAULT '', notes TEXT NOT NULL DEFAULT '', all_day INTEGER NOT NULL DEFAULT 0,
                start TEXT NOT NULL, end TEXT NOT NULL, rrule TEXT NOT NULL DEFAULT '', exdates TEXT NOT NULL DEFAULT '',
                reminders TEXT NOT NULL DEFAULT '', external_id INTEGER, dirty INTEGER NOT NULL DEFAULT 0,
                updated INTEGER NOT NULL DEFAULT 0, color INTEGER, departure TEXT NOT NULL DEFAULT '', travel_mode TEXT NOT NULL DEFAULT '')"""
        )
        db.execSQL("CREATE INDEX events_cal ON events(calendar_id)")
        db.execSQL("CREATE INDEX events_uid ON events(calendar_id, uid)")
        db.execSQL("CREATE TABLE tombstones (calendar_id INTEGER NOT NULL, external_id INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 2 : lieu de départ (temps de trajet)
        if (oldVersion < 2) db.execSQL("ALTER TABLE events ADD COLUMN departure TEXT NOT NULL DEFAULT ''")
        // 3 : à pied, à vélo, en voiture
        if (oldVersion < 3) db.execSQL("ALTER TABLE events ADD COLUMN travel_mode TEXT NOT NULL DEFAULT ''")
    }

    // ---------- Calendriers ----------

    fun calendars(): List<Cal> = readableDatabase.rawQuery("SELECT * FROM calendars ORDER BY position, id", null).use { c -> c.list { cal() } }
    fun calendar(id: Long): Cal? = readableDatabase.rawQuery("SELECT * FROM calendars WHERE id=?", arrayOf(id.toString())).use { c -> if (c.moveToFirst()) c.cal() else null }

    fun save(c: Cal): Long {
        val v = ContentValues().apply {
            put("name", c.name); put("color", c.color); put("kind", c.kind.name); put("source", c.source); put("account", c.account)
            put("visible", c.visible.int); put("read_only", c.readOnly.int); put("last_sync", c.lastSync); put("sync_error", c.syncError); put("position", c.position)
        }
        return if (c.id == 0L) writableDatabase.insertOrThrow("calendars", null, v)
        else { writableDatabase.update("calendars", v, "id=?", arrayOf(c.id.toString())); c.id }
    }

    fun deleteCalendar(id: Long) = writableDatabase.inTx {
        delete("events", "calendar_id=?", arrayOf(id.toString()))
        delete("tombstones", "calendar_id=?", arrayOf(id.toString()))
        delete("calendars", "id=?", arrayOf(id.toString()))
    }

    // ---------- Évènements ----------

    fun events(): List<Event> = readableDatabase.rawQuery("SELECT * FROM events", null).use { c -> c.list { event() } }
    fun events(calendarId: Long): List<Event> = readableDatabase.rawQuery("SELECT * FROM events WHERE calendar_id=?", arrayOf(calendarId.toString())).use { c -> c.list { event() } }
    fun event(id: Long): Event? = readableDatabase.rawQuery("SELECT * FROM events WHERE id=?", arrayOf(id.toString())).use { c -> if (c.moveToFirst()) c.event() else null }
    fun dirtyEvents(calendarId: Long): List<Event> =
        readableDatabase.rawQuery("SELECT * FROM events WHERE calendar_id=? AND dirty=1", arrayOf(calendarId.toString())).use { c -> c.list { event() } }

    fun save(e: Event): Long {
        val v = values(e)
        return if (e.id == 0L) writableDatabase.insertOrThrow("events", null, v)
        else { writableDatabase.update("events", v, "id=?", arrayOf(e.id.toString())); e.id }
    }

    fun delete(e: Event) = writableDatabase.inTx {
        if (e.externalId != null) insert("tombstones", null, ContentValues().apply { put("calendar_id", e.calendarId); put("external_id", e.externalId) })
        delete("events", "id=?", arrayOf(e.id.toString()))
    }

    fun tombstones(calendarId: Long): List<Long> =
        readableDatabase.rawQuery("SELECT external_id FROM tombstones WHERE calendar_id=?", arrayOf(calendarId.toString())).use { c -> c.list { getLong(0) } }
    fun clearTombstone(calendarId: Long, externalId: Long) =
        writableDatabase.delete("tombstones", "calendar_id=? AND external_id=?", arrayOf(calendarId.toString(), externalId.toString()))

    /**
     * Remplace les évènements de [calendarId] par [incoming] (abonnement, import) en gardant les identifiants
     * de ceux qui existent déjà (même UID). Renvoie (ajoutés, modifiés, retirés).
     */
    fun replaceEvents(calendarId: Long, incoming: List<Event>, removeMissing: Boolean): Triple<Int, Int, Int> {
        var added = 0; var changed = 0; var removed = 0
        writableDatabase.inTx {
            val existing = events(calendarId).associateBy { it.uid }
            val seen = HashSet<String>()
            for (e in incoming) {
                if (!seen.add(e.uid)) continue
                val old = existing[e.uid]
                val n = e.copy(id = old?.id ?: 0, calendarId = calendarId, externalId = old?.externalId, dirty = false)
                if (old == null) { insertOrThrow("events", null, values(n)); added++ }
                else if (old.copy(updated = 0) != n.copy(updated = 0)) { update("events", values(n), "id=?", arrayOf(old.id.toString())); changed++ }
            }
            if (removeMissing) for ((uid, old) in existing) if (uid !in seen) { delete("events", "id=?", arrayOf(old.id.toString())); removed++ }
        }
        return Triple(added, changed, removed)
    }

    fun deleteAll() = writableDatabase.inTx { delete("events", null, null); delete("tombstones", null, null); delete("calendars", null, null) }

    // ---------- Sauvegarde (JSON, lisible et durable) ----------

    fun toJson(): JSONObject {
        val cals = JSONArray()
        for (c in calendars()) cals.put(JSONObject().apply {
            put("id", c.id); put("name", c.name); put("color", c.color); put("kind", c.kind.name); put("source", c.source); put("account", c.account)
            put("visible", c.visible); put("readOnly", c.readOnly); put("position", c.position)
        })
        val evs = JSONArray()
        for (e in events()) evs.put(JSONObject().apply {
            put("calendar", e.calendarId); put("uid", e.uid); put("title", e.title); put("location", e.location); put("notes", e.notes)
            put("allDay", e.allDay); put("start", e.start.toString()); put("end", e.end.toString()); put("rrule", e.rrule)
            put("exdates", JSONArray(e.exdates.map { it.toString() })); put("reminders", JSONArray(e.reminders))
            if (e.externalId != null) put("externalId", e.externalId)
            put("dirty", e.dirty); put("updated", e.updated); if (e.color != null) put("color", e.color)
            if (e.departure.isNotBlank()) put("departure", e.departure)
            if (e.travelMode.isNotBlank()) put("travelMode", e.travelMode)
        })
        return JSONObject().put("calendars", cals).put("events", evs)
    }

    /** Remplace tout par le contenu d'une sauvegarde. Renvoie le nombre d'évènements. */
    fun fromJson(o: JSONObject): Int {
        var n = 0
        writableDatabase.inTx {
            delete("events", null, null); delete("tombstones", null, null); delete("calendars", null, null)
            val ids = HashMap<Long, Long>()
            val cals = o.getJSONArray("calendars")
            for (i in 0 until cals.length()) {
                val c = cals.getJSONObject(i)
                val cal = Cal(
                    name = c.getString("name"), color = c.getInt("color"), kind = runCatching { CalKind.valueOf(c.getString("kind")) }.getOrDefault(CalKind.LOCAL),
                    source = c.optString("source"), account = c.optString("account"), visible = c.optBoolean("visible", true),
                    readOnly = c.optBoolean("readOnly"), position = c.optInt("position"),
                )
                ids[c.getLong("id")] = insertOrThrow("calendars", null, ContentValues().apply {
                    put("name", cal.name); put("color", cal.color); put("kind", cal.kind.name); put("source", cal.source); put("account", cal.account)
                    put("visible", cal.visible.int); put("read_only", cal.readOnly.int); put("position", cal.position)
                })
            }
            val evs = o.getJSONArray("events")
            for (i in 0 until evs.length()) {
                val e = evs.getJSONObject(i)
                val cal = ids[e.getLong("calendar")] ?: continue
                val ex = e.optJSONArray("exdates")
                val rem = e.optJSONArray("reminders")
                insertOrThrow("events", null, values(Event(
                    calendarId = cal, uid = e.getString("uid"), title = e.getString("title"), location = e.optString("location"), notes = e.optString("notes"),
                    allDay = e.optBoolean("allDay"), start = LocalDateTime.parse(e.getString("start")), end = LocalDateTime.parse(e.getString("end")),
                    rrule = e.optString("rrule"),
                    exdates = (0 until (ex?.length() ?: 0)).mapNotNull { runCatching { LocalDate.parse(ex!!.getString(it)) }.getOrNull() }.toSet(),
                    reminders = (0 until (rem?.length() ?: 0)).map { rem!!.getInt(it) },
                    externalId = if (e.has("externalId")) e.getLong("externalId") else null,
                    dirty = e.optBoolean("dirty"), updated = e.optLong("updated"), color = if (e.has("color")) e.getInt("color") else null,
                    departure = e.optString("departure"), travelMode = e.optString("travelMode"),
                )))
                n++
            }
        }
        return n
    }

    // ---------- Outils ----------

    private fun values(e: Event) = ContentValues().apply {
        put("calendar_id", e.calendarId); put("uid", e.uid); put("title", e.title); put("location", e.location); put("notes", e.notes)
        put("all_day", e.allDay.int); put("start", e.start.toString()); put("end", e.end.toString()); put("rrule", e.rrule)
        put("exdates", e.exdates.sorted().joinToString(",")); put("reminders", e.reminders.joinToString(","))
        if (e.externalId != null) put("external_id", e.externalId) else putNull("external_id")
        put("dirty", e.dirty.int); put("updated", e.updated)
        if (e.color != null) put("color", e.color) else putNull("color")
        put("departure", e.departure); put("travel_mode", e.travelMode)
    }

    private fun Cursor.cal() = Cal(
        id = long("id"), name = str("name"), color = int("color"), kind = runCatching { CalKind.valueOf(str("kind")) }.getOrDefault(CalKind.LOCAL),
        source = str("source"), account = str("account"), visible = int("visible") == 1, readOnly = int("read_only") == 1,
        lastSync = long("last_sync"), syncError = str("sync_error"), position = int("position"),
    )

    private fun Cursor.event() = Event(
        id = long("id"), calendarId = long("calendar_id"), uid = str("uid"), title = str("title"), location = str("location"), notes = str("notes"),
        allDay = int("all_day") == 1, start = LocalDateTime.parse(str("start")), end = LocalDateTime.parse(str("end")), rrule = str("rrule"),
        exdates = str("exdates").split(',').filter { it.isNotBlank() }.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet(),
        reminders = str("reminders").split(',').mapNotNull { it.trim().toIntOrNull() },
        externalId = getColumnIndexOrThrow("external_id").let { if (isNull(it)) null else getLong(it) },
        dirty = int("dirty") == 1, updated = long("updated"),
        color = getColumnIndexOrThrow("color").let { if (isNull(it)) null else getInt(it) },
        departure = str("departure"), travelMode = str("travel_mode"),
    )

    private fun Cursor.str(n: String) = getString(getColumnIndexOrThrow(n)) ?: ""
    private fun Cursor.long(n: String) = getLong(getColumnIndexOrThrow(n))
    private fun Cursor.int(n: String) = getInt(getColumnIndexOrThrow(n))
    private inline fun <T> Cursor.list(f: Cursor.() -> T): List<T> { val out = ArrayList<T>(count); while (moveToNext()) out += f(); return out }
    private val Boolean.int get() = if (this) 1 else 0
    /** Plusieurs écritures d'un coup (des milliers lors d'une synchronisation : bien plus rapide, et tout ou rien). */
    fun <T> transaction(block: () -> T): T {
        val w = writableDatabase
        w.beginTransaction()
        try { return block().also { w.setTransactionSuccessful() } } finally { w.endTransaction() }
    }

    private inline fun SQLiteDatabase.inTx(block: SQLiteDatabase.() -> Unit) {
        beginTransaction()
        try { block(); setTransactionSuccessful() } finally { endTransaction() }
    }

    companion object { const val VERSION = 3 }
}
