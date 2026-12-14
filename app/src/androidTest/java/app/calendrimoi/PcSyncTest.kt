package app.calendrimoi

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.calendrimoi.data.BackupCrypto
import app.calendrimoi.data.PcSync
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Rendez-vous ajoutés sur l'ordinateur (DomoTech) : reçus chiffrés, appliqués une seule fois, accusés dans la sauvegarde. */
@RunWith(AndroidJUnit4::class)
class PcSyncTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val app = ctx.applicationContext as CalendrimoiApp
    private val pw = "essai-ordinateur"
    private val oldSecret = app.prefs.backupSecret
    private val oldApplied = app.prefs.computersApplied

    @After fun cleanup() {
        app.repo.events().filter { it.uid.startsWith("pc-essai") }.forEach { app.repo.delete(it) }
        app.prefs.backupSecret = oldSecret
        app.prefs.computersApplied = oldApplied
    }

    private fun send(ops: JSONArray) {
        val body = JSONObject().put("format", 1).put("pc", "pc-test").put("nom", "Essai").put("ops", ops)
        val blob = BackupCrypto.encrypt(BackupCrypto.gzip(body.toString().toByteArray()), pw.toCharArray(), 1000)
        ctx.sendBroadcast(Intent(PcSync.ACTION).setClassName(ctx.packageName, "app.calendrimoi.data.PcSync\$Receiver").putExtra(PcSync.EXTRA, blob))
        Thread.sleep(2500)
    }

    private fun save(id: Int, title: String, updated: Long) = JSONObject().put("id", id).put("op", "save").put("uid", "pc-essai-1@calendrimoi").put("updated", updated)
        .put("event", JSONObject().put("calendar", app.repo.defaultCalendar()!!.id).put("uid", "pc-essai-1@calendrimoi").put("title", title)
            .put("allDay", false).put("start", "2026-12-19T12:00:00").put("end", "2026-12-19T14:00:00").put("reminders", JSONArray().put(60)))

    @Test fun ajoutModificationSuppression() {
        app.backup.setPassword(pw)
        app.prefs.computersApplied = emptyMap()
        val now = System.currentTimeMillis()
        send(JSONArray().put(save(1, "Pique-nique", now)))
        var e = app.repo.events().single { it.uid == "pc-essai-1@calendrimoi" }
        assertEquals("Pique-nique", e.title)
        assertEquals(12, e.start.hour)
        assertEquals(listOf(60), e.reminders)
        // Même paquet reçu deux fois (l'ordinateur ne l'a pas encore oublié) : rien de plus
        send(JSONArray().put(save(1, "Pique-nique", now)))
        assertEquals(1, app.repo.events().count { it.uid == "pc-essai-1@calendrimoi" })
        // L'accusé part dans la sauvegarde
        val snap = JSONObject(String(BackupCrypto.gunzip(app.backup.snapshot())))
        assertEquals(1L, snap.getJSONObject("ordinateurs").getLong("pc-test"))
        // Modifié sur le téléphone après l'ordinateur : la version du téléphone gagne
        e = app.repo.events().single { it.uid == "pc-essai-1@calendrimoi" }
        app.repo.save(e.copy(title = "Pique-nique au parc"))
        send(JSONArray().put(save(2, "Pique-nique (ordi)", now)))
        assertEquals("Pique-nique au parc", app.repo.events().single { it.uid == "pc-essai-1@calendrimoi" }.title)
        // Suppression
        send(JSONArray().put(JSONObject().put("id", 3).put("op", "delete").put("uid", "pc-essai-1@calendrimoi").put("updated", System.currentTimeMillis())))
        assertNull(app.repo.events().firstOrNull { it.uid == "pc-essai-1@calendrimoi" })
        // Mauvais mot de passe : ignoré
        app.backup.setPassword("autre")
        send(JSONArray().put(save(4, "Intrus", System.currentTimeMillis())))
        assertNull(app.repo.events().firstOrNull { it.uid == "pc-essai-1@calendrimoi" })
    }
}
