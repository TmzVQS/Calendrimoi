package app.calendrimoi.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.calendrimoi.CalendrimoiApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Calendrier partagé avec l'ordinateur, par DomoTech (TmzVQS/DomoTech) :
 *
 * - **Téléphone → ordinateur** : la sauvegarde chiffrée, envoyée par DomoTech ; on le prévient à chaque sauvegarde
 *   ([notifyDomoTech]) pour qu'elle parte tout de suite.
 * - **Ordinateur → téléphone** : ce qui a été ajouté, modifié ou supprimé dans DomoTech sur l'ordinateur arrive ici
 *   ([Receiver]), chiffré avec le mot de passe de sauvegarde (même format que la sauvegarde) : personne d'autre ne
 *   peut en fabriquer. On l'applique, puis la sauvegarde suivante dit à l'ordinateur jusqu'où on en est
 *   (`"ordinateurs": {"<id>": n}`).
 */
object PcSync {
    const val ACTION = "app.calendrimoi.MODIFS_ORDINATEUR"
    const val EXTRA = "donnees"
    /** Version de développement : parle à la version de développement de DomoTech. */
    private val DOMOTECH = "app.entrepot" + if (app.calendrimoi.BuildConfig.DEBUG) ".debug" else ""
    private const val TAG = "Calendrimoi"

    /** Demande à DomoTech d'envoyer la sauvegarde (et de rapporter les changements de l'ordinateur). */
    fun notifyDomoTech(context: Context) {
        runCatching { context.sendBroadcast(Intent("app.entrepot.SAUVEGARDE_PRETE").setPackage(DOMOTECH)) }
    }

    data class Result(val applied: Int, val skipped: Int, val computer: String, val fresh: Boolean)

    /** Applique un paquet de l'ordinateur (déjà déchiffré). Les changements faits depuis sur le téléphone gagnent. */
    fun apply(repo: Repo, prefs: Prefs, json: JSONObject): Result {
        val pc = json.getString("pc")
        val done = prefs.computersApplied[pc] ?: 0L
        val ops = json.optJSONArray("ops") ?: JSONArray()
        val editable = repo.calendars().filter { it.canEdit }.associateBy { it.id }
        var applied = 0
        var skipped = 0
        var last = done
        for (i in 0 until ops.length()) {
            val o = ops.getJSONObject(i)
            val id = o.getLong("id")
            if (id <= done) continue
            last = maxOf(last, id)
            val uid = o.getString("uid")
            val updated = o.optLong("updated")
            val local = repo.events().firstOrNull { it.uid == uid }
            // Modifié sur le téléphone après l'ordinateur : on garde la version du téléphone
            if (local != null && local.updated > updated) { skipped++; continue }
            when (o.getString("op")) {
                "delete" -> if (local != null && repo.calendar(local.calendarId)?.canEdit == true) { repo.delete(local); applied++ }
                "save" -> {
                    val e = o.getJSONObject("event")
                    val cal = editable[e.getLong("calendar")] ?: local?.let { editable[it.calendarId] } ?: repo.defaultCalendar()
                    if (cal == null) { skipped++; continue }
                    val base = local ?: Event(calendarId = cal.id, uid = uid, title = "", start = LocalDateTime.now(), end = LocalDateTime.now())
                    repo.save(base.copy(
                        calendarId = cal.id,
                        title = e.optString("title"), location = e.optString("location"), notes = e.optString("notes"),
                        allDay = e.optBoolean("allDay"),
                        start = LocalDateTime.parse(e.getString("start")), end = LocalDateTime.parse(e.getString("end")),
                        rrule = e.optString("rrule"),
                        exdates = e.optJSONArray("exdates")?.let { a -> (0 until a.length()).mapNotNull { runCatching { LocalDate.parse(a.getString(it)) }.getOrNull() }.toSet() } ?: emptySet(),
                        reminders = e.optJSONArray("reminders")?.let { a -> (0 until a.length()).map { a.getInt(it) } } ?: emptyList(),
                        color = if (e.has("color") && !e.isNull("color")) e.getInt("color") else base.color,
                        departure = e.optString("departure", base.departure), travelMode = e.optString("travelMode", base.travelMode),
                    ))
                    applied++
                }
            }
        }
        prefs.computersApplied = prefs.computersApplied + (pc to last)
        return Result(applied, skipped, json.optString("nom"), last > done)
    }

    /** Reçoit les changements de l'ordinateur, transmis par DomoTech. */
    class Receiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val data = intent.getByteArrayExtra(EXTRA) ?: return
            // N'importe quelle appli peut envoyer ce message : un paquet démesuré (taille, nombre de tours de
            // chiffrement) est ignoré sans calcul, pour ne pas vider la batterie
            if (data.size > 4_000_000 || BackupCrypto.iterationsOf(data) !in 1_000..BackupCrypto.ITERATIONS) return
            val app = context.applicationContext as CalendrimoiApp
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val pw = SecretBox.open(app.prefs.backupSecret) ?: return@launch
                    // Seul quelqu'un qui connaît le mot de passe de sauvegarde peut écrire ce paquet
                    val json = JSONObject(String(BackupCrypto.gunzip(BackupCrypto.decrypt(data, pw.toCharArray()))))
                    val r = apply(app.repo, app.prefs, json)
                    Log.i(TAG, "ordinateur ${r.computer} : ${r.applied} appliquée(s), ${r.skipped} ignorée(s)")
                    // La sauvegarde dit à l'ordinateur ce qui est fait (même si tout était déjà là)
                    if (r.fresh) app.backup.schedule(500)
                } catch (t: Throwable) {
                    Log.w(TAG, "changements de l'ordinateur", t)
                } finally {
                    pending.finish()
                }
            }
        }
    }
}
