package app.calendrimoi.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.calendrimoi.data.Fmt
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@Composable
fun MvCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, color: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = Palette.colors
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(color ?: c.card)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
        content = content,
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = 4.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text.uppercase(), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.8.sp),
            color = Palette.colors.textSecondary, modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
fun ScreenTitle(text: String, sub: String? = null, trailing: (@Composable () -> Unit)? = null) {
    val c = Palette.colors
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.headlineSmall, color = c.text)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        }
        trailing?.invoke()
    }
}

/** Ligne cliquable avec une icône, un titre et un sous-titre. */
@Composable
fun RowItem(
    title: String, sub: String? = null, icon: ImageVector? = null, iconTint: Color? = null,
    trailing: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null,
) {
    val c = Palette.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(Modifier.size(36.dp).clip(CircleShape).background((iconTint ?: c.accent).copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = iconTint ?: c.accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!sub.isNullOrBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) trailing()
        else if (onClick != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.textSecondary)
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val c = Palette.colors
    Row(
        modifier.clip(RoundedCornerShape(50))
            .background(if (selected) c.accent else c.field)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = if (selected) c.onAccent else c.text, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) c.onAccent else c.text, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipFlow(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/** Choix multiple dans une liste de suggestions (et ce que l'on a tapé soi-même). */
@Composable
fun MultiChips(options: List<String>, selected: MutableList<String>, allowCustom: Boolean = true, customLabel: String = "Autre…") {
    var adding by remember { mutableStateOf(false) }
    ChipFlow {
        (selected.filter { it !in options } + options).forEach { o ->
            Chip(o, o in selected, { if (o in selected) selected.remove(o) else selected.add(o) })
        }
        if (allowCustom) Chip(customLabel, false, { adding = true }, icon = Icons.Default.Add)
    }
    if (adding) TextPrompt(customLabel.removeSuffix("…"), "") { v -> adding = false; v?.trim()?.takeIf { it.isNotEmpty() }?.let { if (it !in selected) selected.add(it) } }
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
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.accent, unfocusedBorderColor = c.separator, focusedLabelColor = c.accent, cursorColor = c.accent,
        ),
    )
}

@Composable
fun SwitchRow(title: String, sub: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = Palette.colors
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.text)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.onAccent))
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) {
    val c = Palette.colors
    Button(
        onClick, modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled, shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp))
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, color: Color? = null) {
    val c = Palette.colors
    OutlinedButton(
        onClick, modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color ?: c.text),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)) }
        // Une ligne qui rapetisse avec un gros texte, au lieu d'être coupée
        androidx.compose.foundation.text.BasicText(text, maxLines = 1, softWrap = false,
            style = MaterialTheme.typography.labelLarge.copy(color = androidx.compose.material3.LocalContentColor.current),
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize, stepSize = 0.5.sp))
    }
}

/** Gros bouton carré avec icône (actions rapides). */
@Composable
fun ActionTile(text: String, icon: ImageVector, modifier: Modifier = Modifier, tint: Color? = null, onClick: () -> Unit) {
    val c = Palette.colors
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(c.card).clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background((tint ?: c.accent).copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint ?: c.accent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = c.text, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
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
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton({ open = false }) { Text("Annuler") } },
        ) { DatePicker(state) }
    }
}

/** Champ d'heure (ouvre une horloge). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeField(label: String, value: LocalTime, onChange: (LocalTime) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    PickerBox(label, Fmt.time(value), true, modifier) { open = true }
    if (open) {
        val state = rememberTimePickerState(value.hour, value.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton({ onChange(LocalTime.of(state.hour, state.minute)); open = false }) { Text("OK") } },
            dismissButton = { TextButton({ open = false }) { Text("Annuler") } },
            text = { TimePicker(state) },
        )
    }
}

@Composable
private fun PickerBox(label: String, text: String, set: Boolean, modifier: Modifier, onClear: (() -> Unit)? = null, onClick: () -> Unit) {
    val c = Palette.colors
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).border(1.dp, c.separator, RoundedCornerShape(14.dp)).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
            Text(text, style = MaterialTheme.typography.bodyLarge, color = if (set) c.text else c.textSecondary, maxLines = 1)
        }
        if (onClear != null) Icon(Icons.Default.Close, "Effacer", tint = c.textSecondary, modifier = Modifier.size(20.dp).clickable(onClick = onClear))
    }
}

/** Boîte de dialogue « Êtes-vous sûr ? ». */
@Composable
fun Confirm(title: String, text: String, confirm: String, danger: Boolean = true, onResult: (Boolean) -> Unit) {
    val c = Palette.colors
    AlertDialog(
        onDismissRequest = { onResult(false) },
        title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton({ onResult(true) }) { Text(confirm, color = if (danger) c.bad else c.accent, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton({ onResult(false) }) { Text("Annuler") } },
    )
}

/** Petite saisie de texte dans une boîte de dialogue. */
@Composable
fun TextPrompt(title: String, initial: String, number: Boolean = false, hint: String? = null, onResult: (String?) -> Unit) {
    var v by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = { onResult(null) },
        title = { Text(title) },
        text = { Column { if (hint != null) { Text(hint, style = MaterialTheme.typography.bodySmall); Spacer(Modifier.height(8.dp)) }; Field(v, { v = it }, title, number = number) } },
        confirmButton = { TextButton({ onResult(v) }) { Text("OK") } },
        dismissButton = { TextButton({ onResult(null) }) { Text("Annuler") } },
    )
}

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

val ScreenPadding = PaddingValues(horizontal = 16.dp)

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
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.warn.copy(alpha = 0.14f)).padding(start = 10.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Warning, null, tint = c.warn, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (off) "Les rappels sont coupés dans Réglages : vous ne serez pas prévenu."
            else "Les notifications de Calendrimoi sont bloquées : ce rappel n'arrivera pas.",
            style = MaterialTheme.typography.bodySmall, color = c.text, modifier = Modifier.weight(1f))
        if (!off) androidx.compose.material3.TextButton({
            val i = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)
            runCatching { ctx.startActivity(i) }
        }) { Text("Autoriser", color = c.accent) }
    }
}
