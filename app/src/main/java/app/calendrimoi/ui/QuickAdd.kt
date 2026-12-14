package app.calendrimoi.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.calendrimoi.data.Cal
import app.calendrimoi.data.Event
import app.calendrimoi.data.Fmt
import app.calendrimoi.data.Habit
import app.calendrimoi.data.Parsed
import app.calendrimoi.data.QuickParse
import app.calendrimoi.data.withHabit
import app.calendrimoi.net.Travel
import java.time.LocalDateTime

/** Souligne dans le champ ce qui a été compris (date, heure, répétition…). */
private class Highlight(val spans: List<IntRange>, val color: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val out = buildAnnotatedString {
            append(text)
            for (r in spans) if (r.first >= 0 && r.last < text.length)
                addStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold, background = color.copy(alpha = 0.12f)), r.first, r.last + 1)
        }
        return TransformedText(out, OffsetMapping.Identity)
    }
}

/** Ce que l'on va créer, une fois la saisie comprise et complétée par les habitudes. */
data class Proposal(
    val parsed: Parsed,
    val title: String,
    val cal: Cal?,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val allDay: Boolean,
    val reminders: List<Int>,
    val location: String,
    val habit: Habit?,
    /** Ce qui vient des habitudes (pour le dire). */
    val fromHabit: List<String>,
    /** Jour ou heure pris dans les habitudes (« comme d'habitude »), ou qui le seraient si [useHabit] était vrai. */
    val predicted: List<String> = emptyList(),
)

fun propose(
    app: app.calendrimoi.CalendrimoiApp, text: String, req: QuickAddRequest, chosenCal: Long?, now: LocalDateTime = LocalDateTime.now(),
    useHabit: Boolean = true,
): Proposal {
    var p = QuickParse.parse(text, now)
    // Ouvert depuis un jour ou une heure : c'est la valeur par défaut
    if (p.date == null && req.day != null) p = p.copy(date = req.day)
    if (p.time == null && req.time != null && p.date == req.day) p = p.copy(time = req.time)
    val habit = app.repo.habitFor(p.title)
    // Jour et heure habituels quand rien n'est précisé (les mêmes pour « Ajouter » et « Plus d'options »)
    val (habitual, predicted) = p.withHabit(habit, now)
    if (useHabit) p = habitual
    val cals = app.repo.calendars().filter { it.canEdit }
    val cal = cals.firstOrNull { it.id == chosenCal } ?: habit?.let { h -> cals.firstOrNull { it.id == h.calendarId } } ?: app.repo.defaultCalendar()
    val from = ArrayList<String>()
    if (useHabit) from += predicted
    val habitDuration = habit?.durationMin?.takeIf { it > 0 && p.time != null && p.durationMin == null && p.endTime == null }
    if (habitDuration != null && habitDuration != app.prefs.defaultDuration) from += Fmt.duration(habitDuration.toLong())
    val (start, end) = p.range(now, habitDuration ?: app.prefs.defaultDuration)
    val location = p.location.ifBlank { habit?.location.orEmpty().also { if (it.isNotBlank()) from += it } }
    val allDay = p.time == null
    val reminders = p.reminderMin?.let { listOf(it) }
        ?: habit?.reminders?.takeIf { habit.allDay == allDay }
        ?: if (allDay) listOfNotNull(app.prefs.defaultReminderAllDay.takeIf { it > -100000 }) else app.prefs.defaultReminders
    return Proposal(p, p.title, cal, start, end, allDay, reminders, location, habit, from, predicted)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddSheet(req: QuickAddRequest, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val c = Palette.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var field by remember { mutableStateOf(TextFieldValue(req.text, TextRange(req.text.length))) }
    var chosenCal by remember { mutableStateOf<Long?>(null) }
    var useHabit by remember { mutableStateOf(true) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val now = remember { LocalDateTime.now() }
    // Base modifiée : propositions recalculées
    val version by app.repo.version.collectAsState()
    val prop = remember(field.text, chosenCal, useHabit, version) { propose(app, field.text, req, chosenCal, now, useHabit) }
    // Autre titre : on repart avec ses habitudes
    LaunchedEffect(prop.habit?.title) { useHabit = true }
    // Propositions de titres : calculées à côté, pour que la frappe ne soit jamais ralentie
    val suggestions by produceState(emptyList<Habit>(), prop.parsed, version) {
        value = withContext(Dispatchers.Default) { app.repo.suggest(prop.parsed, now) }
    }
    val cals = remember(version) { app.repo.calendars().filter { it.canEdit } }

    fun setText(t: String) { field = TextFieldValue(t, TextRange(t.length)) }

    fun add() {
        if (prop.title.isBlank()) return
        val cal = prop.cal ?: app.repo.ensureLocalCalendar()
        val e = Event(
            calendarId = cal.id, title = prop.title, location = prop.location, departure = prop.parsed.departure, travelMode = prop.parsed.travelMode, allDay = prop.allDay,
            start = prop.start, end = prop.end, rrule = prop.parsed.rrule?.format().orEmpty(), reminders = prop.reminders,
        )
        val id = app.repo.save(e)
        onDismiss()
        nav.day = prop.start.toLocalDate()
        nav.say("Ajouté : ${Fmt.dayTitle(prop.start.toLocalDate()).lowercase()}" + if (prop.allDay) "" else " à ${Fmt.time(prop.start)}", "Voir") {
            nav.push(Route.EventView(id, prop.start))
        }
    }

    fun more() {
        val cal = prop.cal ?: app.repo.ensureLocalCalendar()
        val e = Event(calendarId = cal.id, title = prop.title, location = prop.location, departure = prop.parsed.departure, travelMode = prop.parsed.travelMode,
            allDay = prop.allDay, start = prop.start, end = prop.end, reminders = prop.reminders)
        val d = EventDraft.fromEvent(e, prop.parsed.rrule?.format().orEmpty(), cal.id)
        onDismiss()
        nav.push(Route.EventEdit(d))
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = c.background, dragHandle = null) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Nouvel évènement", style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f))
                IconButton(onDismiss) { Icon(Icons.Default.Close, "Fermer", tint = c.textSecondary) }
            }
            OutlinedTextField(
                value = field, onValueChange = { field = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = { Text("Ex. : Dentiste mardi à 9h30 à Nice depuis Hyères", color = c.textSecondary) },
                visualTransformation = Highlight(prop.parsed.spans, c.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                shape = RoundedCornerShape(16.dp), textStyle = MaterialTheme.typography.titleMedium,
                trailingIcon = if (field.text.isNotEmpty()) ({ IconButton({ setText("") }) { Icon(Icons.Default.Close, "Effacer", tint = c.textSecondary) } }) else null,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent, unfocusedBorderColor = c.separator, cursorColor = c.accent, focusedContainerColor = c.card, unfocusedContainerColor = c.card),
            )

            // Titres probables : « Mardi à 9h30 » → « Dentiste » si c'est l'habitude
            if (suggestions.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, null, tint = c.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (prop.title.isBlank()) (if (field.text.isBlank()) "Vos habitudes" else "C'est peut-être :") else "Compléter :",
                        style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestions.forEach { h ->
                        val sub = listOfNotNull(
                            h.usualTime?.takeIf { prop.parsed.time == null && !h.allDay }?.let { Fmt.time(it) },
                            h.durationMin.takeIf { it > 0 && !h.allDay }?.let { Fmt.duration(it.toLong()) },
                        ).joinToString(" · ")
                        SuggestionChip(h.title, sub) {
                            val rest = prop.parsed.rest
                            // Sans date ni heure tapée : on garde ce qui a été compris et on ajoute l'heure habituelle
                            val time = if (prop.parsed.time == null && !h.allDay && h.usualTime != null && field.text.isNotBlank()) " à ${Fmt.time(h.usualTime)}" else ""
                            setText((h.title + " " + rest + time).trim() + " ")
                        }
                    }
                }
            }

            // Jour et heure habituels : appliqués d'office, on peut les retirer
            if (prop.predicted.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                // « le mardi à 9h30 », « à 9h30 »
                val what = prop.predicted.joinToString(" ") { if (it.first().isDigit()) "à $it" else it }
                if (useHabit) SuggestionChip("Pas comme d'habitude", "Retirer : $what") { useHabit = false }
                else SuggestionChip("Comme d'habitude", what.replaceFirstChar { it.uppercase() }) { useHabit = true }
            }

            Spacer(Modifier.height(14.dp))
            Preview(prop, field.text.isBlank())

            if (cals.size > 1) {
                Spacer(Modifier.height(12.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    cals.forEach { cal ->
                        CalChip(cal, cal.id == prop.cal?.id) { chosenCal = cal.id }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            PrimaryButton(if (prop.title.isBlank()) "Ajouter (donnez un titre)" else "Ajouter", { add() }, enabled = prop.title.isNotBlank())
            TextButton({ more() }, Modifier.fillMaxWidth()) { Text("Plus d'options (lieu, notes, rappels, répétition…)", color = c.accent) }
        }
    }
}

@Composable
private fun SuggestionChip(text: String, sub: String?, onClick: () -> Unit) {
    val c = Palette.colors
    Column(
        Modifier.clip(RoundedCornerShape(14.dp)).background(c.accent.copy(alpha = 0.12f)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = c.accent, maxLines = 1)
        if (!sub.isNullOrBlank()) Text(sub, style = MaterialTheme.typography.labelSmall, color = c.textSecondary, maxLines = 1)
    }
}

@Composable
fun CalChip(cal: Cal, selected: Boolean, onClick: () -> Unit) {
    val c = Palette.colors
    val col = Color(cal.color)
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(if (selected) col.copy(alpha = 0.18f) else c.field).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ColorDot(col, 10)
        Spacer(Modifier.width(6.dp))
        Text(cal.name, style = MaterialTheme.typography.labelLarge, color = if (selected) c.text else c.textSecondary, maxLines = 1)
    }
}

@Composable
private fun Preview(p: Proposal, empty: Boolean) {
    val c = Palette.colors
    MvCard {
        if (empty) {
            Text("Écrivez comme vous parlez", style = MaterialTheme.typography.titleMedium, color = c.text)
            Spacer(Modifier.height(6.dp))
            listOf(
                "Dentiste lundi à 9h30",
                "Rendez-vous le 22 à 14h",
                "Anniversaire de Léa 14 juillet",
                "Sport tous les mardis de 18h à 19h",
                "Appeler maman demain soir",
                "Mariage samedi 15h à Aix depuis Toulon",
                "Vacances du 3 au 10 août",
            ).forEach { Text("« $it »", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
            return@MvCard
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 4.dp, height = 36.dp).clip(RoundedCornerShape(2.dp)).background(p.cal?.let { Color(it.color) } ?: c.accent))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.title.ifBlank { "Sans titre" }, style = MaterialTheme.typography.titleLarge, color = if (p.title.isBlank()) c.textSecondary else c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                p.cal?.let { Text(it.name, style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Line(Icons.Default.Schedule, Fmt.full(p.allDay, p.start, p.end), Fmt.relative(p.start, p.end, p.allDay))
        p.parsed.rrule?.let { Line(Icons.Default.Repeat, it.describe(p.start.toLocalDate()), null) }
        if (p.location.isNotBlank()) {
            Line(Icons.Default.Place, p.location, null)
            // Temps de trajet : départ écrit (« depuis Hyères »), sinon départ habituel
            val app = LocalApp.current
            val from = p.parsed.departure.ifBlank { app.prefs.homeAddress }
            if (from.isNotBlank()) TripInfo(from, p.location, if (p.allDay) null else p.start, Travel.Mode.of(p.parsed.travelMode.ifBlank { app.prefs.travelMode }), debounceMs = 900)
        } else if (p.parsed.departure.isNotBlank()) Line(Icons.Default.Place, "Départ : ${departureLabel(p.parsed.departure)} (ajoutez un lieu : « à Nice »)", null)
        if (p.reminders.isNotEmpty()) {
            Line(Icons.Default.NotificationsNone, p.reminders.joinToString(", ") { Fmt.reminder(it, p.allDay) }, null)
            RemindersBlockedNote()
        }
        if (p.fromHabit.isNotEmpty()) Line(Icons.AutoMirrored.Filled.Notes, "Comme d'habitude : " + p.fromHabit.joinToString(" · "), null)
        p.parsed.hints.forEach { h ->
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.warn.copy(alpha = 0.14f)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Info, null, tint = c.warn, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(h, style = MaterialTheme.typography.bodySmall, color = c.text)
            }
        }
    }
}

@Composable
private fun Line(icon: ImageVector, text: String, trailing: String?) {
    val c = Palette.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = c.textSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelMedium, color = c.accent)
    }
}

