package app.calendrimoi.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.calendrimoi.data.Cal
import app.calendrimoi.data.CalColors
import app.calendrimoi.data.CalKind
import app.calendrimoi.data.DeviceCalendars
import app.calendrimoi.data.Ics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun ago(ms: Long): String {
    if (ms <= 0) return "jamais"
    val min = (System.currentTimeMillis() - ms) / 60_000
    return when {
        min < 1 -> "à l'instant"
        min < 60 -> "il y a $min min"
        min < 24 * 60 -> "il y a ${min / 60} h"
        else -> "il y a ${min / (24 * 60)} j"
    }
}

/** Choisir un fichier .ics puis l'importer (renvoie une fonction qui ouvre le sélecteur). */
@Composable
fun rememberIcsImport(): () -> Unit {
    val app = LocalApp.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<Ics.Result?>(null) }
    var fileName by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { app.transfer.readFile(uri) }
                fileName = withContext(Dispatchers.IO) { fileTitle(app, uri) }
                if (r.events.isEmpty()) nav.say("Aucun évènement dans ce fichier.") else result = r
            } catch (t: Throwable) { nav.say(t.message ?: "Impossible de lire ce fichier.") }
        }
    }
    result?.let { r -> ImportDialog(r, fileName) { result = null } }
    return { pick.launch(arrayOf("text/calendar", "text/x-vcalendar", "application/ics", "application/octet-stream", "text/plain", "*/*")) }
}

/** Fichier .ics ouvert depuis une autre appli : on le lit puis on demande où le ranger. */
@Composable
fun ImportUri(uri: Uri, onDone: () -> Unit) {
    val app = LocalApp.current
    val nav = LocalNav.current
    var result by remember(uri) { mutableStateOf<Ics.Result?>(null) }
    var fileName by remember(uri) { mutableStateOf("") }
    androidx.compose.runtime.LaunchedEffect(uri) {
        try {
            val r = withContext(Dispatchers.IO) { app.transfer.readFile(uri) }
            fileName = withContext(Dispatchers.IO) { fileTitle(app, uri) }
            if (r.events.isEmpty()) { nav.say("Aucun évènement dans ce fichier."); onDone() } else result = r
        } catch (t: Throwable) { nav.say(t.message ?: "Impossible de lire ce fichier."); onDone() }
    }
    result?.let { r -> ImportDialog(r, fileName) { result = null; onDone() } }
}

/** Nom lisible d'un fichier choisi (« Travail » pour « Travail.ics »), pas l'identifiant interne du sélecteur. */
private fun fileTitle(context: android.content.Context, uri: Uri): String {
    val shown = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { ':' !in it }
    return shown.orEmpty().substringBeforeLast('.').replace('_', ' ').trim()
}

@Composable
private fun ImportDialog(r: Ics.Result, fileName: String, onDone: () -> Unit) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val c = Palette.colors
    val scope = rememberCoroutineScope()
    val cals = remember { app.repo.calendars().filter { it.canEdit } }
    var target by remember { mutableStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    val name = r.name?.takeIf { it.isNotBlank() } ?: fileName.ifBlank { "Importé" }
    AlertDialog(
        onDismissRequest = { if (!busy) onDone() },
        title = { Text("${r.events.size} évènement${if (r.events.size > 1) "s" else ""} trouvé${if (r.events.size > 1) "s" else ""}") },
        text = {
            Column {
                Text("Où les ranger ?", color = c.textSecondary)
                Spacer(Modifier.height(8.dp))
                ChipFlow {
                    Chip("Nouveau : « $name »", target == 0L, { target = 0L }, icon = Icons.Default.Add)
                    cals.forEach { cal -> CalChip(cal, target == cal.id) { target = cal.id } }
                }
                Spacer(Modifier.height(8.dp))
                Text("Réimporter le même fichier met à jour les évènements au lieu de les doubler.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
        },
        confirmButton = {
            TextButton({
                busy = true
                scope.launch {
                    val (id, n) = withContext(Dispatchers.IO) { app.transfer.importInto(r, target, name, r.color ?: CalColors.all[(app.repo.calendars().size + 1) % CalColors.all.size]) }
                    app.repo.changed(setOf(id))
                    onDone()
                    nav.say("$n évènement${if (n > 1) "s" else ""} importé${if (n > 1) "s" else ""}")
                }
            }, enabled = !busy) { Text("Importer") }
        },
        dismissButton = { TextButton(onDone, enabled = !busy) { Text("Annuler") } },
    )
}

// =================== Onglet Calendriers ===================

@Composable
fun CalendarsScreen(padding: PaddingValues) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val c = Palette.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cals by load { repo.calendars() }
    val counts by load { repo.events().groupingBy { it.calendarId }.eachCount() }
    var syncing by remember { mutableStateOf(false) }
    var holidays by remember { mutableStateOf(app.prefs.showHolidays) }
    val importFile = rememberIcsImport()

    Column(Modifier.fillMaxSize()) {
        TabHeader("Calendriers", sub = "Les vôtres, et ceux importés")
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = padding.calculateBottomPadding() + 88.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!app.backup.hasPassword && counts.orEmpty().values.sum() > 0) item {
                MvCard(color = c.warn.copy(alpha = 0.14f), onClick = { nav.push(Route.Sub(Page.BACKUP)) }) {
                    Text("Activez la sauvegarde", style = MaterialTheme.typography.titleMedium, color = c.text)
                    Text("Un fichier chiffré, mis à jour tout seul : si vous changez de téléphone ou supprimez l'appli, vous retrouvez tout.",
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
            item {
                MvCard {
                    val list = cals.orEmpty()
                    if (list.isEmpty()) Text("Aucun calendrier pour l'instant.", color = c.textSecondary)
                    list.forEach { cal -> CalRow(cal, counts?.get(cal.id) ?: 0) }
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (holidays) Color(0xFF8D93A6) else c.field)
                            .clickable { holidays = !holidays; app.prefs.showHolidays = holidays; app.repo.changed(notify = false); scope.launch { app.refreshWidgets() } },
                            contentAlignment = Alignment.Center) { if (holidays) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Jours fériés", style = MaterialTheme.typography.bodyLarge, color = c.text)
                            Text("France, calculés sans Internet", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        }
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Importer ou relier un agenda", { nav.push(Route.Connect) }, icon = Icons.Default.SyncAlt)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton("Nouveau", { nav.push(Route.CalendarEdit(0)) }, Modifier.weight(1f), icon = Icons.Default.Add)
                        SecondaryButton("Fichier .ics", importFile, Modifier.weight(1f), icon = Icons.Default.Description)
                    }
                    if (cals.orEmpty().any { it.kind != CalKind.LOCAL }) SecondaryButton(if (syncing) "Synchronisation…" else "Synchroniser maintenant", {
                        if (!syncing) { syncing = true; scope.launch { val err = app.syncAll(force = true); syncing = false; nav.say(if (err == 0) "Tout est à jour" else "$err calendrier(s) n'ont pas pu être mis à jour") } }
                    }, icon = Icons.Default.Sync)
                    if (cals.orEmpty().isNotEmpty()) SecondaryButton("Exporter tous mes calendriers (.ics)", {
                        scope.launch {
                            val f = withContext(Dispatchers.IO) { app.transfer.exportCalendars(app.repo.calendars()) }
                            share(ctx, f, "text/calendar", null, "Calendrimoi")
                        }
                    }, icon = Icons.Default.IosShare)
                }
            }
            item {
                Text("Astuce : touchez la pastille de couleur pour masquer un calendrier sans le supprimer.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
        }
    }
}

@Composable
private fun CalRow(cal: Cal, count: Int) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val c = Palette.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { nav.push(Route.CalendarEdit(cal.id)) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (cal.visible) Color(cal.color) else c.field)
            .clickable(onClickLabel = if (cal.visible) "Masquer" else "Afficher") { app.repo.saveCalendar(cal.copy(visible = !cal.visible)) }
            .semantics { contentDescription = if (cal.visible) "Affiché" else "Masqué" }, contentAlignment = Alignment.Center) {
            if (cal.visible) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(cal.name, style = MaterialTheme.typography.bodyLarge, color = if (cal.visible) c.text else c.textSecondary, fontWeight = FontWeight.Medium)
                if (cal.id == app.repo.defaultCalendar()?.id) { Spacer(Modifier.width(6.dp)); Text("par défaut", style = MaterialTheme.typography.labelSmall, color = c.accent) }
            }
            val status = when (cal.kind) {
                CalKind.LOCAL -> "Sur ce téléphone · $count évènement${if (count > 1) "s" else ""}"
                CalKind.DEVICE -> "${cal.account} · ${if (cal.readOnly) "lecture seule" else "synchronisé dans les deux sens"} · ${ago(cal.lastSync)}"
                CalKind.SUBSCRIPTION -> "Abonnement ${cal.account} · lecture seule · ${ago(cal.lastSync)}"
            }
            Text(status, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            if (cal.syncError.isNotBlank()) Text(cal.syncError, style = MaterialTheme.typography.bodySmall, color = c.bad)
        }
        Icon(when (cal.kind) { CalKind.LOCAL -> Icons.Default.PhoneAndroid; CalKind.DEVICE -> Icons.Default.CloudSync; CalKind.SUBSCRIPTION -> Icons.Default.Link }, null,
            tint = c.textSecondary, modifier = Modifier.size(18.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.textSecondary)
    }
}

// =================== Un calendrier ===================

@Composable
fun CalendarEditScreen(id: Long, padding: PaddingValues) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val c = Palette.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val existing = remember(id) { app.repo.calendar(id) }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var color by remember { mutableIntStateOf(existing?.color ?: CalColors.all[(app.repo.calendars().size + 1) % CalColors.all.size]) }
    var isDefault by remember { mutableStateOf(existing != null && app.repo.defaultCalendar()?.id == id) }
    var askDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val count = load(id) { repo.events().count { it.calendarId == id } }.value ?: 0

    fun save() {
        if (name.isBlank()) { nav.say("Donnez un nom au calendrier."); return }
        val newId = app.repo.saveCalendar((existing ?: Cal(name = name, color = color, position = app.repo.calendars().size)).copy(name = name.trim(), color = color))
        if (isDefault && (existing?.canEdit != false)) app.prefs.defaultCalendar = newId
        nav.pop()
        nav.say(if (existing == null) "Calendrier créé" else "Enregistré")
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            MvCard {
                Field(name, { name = it }, "Nom", placeholder = "Perso, Travail, Famille…")
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CalColors.all.take(6).forEach { col -> ColorSwatch(col, color == col, null) { color = col } } }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CalColors.all.drop(6).forEach { col -> ColorSwatch(col, color == col, null) { color = col } } }
                if (existing == null || existing.canEdit) {
                    Spacer(Modifier.height(8.dp))
                    SwitchRow("Calendrier par défaut", "Pour les nouveaux évènements", isDefault) { isDefault = it }
                }
            }
        }
        if (existing != null) item {
            MvCard {
                Text(existing.origin, style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(when (existing.kind) {
                    CalKind.LOCAL -> "$count évènement(s). Gardés sur ce téléphone et dans votre sauvegarde chiffrée."
                    CalKind.DEVICE -> "Relié à l'agenda « ${existing.name} » du téléphone : ce que vous changez ici y est envoyé (puis vers ${existing.account}), et inversement. Dernière synchronisation ${ago(existing.lastSync)}."
                    CalKind.SUBSCRIPTION -> "Abonnement en lecture seule, rechargé toutes les heures. Dernière mise à jour ${ago(existing.lastSync)}.\n${existing.source}"
                }, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                if (existing.syncError.isNotBlank()) Text(existing.syncError, style = MaterialTheme.typography.bodySmall, color = c.bad)
                if (existing.kind != CalKind.LOCAL) {
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(if (busy) "Synchronisation…" else "Synchroniser maintenant", {
                        if (!busy) { busy = true; scope.launch {
                            withContext(Dispatchers.IO) { app.repo.calendar(id)?.let { if (it.kind == CalKind.DEVICE) app.device.sync(it) else app.transfer.refresh(it) } }
                            app.repo.changed(setOf(id), notify = false); busy = false; nav.say("Synchronisé")
                        } }
                    }, icon = Icons.Default.Sync)
                }
                Spacer(Modifier.height(8.dp))
                SecondaryButton("Exporter ce calendrier (.ics)", {
                    scope.launch {
                        val f = withContext(Dispatchers.IO) { app.transfer.exportCalendars(listOf(existing)) }
                        share(ctx, f, "text/calendar", null, existing.name)
                    }
                }, icon = Icons.Default.IosShare)
            }
        }
        item {
            PrimaryButton(if (existing == null) "Créer" else "Enregistrer", { save() }, icon = Icons.Default.Check)
            if (existing != null) {
                Spacer(Modifier.height(8.dp))
                SecondaryButton(if (existing.kind == CalKind.LOCAL) "Supprimer ce calendrier" else "Retirer de Calendrimoi", { askDelete = true }, color = c.bad)
            }
        }
    }
    if (askDelete && existing != null) Confirm(
        if (existing.kind == CalKind.LOCAL) "Supprimer « ${existing.name} » ?" else "Retirer « ${existing.name} » ?",
        when (existing.kind) {
            CalKind.LOCAL -> "Ses $count évènement(s) seront supprimés. Pensez à l'exporter avant si besoin."
            CalKind.DEVICE -> "Les évènements restent dans votre compte (${existing.account}) : ils disparaissent seulement de Calendrimoi."
            CalKind.SUBSCRIPTION -> "L'abonnement est arrêté ; rien n'est supprimé à la source."
        },
        if (existing.kind == CalKind.LOCAL) "Supprimer" else "Retirer",
    ) { ok -> askDelete = false; if (ok) { app.repo.deleteCalendar(id); nav.pop(); nav.say("Calendrier retiré") } }
}

// =================== Importer ou relier ===================

@Composable
fun ConnectScreen(padding: PaddingValues) {
    val nav = LocalNav.current
    val app = LocalApp.current
    val c = Palette.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val importFile = rememberIcsImport()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Calendrimoi fonctionne très bien seul, hors ligne. Vous pouvez aussi y retrouver vos agendas existants : choisissez d'où ils viennent.",
                style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        }
        item { SourceCard(Icons.Default.CalendarMonth, Color(0xFF1A73E8), "Google Agenda", "Relié dans les deux sens par votre compte Google") { nav.push(Route.Guide(Source.GOOGLE)) } }
        item { SourceCard(Icons.Default.Lock, Color(0xFF6D4AFF), "Proton Calendar", "Par un lien de partage ou un fichier") { nav.push(Route.Guide(Source.PROTON)) } }
        item { SourceCard(Icons.Default.PhoneIphone, Color(0xFF555A64), "Calendrier d'Apple (iCloud)", "Par DAVx5, un lien public ou un fichier") { nav.push(Route.Guide(Source.APPLE)) } }
        item { SourceCard(Icons.Default.Email, Color(0xFF0F6CBD), "Outlook (Microsoft)", "Par l'appli Outlook, un lien publié ou un fichier") { nav.push(Route.Guide(Source.OUTLOOK)) } }
        item { SourceCard(Icons.Default.PhoneAndroid, Color(0xFF00897B), "Agendas déjà sur ce téléphone", "Comptes ajoutés dans Android, DAVx5, Outlook…") { nav.push(Route.DeviceLink) } }
        item { SourceCard(Icons.Default.Public, Color(0xFFF57C00), "Autre lien iCal (webcal)", "Club, école, équipe de sport, jours de collecte…") { nav.push(Route.Subscribe(Source.OTHER)) } }
        item { SourceCard(Icons.Default.Description, Color(0xFF546E7A), "Fichier .ics", "Exporté depuis n'importe quel agenda") { importFile() } }
        item {
            MvCard {
                SectionTitle("Envoyer vers un autre agenda")
                Text("Les calendriers reliés au téléphone (Google, iCloud par DAVx5…) reçoivent vos changements tout seuls. Pour Proton, Apple ou un autre : exportez un fichier .ics et importez-le là-bas. " +
                    "Pour un seul rendez-vous, ouvrez-le et touchez « Envoyer ».", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                Spacer(Modifier.height(8.dp))
                SecondaryButton("Exporter tous mes calendriers (.ics)", {
                    scope.launch {
                        val f = withContext(Dispatchers.IO) { app.transfer.exportCalendars(app.repo.calendars()) }
                        share(ctx, f, "text/calendar", null, "Calendrimoi")
                    }
                }, icon = Icons.Default.IosShare)
            }
        }
    }
}

@Composable
private fun SourceCard(icon: ImageVector, tint: Color, title: String, sub: String, onClick: () -> Unit) {
    MvCard(onClick = onClick) { RowItem(title, sub, icon, tint, onClick = onClick) }
}

@Composable
private fun Step(n: Int, text: String) {
    val c = Palette.colors
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Text(n.toString(), style = MaterialTheme.typography.labelMedium, color = c.accent, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Option(title: String, badge: String?, content: @Composable () -> Unit) {
    val c = Palette.colors
    MvCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f))
            if (badge != null) Text(badge, style = MaterialTheme.typography.labelSmall, color = c.accent,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(c.accent.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp))
        }
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
fun GuideScreen(source: Source, padding: PaddingValues) {
    val nav = LocalNav.current
    val c = Palette.colors
    val importFile = rememberIcsImport()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (source) {
            Source.GOOGLE -> {
                item {
                    Option("Relier votre compte Google", "Recommandé · deux sens") {
                        Text("Si votre compte Google est ajouté au téléphone (Paramètres › Comptes), ses agendas apparaissent dans la liste. " +
                            "Ce que vous ajoutez ou changez dans Calendrimoi part dans Google Agenda, et inversement.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton("Choisir mes agendas Google", { nav.push(Route.DeviceLink) }, icon = Icons.Default.CloudSync)
                        Spacer(Modifier.height(6.dp))
                        Text("Téléphone sans services Google (GrapheneOS…) : ajoutez le compte avec DAVx5, ou utilisez le lien secret ci-dessous.",
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
                item {
                    Option("Lien secret", "Lecture seule · à jour tout seul") {
                        Step(1, "Sur un ordinateur, ouvrez calendar.google.com › roue dentée › Paramètres.")
                        Step(2, "À gauche, cliquez sur votre agenda, puis descendez à « Intégrer l'agenda ».")
                        Step(3, "Copiez « Adresse secrète au format iCal » et envoyez-la sur ce téléphone.")
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton("Coller le lien", { nav.push(Route.Subscribe(Source.GOOGLE)) }, icon = Icons.Default.ContentPaste)
                    }
                }
                item {
                    Option("Fichier", "Une seule fois") {
                        Step(1, "calendar.google.com › Paramètres › Importer et exporter › Exporter.")
                        Step(2, "Vous recevez un .zip : ouvrez-le, il contient un fichier .ics par agenda.")
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton("Choisir le fichier .ics", importFile, icon = Icons.Default.Description)
                    }
                }
            }
            Source.PROTON -> {
                item {
                    MvCard(color = c.field) {
                        Text("Proton Calendar chiffre vos agendas et ne les partage pas avec les autres applis du téléphone. Deux façons de les retrouver ici :",
                            style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                    }
                }
                item {
                    Option("Lien de partage", "À jour tout seul · lecture seule") {
                        Step(1, "Sur calendar.proton.me, ouvrez Paramètres › Calendriers, puis votre agenda.")
                        Step(2, "Dans « Partager avec n'importe qui », créez un lien. Choisissez « Voir tous les détails » pour voir les titres.")
                        Step(3, "Copiez le lien, puis collez-le ici.")
                        Spacer(Modifier.height(8.dp))
                        PrimaryButton("Coller le lien", { nav.push(Route.Subscribe(Source.PROTON)) }, icon = Icons.Default.ContentPaste)
                    }
                }
                item {
                    Option("Fichier .ics", "Une seule fois") {
                        Step(1, "Sur calendar.proton.me : Paramètres › Calendriers › votre agenda › Exporter.")
                        Step(2, "Choisissez le fichier ici. Réimporter plus tard met à jour sans doublon.")
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton("Choisir le fichier .ics", importFile, icon = Icons.Default.Description)
                    }
                }
                item {
                    Option("Envoyer vers Proton", null) {
                        Text("Exportez un calendrier (onglet Calendriers › un calendrier › Exporter), puis dans Proton Calendar : Paramètres › Calendriers › Importer. " +
                            "Pour un seul rendez-vous : ouvrez-le › Envoyer, et choisissez Proton Calendar ou Proton Mail.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
            }
            Source.APPLE -> {
                item {
                    Option("Relier iCloud avec DAVx5", "Deux sens") {
                        Step(1, "Installez DAVx5 (F-Droid ou Play Store).")
                        Step(2, "Sur appleid.apple.com › Connexion et sécurité, créez un « mot de passe pour app ».")
                        Step(3, "Dans DAVx5 : ajouter un compte › URL https://caldav.icloud.com, votre identifiant Apple et ce mot de passe.")
                        Step(4, "Revenez ici : vos agendas iCloud sont dans « Agendas du téléphone ».")
                        Spacer(Modifier.height(8.dp))
                        PrimaryButton("Agendas du téléphone", { nav.push(Route.DeviceLink) }, icon = Icons.Default.CloudSync)
                    }
                }
                item {
                    Option("Lien public", "Lecture seule") {
                        Step(1, "Sur iPhone : Calendrier › Calendriers › (i) à côté de l'agenda.")
                        Step(2, "Activez « Calendrier public », puis « Partager le lien » et envoyez-le sur ce téléphone.")
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton("Coller le lien", { nav.push(Route.Subscribe(Source.APPLE)) }, icon = Icons.Default.ContentPaste)
                    }
                }
                item {
                    Option("Fichier .ics", "Une seule fois") {
                        Step(1, "Sur Mac : Calendrier › sélectionnez l'agenda › Fichier › Exporter › Exporter…")
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton("Choisir le fichier .ics", importFile, icon = Icons.Default.Description)
                    }
                }
                item {
                    Option("Envoyer vers Apple", null) {
                        Text("Exportez un calendrier en .ics et ouvrez le fichier sur l'iPhone ou le Mac (e-mail, AirDrop…) : Calendrier propose de l'importer. " +
                            "Avec DAVx5, c'est automatique.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
            }
            Source.OUTLOOK -> {
                item {
                    Option("Avec l'appli Outlook", "Deux sens") {
                        Step(1, "Installez l'appli Outlook et connectez votre compte.")
                        Step(2, "Dans Outlook : Paramètres › votre compte › activez « Synchroniser les calendriers ».")
                        Step(3, "Revenez ici : vos agendas Outlook sont dans « Agendas du téléphone ».")
                        Spacer(Modifier.height(8.dp))
                        PrimaryButton("Agendas du téléphone", { nav.push(Route.DeviceLink) }, icon = Icons.Default.CloudSync)
                    }
                }
                item {
                    Option("Lien publié", "Lecture seule") {
                        Step(1, "Sur outlook.com (ordinateur) : Paramètres › Calendrier › Calendriers partagés.")
                        Step(2, "Dans « Publier un calendrier », choisissez l'agenda et « Peut afficher tous les détails », puis Publier.")
                        Step(3, "Copiez le lien ICS, puis collez-le ici.")
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton("Coller le lien", { nav.push(Route.Subscribe(Source.OUTLOOK)) }, icon = Icons.Default.ContentPaste)
                    }
                }
                item {
                    Option("Fichier .ics", "Une seule fois") {
                        Step(1, "Outlook sur ordinateur : Fichier › Enregistrer le calendrier (format .ics).")
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton("Choisir le fichier .ics", importFile, icon = Icons.Default.Description)
                    }
                }
            }
            Source.OTHER -> item { SecondaryButton("Choisir un fichier .ics", importFile, icon = Icons.Default.Description) }
        }
    }
}

// =================== Agendas du téléphone ===================

@Composable
fun DeviceLinkScreen(padding: PaddingValues) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val c = Palette.colors
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf<Long?>(null) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    val granted = remember(refresh) { app.device.hasPermission() }
    val devices by load(refresh, granted) { device.list() }
    val linked by load(refresh) { repo.calendars().filter { it.kind == CalKind.DEVICE }.associateBy { it.source } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!granted) {
            item {
                MvCard {
                    Text("Autoriser l'accès à l'agenda", style = MaterialTheme.typography.titleMedium, color = c.text)
                    Text("Calendrimoi lit les agendas des comptes du téléphone (Google, iCloud par DAVx5…) et y envoie vos changements. Rien d'autre n'est lu ni envoyé ailleurs.",
                        style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton("Autoriser", { perm.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) })
                }
            }
            return@LazyColumn
        }
        val list = devices.orEmpty()
        if (list.isEmpty()) item {
            EmptyHint("Aucun agenda sur ce téléphone", "Ajoutez votre compte Google dans Paramètres › Comptes, ou un compte iCloud / CalDAV avec DAVx5, puis revenez ici.", Icons.Default.CalendarMonth)
        }
        val groups = list.groupBy { app.device.accountLabel(it) }
        for ((account, cals) in groups) {
            item {
                MvCard {
                    Text(account, style = MaterialTheme.typography.titleMedium, color = c.text)
                    Spacer(Modifier.height(4.dp))
                    cals.forEach { d -> DeviceRow(d, linked?.get(d.id.toString()), busy == d.id) {
                        val existing = linked?.get(d.id.toString())
                        busy = d.id
                        scope.launch {
                            withContext(Dispatchers.IO) { if (existing != null) app.db.deleteCalendar(existing.id) else app.device.link(d) }
                            app.repo.changed(); refresh++; busy = null
                            nav.say(if (existing != null) "« ${d.name} » retiré de Calendrimoi" else "« ${d.name} » relié")
                        }
                    } }
                }
            }
        }
        item {
            Text("Relier un agenda en garde une copie dans Calendrimoi (utilisable hors ligne, comprise dans votre sauvegarde) et envoie vos changements vers le compte. " +
                "Retirer ne supprime rien dans le compte.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
    }
}

@Composable
private fun DeviceRow(d: DeviceCalendars.Device, linked: Cal?, busy: Boolean, onToggle: () -> Unit) {
    val c = Palette.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = !busy, onClick = onToggle).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        ColorDot(Color(d.color or 0xFF000000.toInt()), 14)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(d.name, style = MaterialTheme.typography.bodyLarge, color = c.text)
            Text(if (d.writable) "Lecture et écriture" else "Lecture seule", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        when {
            busy -> CircularProgressIndicator(Modifier.size(22.dp), color = c.accent, strokeWidth = 2.dp)
            linked != null -> Text("Relié", color = c.good, style = MaterialTheme.typography.labelLarge)
            else -> Text("Relier", color = c.accent, style = MaterialTheme.typography.labelLarge)
        }
    }
}

// =================== Abonnement par lien ===================

@Composable
fun SubscribeScreen(source: Source, initialUrl: String, padding: PaddingValues) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val c = Palette.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(initialUrl) }
    var probe by remember { mutableStateOf<Ics.Result?>(null) }
    var name by remember { mutableStateOf("") }
    var color by remember { mutableIntStateOf(CalColors.all[(app.repo.calendars().size + 2) % CalColors.all.size]) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun check() {
        val u = app.transfer.normalizeUrl(url) ?: run { error = "Ce n'est pas un lien valide."; return }
        busy = true; error = null
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { app.transfer.probe(u) }
                probe = r
                name = r.name?.takeIf { it.isNotBlank() } ?: app.transfer.providerOf(u)
                r.color?.let { color = it }
            } catch (t: Throwable) { error = t.message ?: "Pas de connexion, ou lien invalide." }
            busy = false
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            MvCard {
                Text(when (source) {
                    Source.GOOGLE -> "Collez l'« adresse secrète au format iCal » de votre agenda Google."
                    Source.PROTON -> "Collez le lien de partage de votre agenda Proton."
                    Source.APPLE -> "Collez le lien du calendrier public iCloud (il commence souvent par webcal://)."
                    Source.OUTLOOK -> "Collez le lien ICS publié depuis outlook.com."
                    Source.OTHER -> "Collez le lien d'un calendrier (.ics ou webcal://)."
                }, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                Spacer(Modifier.height(10.dp))
                Field(url, { url = it; probe = null }, "Lien", singleLine = false, trailing = {
                    androidx.compose.material3.IconButton({
                        val clip = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clip.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim()?.let { url = it; probe = null }
                    }) { Icon(Icons.Default.ContentPaste, "Coller", tint = c.accent) }
                })
                error?.let { Text(it, color = c.bad, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
                Spacer(Modifier.height(10.dp))
                if (probe == null) PrimaryButton(if (busy) "Vérification…" else "Vérifier le lien", { if (!busy) check() }, enabled = url.isNotBlank() && !busy)
            }
        }
        probe?.let { r ->
            item {
                MvCard {
                    Text("${r.events.size} évènement${if (r.events.size > 1) "s" else ""} trouvé${if (r.events.size > 1) "s" else ""}", style = MaterialTheme.typography.titleMedium, color = c.good)
                    Spacer(Modifier.height(8.dp))
                    Field(name, { name = it }, "Nom dans Calendrimoi")
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CalColors.all.take(6).forEach { col -> ColorSwatch(col, color == col, null) { color = col } } }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CalColors.all.drop(6).forEach { col -> ColorSwatch(col, color == col, null) { color = col } } }
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(if (busy) "Abonnement…" else "S'abonner", {
                        val u = app.transfer.normalizeUrl(url) ?: return@PrimaryButton
                        busy = true
                        scope.launch {
                            try {
                                val id = withContext(Dispatchers.IO) { app.transfer.subscribe(u, name.ifBlank { "Abonnement" }, color) }
                                app.repo.changed(setOf(id))
                                nav.home(Tab.CALENDARS)
                                nav.say("Abonné à « ${name.ifBlank { "Abonnement" }} »")
                            } catch (t: Throwable) { error = t.message; busy = false }
                        }
                    }, enabled = !busy, icon = Icons.Default.Check)
                    Spacer(Modifier.height(6.dp))
                    Text("Il se recharge tout seul toutes les heures (quand il y a du réseau). Hors ligne, vous gardez la dernière version.",
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
        }
    }
}
