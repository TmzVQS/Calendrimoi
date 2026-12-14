package app.calendrimoi.notify

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import app.calendrimoi.CalendrimoiApp
import app.calendrimoi.MainActivity
import app.calendrimoi.R
import app.calendrimoi.data.Fmt
import app.calendrimoi.data.Occ
import app.calendrimoi.net.Travel
import app.calendrimoi.ui.leaveAt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * « Il est l'heure de partir » : pour les rendez-vous des prochaines heures qui ont un lieu, le temps de trajet est
 * calculé à l'avance (départ de l'évènement, sinon départ habituel, sinon position) et une alerte arrive à l'heure
 * de départ, avec « Y aller » pour lancer l'appli de GPS.
 */
object Leave {
    private const val TAG = "Calendrimoi"
    /** Rendez-vous regardés : ceux qui commencent dans les 36 prochaines heures. */
    private const val HORIZON_H = 36L
    private val mutex = Mutex()
    /** Alerte « Départ dans 15 min » (réglage). */
    const val EARLY = 15L

    /** Trajet retenu pour une occurrence (la clé change si le lieu, le départ ou le mode change). */
    data class Known(val minutes: Int, val mode: Travel.Mode, val computed: Long)

    fun from(app: CalendrimoiApp, o: Occ): String = o.event.departure.ifBlank { app.prefs.homeAddress }.ifBlank { Travel.HERE }
    private fun mode(app: CalendrimoiApp, o: Occ) = Travel.Mode.of(o.event.travelMode.ifBlank { app.prefs.travelMode })
    private fun key(app: CalendrimoiApp, o: Occ) = "${o.key}|${o.event.location.trim()}|${from(app, o)}|${mode(app, o).id}"

    private fun read(app: CalendrimoiApp): Map<String, Known> = runCatching {
        val o = JSONObject(app.prefs.leaveTrips.ifEmpty { "{}" })
        o.keys().asSequence().associateWith { k -> o.getJSONObject(k).let { Known(it.getInt("m"), Travel.Mode.of(it.getString("mode")), it.getLong("t")) } }
    }.getOrDefault(emptyMap())

    private fun write(app: CalendrimoiApp, m: Map<String, Known>) {
        app.prefs.leaveTrips = JSONObject().apply { m.forEach { (k, v) -> put(k, JSONObject().put("m", v.minutes).put("mode", v.mode.id).put("t", v.computed)) } }.toString()
    }

    private fun candidates(app: CalendrimoiApp, now: LocalDateTime): List<Occ> =
        app.repo.occurrences(now.toLocalDate(), now.plusHours(HORIZON_H).toLocalDate())
            .filter { !it.allDay && it.cal.id != -1L && it.event.location.isNotBlank() && it.start > now && it.start <= now.plusHours(HORIZON_H) }

    /** Temps de trajet connu pour [o] (null : pas encore calculé, ou pas d'alerte pour lui). */
    fun minutes(app: CalendrimoiApp, o: Occ): Known? = if (!app.prefs.leaveAlert) null else read(app)[key(app, o)]

    /**
     * Calcule les trajets qui manquent ou qui sont vieux (plus de 3 h, ou 30 min quand le départ approche : la
     * position a pu changer). Réseau : à appeler hors du fil principal. Renvoie true si quelque chose a changé.
     */
    suspend fun refresh(app: CalendrimoiApp): Boolean = mutex.withLock {
        if (!app.prefs.leaveAlert || !app.prefs.remindersOn) return false
        withContext(Dispatchers.IO) {
            val now = LocalDateTime.now()
            val nowMs = System.currentTimeMillis()
            val old = read(app)
            val next = HashMap<String, Known>()
            var changed = false
            for (o in candidates(app, now)) {
                val k = key(app, o)
                val prev = old[k]
                val soon = o.start.minusHours(3) < now
                val maxAge = if (soon) 30 * 60_000L else 3 * 3600_000L
                if (prev != null && nowMs - prev.computed < maxAge) { next[k] = prev; continue }
                val from = from(app, o)
                if (Travel.isHere(from) && !Travel.hasLocationPermission(app)) { prev?.let { next[k] = it }; continue }
                try {
                    val t = Travel.estimate(app, from, o.event.location, mode(app, o))
                    next[k] = Known(t.minutes, t.mode, nowMs)
                    Log.i(TAG, "départ pour « ${o.title} » : ${leaveAt(o.start, t.minutes)} (${t.minutes} min)")
                    changed = changed || prev?.minutes != t.minutes
                } catch (e: Exception) {
                    // Hors ligne, lieu introuvable… : on garde l'ancien calcul s'il y en a un
                    prev?.let { next[k] = it }
                    Log.i(TAG, "trajet pour « ${o.title} » : ${e.message}")
                }
            }
            if (next.keys != old.keys) changed = true
            write(app, next)
            if (changed) Reminders.reschedule(app)
            changed
        }
    }

    /** Heures de départ à venir : (occurrence, heure de départ, minutes de trajet). */
    fun dueList(app: CalendrimoiApp, after: LocalDateTime, horizon: LocalDateTime): List<Due> {
        if (!app.prefs.leaveAlert) return emptyList()
        val known = read(app)
        if (known.isEmpty()) return emptyList()
        val early = app.prefs.leaveEarly
        return candidates(app, after.minusHours(1)).flatMap { o ->
            val k = known[key(app, o)] ?: return@flatMap emptyList()
            val at = leaveAt(o.start, k.minutes)
            listOfNotNull(Due(o, at, k.minutes, leave = true), if (early) Due(o, at.minusMinutes(EARLY), k.minutes, leave = true, early = true) else null)
                .filter { it.at > after && it.at <= horizon }
        }
    }

    fun notify(context: Context, d: Due) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val o = d.occ
        val id = ((if (d.early) "bientot " else "partir ") + o.key).hashCode()
        val open = PendingIntent.getActivity(context, id, Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_EVENT, o.event.id).putExtra(MainActivity.EXTRA_START, o.start.toString())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val go = PendingIntent.getActivity(context, id + 1, Travel.navigationIntent(o.event.location, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val app = context.applicationContext as CalendrimoiApp
        val mode = Travel.Mode.of(o.event.travelMode.ifBlank { app.prefs.travelMode })
        val text = "${o.title} à ${Fmt.time(o.start.toLocalTime())} · ${Fmt.duration(d.minutes.toLong())} ${mode.label.lowercase()}"
        val n = NotificationCompat.Builder(context, Reminders.CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(o.color)
            .setContentTitle(if (d.early) "Départ dans $EARLY min" else "Il est l'heure de partir")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$text\n${o.event.location}"))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setWhen(o.start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()).setShowWhen(false)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "Y aller", go)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(id, n)
    }
}
