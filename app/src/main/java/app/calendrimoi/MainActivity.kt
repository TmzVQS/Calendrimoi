package app.calendrimoi

import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.calendrimoi.ui.Alert
import app.calendrimoi.ui.AgendaScreen
import app.calendrimoi.ui.CalendarEditScreen
import app.calendrimoi.ui.CalendarsScreen
import app.calendrimoi.ui.CalendrimoiTheme
import app.calendrimoi.ui.ConnectScreen
import app.calendrimoi.ui.DayScreen
import app.calendrimoi.ui.DeviceLinkScreen
import app.calendrimoi.ui.EventDraft
import app.calendrimoi.ui.EventEditScreen
import app.calendrimoi.ui.EventScreen
import app.calendrimoi.ui.FloatingTabs
import app.calendrimoi.ui.GuideScreen
import app.calendrimoi.ui.IconButton
import app.calendrimoi.ui.ImportUri
import app.calendrimoi.ui.LocalApp
import app.calendrimoi.ui.LocalBottomPad
import app.calendrimoi.ui.LocalNav
import app.calendrimoi.ui.LocalNow
import app.calendrimoi.ui.Messages
import app.calendrimoi.ui.MonthScreen
import app.calendrimoi.ui.Nav
import app.calendrimoi.ui.Onboarding
import app.calendrimoi.ui.OneLine
import app.calendrimoi.ui.Palette
import app.calendrimoi.ui.QuickAddRequest
import app.calendrimoi.ui.QuickAddSheet
import app.calendrimoi.ui.Route
import app.calendrimoi.ui.SearchScreen
import app.calendrimoi.ui.SettingsScreen
import app.calendrimoi.ui.SideTabs
import app.calendrimoi.ui.SoftCurve
import app.calendrimoi.ui.Source
import app.calendrimoi.ui.SubScreen
import app.calendrimoi.ui.SubscribeScreen
import app.calendrimoi.ui.Tab
import app.calendrimoi.ui.TextButton
import app.calendrimoi.ui.TopAppBar
import app.calendrimoi.ui.WeekScreen
import app.calendrimoi.ui.YearScreen
import app.calendrimoi.ui.glassSource
import app.calendrimoi.ui.rememberClock
import app.calendrimoi.data.PcSync
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import java.time.LocalDate
import kotlinx.coroutines.launch
import java.time.LocalDateTime

class MainActivity : ComponentActivity() {

    private val nav = Nav()
    /** Fichier .ics ouvert avec Calendrimoi (depuis un e-mail, le gestionnaire de fichiers…). */
    private var incomingIcs by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as CalendrimoiApp
        nav.tab = when (app.prefs.startTab) { 1 -> Tab.AGENDA; 2 -> Tab.DAY; 3 -> Tab.WEEK; else -> Tab.MONTH }
        // Modification laissée en cours quand Android a fermé l'appli : on la rouvre
        resumeDraft(app)
        if (savedInstanceState == null) handle(intent)
        setContent {
            val theme by app.prefs.theme.collectAsState()
            CalendrimoiTheme(theme) {
                val now by rememberClock()
                // Minuit passé, appli restée ouverte : le jour affiché suit s'il était « aujourd'hui »
                var shownToday by remember { mutableStateOf(now.toLocalDate()) }
                LaunchedEffect(now.toLocalDate()) {
                    if (nav.day == shownToday) nav.day = now.toLocalDate()
                    shownToday = now.toLocalDate()
                }
                CompositionLocalProvider(LocalApp provides app, LocalNav provides nav, LocalNow provides now) {
                    Root(incomingIcs) { incomingIcs = null }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val app = application as CalendrimoiApp
        app.updater.onAppVisible()
        // Au retour dans l'appli : agendas liés et abonnements à jour
        app.scope.launch { app.syncAll(force = false) }
        // DomoTech : rapporte tout de suite les rendez-vous ajoutés sur l'ordinateur
        PcSync.notifyDomoTech(this)
    }

    override fun onStop() {
        val app = application as CalendrimoiApp
        // Modification en cours : gardée sur le téléphone, au cas où Android fermerait l'appli en arrière-plan
        val d = (nav.stack.lastOrNull() as? Route.EventEdit)?.draft
        if (d != null) app.prefs.pendingDraft = if (d.isChanged()) d.toJson().toString() else ""
        app.updater.onAppHidden()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun resumeDraft(app: CalendrimoiApp) {
        val json = app.prefs.pendingDraft.ifEmpty { return }
        val d = runCatching { EventDraft.fromJson(org.json.JSONObject(json)) { app.repo.event(it) } }.getOrNull()
        if (d == null) { app.prefs.pendingDraft = ""; return }
        nav.push(Route.EventEdit(d))
        nav.say("Votre modification non enregistrée a été retrouvée.")
    }

    /**
     * Ouvre autre chose depuis un widget ou un rappel : les écrans ouverts sont fermés, mais une modification non
     * enregistrée est mise de côté (et proposée tout de suite) plutôt que perdue.
     */
    private fun leaveScreens() {
        val app = application as CalendrimoiApp
        val d = (nav.stack.lastOrNull() as? Route.EventEdit)?.draft
        if (d != null && d.isChanged()) {
            val json = d.toJson().toString()
            d.parked = true
            app.prefs.pendingDraft = json
            nav.say("Modification non enregistrée mise de côté", "Reprendre") {
                EventDraft.fromJson(org.json.JSONObject(json)) { app.repo.event(it) }?.let { nav.push(Route.EventEdit(it)) }
            }
        }
        nav.stack.clear(); nav.topAction = null; nav.unsaved = null
    }

    /** Ouvert depuis un widget, un rappel ou un fichier .ics. */
    private fun handle(i: Intent?) {
        i ?: return
        val eventId = i.getLongExtra(EXTRA_EVENT, 0)
        val start = i.getStringExtra(EXTRA_START)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        val day = if (i.hasExtra(EXTRA_DAY)) LocalDate.ofEpochDay(i.getLongExtra(EXTRA_DAY, 0)) else null
        when {
            i.getBooleanExtra(EXTRA_QUICK_ADD, false) -> { leaveScreens(); day?.let { nav.day = it }; nav.quickAdd = QuickAddRequest(day = day) }
            // Jour férié (identifiant négatif, pas dans la base) : sa journée
            eventId < 0L && start != null -> { leaveScreens(); nav.day = start.toLocalDate(); nav.tab = Tab.DAY }
            eventId != 0L && start != null -> { leaveScreens(); nav.day = start.toLocalDate(); nav.push(Route.EventView(eventId, start)) }
            day != null -> { leaveScreens(); nav.day = day; nav.tab = Tab.DAY }
            i.action == Intent.ACTION_VIEW && i.data != null && i.data?.scheme != "calendrimoi" -> incomingIcs = i.data
            i.action == Intent.ACTION_SEND -> androidx.core.content.IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)?.let { incomingIcs = it }
        }
        i.removeExtra(EXTRA_EVENT); i.removeExtra(EXTRA_QUICK_ADD); i.removeExtra(EXTRA_DAY)
    }

    companion object {
        const val EXTRA_EVENT = "event_id"
        const val EXTRA_START = "event_start"
        const val EXTRA_DAY = "day"
        const val EXTRA_QUICK_ADD = "quick_add"
    }
}

/** Où l'on est : la profondeur (pour le sens du glissement), l'écran ouvert, l'onglet dessous. */
private class Place(val depth: Int, val screen: Route?, val tab: Tab) {
    val key: String = when (screen) {
        null -> "tab:$tab"
        is Route.EventEdit -> "s$depth:edit${System.identityHashCode(screen.draft)}"
        else -> "s$depth:$screen"
    }
    override fun equals(other: Any?) = other is Place && other.key == key
    override fun hashCode() = key.hashCode()
}

@Composable
private fun Root(incomingIcs: Uri?, onIcsHandled: () -> Unit) {
    val nav = LocalNav.current
    val app = LocalApp.current
    val c = Palette.colors
    var onboarded by remember { mutableStateOf(app.prefs.onboarded && app.repo.calendars().isNotEmpty()) }
    if (!onboarded) { Onboarding { onboarded = true }; return }

    // Rappels : si les notifications ne sont pas autorisées (réinstallation, restauration…), on le demande une fois
    val notifPerm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33 && !app.prefs.askedNotifications &&
            app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            app.prefs.askedNotifications = true
            notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val top = nav.stack.lastOrNull()
    BackHandler(enabled = top != null) { nav.back() }
    if (nav.askLeave) Alert(
        onDismissRequest = { nav.askLeave = false }, danger = true,
        title = { Text("Abandonner les modifications ?") },
        text = { Text("Ce que vous avez changé ne sera pas enregistré.") },
        confirmButton = { TextButton({ nav.leaveWithoutSaving() }) { OneLine("Abandonner") } },
        dismissButton = { TextButton({ nav.askLeave = false }) { OneLine("Continuer") } },
    )
    BackHandler(enabled = top == null && (nav.tab != Tab.MONTH || nav.showYear)) { if (nav.showYear) nav.showYear = false else nav.tab = Tab.MONTH }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(nav.toast) {
        val t = nav.toast ?: return@LaunchedEffect
        val r = snack.showSnackbar(t.text, t.action, withDismissAction = false, duration = if (t.action != null) SnackbarDuration.Long else SnackbarDuration.Short)
        if (r == SnackbarResult.ActionPerformed) t.onAction?.invoke()
        nav.toast = null
    }

    val behind = rememberGraphicsLayer()
    val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val onTab = { t: Tab -> if (t == Tab.MONTH && nav.tab == Tab.MONTH) nav.showYear = false; nav.tab = t }
    val onAdd = { nav.quickAdd = QuickAddRequest(day = if (nav.tab == Tab.MONTH || nav.tab == Tab.DAY || nav.tab == Tab.WEEK) nav.day.takeIf { it != LocalDate.now() } else null) }
    // Un écran retrouvé avec « retour » garde son défilement ; un écran fermé l'oublie
    val holder = rememberSaveableStateHolder()
    val opened = remember { mutableMapOf<String, Int>() }
    LaunchedEffect(nav.stack.size, top) {
        opened.filterValues { it > nav.stack.size }.keys.toList().forEach { holder.removeState(it); opened.remove(it) }
    }

    CompositionLocalProvider(LocalContentColor provides c.text) {
        BoxWithConstraints(Modifier.fillMaxSize().background(c.background)) {
            val wide = maxWidth >= 840.dp
            Row(Modifier.fillMaxSize()) {
                if (wide) SideTabs(nav.tab, { t -> if (nav.unsaved?.invoke() == true) nav.back() else { nav.stack.clear(); nav.topAction = null; nav.unsaved = null; onTab(t) } }, onAdd)
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    // Un écran ouvert arrive de la droite et repart par là, comme une feuille posée sur l'autre
                    AnimatedContent(Place(nav.stack.size, top, nav.tab), Modifier.fillMaxSize().then(if (top == null && !wide) Modifier.glassSource(behind) else Modifier),
                        contentKey = { it.key }, label = "écran", transitionSpec = {
                            val s = tween<IntOffset>(320, easing = SoftCurve)
                            when {
                                targetState.depth > initialState.depth -> (slideInHorizontally(s) { it } togetherWith slideOutHorizontally(s) { -it / 4 }).apply { targetContentZIndex = 1f }
                                targetState.depth < initialState.depth -> (slideInHorizontally(s) { -it / 4 } togetherWith slideOutHorizontally(s) { it }).apply { targetContentZIndex = -1f }
                                else -> EnterTransition.None togetherWith ExitTransition.None
                            }.using(null)
                        }) { place ->
                        val padding = PaddingValues(bottom = navBar)
                        CompositionLocalProvider(LocalBottomPad provides navBar + if (wide) 24.dp else 88.dp) {
                            Box(Modifier.fillMaxSize().background(c.background), contentAlignment = Alignment.TopCenter) {
                                val screen = place.screen
                                if (screen == null) Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
                                    val list = Modifier.widthIn(max = 720.dp).fillMaxSize()
                                    when (place.tab) {
                                        Tab.MONTH -> if (nav.showYear) YearScreen(padding) else Box(list) { MonthScreen() }
                                        Tab.WEEK -> WeekScreen(padding)
                                        Tab.AGENDA -> Box(list) { AgendaScreen() }
                                        Tab.DAY -> DayScreen(padding)
                                        Tab.CALENDARS -> Box(list) { CalendarsScreen() }
                                    }
                                } else {
                                    opened[place.key] = place.depth
                                    holder.SaveableStateProvider(place.key) {
                                        Column(Modifier.widthIn(max = 720.dp).fillMaxSize().imePadding()) {
                                            // Écran en train de partir : ses boutons ne font plus rien
                                            val here = nav.stack.size == place.depth && nav.stack.lastOrNull() == screen
                                            TopAppBar(
                                                title = { OneLine(screen.title) },
                                                navigationIcon = { IconButton({ if (here) nav.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Retour") } },
                                                actions = { if (here) nav.topAction?.let { a -> TextButton(a.run) { Text(a.label) } } },
                                            )
                                            Opened(screen, padding)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (top == null && !wide) FloatingTabs(nav.tab, behind, Modifier.align(Alignment.BottomCenter).padding(bottom = maxOf(navBar, 10.dp)), onTab, onAdd)
                    Messages(snack, Modifier.align(Alignment.BottomCenter).imePadding().padding(bottom = navBar + if (top == null && !wide) 84.dp else 16.dp))
                }
            }
        }
    }
    nav.quickAdd?.let { req -> QuickAddSheet(req) { nav.quickAdd = null } }
    incomingIcs?.let { u ->
        // Un lien webcal:// ouvre directement l'abonnement
        if (u.scheme == "webcal" || u.scheme == "webcals") { LaunchedEffect(u) { nav.push(Route.Subscribe(Source.OTHER, u.toString())); onIcsHandled() } }
        else ImportUri(u, onIcsHandled)
    }
}

@Composable
private fun Opened(screen: Route, padding: PaddingValues) = when (screen) {
    is Route.EventView -> EventScreen(screen.eventId, screen.start, padding)
    is Route.EventEdit -> EventEditScreen(screen.draft, padding)
    is Route.Settings -> SettingsScreen(padding)
    is Route.Sub -> SubScreen(screen.page, padding)
    is Route.Search -> SearchScreen(padding)
    is Route.Connect -> ConnectScreen(padding)
    is Route.Guide -> GuideScreen(screen.source, padding)
    is Route.DeviceLink -> DeviceLinkScreen(padding)
    is Route.Subscribe -> SubscribeScreen(screen.source, screen.url, padding)
    is Route.CalendarEdit -> CalendarEditScreen(screen.id, padding)
}
