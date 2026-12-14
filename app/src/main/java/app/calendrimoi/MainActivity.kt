package app.calendrimoi

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import app.calendrimoi.data.PcSync
import app.calendrimoi.ui.FitLabel
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CalendarViewDay
import androidx.compose.material.icons.filled.CalendarViewWeek
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import app.calendrimoi.ui.LocalNow
import app.calendrimoi.ui.rememberClock
import app.calendrimoi.ui.AgendaScreen
import app.calendrimoi.ui.EventDraft
import app.calendrimoi.ui.CalendarEditScreen
import app.calendrimoi.ui.CalendarsScreen
import app.calendrimoi.ui.CalendrimoiTheme
import app.calendrimoi.ui.ConnectScreen
import app.calendrimoi.ui.DayScreen
import app.calendrimoi.ui.DeviceLinkScreen
import app.calendrimoi.ui.EventEditScreen
import app.calendrimoi.ui.EventScreen
import app.calendrimoi.ui.GuideScreen
import app.calendrimoi.ui.ImportUri
import app.calendrimoi.ui.LocalApp
import app.calendrimoi.ui.LocalNav
import app.calendrimoi.ui.MonthScreen
import app.calendrimoi.ui.WeekScreen
import app.calendrimoi.ui.YearScreen
import app.calendrimoi.ui.Nav
import app.calendrimoi.ui.Onboarding
import app.calendrimoi.ui.Palette
import app.calendrimoi.ui.QuickAddRequest
import app.calendrimoi.ui.QuickAddSheet
import app.calendrimoi.ui.Route
import app.calendrimoi.ui.SearchScreen
import app.calendrimoi.ui.SettingsScreen
import app.calendrimoi.ui.SubScreen
import app.calendrimoi.ui.SubscribeScreen
import app.calendrimoi.ui.Source
import app.calendrimoi.ui.Tab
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

@OptIn(ExperimentalMaterial3Api::class)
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
    if (nav.askLeave) AlertDialog(
        onDismissRequest = { nav.askLeave = false },
        title = { Text("Abandonner les modifications ?") },
        text = { Text("Ce que vous avez changé ne sera pas enregistré.") },
        confirmButton = { TextButton({ nav.leaveWithoutSaving() }) { Text("Abandonner", color = c.bad) } },
        dismissButton = { TextButton({ nav.askLeave = false }) { Text("Continuer") } },
    )
    BackHandler(enabled = top == null && (nav.tab != Tab.MONTH || nav.showYear)) { if (nav.showYear) nav.showYear = false else nav.tab = Tab.MONTH }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(nav.toast) {
        val t = nav.toast ?: return@LaunchedEffect
        val r = snack.showSnackbar(t.text, t.action, withDismissAction = false, duration = if (t.action != null) SnackbarDuration.Long else SnackbarDuration.Short)
        if (r == SnackbarResult.ActionPerformed) t.onAction?.invoke()
        nav.toast = null
    }

    Scaffold(
        containerColor = c.background,
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            if (top != null) {
                TopAppBar(
                    title = { Text(top.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = { IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } },
                    actions = { nav.topAction?.let { a -> TextButton(a.run) { Text(a.label, color = c.accent, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium) } } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = c.background, titleContentColor = c.text, navigationIconContentColor = c.text),
                )
            }
        },
        floatingActionButton = {
            if (top == null) FloatingActionButton(
                onClick = { nav.quickAdd = QuickAddRequest(day = if (nav.tab == Tab.MONTH || nav.tab == Tab.DAY || nav.tab == Tab.WEEK) nav.day.takeIf { it != LocalDate.now() } else null) },
                containerColor = c.accent, contentColor = c.onAccent,
            ) { Icon(Icons.Default.Add, "Nouvel évènement") }
        },
        bottomBar = {
            if (top == null) {
                NavigationBar(containerColor = c.card) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = nav.tab == t,
                            onClick = { if (t == Tab.MONTH && nav.tab == Tab.MONTH) nav.showYear = false; nav.tab = t },
                            icon = {
                                Icon(when (t) {
                                    Tab.MONTH -> Icons.Default.CalendarMonth
                                    Tab.AGENDA -> Icons.Default.ViewAgenda
                                    Tab.DAY -> Icons.Default.CalendarViewDay
                                    Tab.WEEK -> Icons.Default.CalendarViewWeek
                                    Tab.CALENDARS -> Icons.Default.Layers
                                }, null)
                            },
                            label = { FitLabel(t.label, MaterialTheme.typography.labelMedium, androidx.compose.material3.LocalContentColor.current) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = c.accent, selectedTextColor = c.accent, indicatorColor = c.accent.copy(alpha = 0.14f),
                                unselectedIconColor = c.textSecondary, unselectedTextColor = c.textSecondary,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().background(c.background)) {
            AnimatedContent(top ?: nav.tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { screen ->
                val sub = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())
                val tab = Modifier.fillMaxSize().statusBarsPadding()
                when (screen) {
                    Tab.MONTH -> Box(tab) { if (nav.showYear) YearScreen(padding) else MonthScreen(padding) }
                    Tab.WEEK -> Box(tab) { WeekScreen(padding) }
                    Tab.AGENDA -> Box(tab) { AgendaScreen(padding) }
                    Tab.DAY -> Box(tab) { DayScreen(padding) }
                    Tab.CALENDARS -> Box(tab) { CalendarsScreen(padding) }
                    is Route.EventView -> Box(sub) { EventScreen(screen.eventId, screen.start, padding) }
                    is Route.EventEdit -> Box(sub) { EventEditScreen(screen.draft, padding) }
                    is Route.Settings -> Box(sub) { SettingsScreen(padding) }
                    is Route.Sub -> Box(sub) { SubScreen(screen.page, padding) }
                    is Route.Search -> Box(sub) { SearchScreen(padding) }
                    is Route.Connect -> Box(sub) { ConnectScreen(padding) }
                    is Route.Guide -> Box(sub) { GuideScreen(screen.source, padding) }
                    is Route.DeviceLink -> Box(sub) { DeviceLinkScreen(padding) }
                    is Route.Subscribe -> Box(sub) { SubscribeScreen(screen.source, screen.url, padding) }
                    is Route.CalendarEdit -> Box(sub) { CalendarEditScreen(screen.id, padding) }
                    else -> Unit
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
