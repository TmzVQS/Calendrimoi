package app.calendrimoi.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import app.calendrimoi.CalendrimoiApp
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

enum class Tab(val label: String) { MONTH("Mois"), WEEK("Semaine"), DAY("Jour"), AGENDA("Agenda"), CALENDARS("Calendriers") }

enum class Page(val title: String) {
    REMINDERS("Rappels"),
    BACKUP("Sauvegarde"),
    DISPLAY("Affichage"),
    WIDGETS("Widgets"),
    TRAVEL("Temps de trajet"),
    UPDATES("Mises à jour"),
    ABOUT("À propos et confidentialité"),
}

/** D'où l'on veut importer (pour montrer le bon mode d'emploi). */
enum class Source(val label: String) { GOOGLE("Google Agenda"), PROTON("Proton Calendar"), APPLE("Calendrier d'Apple (iCloud)"), OUTLOOK("Outlook (Microsoft)"), OTHER("Autre agenda") }

sealed interface Route {
    val title: String

    data class EventView(val eventId: Long, val start: LocalDateTime) : Route { override val title = "Évènement" }
    class EventEdit(val draft: EventDraft) : Route { override val title = if (draft.id == 0L) "Nouvel évènement" else "Modifier" }
    data object Settings : Route { override val title = "Réglages" }
    data class Sub(val page: Page) : Route { override val title = page.title }
    data object Search : Route { override val title = "Rechercher" }
    /** Importer / se connecter (Google, Proton, Apple…). */
    data object Connect : Route { override val title = "Importer ou relier un agenda" }
    data class Guide(val source: Source) : Route { override val title = source.label }
    data object DeviceLink : Route { override val title = "Agendas du téléphone" }
    data class Subscribe(val source: Source, val url: String = "") : Route { override val title = "S'abonner par un lien" }
    data class CalendarEdit(val id: Long) : Route { override val title = if (id == 0L) "Nouveau calendrier" else "Calendrier" }
}

/** Saisie rapide ouverte (avec le jour et l'heure proposés). */
data class QuickAddRequest(val day: LocalDate? = null, val time: LocalTime? = null, val text: String = "")

/** Navigation : un onglet, une pile d'écrans par-dessus, le jour choisi et la saisie rapide. */
class Nav {
    var tab by mutableStateOf(Tab.MONTH)
    /** Onglet Mois : l'année entière (toucher le titre du mois). */
    var showYear by mutableStateOf(false)
    val stack = mutableStateListOf<Route>()
    /** Jour choisi (commun au mois et au jour). */
    var day by mutableStateOf(LocalDate.now())
    var quickAdd by mutableStateOf<QuickAddRequest?>(null)
    /** Message bref en bas de l'écran, avec une action facultative. */
    var toast by mutableStateOf<Toast?>(null)

    /** Bouton d'action en haut à droite de l'écran ouvert (« Enregistrer »). */
    class TopAction(val label: String, val run: () -> Unit)
    var topAction by mutableStateOf<TopAction?>(null)
    /** Écran qui a des changements non enregistrés : on demande avant de le quitter. */
    var unsaved: (() -> Boolean)? = null
    var askLeave by mutableStateOf(false)

    /** Retour demandé par la personne (flèche, geste) : confirmation si des changements seraient perdus. */
    fun back() { if (unsaved?.invoke() == true) askLeave = true else pop() }
    fun leaveWithoutSaving() { askLeave = false; unsaved = null; pop() }

    fun push(r: Route) { stack += r }
    fun pop(): Boolean = if (stack.isNotEmpty()) { topAction = null; unsaved = null; stack.removeAt(stack.lastIndex); true } else false
    fun replace(r: Route) { if (stack.isNotEmpty()) stack[stack.lastIndex] = r else stack += r }
    fun home(t: Tab) { stack.clear(); tab = t }
    fun say(text: String, action: String? = null, onAction: (() -> Unit)? = null) { toast = Toast(text, action, onAction) }
    /** Montre un jour (dans l'onglet Mois, ou Jour si on y est). */
    fun show(d: LocalDate) { day = d; stack.clear(); showYear = false; if (tab != Tab.DAY && tab != Tab.WEEK) tab = Tab.MONTH }
}

data class Toast(val text: String, val action: String? = null, val onAction: (() -> Unit)? = null)

val LocalNav = staticCompositionLocalOf<Nav> { error("Nav") }
val LocalApp = staticCompositionLocalOf<CalendrimoiApp> { error("App") }

/** Charge des données hors du fil principal ; recharge quand la base change ou quand une clé change. */
@Composable
fun <T> load(vararg keys: Any?, block: suspend CalendrimoiApp.() -> T): State<T?> {
    val app = LocalApp.current
    val version by app.repo.version.collectAsState()
    return produceState<T?>(null, version, *keys) {
        value = withContext(Dispatchers.IO) { app.block() }
    }
}

/**
 * Heure actuelle, à la minute : la ligne « maintenant », les rendez-vous passés et « aujourd'hui » suivent l'heure
 * tant que l'appli est ouverte. Une seule horloge pour toute l'appli, arrêtée quand elle n'est pas à l'écran ;
 * seuls les éléments qui la lisent sont redessinés, une fois par minute.
 */
val LocalNow = androidx.compose.runtime.compositionLocalOf { java.time.LocalDateTime.now() }

@Composable
fun rememberClock(): State<java.time.LocalDateTime> {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    return produceState(java.time.LocalDateTime.now().withSecond(0).withNano(0), owner) {
        owner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                val now = java.time.LocalDateTime.now()
                value = now.withSecond(0).withNano(0)
                kotlinx.coroutines.delay(60_000L - (now.second * 1000L + now.nano / 1_000_000))
            }
        }
    }
}
