package app.calendrimoi

import android.app.Application
import app.calendrimoi.data.Backup
import app.calendrimoi.data.CalKind
import app.calendrimoi.data.Db
import app.calendrimoi.data.DeviceCalendars
import app.calendrimoi.data.Prefs
import app.calendrimoi.data.Repo
import app.calendrimoi.data.Transfer
import app.calendrimoi.notify.Leave
import app.calendrimoi.notify.Reminders
import app.calendrimoi.update.Updater
import app.calendrimoi.widget.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class CalendrimoiApp : Application() {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var prefs: Prefs; private set
    lateinit var db: Db; private set
    lateinit var repo: Repo; private set
    lateinit var device: DeviceCalendars; private set
    lateinit var transfer: Transfer; private set
    lateinit var updater: Updater; private set
    lateinit var backup: Backup; private set

    private var refreshJob: Job? = null
    private var pushJob: Job? = null
    private val syncMutex = Mutex()

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        db = Db(this)
        repo = Repo(db, prefs) { cals -> onDataChanged(cals) }
        device = DeviceCalendars(this, db)
        transfer = Transfer(this, db)
        updater = Updater(this)
        backup = Backup(this, prefs, db, scope) {
            device.relink()
            repo.changed()
        }
        Reminders.channels(this)
        Reminders.schedulePeriodic(this)
        scope.launch {
            Reminders.reschedule(this@CalendrimoiApp)
            refreshWidgets()
            syncAll(force = false)
            runCatching { Leave.refresh(this@CalendrimoiApp) }
        }
        scope.launch { if (prefs.autoCheckUpdates) updater.check() }
        // Habitudes (suggestions de la saisie rapide) préparées à l'avance : la frappe reste fluide
        scope.launch { repo.version.collectLatest { delay(300); runCatching { repo.habits() } } }
    }

    /** Après un changement : rappels, widgets, sauvegarde, envoi vers l'agenda du téléphone (regroupés). */
    private fun onDataChanged(calendarIds: Set<Long>) {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            // Court regroupement (plusieurs enregistrements d'affilée), puis les widgets d'abord : c'est ce qu'on voit
            delay(100)
            refreshWidgets()
            Reminders.reschedule(this@CalendrimoiApp)
            // Un lieu ajouté ou changé : son heure de départ (réseau, regroupé)
            delay(2000)
            runCatching { Leave.refresh(this@CalendrimoiApp) }
        }
        backup.schedule()
        val linked = calendarIds.mapNotNull { repo.calendar(it) }.filter { it.kind == CalKind.DEVICE }
        if (linked.isNotEmpty()) {
            pushJob?.cancel()
            pushJob = scope.launch {
                delay(1500)
                syncMutex.withLock { withContext(Dispatchers.IO) { linked.forEach { c -> db.calendar(c.id)?.let { device.sync(it) } } } }
                repo.changed(notify = false)
            }
        }
    }

    /**
     * Synchronise les agendas liés et les abonnements. Sans [force], un abonnement n'est rechargé
     * qu'au plus toutes les heures.
     */
    suspend fun syncAll(force: Boolean): Int = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val before = fingerprint()
            var errors = 0
            for (c in db.calendars()) when (c.kind) {
                CalKind.DEVICE -> if (!device.sync(c)) errors++
                CalKind.SUBSCRIPTION -> if (force || System.currentTimeMillis() - c.lastSync > 3600_000L) { if (!transfer.refresh(c)) errors++ }
                CalKind.LOCAL -> Unit
            }
            repo.changed(notify = false)
            // Rien de nouveau (cas le plus courant, à chaque ouverture) : ni rappels à reprogrammer, ni widgets à redessiner
            if (fingerprint() != before) {
                backup.schedule()
                Reminders.reschedule(this@CalendrimoiApp)
                refreshWidgets()
            }
            errors
        }
    }

    /** Contenu des calendriers et évènements (sans les dates de synchronisation), pour savoir si quelque chose a changé. */
    private fun fingerprint(): Int = 31 * repo.events().hashCode() + repo.calendars().map { it.copy(lastSync = 0, syncError = "") }.hashCode()

    /** Redessine les widgets posés (aucun travail s'il n'y en a pas). */
    suspend fun refreshWidgets() {
        runCatching { if (Widgets.any(this)) Widgets.updateAll(this) }
    }
}
