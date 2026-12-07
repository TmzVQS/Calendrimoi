package app.calendrimoi

import android.Manifest
import android.content.ContentValues
import android.provider.CalendarContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import app.calendrimoi.data.Event
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime

/** Agenda « du téléphone » (compte local) relié dans Calendrimoi : ajout, modification, suppression dans les deux sens. */
@RunWith(AndroidJUnit4::class)
class DeviceSyncTest {
    @get:Rule val perms: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val app = ctx.applicationContext as CalendrimoiApp
    private val cr = ctx.contentResolver
    private val account = "test-calendrimoi"
    private fun asSync() = CalendarContract.Calendars.CONTENT_URI.buildUpon()
        .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, account)
        .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL).build()

    private var devCal = 0L

    @After fun cleanup() {
        cr.delete(asSync(), "${CalendarContract.Calendars.ACCOUNT_NAME}=?", arrayOf(account))
        app.repo.calendars().filter { it.source == devCal.toString() }.forEach { app.repo.deleteCalendar(it.id) }
    }

    private fun deviceEvents(): Map<Long, String> =
        cr.query(CalendarContract.Events.CONTENT_URI, arrayOf(CalendarContract.Events._ID, CalendarContract.Events.TITLE, CalendarContract.Events.DELETED),
            "${CalendarContract.Events.CALENDAR_ID}=?", arrayOf(devCal.toString()), null)!!.use { c ->
            buildMap { while (c.moveToNext()) if (c.getInt(2) == 0) put(c.getLong(0), c.getString(1)) }
        }

    @Test fun twoWay() {
        val v = ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, account)
            put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(CalendarContract.Calendars.NAME, "Famille")
            put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, "Famille")
            put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFF43A047.toInt())
            put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
            put(CalendarContract.Calendars.OWNER_ACCOUNT, account)
            put(CalendarContract.Calendars.VISIBLE, 1)
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
            put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, "Europe/Paris")
        }
        devCal = cr.insert(asSync(), v)!!.lastPathSegment!!.toLong()

        // Un évènement déjà présent sur le téléphone
        val start = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0).withSecond(0).withNano(0)
        val ms = start.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val ev = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, devCal); put(CalendarContract.Events.TITLE, "Anniversaire mamie")
            put(CalendarContract.Events.DTSTART, ms); put(CalendarContract.Events.DTEND, ms + 3600_000)
            put(CalendarContract.Events.EVENT_TIMEZONE, "Europe/Paris")
        }
        val devEvent = cr.insert(CalendarContract.Events.CONTENT_URI, ev)!!.lastPathSegment!!.toLong()

        // Relier : l'évènement arrive dans Calendrimoi
        val d = app.device.list().first { it.id == devCal }
        val calId = app.device.link(d); app.repo.changed(notify = false)
        val mine = app.repo.events().filter { it.calendarId == calId }
        assertEquals(listOf("Anniversaire mamie"), mine.map { it.title })

        // Ajout dans Calendrimoi -> envoyé au téléphone
        app.repo.save(Event(calendarId = calId, title = "Piscine", start = start.plusDays(1), end = start.plusDays(1).plusHours(1)))
        assertTrue(app.device.sync(app.repo.calendar(calId)!!)); app.repo.changed(notify = false)
        assertTrue(deviceEvents().values.contains("Piscine"))

        // Modifié sur le téléphone -> relu
        cr.update(android.content.ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, devEvent),
            ContentValues().apply { put(CalendarContract.Events.TITLE, "Anniversaire de mamie") }, null, null)
        app.device.sync(app.repo.calendar(calId)!!); app.repo.changed(notify = false)
        assertNotNull(app.repo.events().firstOrNull { it.calendarId == calId && it.title == "Anniversaire de mamie" })

        // Supprimé dans Calendrimoi -> supprimé du téléphone
        val piscine = app.repo.events().first { it.calendarId == calId && it.title == "Piscine" }
        app.repo.delete(piscine)
        app.device.sync(app.repo.calendar(calId)!!); app.repo.changed(notify = false)
        assertTrue(deviceEvents().values.none { it == "Piscine" })

        // Supprimé sur le téléphone -> disparaît de Calendrimoi
        cr.delete(android.content.ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, devEvent), null, null)
        app.device.sync(app.repo.calendar(calId)!!); app.repo.changed(notify = false)
        assertNull(app.repo.events().firstOrNull { it.calendarId == calId && it.title.startsWith("Anniversaire") })
    }
}
