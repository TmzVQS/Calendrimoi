package app.calendrimoi.ui

import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.calendrimoi.data.CalColors
import app.calendrimoi.data.CalKind
import app.calendrimoi.data.Fmt
import app.calendrimoi.data.Ics
import app.calendrimoi.data.Occ
import app.calendrimoi.data.QuickParse
import app.calendrimoi.data.withHabit
import app.calendrimoi.net.Travel
import androidx.compose.runtime.produceState
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId

// =================== Fiche d'un évènement ===================

@Composable
fun EventScreen(eventId: Long, start: LocalDateTime, padding: PaddingValues) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val c = Palette.colors
    val ctx = LocalContext.current
    val data by load(eventId, start) {
        val e = repo.event(eventId) ?: return@load null
        val cal = repo.calendar(e.calendarId) ?: return@load null
        Occ(e, cal, start, start.plus(Duration.between(e.start, e.end)))
    }
    val o = data
    if (o == null) {
        EmptyHint("Évènement introuvable", "Il a peut-être été supprimé.", Icons.Default.CalendarMonth)
        return
    }
    val e = o.event
    var askEdit by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    var tripHere by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            MvCard {
                Row(verticalAlignment = Alignment.Top) {
                    Box(Modifier.padding(top = 6.dp).size(14.dp).clip(CircleShape).background(Color(o.color)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(o.title, style = MaterialTheme.typography.headlineSmall, color = c.text)
                        Text("${o.cal.name} · ${o.cal.origin}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
                Spacer(Modifier.height(14.dp))
                InfoLine(Icons.Default.Schedule, Fmt.full(o.allDay, o.start, o.end), Fmt.relative(o.start, o.end, o.allDay))
                e.rule?.let { InfoLine(Icons.Default.Repeat, it.describe(e.start.toLocalDate()), if (e.exdates.isNotEmpty()) "${e.exdates.size} date(s) retirée(s)" else null) }
                if (e.location.isNotBlank()) {
                    InfoLine(Icons.Default.Place, e.location, "Ouvrir le plan") { openUrl(ctx, "geo:0,0?q=" + Uri.encode(e.location)) }
                    // Temps de trajet : départ de l'évènement, sinon départ habituel, sinon à la demande depuis la position
                    val from = e.departure.ifBlank { app.prefs.homeAddress }.ifBlank { if (tripHere) Travel.HERE else "" }
                    if (from.isNotBlank()) TripInfo(from, e.location, if (o.allDay) null else o.start, Travel.Mode.of(e.travelMode.ifBlank { app.prefs.travelMode }), gps = true)
                    else InfoLine(Icons.Default.DirectionsCar, "Temps de trajet depuis ma position", "Calculer") { tripHere = true }
                }
                if (e.reminders.isNotEmpty()) InfoLine(Icons.Default.NotificationsNone, e.reminders.joinToString("\n") { Fmt.reminder(it, e.allDay) }, null)
                if (e.notes.isNotBlank()) InfoLine(Icons.AutoMirrored.Filled.Notes, e.notes, null)
            }
        }
        if (!o.cal.canEdit) item {
            MvCard(color = c.field) {
                Text(if (o.cal.kind == CalKind.SUBSCRIPTION) "Abonnement en lecture seule : il se met à jour tout seul depuis ${o.cal.account.ifBlank { "son lien" }}."
                    else "Cet agenda est en lecture seule.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (o.cal.canEdit) PrimaryButton("Modifier", { if (e.recurring) askEdit = true else nav.push(Route.EventEdit(EventDraft(e))) }, icon = Icons.Default.Edit)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Envoyer", {
                        val f = app.transfer.exportEvent(e.copy(start = o.start, end = o.end, rrule = if (e.recurring) e.rrule else ""))
                        share(ctx, f, "text/calendar", Ics.text(o), o.title)
                    }, Modifier.weight(1f), icon = Icons.Default.Share)
                    SecondaryButton(if (o.cal.canEdit) "Dupliquer" else "Copier chez moi", {
                        val cal = app.repo.defaultCalendar() ?: app.repo.ensureLocalCalendar()
                        val d = EventDraft.fromEvent(e.copy(start = o.start, end = o.end), if (o.cal.canEdit) e.rrule else "", if (o.cal.canEdit) e.calendarId else cal.id)
                        nav.push(Route.EventEdit(d))
                    }, Modifier.weight(1f), icon = Icons.Default.ContentCopy)
                }
                SecondaryButton("Ajouter à une autre appli d'agenda", {
                    val zone = ZoneId.systemDefault()
                    val i = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, o.start.atZone(zone).toInstant().toEpochMilli())
                        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, o.end.atZone(zone).toInstant().toEpochMilli())
                        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, o.allDay)
                        .putExtra(CalendarContract.Events.TITLE, e.title)
                        .putExtra(CalendarContract.Events.EVENT_LOCATION, e.location)
                        .putExtra(CalendarContract.Events.DESCRIPTION, e.notes)
                    runCatching { ctx.startActivity(Intent.createChooser(i, "Ajouter avec…")) }
                }, icon = Icons.Default.EventRepeat)
                if (o.cal.canEdit) SecondaryButton("Supprimer", { askDelete = true }, icon = Icons.Default.Delete, color = c.bad)
            }
        }
    }

    if (askEdit) AlertDialog(
        onDismissRequest = { askEdit = false },
        title = { Text("Évènement répété") },
        text = { Text("Modifier seulement le ${Fmt.dayLong(o.start.toLocalDate()).lowercase()}, ou toute la série ?") },
        confirmButton = { TextButton({ askEdit = false; nav.push(Route.EventEdit(EventDraft(e))) }) { Text("Toute la série") } },
        dismissButton = { TextButton({ askEdit = false; nav.push(Route.EventEdit(EventDraft(e, o.start.toLocalDate()))) }) { Text("Cette date") } },
    )
    if (askDelete) {
        if (e.recurring) AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text("Supprimer") },
            text = {
                Column {
                    DialogChoice("Seulement le ${Fmt.dayShort(o.start.toLocalDate()).lowercase()}") { askDelete = false; app.repo.deleteOccurrence(e, o.start.toLocalDate()); nav.pop(); nav.say("Date retirée de la série") }
                    DialogChoice("Cette date et les suivantes") { askDelete = false; app.repo.deleteFollowing(e, o.start.toLocalDate()); nav.pop(); nav.say("Série arrêtée") }
                    DialogChoice("Toute la série", danger = true) { askDelete = false; app.repo.delete(e); nav.pop(); nav.say("Série supprimée", "Annuler") { app.repo.save(e.copy(id = 0, externalId = null)) } }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ askDelete = false }) { Text("Annuler") } },
        ) else Confirm("Supprimer « ${o.title} » ?", Fmt.full(o.allDay, o.start, o.end), "Supprimer") { ok ->
            askDelete = false
            if (ok) { app.repo.delete(e); nav.pop(); nav.say("Supprimé", "Annuler") { app.repo.save(e.copy(id = 0, externalId = null)) } }
        }
    }
}

@Composable
private fun DialogChoice(text: String, danger: Boolean = false, onClick: () -> Unit) {
    val c = Palette.colors
    Text(text, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 8.dp),
        color = if (danger) c.bad else c.text, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun InfoLine(icon: ImageVector, text: String, action: String?, onAction: (() -> Unit)? = null) {
    val c = Palette.colors
    Row(Modifier.fillMaxWidth().then(if (onAction != null) Modifier.clickable(onClick = onAction) else Modifier).padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = c.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = c.text)
            if (action != null) Text(action, style = MaterialTheme.typography.labelMedium, color = if (onAction != null) c.accent else c.textSecondary)
        }
    }
}

// =================== Formulaire ===================

@Composable
fun EventEditScreen(d: EventDraft, padding: PaddingValues) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val c = Palette.colors
    val cals by load { repo.calendars().filter { it.canEdit } }
    var error by remember { mutableStateOf<String?>(null) }
    var addReminder by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    var trip by remember { mutableStateOf<Travel.Trip?>(null) }
    val ctx = LocalContext.current
    // Titre d'ouverture : ce qui y est déjà a été compris par la saisie rapide
    val initialTitle = remember { d.title }
    val understood = remember(d.title) {
        if (d.title == initialTitle) null else {
            val p0 = QuickParse.parse(d.title)
            val habit = app.repo.habitFor(p0.title)
            var p = if (d.original == null && !d.whenEdited) p0.withHabit(habit, LocalDateTime.now()).first else p0
            var dur = habit?.durationMin?.takeIf { it > 0 && p.time != null && p.durationMin == null && p.endTime == null } ?: app.prefs.defaultDuration
            // Rendez-vous déjà à une heure précise : « du mardi » change le jour, pas l'heure (pas de journée entière par erreur)
            val keepsTime = (d.original != null || d.whenEdited) && !d.allDay && p.time == null && p.date != null
            if (keepsTime) {
                p = p.copy(time = d.startTime)
                dur = java.time.Duration.between(d.start, d.end).toMinutes().toInt().coerceAtLeast(1)
            }
            val any = p.date != null || p.time != null || p.rrule != null || p.location.isNotEmpty() || p.departure.isNotEmpty() || p.reminderMin != null
            // Rien de nouveau par rapport au formulaire : pas de proposition
            val same = p.rrule == null && p.location.isEmpty() && p.departure.isEmpty() && p.reminderMin == null && p.travelMode.isEmpty() &&
                p.range(LocalDateTime.now(), dur).let { (s0, e0) -> s0 == d.start && e0 == d.end && (p.time == null) == d.allDay }
            if (any && !same && p.title.isNotBlank()) p to dur else null
        }
    }
    fun applyUnderstood(p: app.calendrimoi.data.Parsed, dur: Int) {
        d.applyParsed(p, dur) { allDay -> if (allDay) listOfNotNull(app.prefs.defaultReminderAllDay.takeIf { it > -100000 }) else app.prefs.defaultReminders }
    }

    if (d.calendarId == 0L) cals?.firstOrNull()?.let { d.calendarId = (app.repo.defaultCalendar() ?: it).id }

    fun save() {
        // Nouvel évènement : ce qui est écrit dans le titre compte, sauf si les dates ont été choisies à la main
        understood?.let { (p, dur) -> if (d.original == null && !d.whenEdited) applyUnderstood(p, dur) }
        error = d.problem()
        if (error != null) return
        val built = d.build()
        val id = if (d.occurrenceDay != null && d.original != null) app.repo.saveOccurrence(d.original, d.occurrenceDay, built)
            else app.repo.save(built)
        if (d.original == null) app.prefs.defaultCalendar = d.calendarId
        nav.day = built.start.toLocalDate()
        if (d.id == 0L || d.occurrenceDay != null) { nav.pop(); nav.say("Enregistré : ${Fmt.dayTitle(built.start.toLocalDate()).lowercase()}", "Voir") { nav.push(Route.EventView(id, built.start)) } }
        else { nav.pop(); nav.say("Modifications enregistrées") }
    }

    // « Enregistrer » aussi en haut à droite, et confirmation avant de perdre des changements
    val saveNow = androidx.compose.runtime.rememberUpdatedState { save() }
    // Formulaire prêt (calendrier par défaut choisi) : c'est l'état « sans changement »
    androidx.compose.runtime.LaunchedEffect(d, cals != null) { if (cals != null) d.markClean() }
    androidx.compose.runtime.DisposableEffect(d) {
        val action = Nav.TopAction("Enregistrer") { saveNow.value() }
        nav.topAction = action
        nav.unsaved = { d.isChanged() }
        onDispose {
            if (nav.topAction === action) { nav.topAction = null; nav.unsaved = null }
            // Formulaire quitté (enregistré, abandonné, ou sans changement) : plus rien à retrouver
            if (!d.parked) app.prefs.pendingDraft = ""
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (d.occurrenceDay != null) item {
            MvCard(color = c.field) { Text("Vous modifiez seulement le ${Fmt.dayLong(d.occurrenceDay).lowercase()} : cette date sortira de la série.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
        }
        item {
            MvCard {
                OutlinedTextField(
                    d.title, { d.title = it }, Modifier.fillMaxWidth(), placeholder = { Text("Titre", color = c.textSecondary) },
                    textStyle = MaterialTheme.typography.titleLarge, singleLine = true, shape = RoundedCornerShape(14.dp),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent, unfocusedBorderColor = c.separator, cursorColor = c.accent),
                )
                // Date, heure, lieu… écrits dans le titre : on les reconnaît comme dans la saisie rapide
                understood?.let { (p, dur) ->
                    Spacer(Modifier.height(8.dp))
                    val (s0, e0) = p.range(LocalDateTime.now(), dur)
                    val what = listOfNotNull(
                        if (p.date != null || p.time != null) Fmt.full(p.time == null, s0, e0) else null,
                        p.rrule?.describe(s0.toLocalDate()),
                        p.location.ifBlank { null },
                        p.departure.ifBlank { null }?.let { "depuis ${departureLabel(it)}" },
                        p.travelMode.ifBlank { null }?.let { Travel.Mode.of(it).label.lowercase() },
                    ).joinToString(" · ")
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.accent.copy(alpha = 0.12f)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Compris : « ${p.title} »", style = MaterialTheme.typography.labelLarge, color = c.text)
                            Text(what, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        }
                        TextButton({ applyUnderstood(p, dur) }) { Text("Appliquer", color = c.accent) }
                    }
                }
                val list = cals.orEmpty()
                if (list.size > 1) {
                    Spacer(Modifier.height(10.dp))
                    ChipFlow { list.forEach { cal -> CalChip(cal, cal.id == d.calendarId) { d.calendarId = cal.id } } }
                }
            }
        }
        item {
            MvCard {
                SwitchRow("Toute la journée", null, d.allDay) { on ->
                    d.whenEdited = true
                    d.allDay = on
                    d.reminders.clear()
                    if (on) app.prefs.defaultReminderAllDay.takeIf { it > -100000 }?.let { d.reminders += it }
                    else d.reminders += app.prefs.defaultReminders
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateField("Début", d.startDate, { v -> v?.let { nd ->
                        d.whenEdited = true
                        val shift = java.time.temporal.ChronoUnit.DAYS.between(d.startDate, nd)
                        d.startDate = nd; d.endDate = d.endDate.plusDays(shift)
                        if (d.weekdays.size <= 1) { d.weekdays.clear(); d.weekdays += nd.dayOfWeek }
                    } }, Modifier.weight(1.4f))
                    if (!d.allDay) TimeField("Heure", d.startTime, { t ->
                        d.whenEdited = true
                        val dur = Duration.between(d.start, d.end)
                        d.startTime = t
                        val ne = d.start.plus(dur)
                        d.endDate = ne.toLocalDate(); d.endTime = ne.toLocalTime()
                    }, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateField(if (d.allDay) "Dernier jour" else "Fin", d.endDate, { v -> v?.let { d.endDate = it } }, Modifier.weight(1.4f))
                    if (!d.allDay) TimeField("Heure", d.endTime, { d.endTime = it }, Modifier.weight(1f))
                }
                if (!d.allDay) {
                    Spacer(Modifier.height(8.dp))
                    ChipFlow {
                        listOf(15, 30, 45, 60, 90, 120).forEach { m ->
                            Chip(Fmt.duration(m.toLong()), Duration.between(d.start, d.end).toMinutes() == m.toLong(), {
                                val ne = d.start.plusMinutes(m.toLong()); d.endDate = ne.toLocalDate(); d.endTime = ne.toLocalTime()
                            })
                        }
                    }
                }
            }
        }
        item {
            MvCard {
                SectionTitle("Répétition")
                ChipFlow { Repeat.entries.filter { it != Repeat.CUSTOM || d.repeat == Repeat.CUSTOM }.forEach { r -> Chip(r.label, d.repeat == r, { d.repeat = r }) } }
                if (d.repeat == Repeat.WEEKLY || d.repeat == Repeat.BIWEEKLY) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DayOfWeek.entries.forEach { wd ->
                            val on = wd in d.weekdays
                            Box(Modifier.weight(1f).height(38.dp).clip(CircleShape).background(if (on) c.accent else c.field)
                                .clickable { if (on) { if (d.weekdays.size > 1) d.weekdays.remove(wd) } else d.weekdays += wd }, contentAlignment = Alignment.Center) {
                                Text(listOf("L", "M", "M", "J", "V", "S", "D")[wd.value - 1], color = if (on) c.onAccent else c.text, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                if (d.repeat == Repeat.MONTHLY) {
                    Spacer(Modifier.height(10.dp))
                    val n = d.nthWeekday()
                    ChipFlow {
                        Chip("Le ${if (d.startDate.dayOfMonth == 1) "1er" else d.startDate.dayOfMonth}", !d.monthlyByWeekday, { d.monthlyByWeekday = false })
                        Chip("Le ${if (n.n == -1) "dernier" else if (n.n == 1) "1er" else "${n.n}e"} ${Fmt.weekdayName(n.day)}", d.monthlyByWeekday, { d.monthlyByWeekday = true })
                    }
                }
                if (d.repeat == Repeat.CUSTOM) Text(d.original?.rule?.describe(d.startDate).orEmpty(), style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
                if (d.repeat != Repeat.NONE && d.repeat != Repeat.CUSTOM) {
                    Spacer(Modifier.height(10.dp))
                    DateField("Jusqu'au", d.until, { d.until = it }, Modifier.fillMaxWidth(), clearable = true, placeholder = "Sans fin")
                }
            }
        }
        item {
            MvCard {
                SectionTitle("Rappels")
                // D'un geste : 15 min, 30 min, 1 h, 1 jour, 2 jours avant (plusieurs possibles) ; les autres en plus
                val quick = if (d.allDay) Fmt.reminderChoicesAllDay else Fmt.quickReminders
                ChipFlow {
                    quick.forEach { m ->
                        Chip(if (d.allDay) Fmt.reminder(m, true) else Fmt.reminderShort(m), m in d.reminders, { if (m in d.reminders) d.reminders.remove(m) else d.reminders += m })
                    }
                    d.reminders.filter { it !in quick }.sorted().forEach { m -> Chip(Fmt.reminder(m, d.allDay), true, { d.reminders.remove(m) }, icon = Icons.Default.Close) }
                    Box {
                        Chip("Autre", false, { addReminder = true }, icon = Icons.Default.Add)
                        DropdownMenu(addReminder, { addReminder = false }) {
                            (if (d.allDay) Fmt.reminderChoicesAllDay else Fmt.reminderChoices).filter { it !in d.reminders }.forEach { m ->
                                DropdownMenuItem({ Text(Fmt.reminder(m, d.allDay)) }, { d.reminders += m; addReminder = false })
                            }
                        }
                    }
                }
                if (d.reminders.isEmpty()) Text("Aucun rappel.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
                else RemindersBlockedNote()
            }
        }
        item {
            MvCard {
                // Départ : pour le temps de trajet (vide = départ habituel des Réglages)
                val home = app.prefs.homeAddress
                val from = d.departure.ifBlank { home }
                // Coordonnées du départ : les adresses proposées pour le lieu sont les plus proches d'abord
                val near by produceState<Travel.Place?>(null, from) { value = Travel.locate(ctx, from) }
                PlaceField(d.location, { d.location = it }, "Lieu", near, placeholder = "Adresse, ville, cabinet…")
                Spacer(Modifier.height(8.dp))
                PlaceField(
                    d.departure, { d.departure = it }, "Départ (temps de trajet)", near = null, placeholder = "Ville ou adresse de départ",
                    supporting = if (d.departure.isBlank()) (if (home.isNotBlank()) "Vide : depuis ${departureLabel(home)} (départ habituel)" else "Facultatif") else null,
                    trailing = {
                        IconButton({ d.departure = if (Travel.isHere(d.departure)) "" else Travel.HERE }) {
                            Icon(Icons.Default.MyLocation, "Partir de ma position", tint = if (Travel.isHere(d.departure)) c.accent else c.textSecondary)
                        }
                    },
                )
                if (d.location.isNotBlank() && from.isNotBlank()) {
                    val mode = Travel.Mode.of(d.travelMode.ifBlank { app.prefs.travelMode })
                    Spacer(Modifier.height(6.dp))
                    ModeChips(mode) { d.travelMode = it.id }
                    TripInfo(from, d.location, if (d.allDay) null else d.start, mode, debounceMs = 900) { trip = it }
                    val t = trip
                    if (t != null && !d.allDay) {
                        // Alertes de départ (automatiques, Réglages › Temps de trajet) : rien à cocher ici, on dit seulement quand
                        if (app.prefs.leaveAlert && app.prefs.remindersOn) {
                            val leave = leaveAt(d.start, t.minutes)
                            val text = if (app.prefs.leaveEarly) "Alertes de départ : ${Fmt.time(leave.minusMinutes(15))} (départ dans 15 min) et ${Fmt.time(leave)} (il est l'heure de partir)."
                                else "Alerte « Il est l'heure de partir » à ${Fmt.time(leave)}."
                            Text(text, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Field(d.notes, { d.notes = it }, "Notes", singleLine = false, minLines = 3)
            }
        }
        item {
            MvCard {
                SectionTitle("Couleur")
                val calColor = cals?.firstOrNull { it.id == d.calendarId }?.color
                val others = CalColors.all.filter { it != calColor }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ColorSwatch(calColor ?: CalColors.all[0], d.color == null, "Calendrier") { d.color = null }
                    others.take(6).forEach { col -> ColorSwatch(col, d.color == col, null) { d.color = col } }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    others.drop(6).forEach { col -> ColorSwatch(col, d.color == col, null) { d.color = col } }
                }
            }
        }
        error?.let { item { Text(it, color = c.bad, style = MaterialTheme.typography.bodyMedium) } }
        item {
            PrimaryButton("Enregistrer", { save() }, icon = Icons.Default.Check)
            if (d.original != null && d.occurrenceDay == null) {
                Spacer(Modifier.height(8.dp))
                SecondaryButton("Supprimer", { askDelete = true }, icon = Icons.Default.Delete, color = c.bad)
            }
        }
    }
    if (askDelete && d.original != null) Confirm("Supprimer « ${d.original.title} » ?", if (d.original.recurring) "Toute la série sera supprimée." else "", "Supprimer") { ok ->
        askDelete = false
        if (ok) { app.repo.delete(d.original); nav.pop(); if (nav.stack.lastOrNull() is Route.EventView) nav.pop(); nav.say("Supprimé", "Annuler") { app.repo.save(d.original.copy(id = 0, externalId = null)) } }
    }
}

@Composable
fun ColorSwatch(color: Int, selected: Boolean, label: String?, onClick: () -> Unit) {
    val c = Palette.colors
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(Color(color)).then(if (selected) Modifier.border(3.dp, c.text, CircleShape) else Modifier).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Default.Check, label, tint = Color.White, modifier = Modifier.size(18.dp))

    }
}

