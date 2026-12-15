package app.calendrimoi.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.provider.Settings
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.calendrimoi.CalendrimoiApp
import app.calendrimoi.MainActivity
import app.calendrimoi.R
import app.calendrimoi.data.CalKind
import app.calendrimoi.data.Fmt
import app.calendrimoi.data.Occ
import kotlinx.coroutines.runBlocking
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Un rappel à envoyer : l'occurrence et l'heure du rappel ([leave] : « il est l'heure de partir », [minutes] de trajet). */
data class Due(val occ: Occ, val at: LocalDateTime, val minutes: Int, val leave: Boolean = false, /** 15 min avant l'heure de départ */ val early: Boolean = false)

object Reminders {
    // Un canal ne se modifie pas : nouvel identifiant à chaque changement de son/vibration
    // (« rappels » jusqu'à 1.0.15 sans vibration, « rappels_son » 1.0.16 vibration trop courte pour être sentie)
    const val CHANNEL = "rappels_v3"
    const val ACTION_FIRE = "app.calendrimoi.FIRE"
    const val ACTION_SNOOZE = "app.calendrimoi.SNOOZE"
    const val ACTION_TICK = "app.calendrimoi.TICK"
    const val EXTRA_EVENT = "event"
    const val EXTRA_START = "start"

    fun channels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        for (old in listOf("rappels", "rappels_son")) nm.deleteNotificationChannel(old)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Rappels de rendez-vous", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Avant chaque évènement qui a un rappel"
            // Son de notification du téléphone (muet en mode silencieux ou vibreur) et trois vibrations nettes
            setSound(Settings.System.DEFAULT_NOTIFICATION_URI, AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 250, 500, 250, 500)
        })
    }

    private fun ms(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Rappels à venir (dans l'ordre), de [after] exclu à [after] + 8 jours. */
    fun dueList(app: CalendrimoiApp, after: LocalDateTime): List<Due> {
        val horizon = after.plusDays(8)
        // Les rappels d'un évènement peuvent aller jusqu'à une semaine avant : on regarde un peu plus loin
        val occ = app.repo.occurrences(after.toLocalDate(), horizon.toLocalDate().plusDays(8))
        val out = ArrayList<Due>()
        for (o in occ) {
            if (o.cal.id == -1L) continue
            if (o.cal.kind == CalKind.DEVICE && !app.prefs.remindLinked) continue
            for (m in o.event.reminders) {
                val at = o.start.minusMinutes(m.toLong())
                if (at > after && at <= horizon) out += Due(o, at, m)
            }
        }
        out += Leave.dueList(app, after, horizon)
        return out.sortedBy { it.at }
    }

    /** Programme le prochain rappel (une seule alarme à la fois) et le prochain rafraîchissement des widgets. */
    fun reschedule(context: Context) {
        val app = context.applicationContext as CalendrimoiApp
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(context, 1, Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.cancel(pi)
        val now = LocalDateTime.now()
        if (app.prefs.remindersOn) {
            val sent = java.time.Instant.ofEpochMilli(app.prefs.lastReminderFired).atZone(ZoneId.systemDefault()).toLocalDateTime()
            val next = dueList(app, maxOf(now.minusSeconds(1), sent)).firstOrNull()
            if (next != null) {
                val t = ms(next.at)
                if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
            }
        }
        // Widgets : à minuit, et quand un évènement du jour commence ou se termine
        val tick = PendingIntent.getBroadcast(context, 2, Intent(context, ReminderReceiver::class.java).setAction(ACTION_TICK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.cancel(tick)
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay().plusSeconds(5)
        val nextEdge = app.repo.occurrences(now.toLocalDate(), now.toLocalDate()).filter { !it.allDay }
            .flatMap { listOf(it.start, it.end) }.filter { it > now }.minOrNull()
        val at = listOfNotNull(midnight, nextEdge?.plusSeconds(5)).min()
        am.set(AlarmManager.RTC, ms(at), tick)
    }

    /** Envoie les rappels arrivés depuis le dernier envoi, puis programme le suivant. */
    fun fire(context: Context) {
        val app = context.applicationContext as CalendrimoiApp
        val now = LocalDateTime.now()
        val since = app.prefs.lastReminderFired.takeIf { it > 0 }?.let { java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime() }
            ?.coerceAtLeast(now.minusHours(2)) ?: now.minusMinutes(10)
        val due = dueList(app, since).filter { it.at <= now.plusSeconds(30) }
        // Plusieurs rappels du même évènement à la fois : un seul
        for (d in due.filter { !it.leave }.distinctBy { it.occ.key }) notify(context, d.occ)
        for (d in due.filter { it.leave }) Leave.notify(context, d)
        app.prefs.lastReminderFired = System.currentTimeMillis() + 30_000
        reschedule(context)
    }

    fun notify(context: Context, o: Occ) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val id = o.key.hashCode()
        val open = PendingIntent.getActivity(context, id, Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_EVENT, o.event.id).putExtra(MainActivity.EXTRA_START, o.start.toString())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val app = context.applicationContext as CalendrimoiApp
        val snooze = PendingIntent.getBroadcast(context, id, Intent(context, ReminderReceiver::class.java).setAction(ACTION_SNOOZE)
            .putExtra(EXTRA_EVENT, o.event.id).putExtra(EXTRA_START, o.start.toString()), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val whenText = Fmt.relative(o.start, o.end, o.allDay).let { rel ->
            if (o.allDay) "${Fmt.dayTitle(o.start.toLocalDate())} · toute la journée" else "$rel · ${Fmt.range(o)}"
        }
        val body = listOf(whenText, o.event.location).filter { it.isNotBlank() }.joinToString("\n")
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(o.color)
            .setContentTitle(o.title)
            .setContentText(whenText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setWhen(ms(o.start)).setShowWhen(false)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "Rappeler dans ${app.prefs.snoozeMin} min", snooze)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    /** Synchronisation régulière (agendas du téléphone, abonnements) et filet de sécurité pour les rappels. */
    fun schedulePeriodic(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "sync", ExistingPeriodicWorkPolicy.UPDATE, PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS).build(),
        )
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as CalendrimoiApp
        app.syncAll(force = false)
        // Heures de départ des prochains rendez-vous (réseau)
        runCatching { Leave.refresh(app) }
        Reminders.reschedule(applicationContext)
        app.refreshWidgets()
        return Result.success()
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as CalendrimoiApp
        val pending: PendingResult? = goAsync()
        Thread {
            try {
                when (intent.action) {
                    Reminders.ACTION_FIRE -> Reminders.fire(context)
                    Reminders.ACTION_TICK -> { runBlocking { app.refreshWidgets() }; Reminders.reschedule(context) }
                    Reminders.ACTION_SNOOZE -> {
                        val eventId = intent.getLongExtra(Reminders.EXTRA_EVENT, 0)
                        val start = intent.getStringExtra(Reminders.EXTRA_START)?.let { LocalDateTime.parse(it) }
                        val o = start?.let { s -> app.repo.occurrences(s.toLocalDate(), s.toLocalDate()).firstOrNull { it.event.id == eventId && it.start == s } }
                        context.getSystemService(NotificationManager::class.java).cancel((o?.key ?: "").hashCode())
                        if (o != null) {
                            val am = context.getSystemService(AlarmManager::class.java)
                            val pi = PendingIntent.getBroadcast(context, o.key.hashCode(), Intent(context, ReminderReceiver::class.java).setAction(ACTION_SNOOZED)
                                .putExtra(Reminders.EXTRA_EVENT, eventId).putExtra(Reminders.EXTRA_START, start.toString()), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                            val t = System.currentTimeMillis() + app.prefs.snoozeMin * 60_000L
                            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
                            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
                        }
                    }
                    ACTION_SNOOZED -> {
                        val eventId = intent.getLongExtra(Reminders.EXTRA_EVENT, 0)
                        val start = intent.getStringExtra(Reminders.EXTRA_START)?.let { LocalDateTime.parse(it) } ?: return@Thread
                        app.repo.occurrences(start.toLocalDate(), start.toLocalDate()).firstOrNull { it.event.id == eventId && it.start == start }
                            ?.let { Reminders.notify(context, it) }
                    }
                    Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                    AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                        app.repo.changed(notify = false)
                        Reminders.reschedule(context)
                        runBlocking { app.refreshWidgets() }
                    }
                }
            } finally { pending?.finish() }
        }.start()
    }

    companion object { const val ACTION_SNOOZED = "app.calendrimoi.SNOOZED" }
}
