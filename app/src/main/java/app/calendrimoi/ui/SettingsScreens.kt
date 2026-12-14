package app.calendrimoi.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.SyncAlt
import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.calendrimoi.BuildConfig
import app.calendrimoi.data.Backup
import app.calendrimoi.data.BackupCrypto
import app.calendrimoi.data.Fmt
import app.calendrimoi.net.Travel
import app.calendrimoi.notify.Leave
import app.calendrimoi.notify.Reminders
import app.calendrimoi.update.Updater
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(padding: PaddingValues) {
    val nav = LocalNav.current
    val app = LocalApp.current
    val backup by app.backup.state.collectAsState()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            MvCard {
                RowItem("Sauvegarde", when {
                    !app.backup.hasPassword -> "Pas encore activée : à faire pour ne rien perdre"
                    backup.error.isNotBlank() -> "Problème : ${backup.error}"
                    else -> "Chiffrée, automatique · ${ago(backup.last)}"
                }, Icons.Default.Backup, iconTint = if (!app.backup.hasPassword || backup.error.isNotBlank()) Palette.colors.warn else null) { nav.push(Route.Sub(Page.BACKUP)) }
                RowItem("Importer un agenda", "Google, Proton, Apple, Outlook, fichier .ics…", Icons.Default.SyncAlt) { nav.push(Route.Connect) }
                RowItem("Rappels", if (app.prefs.remindersOn) app.prefs.defaultReminders.ifEmpty { null }?.let { l -> "Par défaut : " + l.joinToString(", ") { Fmt.reminderShort(it) } } ?: "Aucun par défaut" else "Désactivés", Icons.Default.Notifications) { nav.push(Route.Sub(Page.REMINDERS)) }
                RowItem("Affichage", "Thème, jours fériés, numéros de semaine", Icons.Default.Palette) { nav.push(Route.Sub(Page.DISPLAY)) }
                RowItem("Widgets", "Vos rendez-vous sur l'écran d'accueil", Icons.Default.Widgets) { nav.push(Route.Sub(Page.WIDGETS)) }
                RowItem("Temps de trajet", app.prefs.homeAddress.ifBlank { null }?.let { "Départ habituel : ${departureLabel(it)}" } ?: "Choisir votre départ habituel",
                    Icons.Default.DirectionsCar) { nav.push(Route.Sub(Page.TRAVEL)) }
            }
        }
        item {
            MvCard {
                RowItem("Mises à jour", "Version ${BuildConfig.VERSION_NAME}", Icons.Default.SystemUpdate) { nav.push(Route.Sub(Page.UPDATES)) }
                RowItem("À propos et confidentialité", null, Icons.Default.Info) { nav.push(Route.Sub(Page.ABOUT)) }
            }
        }
    }
}

@Composable
fun SubScreen(page: Page, padding: PaddingValues) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            when (page) {
                Page.REMINDERS -> RemindersPage()
                Page.BACKUP -> BackupPage()
                Page.DISPLAY -> DisplayPage()
                Page.WIDGETS -> WidgetsPage()
                Page.TRAVEL -> TravelPage()
                Page.UPDATES -> UpdatesPage()
                Page.ABOUT -> AboutPage()
            }
        }
    }
}

// ---------- Temps de trajet ----------

@Composable
private fun TravelPage() {
    val app = LocalApp.current
    val c = Palette.colors
    var home by remember { mutableStateOf(app.prefs.homeAddress) }
    var mode by remember { mutableStateOf(Travel.Mode.of(app.prefs.travelMode)) }
    fun set(v: String) { home = v; app.prefs.homeAddress = v.trim() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvCard {
            Text("D'où partez-vous d'habitude ?", style = MaterialTheme.typography.titleMedium, color = c.text)
            Spacer(Modifier.height(4.dp))
            Text("Pour chaque rendez-vous avec un lieu, Calendrimoi dit combien de temps il faut pour y aller en voiture (hors circulation), à vélo ou à pied, et à quelle heure partir. " +
                "Un autre départ peut être choisi dans chaque évènement.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            Spacer(Modifier.height(10.dp))
            PlaceField(home, { set(it) }, "Départ habituel", near = null, placeholder = "Ex. : Hyères, ou 12 rue des Lilas, Toulon")
            Spacer(Modifier.height(8.dp))
            ChipFlow {
                Chip(Travel.HERE + " (GPS)", Travel.isHere(home), { set(if (Travel.isHere(home)) "" else Travel.HERE) }, icon = Icons.Default.MyLocation)
                if (home.isNotBlank()) Chip("Aucun", false, { set("") })
            }
            Spacer(Modifier.height(12.dp))
            Text("Pour y aller, d'habitude", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
            Spacer(Modifier.height(6.dp))
            ModeChips(mode) { mode = it; app.prefs.travelMode = it.id }
        }
        MvCard {
            val scope = rememberCoroutineScope()
            var leave by remember { mutableStateOf(app.prefs.leaveAlert) }
            SwitchRow("« Il est l'heure de partir »",
                "Une alerte à l'heure où il faut partir pour les rendez-vous qui ont un lieu, avec « Y aller » pour lancer votre GPS. " +
                    "Le trajet est recalculé dans les heures qui précèdent (depuis le départ de l'évènement, sinon votre départ habituel, sinon votre position).",
                leave) {
                leave = it; app.prefs.leaveAlert = it
                if (it) scope.launch { Leave.refresh(app) } else { app.prefs.leaveTrips = ""; Reminders.reschedule(app) }
            }
            if (leave) {
                var early by remember { mutableStateOf(app.prefs.leaveEarly) }
                SwitchRow("Me prévenir aussi 15 min avant de partir", "Une alerte « Départ dans 15 min » en plus, pour se préparer.", early) {
                    early = it; app.prefs.leaveEarly = it; Reminders.reschedule(app)
                }
            }
        }
        if (home.isNotBlank()) MvCard {
            SectionTitle("Essai")
            var to by remember { mutableStateOf("") }
            Field(to, { to = it }, "Aller à…", placeholder = "Ex. : Nice")
            if (to.isNotBlank()) TripInfo(home, to, null, mode, debounceMs = 900, gps = true)
        }
        MvCard(color = c.field) {
            Text("Le départ et le lieu sont envoyés à OpenStreetMap (Photon et Nominatim pour les adresses, OSRM pour l'itinéraire), sans aucun identifiant, " +
                "seulement pour les rendez-vous qui ont un lieu (et, avec l'alerte de départ, pour ceux des prochaines 36 heures). Votre position n'est jamais enregistrée. « Y aller avec mon GPS » ouvre l'appli de votre choix " +
                "(Waze, Google Maps, OsmAnd, Organic Maps…).", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
    }
}

// ---------- Rappels ----------

@Composable
private fun RemindersPage() {
    val app = LocalApp.current
    val c = Palette.colors
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var on by remember { mutableStateOf(app.prefs.remindersOn) }
    val def = remember { mutableStateListOf<Int>().apply { addAll(app.prefs.defaultReminders) } }
    var defDay by remember { mutableIntStateOf(app.prefs.defaultReminderAllDay) }
    var snooze by remember { mutableIntStateOf(app.prefs.snoozeMin) }
    var linked by remember { mutableStateOf(app.prefs.remindLinked) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(owner) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { tick++ } }
    val notifOk = remember(tick) { Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED }
    val exactOk = remember(tick) { Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms() }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!notifOk) MvCard(color = c.warn.copy(alpha = 0.14f)) {
            Text("Les notifications sont bloquées : aucun rappel ne s'affichera.", color = c.text)
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Autoriser les notifications", { if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) })
        }
        if (!exactOk) MvCard(color = c.warn.copy(alpha = 0.14f)) {
            Text("Les rappels peuvent arriver avec quelques minutes de retard. Autorisez les « alarmes et rappels » pour qu'ils tombent à l'heure.", color = c.text)
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Ouvrir le réglage", { runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + ctx.packageName))) } })
        }
        MvCard {
            SwitchRow("Rappels", "Une notification avant chaque évènement qui en a un", on) { on = it; app.prefs.remindersOn = it; Reminders.reschedule(ctx) }
            Spacer(Modifier.height(8.dp))
            Text("Rappels par défaut (avec une heure) : plusieurs possibles", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
            Spacer(Modifier.height(6.dp))
            ChipFlow {
                Chip("Aucun", def.isEmpty(), { def.clear(); app.prefs.defaultReminders = emptyList() })
                Fmt.quickReminders.forEach { m ->
                    Chip(Fmt.reminderShort(m), m in def, { if (m in def) def.remove(m) else def += m; app.prefs.defaultReminders = def.toList() })
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Rappel par défaut (journée entière)", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
            Spacer(Modifier.height(6.dp))
            ChipFlow {
                Chip("Aucun", defDay <= -100000, { defDay = -100000; app.prefs.defaultReminderAllDay = -100000 })
                Fmt.reminderChoicesAllDay.forEach { m -> Chip(Fmt.reminder(m, true), defDay == m, { defDay = m; app.prefs.defaultReminderAllDay = m }) }
            }
            Spacer(Modifier.height(12.dp))
            Text("« Rappeler plus tard »", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
            Spacer(Modifier.height(6.dp))
            ChipFlow { listOf(5, 10, 15, 30, 60).forEach { m -> Chip(Fmt.duration(m.toLong()), snooze == m, { snooze = m; app.prefs.snoozeMin = m }) } }
            Spacer(Modifier.height(8.dp))
            SwitchRow("Rappels des agendas reliés", "Coupez si l'appli Google Agenda vous prévient déjà (sinon : deux notifications)", linked) {
                linked = it; app.prefs.remindLinked = it; Reminders.reschedule(ctx)
            }
        }
    }
}

// ---------- Sauvegarde ----------

/** Sélecteur de fichier qui s'ouvre directement dans Téléchargements/Calendrimoi. */
class OpenInBackupFolder : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: android.content.Context, input: Array<String>): Intent =
        super.createIntent(context, input).putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,
            android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download/Calendrimoi"))
}

/** Restaurer une sauvegarde : renvoie la fonction qui ouvre le sélecteur de fichier (puis demande le mot de passe). */
@Composable
fun rememberRestore(onRestored: () -> Unit = {}): () -> Unit {
    val app = LocalApp.current
    val nav = LocalNav.current
    val c = Palette.colors
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var pw by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(OpenInBackupFolder()) { u -> if (u != null) { uri = u; pw = ""; error = null } }
    uri?.let { u ->
        AlertDialog(
            onDismissRequest = { if (!busy) uri = null },
            title = { Text("Restaurer la sauvegarde") },
            text = {
                Column {
                    Text("Tous les calendriers de Calendrimoi seront remplacés par ceux de la sauvegarde.", color = c.textSecondary)
                    Spacer(Modifier.height(10.dp))
                    PasswordField(pw, { pw = it; error = null }, "Mot de passe de la sauvegarde")
                    error?.let { Text(it, color = c.bad, style = MaterialTheme.typography.bodySmall) }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.accent)
                }
            },
            confirmButton = {
                TextButton({
                    busy = true
                    scope.launch {
                        try {
                            val r = app.backup.restore(u, pw)
                            uri = null
                            nav.say("Restauré : ${r.calendars} calendrier(s), ${r.events} évènement(s)")
                            app.scope.launch { app.syncAll(force = true) }
                            onRestored()
                        } catch (t: Throwable) { error = t.message ?: "Impossible de lire cette sauvegarde." }
                        busy = false
                    }
                }, enabled = pw.isNotEmpty() && !busy) { Text("Restaurer") }
            },
            dismissButton = { TextButton({ uri = null }, enabled = !busy) { Text("Annuler") } },
        )
    }
    return { pick.launch(arrayOf("application/octet-stream", "*/*")) }
}

@Composable
private fun BackupPage() {
    val app = LocalApp.current
    val nav = LocalNav.current
    val c = Palette.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by app.backup.state.collectAsState()
    var hasPw by remember { mutableStateOf(app.backup.hasPassword) }
    var changing by remember { mutableStateOf(false) }
    var pw1 by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var auto by remember { mutableStateOf(app.prefs.backupAuto) }
    val restore = rememberRestore()
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u ->
        if (u != null) { app.backup.useFile(u); if (app.backup.hasPassword) scope.launch { app.backup.runNow() } }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvCard {
            Text("Un seul fichier, chiffré, toujours à jour", style = MaterialTheme.typography.titleMedium, color = c.text)
            Text("Calendrimoi réécrit ce fichier quelques secondes après chaque ajout, modification ou suppression. Si vous changez de téléphone ou réinstallez l'appli, " +
                "choisissez-le au démarrage : tout revient. Sans le mot de passe, personne ne peut le lire.",
                style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        }
        if (!hasPw || changing) MvCard {
            Text(if (changing) "Nouveau mot de passe" else "Choisissez un mot de passe", style = MaterialTheme.typography.titleMedium, color = c.text)
            Text("Au moins ${BackupCrypto.MIN_PASSWORD} caractères. Notez-le (dans Proton Pass, par exemple) : sans lui, la sauvegarde est illisible, même pour nous.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            Spacer(Modifier.height(8.dp))
            PasswordField(pw1, { pw1 = it }, "Mot de passe")
            Spacer(Modifier.height(6.dp))
            PasswordField(pw2, { pw2 = it }, "Encore une fois")
            val problem = when {
                pw1.isEmpty() -> null
                pw1.length < BackupCrypto.MIN_PASSWORD -> "Trop court."
                pw2.isNotEmpty() && pw1 != pw2 -> "Les deux ne sont pas identiques."
                else -> null
            }
            problem?.let { Text(it, color = c.bad, style = MaterialTheme.typography.bodySmall) }
            Spacer(Modifier.height(10.dp))
            PrimaryButton(if (changing) "Changer le mot de passe" else "Activer la sauvegarde", {
                app.backup.setPassword(pw1)
                app.prefs.backupAuto = true; auto = true
                hasPw = true; changing = false; pw1 = ""; pw2 = ""
                scope.launch { if (app.backup.runNow()) nav.say("Sauvegarde faite") }
            }, enabled = pw1.length >= BackupCrypto.MIN_PASSWORD && pw1 == pw2)
            if (changing) TextButton({ changing = false }) { Text("Annuler") }
            if (!changing) {
                // L'emplacement se choisit avant d'activer : sinon Téléchargements › Calendrimoi
                Spacer(Modifier.height(10.dp))
                Text("Enregistrée dans : " + app.prefs.backupWhere.ifBlank { "Téléchargements › Calendrimoi" }, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                Spacer(Modifier.height(6.dp))
                SecondaryButton("Choisir un autre emplacement", { saveAs.launch(Backup.FILE_NAME) }, icon = Icons.Default.FolderOpen)
            }
        }
        if (hasPw && !changing) MvCard {
            Text(if (state.error.isNotBlank()) "Dernier essai raté" else "Dernière sauvegarde : ${ago(state.last)}", style = MaterialTheme.typography.titleMedium,
                color = if (state.error.isNotBlank()) c.bad else c.text)
            if (state.error.isNotBlank()) Text(state.error, color = c.bad, style = MaterialTheme.typography.bodySmall)
            if (state.where.isNotBlank()) Text(state.where, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            // « Calendrimoi (2).sauvegarde » : l'ancien fichier (installation précédente) ne peut pas être remplacé par Android
            if ((app.prefs.backupUri.isEmpty() || app.prefs.backupUri.contains("media")) && Regex("\\(\\d+\\)\\.sauvegarde$").containsMatchIn(state.where)) {
                Spacer(Modifier.height(6.dp))
                Text("Un ancien « ${Backup.FILE_NAME} » (d'une installation précédente) est dans le même dossier : Android ne laisse pas " +
                    "l'appli le remplacer, d'où ce nouveau nom. Pour n'en garder qu'un, touchez « Choisir un autre emplacement » et " +
                    "choisissez l'ancien fichier : il sera remplacé et tenu à jour. Vous pourrez ensuite effacer celui-ci.",
                    style = MaterialTheme.typography.bodySmall, color = c.text,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.warn.copy(alpha = 0.14f)).padding(10.dp))
            }
            if (state.running) LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.accent)
            Spacer(Modifier.height(8.dp))
            SwitchRow("Automatique", "À chaque changement", auto) { auto = it; app.prefs.backupAuto = it; if (it) app.backup.schedule(0) }
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Sauvegarder maintenant", { scope.launch { if (app.backup.runNow()) nav.say("Sauvegarde faite") } }, icon = Icons.Default.Backup)
            Spacer(Modifier.height(8.dp))
            SecondaryButton("Choisir un autre emplacement", { saveAs.launch(Backup.FILE_NAME) }, icon = Icons.Default.FolderOpen)
            if (app.prefs.backupUri.isNotEmpty() && !app.prefs.backupUri.contains("media")) TextButton({ app.backup.useDefault(); scope.launch { app.backup.runNow() } }) {
                Text("Revenir au dossier Téléchargements", color = c.accent)
            }
            Spacer(Modifier.height(8.dp))
            SecondaryButton("Envoyer une copie (Proton Drive, e-mail…)", {
                scope.launch { runCatching { app.backup.buildForSharing() }.onSuccess { share(ctx, it, "application/octet-stream", null, "Sauvegarde Calendrimoi") }.onFailure { nav.say(it.message ?: "Erreur") } }
            }, icon = Icons.Default.IosShare)
            TextButton({ changing = true }) { Text("Changer le mot de passe", color = c.accent) }
        }
        MvCard {
            Text("Restaurer", style = MaterialTheme.typography.titleMedium, color = c.text)
            Text("Remplace tout par le contenu d'un fichier « ${Backup.FILE_NAME} ».", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            Spacer(Modifier.height(8.dp))
            SecondaryButton("Choisir une sauvegarde", restore, icon = Icons.Default.Restore)
        }
    }
}

@Composable
fun PasswordField(value: String, onChange: (String) -> Unit, label: String) {
    val c = Palette.colors
    androidx.compose.material3.OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent, unfocusedBorderColor = c.separator, cursorColor = c.accent),
    )
}

// ---------- Affichage ----------

@Composable
private fun DisplayPage() {
    val app = LocalApp.current
    val c = Palette.colors
    val scope = rememberCoroutineScope()
    val theme by app.prefs.theme.collectAsState()
    var startTab by remember { mutableIntStateOf(app.prefs.startTab) }
    var holidays by remember { mutableStateOf(app.prefs.showHolidays) }
    var weeks by remember { mutableStateOf(app.prefs.showWeekNumbers) }
    var dur by remember { mutableIntStateOf(app.prefs.defaultDuration) }
    MvCard {
        Text("Thème", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
        Spacer(Modifier.height(6.dp))
        ChipFlow { listOf("Comme le téléphone", "Clair", "Sombre").forEachIndexed { i, l -> Chip(l, theme == i, { app.prefs.setTheme(i) }) } }
        Spacer(Modifier.height(12.dp))
        Text("À l'ouverture", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
        Spacer(Modifier.height(6.dp))
        ChipFlow { listOf("Mois", "Agenda", "Jour", "Semaine").forEachIndexed { i, l -> Chip(l, startTab == i, { startTab = i; app.prefs.startTab = i }) } }
        Spacer(Modifier.height(12.dp))
        Text("Durée d'un nouveau rendez-vous", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
        Spacer(Modifier.height(6.dp))
        ChipFlow { listOf(15, 30, 45, 60, 90, 120).forEach { m -> Chip(Fmt.duration(m.toLong()), dur == m, { dur = m; app.prefs.defaultDuration = m }) } }
        Spacer(Modifier.height(8.dp))
        SwitchRow("Jours fériés", "France métropolitaine", holidays) { holidays = it; app.prefs.showHolidays = it; app.repo.changed(notify = false); scope.launch { app.refreshWidgets() } }
        SwitchRow("Numéros de semaine", "Dans la vue du mois", weeks) { weeks = it; app.prefs.showWeekNumbers = it; app.repo.changed(notify = false) }
    }
}

// ---------- Widgets ----------

@Composable
private fun WidgetsPage() {
    val c = Palette.colors
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val mgr = remember { android.appwidget.AppWidgetManager.getInstance(ctx) }
    val canPin = remember { mgr.isRequestPinAppWidgetSupported }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (canPin) "Touchez « Ajouter » : votre écran d'accueil vous demandera où le poser. Vous pourrez ensuite l'agrandir en le gardant appuyé."
            else "Gardez le doigt appuyé sur l'écran d'accueil, choisissez « Widgets », puis cherchez Calendrimoi.",
            style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        listOf(
            Triple("Prochain rendez-vous", "Petit (2 × 1). Agrandi, il montre aussi les suivants.", app.calendrimoi.widget.NextWidgetReceiver::class.java),
            Triple("Aujourd'hui", "Une bande (4 × 1) : la date, ce qui vient aujourd'hui, et « + » pour ajouter.", app.calendrimoi.widget.TodayWidgetReceiver::class.java),
            Triple("Agenda", "Moyen ou grand : les jours à venir, jour par jour.", app.calendrimoi.widget.AgendaWidgetReceiver::class.java),
            Triple("Mois", "Le mois avec des points sur les jours occupés ; en grand, les prochains rendez-vous dessous.", app.calendrimoi.widget.MonthWidgetReceiver::class.java),
        ).forEach { (title, sub, cls) ->
            MvCard {
                Text(title, style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                if (canPin) {
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton("Ajouter à l'écran d'accueil", {
                        if (!mgr.requestPinAppWidget(android.content.ComponentName(ctx, cls), null, null)) nav.say("Votre écran d'accueil ne permet pas d'ajouter un widget depuis une appli.")
                    }, icon = Icons.Default.Widgets)
                }
            }
        }
    }
}

// ---------- Mises à jour ----------

@Composable
private fun UpdatesPage() {
    val c = Palette.colors
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val state by app.updater.state.collectAsState()
    var auto by remember { mutableStateOf(app.prefs.autoCheckUpdates) }
    MvCard {
        Text("Calendrimoi ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium, color = c.text)
        if (!app.updater.enabled) {
            Text("Les mises à jour automatiques ne sont pas activées dans cette version.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            return@MvCard
        }
        Spacer(Modifier.height(8.dp))
        when (val s = state) {
            Updater.State.Idle -> Text("Pas encore vérifié", color = c.textSecondary)
            Updater.State.Checking -> Text("Vérification…", color = c.textSecondary)
            Updater.State.UpToDate -> Text("Calendrimoi est à jour", color = c.good)
            is Updater.State.Available -> {
                Text("Version ${s.release.version} disponible", color = c.text, style = MaterialTheme.typography.titleMedium)
                if (s.release.notes.isNotBlank()) Text(s.release.notes, color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                s.note?.let { Text(it, color = c.bad, style = MaterialTheme.typography.bodySmall) }
                PrimaryButton("Installer", { scope.launch { app.updater.downloadAndInstall(s.release) } })
            }
            is Updater.State.Downloading -> LinearProgressIndicator({ s.progress }, Modifier.fillMaxWidth(), color = c.accent)
            Updater.State.Installing -> Text("Installation…", color = c.textSecondary)
            is Updater.State.Error -> Text("Erreur : ${s.message}", color = c.bad)
        }
        TextButton({ scope.launch { app.updater.check() } }) { Text("Vérifier maintenant", color = c.accent) }
        SwitchRow("Vérifier au démarrage", null, auto) { auto = it; app.prefs.autoCheckUpdates = it }
    }
}

// ---------- À propos ----------

@Composable
private fun AboutPage() {
    val c = Palette.colors
    MvCard {
        Text("Calendrimoi ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleLarge, color = c.text)
        Spacer(Modifier.height(8.dp))
        Text("Un calendrier simple, rapide à remplir, qui marche sans Internet et sans compte. Il sait aussi lire et mettre à jour vos agendas Google, Proton ou Apple.",
            style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        Spacer(Modifier.height(12.dp))
        Text("Confidentialité", style = MaterialTheme.typography.titleMedium, color = c.text)
        Text(
            "• Vos évènements restent sur ce téléphone, dans le stockage privé de Calendrimoi. Pas de compte, pas de publicité, aucune statistique.\n" +
                "• Internet ne sert qu'à recharger les abonnements que vous avez ajoutés (liens iCal), à vérifier les mises à jour sur GitHub et, si vous donnez un départ, à calculer le temps de trajet avec OpenStreetMap (sans identifiant).\n" +
                "• Les agendas reliés (Google…) passent par Android : Calendrimoi ne voit ni vos mots de passe ni vos comptes.\n" +
                "• La sauvegarde est chiffrée (AES-256) par votre mot de passe, qui ne quitte jamais le téléphone.",
            style = MaterialTheme.typography.bodyMedium, color = c.textSecondary,
        )
        Spacer(Modifier.height(12.dp))
        Text("Écrire vite", style = MaterialTheme.typography.titleMedium, color = c.text)
        Text("Dans « + », écrivez comme vous parlez : « Dentiste mardi à 9h30 », « Rendez-vous le 22 », « Sport tous les lundis 18h-19h », « Vacances du 3 au 10 août », " +
            "« Appeler maman demain soir », « Réunion dans 2 h pendant 30 min @ Salle B ». Les parties comprises sont soulignées, et Calendrimoi propose les titres et heures que vous utilisez souvent.",
            style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
    }
}
