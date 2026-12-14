package app.calendrimoi

import app.calendrimoi.data.BackupCrypto
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Même format que DomoTech sur l'ordinateur (bureau/src/calendar.rs) : on écrit une sauvegarde d'essai qu'il relit
 * dans ses tests, et on relit le paquet de changements qu'il écrit dans les siens.
 */
class PcFormatTest {
    private val testdata = File("../../EntrepotMacDroid/bureau/tests/testdata")

    @Test fun sauvegardePourLOrdinateur() {
        val snapshot = """{"format":1,"created":1765700000000,"prefs":{"default_duration":60,"default_reminders":"30"},"defaultCalendar":1,
            "ordinateurs":{"pc-essai":3},
            "data":{"calendars":[{"id":1,"name":"Personnel","color":-11905578,"kind":"LOCAL","visible":true,"readOnly":false}],
            "events":[{"calendar":1,"uid":"essai-1@calendrimoi","title":"Dentiste","location":"Nice","notes":"","allDay":false,
            "start":"2026-12-15T09:30","end":"2026-12-15T10:30","rrule":"","exdates":[],"reminders":[30],"updated":1765700000000,"departure":"Hyères"}]}}"""
        val enc = BackupCrypto.encrypt(BackupCrypto.gzip(snapshot.toByteArray()), "test-calendrier".toCharArray(), 1000)
        // Relu ici d'abord
        assertEquals(snapshot, String(BackupCrypto.gunzip(BackupCrypto.decrypt(enc, "test-calendrier".toCharArray()))))
        // Écrit une fois (relu par les tests de DomoTech) : ne change pas à chaque essai
        val f = File(testdata, "calendrimoi-essai.sauvegarde")
        if (testdata.isDirectory && !f.exists()) f.writeBytes(enc)
    }

    @Test fun changementsDeLOrdinateur() {
        val f = File(testdata, "calendrimoi-modifs-essai.bin")
        if (!f.exists()) return // écrit par les tests Rust de DomoTech
        val json = JSONObject(String(BackupCrypto.gunzip(BackupCrypto.decrypt(f.readBytes(), "test-calendrier".toCharArray()))))
        assertEquals("pc-essai", json.getString("pc"))
        val op = json.getJSONArray("ops").getJSONObject(0)
        assertEquals("save", op.getString("op"))
        val e = op.getJSONObject("event")
        assertEquals("Garage", e.getString("title"))
        // Les dates de Rust se relisent avec LocalDateTime
        assertEquals(java.time.LocalDateTime.of(2026, 12, 16, 8, 30), java.time.LocalDateTime.parse(e.getString("start")))
    }
}
