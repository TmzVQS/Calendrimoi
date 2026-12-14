package app.calendrimoi.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Réglages de l'appli (privés au téléphone ; les portables sont repris dans la sauvegarde). */
class Prefs(context: Context, name: String = "calendrimoi") {
    private val sp: SharedPreferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    /** 0 = comme le système, 1 = clair, 2 = sombre. */
    private val _theme = MutableStateFlow(sp.getInt("theme", 0))
    val theme: StateFlow<Int> = _theme.asStateFlow()
    fun setTheme(v: Int) { sp.edit { putInt("theme", v) }; _theme.value = v }

    var onboarded by bool("onboarded", false)
    /** Autorisation des notifications déjà demandée une fois depuis l'écran principal. */
    var askedNotifications by bool("asked_notifications", false)
    /** Calendrier proposé pour les nouveaux évènements. */
    var defaultCalendar by long("default_calendar", 0L)
    /** Durée par défaut d'un rendez-vous (minutes). */
    var defaultDuration by int("default_duration", 60)
    /** Rappel par défaut (minutes avant ; -1 = aucun). */
    var defaultReminder by int("default_reminder", 30)
    private var defaultRemindersRaw by string("default_reminders")
    /** Rappels par défaut (avec une heure), plusieurs possibles : 15 min et la veille… */
    var defaultReminders: List<Int>
        get() = if (sp.contains("default_reminders")) defaultRemindersRaw.split(',').mapNotNull { it.trim().toIntOrNull() }
            else listOfNotNull(defaultReminder.takeIf { it >= 0 })
        set(v) { defaultRemindersRaw = v.distinct().sorted().joinToString(","); defaultReminder = v.minOrNull() ?: -1 }
    /** Rappel par défaut d'une journée entière (voir Fmt.reminderChoicesAllDay ; -100000 = aucun). */
    var defaultReminderAllDay by int("default_reminder_all_day", -540)
    var showHolidays by bool("holidays", true)
    var showWeekNumbers by bool("week_numbers", false)
    /** Onglet affiché à l'ouverture (0 = mois, 1 = agenda, 2 = jour). */
    var startTab by int("start_tab", 0)
    var remindersOn by bool("reminders_on", true)
    var snoozeMin by int("snooze_min", 10)
    /** Rappels aussi pour les agendas liés (Google…) ; à couper si l'appli Google Agenda prévient déjà. */
    var remindLinked by bool("remind_linked", true)
    /** Dernier rappel envoyé (heure du déclenchement, ms) : pour ne pas le renvoyer. */
    var lastReminderFired by long("last_reminder_fired", 0L)

    /** Départ habituel pour le temps de trajet (adresse, ville, ou « Ma position »). */
    var homeAddress by string("home_address")
    /** Façon de se déplacer par défaut : « car », « bike », « foot ». */
    var travelMode by string("travel_mode")

    /** Alerte « Il est l'heure de partir » pour les rendez-vous qui ont un lieu. */
    var leaveAlert by bool("leave_alert", true)
    /** Et une alerte 15 min avant l'heure de départ (« Départ dans 15 min »). */
    var leaveEarly by bool("leave_early", false)
    /** Trajets calculés pour ces alertes (JSON, recalculé : pas dans les réglages portables). */
    var leaveTrips by string("leave_trips")

    private var computersRaw by string("ordinateurs")
    /** Changements de chaque ordinateur déjà appliqués (identifiant de l'ordinateur → dernier numéro). Pas dans les réglages portables. */
    var computersApplied: Map<String, Long>
        get() = runCatching { JSONObject(computersRaw.ifEmpty { "{}" }).let { o -> o.keys().asSequence().associateWith { o.getLong(it) } } }.getOrDefault(emptyMap())
        set(v) { computersRaw = JSONObject(v).toString() }

    // --- Mises à jour ---
    var autoCheckUpdates by bool("auto_updates", true)

    // --- Sauvegarde ---
    var backupSecret by string("backup_secret")
    var backupAuto by bool("backup_auto", true)
    /** Fichier de sauvegarde (adresse content://) : toujours le même, mis à jour à chaque changement. */
    var backupUri by string("backup_uri")
    var backupWhere by string("backup_where")
    var backupLast by long("backup_last", 0L)
    var backupError by string("backup_error")
    /** Empreinte du dernier contenu sauvegardé : rien n'est réécrit tant qu'il ne change pas. */
    var backupHash by string("backup_hash")
    /** Modification d'évènement pas encore enregistrée (retrouvée si Android ferme l'appli pendant la saisie). */
    var pendingDraft by string("pending_draft")

    /** Réglages repris dans une sauvegarde. */
    private val portable = listOf(
        "theme", "default_duration", "default_reminder", "default_reminder_all_day", "holidays", "week_numbers", "start_tab",
        "reminders_on", "snooze_min", "remind_linked", "auto_updates", "home_address", "travel_mode", "default_reminders", "leave_alert", "leave_early",
    )

    fun exportJson(): JSONObject {
        val o = JSONObject()
        for (k in portable) sp.all[k]?.let { o.put(k, it) }
        return o
    }

    fun importJson(o: JSONObject) {
        sp.edit {
            for (k in portable) if (o.has(k)) when (val v = o.get(k)) {
                is Boolean -> putBoolean(k, v)
                is Int -> putInt(k, v)
                is Long -> putInt(k, v.toInt())
                is String -> putString(k, v)
            }
        }
        _theme.value = sp.getInt("theme", 0)
    }

    private fun bool(key: String, def: Boolean) = object : ReadWriteProperty<Any, Boolean> {
        override fun getValue(thisRef: Any, property: KProperty<*>) = sp.getBoolean(key, def)
        override fun setValue(thisRef: Any, property: KProperty<*>, value: Boolean) = sp.edit { putBoolean(key, value) }
    }
    private fun int(key: String, def: Int) = object : ReadWriteProperty<Any, Int> {
        override fun getValue(thisRef: Any, property: KProperty<*>) = sp.getInt(key, def)
        override fun setValue(thisRef: Any, property: KProperty<*>, value: Int) = sp.edit { putInt(key, value) }
    }
    private fun long(key: String, def: Long) = object : ReadWriteProperty<Any, Long> {
        override fun getValue(thisRef: Any, property: KProperty<*>) = sp.getLong(key, def)
        override fun setValue(thisRef: Any, property: KProperty<*>, value: Long) = sp.edit { putLong(key, value) }
    }
    private fun string(key: String) = object : ReadWriteProperty<Any, String> {
        override fun getValue(thisRef: Any, property: KProperty<*>) = sp.getString(key, "") ?: ""
        override fun setValue(thisRef: Any, property: KProperty<*>, value: String) = sp.edit { putString(key, value) }
    }
}
