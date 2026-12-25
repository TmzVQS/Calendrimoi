package app.calendrimoi.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import app.calendrimoi.data.CalColors
import app.calendrimoi.data.Fmt
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** Carte blanche arrondie, sans contour. */
@Composable
fun MvCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, color: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = Palette.colors
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(color ?: c.card)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(16.dp),
    ) { CompositionLocalProvider(LocalInCard provides true) { content() } }
}

/** Petit titre dans une carte. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.titleMedium, color = Palette.colors.text, modifier = modifier.padding(bottom = 8.dp).semantics { heading() })

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val c = Palette.colors
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val fg = if (selected) c.onAccent else c.text
    Row(
        modifier.press(src).clip(RoundedCornerShape(50))
            .background(if (selected) c.accent else if (LocalInCard.current) c.field else c.card)
            .selectable(selected, src, androidx.compose.foundation.LocalIndication.current, role = Role.Checkbox, onClick = onClick)
            .heightIn(min = 40.dp).padding(horizontal = 15.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipFlow(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
fun Field(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    placeholder: String? = null, number: Boolean = false, phone: Boolean = false, email: Boolean = false,
    singleLine: Boolean = true, minLines: Int = 1, suffix: String? = null, supporting: String? = null, error: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = Palette.colors
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        placeholder = placeholder?.let { { Text(it, color = c.textSecondary) } },
        modifier = modifier.fillMaxWidth(), singleLine = singleLine, minLines = minLines,
        suffix = suffix?.let { { Text(it, color = c.textSecondary) } },
        supportingText = supporting?.let { { Text(it) } }, isError = error,
        trailingIcon = trailing,
        keyboardOptions = KeyboardOptions(
            keyboardType = when { number -> KeyboardType.Decimal; phone -> KeyboardType.Phone; email -> KeyboardType.Email; else -> KeyboardType.Text },
            capitalization = if (number || phone || email) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
        ),
    )
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) =
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled) {
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        OneLine(text)
    }

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) =
    OutlinedButton(onClick, modifier.fillMaxWidth()) {
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        // Une ligne qui rapetisse avec un gros texte, au lieu d'être coupée
        OneLine(text, max = 16.sp)
    }

/** Champ de date (ouvre un calendrier). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, value: LocalDate?, onChange: (LocalDate?) -> Unit, modifier: Modifier = Modifier, clearable: Boolean = false, placeholder: String = "Choisir") {
    var open by remember { mutableStateOf(false) }
    PickerBox(label, value?.let { Fmt.date(it) } ?: placeholder, value != null, modifier, onClear = if (clearable && value != null) ({ onChange(null) }) else null) { open = true }
    if (open) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (value ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            shape = RoundedCornerShape(34.dp), colors = pickerColors(), tonalElevation = 0.dp,
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton({ open = false }) { Text("Annuler") } },
        ) { DatePicker(state, colors = pickerColors()) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun pickerColors() = DatePickerDefaults.colors(containerColor = Palette.colors.card)

/** Champ d'heure (ouvre une horloge). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeField(label: String, value: LocalTime, onChange: (LocalTime) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    PickerBox(label, Fmt.time(value), true, modifier) { open = true }
    if (open) {
        val state = rememberTimePickerState(value.hour, value.minute, is24Hour = true)
        Alert(
            onDismissRequest = { open = false },
            title = { Text(label) },
            confirmButton = { TextButton({ onChange(LocalTime.of(state.hour, state.minute)); open = false }) { Text("OK") } },
            dismissButton = { TextButton({ open = false }) { Text("Annuler") } },
            text = { TimePicker(state, Modifier.fillMaxWidth(), layoutType = TimePickerLayoutType.Vertical) },
        )
    }
}

/** Pastille grise à toucher ; [label] : lu par TalkBack, le nom est écrit à gauche de la ligne. */
@Composable
private fun PickerBox(label: String, text: String, set: Boolean, modifier: Modifier, onClear: (() -> Unit)? = null, onClick: () -> Unit) {
    val c = Palette.colors
    Row(modifier.clip(RoundedCornerShape(50)).background(c.field).clickable(role = Role.Button, onClickLabel = "Modifier", onClick = onClick).semantics { contentDescription = "$label : $text" }
        .heightIn(min = 40.dp).padding(start = 14.dp, end = if (onClear != null) 2.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f, fill = false)) { OneLine(text, androidx.compose.ui.text.TextStyle(color = if (set) c.accent else c.textSecondary, fontWeight = FontWeight.Medium), max = 16.sp) }
        if (onClear != null) Box(Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClear), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, "Effacer", tint = c.textSecondary, modifier = Modifier.size(18.dp))
        }
    }
}

/** Ligne d'une carte : un nom à gauche, ce qui se règle à droite. */
@Composable
fun FieldRow(label: String, content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f)); content()
    }

/** Couleurs à choisir ; la première peut être celle du calendrier ([first]). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPicker(colors: List<Int>, selected: Int?, first: Int? = null, onPick: (Int?) -> Unit) = FlowRow(Modifier.selectableGroup()) {
    if (first != null) ColorSwatch(first, selected == null, "Couleur du calendrier") { onPick(null) }
    colors.forEach { col -> ColorSwatch(col, selected == col, CalColors.names.getOrElse(CalColors.all.indexOf(col)) { "Couleur" }) { onPick(col) } }
}

@Composable
private fun ColorSwatch(color: Int, selected: Boolean, label: String, onClick: () -> Unit) {
    val col = Color(color)
    Box(Modifier.size(48.dp).clip(CircleShape).selectable(selected, role = Role.RadioButton, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        if (selected) Box(Modifier.size(42.dp).border(2.5.dp, col, CircleShape))
        Box(Modifier.size(32.dp).background(col, CircleShape), contentAlignment = Alignment.Center) { if (selected) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
    }
}

/** « Êtes-vous sûr ? » */
@Composable
fun Confirm(title: String, text: String, confirm: String, danger: Boolean = true, onResult: (Boolean) -> Unit) = Alert(
    onDismissRequest = { onResult(false) }, danger = danger,
    title = { Text(title) }, text = if (text.isBlank()) null else ({ Text(text) }),
    confirmButton = { TextButton({ onResult(true) }) { OneLine(confirm) } },
    dismissButton = { TextButton({ onResult(false) }) { OneLine("Annuler") } },
)

@Composable
fun EmptyHint(title: String, text: String, icon: ImageVector? = null) {
    val c = Palette.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (icon != null) { Icon(icon, null, tint = c.textSecondary, modifier = Modifier.size(40.dp)); Spacer(Modifier.height(10.dp)) }
        Text(title, style = MaterialTheme.typography.titleMedium, color = c.text, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** Pastille de couleur d'un calendrier. */
@Composable
fun ColorDot(color: Color, size: Int = 10) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(color))
}

/**
 * Libellé court qui rapetisse au lieu de couper un mot (« Sympto-me ») : sur une ligne s'il n'a qu'un mot,
 * sur deux au plus sinon. Gros texte, écran étroit, pliant fermé.
 */
@Composable
fun FitLabel(text: String, style: androidx.compose.ui.text.TextStyle, color: androidx.compose.ui.graphics.Color,
             textAlign: androidx.compose.ui.text.style.TextAlign? = null, modifier: Modifier = Modifier) {
    val oneWord = !text.trim().contains(' ')
    androidx.compose.foundation.text.BasicText(text, modifier, maxLines = if (oneWord) 1 else 2, softWrap = !oneWord,
        style = style.copy(color = color, textAlign = textAlign ?: style.textAlign),
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = androidx.compose.ui.unit.TextUnit(8f, androidx.compose.ui.unit.TextUnitType.Sp),
            maxFontSize = style.fontSize, stepSize = androidx.compose.ui.unit.TextUnit(0.5f, androidx.compose.ui.unit.TextUnitType.Sp)))
}

/** Les rappels ne peuvent pas arriver (notifications refusées ou rappels coupés) : on le dit là où on les règle. */
@androidx.compose.runtime.Composable
fun RemindersBlockedNote() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val app = LocalApp.current
    val c = Palette.colors
    var tick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    // Revenu des réglages du téléphone : on regarde à nouveau
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val blocked = androidx.compose.runtime.remember(tick) { !androidx.core.app.NotificationManagerCompat.from(ctx).areNotificationsEnabled() }
    val off = !app.prefs.remindersOn
    if (!blocked && !off) return
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.warn.copy(alpha = 0.14f)).padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Warning, null, tint = c.warn, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (off) "Les rappels sont coupés dans Réglages : vous ne serez pas prévenu."
            else "Les notifications de Calendrimoi sont bloquées : ce rappel n'arrivera pas.",
            style = MaterialTheme.typography.bodySmall, color = c.text, modifier = Modifier.weight(1f))
        if (!off) TextButton({
            val i = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)
            runCatching { ctx.startActivity(i) }
        }) { Text("Autoriser") }
    }
}
