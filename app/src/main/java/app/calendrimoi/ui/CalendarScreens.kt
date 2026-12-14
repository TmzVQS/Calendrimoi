package app.calendrimoi.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.calendrimoi.data.Fmt
import app.calendrimoi.data.Occ
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters

internal const val PAGES = 2400
internal const val MID = 1200

/** En-tête commun des onglets : titre, aujourd'hui, recherche, réglages. */
@Composable
fun TabHeader(title: String, sub: String? = null, onTitle: (() -> Unit)? = null, showToday: Boolean = false, onToday: () -> Unit = {}, extra: @Composable () -> Unit = {}) {
    val c = Palette.colors
    val nav = LocalNav.current
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).then(if (onTitle != null) Modifier.clickable(onClick = onTitle) else Modifier)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = c.text, maxLines = 1)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        extra()
        if (showToday) IconButton(onToday) { Icon(Icons.Default.Today, "Aujourd'hui", tint = c.accent) }
        IconButton({ nav.push(Route.Search) }) { Icon(Icons.Default.Search, "Rechercher", tint = c.text) }
        IconButton({ nav.push(Route.Settings) }) { Icon(Icons.Default.Settings, "Réglages", tint = c.text) }
    }
}

/** Une ligne d'évènement dans une liste (jour, agenda, recherche). */
@Composable
fun OccRow(o: Occ, day: LocalDate? = null, showDate: Boolean = false) {
    val c = Palette.colors
    val nav = LocalNav.current
    val now = LocalNow.current
    val past = o.end <= now
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.card)
            .clickable(enabled = o.cal.id != -1L) { nav.push(Route.EventView(o.event.id, o.start)) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(56.dp)) {
            when {
                o.allDay -> FitLabel("Journée", MaterialTheme.typography.labelMedium, c.textSecondary)
                day != null && o.multiDay && o.start.toLocalDate() != day -> FitLabel(if (o.lastDay == day) "→ ${Fmt.time(o.end)}" else "Journée", MaterialTheme.typography.labelMedium, c.textSecondary)
                else -> {
                    Text(Fmt.time(o.start), style = MaterialTheme.typography.labelLarge, color = if (past) c.textSecondary else c.text)
                    if (o.end > o.start) Text(Fmt.time(o.end), style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                }
            }
        }
        Box(Modifier.width(4.dp).height(38.dp).clip(RoundedCornerShape(2.dp)).background(Color(o.color).copy(alpha = if (past) 0.45f else 1f)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(o.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = if (past) c.textSecondary else c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                if (showDate) Fmt.dayShort(o.start.toLocalDate()) else null,
                o.event.location.takeIf { it.isNotBlank() },
                o.cal.name.takeIf { o.cal.id == -1L },
            ).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (o.event.recurring) Icon(Icons.Default.Repeat, "Répété", tint = c.textSecondary, modifier = Modifier.size(16.dp))
    }
}

// =================== Mois ===================

@Composable
fun MonthScreen(padding: PaddingValues) {
    val nav = LocalNav.current
    val app = LocalApp.current
    val c = Palette.colors
    val today = LocalNow.current.toLocalDate()
    val base = YearMonth.from(today)
    val pager = rememberPagerState(initialPage = MID + ChronoUnit.MONTHS.between(base, YearMonth.from(nav.day)).toInt()) { PAGES }
    val month = base.plusMonths((pager.currentPage - MID).toLong())

    // Changer de mois : le jour choisi suit (aujourd'hui si c'est ce mois-ci, sinon le 1er)
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.collect { p ->
            val ym = base.plusMonths((p - MID).toLong())
            if (YearMonth.from(nav.day) != ym) nav.day = if (ym == base) today else ym.atDay(1)
        }
    }
    // Le jour choisi ailleurs (widget, saisie) : on va au bon mois
    LaunchedEffect(nav.day) {
        val target = MID + ChronoUnit.MONTHS.between(base, YearMonth.from(nav.day)).toInt()
        if (target != pager.currentPage) pager.scrollToPage(target)
    }

    val dayList by load(nav.day) { repo.occurrences(nav.day, nav.day) }

    Column(Modifier.fillMaxSize()) {
        TabHeader(
            Fmt.monthYear(month.atDay(1)).let { if (month.year == today.year) Fmt.month(month.atDay(1)).replaceFirstChar { c -> c.uppercase() } else it },
            sub = if (month.year != today.year) null else month.year.toString(),
            onTitle = { nav.showYear = true },
            showToday = nav.day != today, onToday = { nav.day = today },
        )
        WeekdayLabels(app.prefs.showWeekNumbers)
        HorizontalPager(pager, Modifier.fillMaxWidth(), beyondViewportPageCount = 1) { page ->
            MonthGrid(base.plusMonths((page - MID).toLong()), nav.day, today, app.prefs.showWeekNumbers) { d ->
                if (d == nav.day) { nav.tab = Tab.DAY } else nav.day = d
            }
        }
        // Liste du jour choisi
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = padding.calculateBottomPadding() + 88.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Fmt.dayTitle(nav.day, today).let { if (it == "Aujourd'hui" || it == "Demain" || it == "Hier") "$it · ${Fmt.dayLong(nav.day, today).lowercase()}" else it },
                        style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f))
                    TextButton({ nav.quickAdd = QuickAddRequest(day = nav.day) }) {
                        Icon(Icons.Default.Add, null, tint = c.accent, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Ajouter", color = c.accent)
                    }
                }
            }
            val list = dayList.orEmpty()
            if (list.isEmpty()) item {
                Text("Rien de prévu.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(vertical = 8.dp))
            }
            items(list, key = { it.key }) { OccRow(it, nav.day) }
        }
    }
}

@Composable
private fun WeekdayLabels(weekNumbers: Boolean) {
    val c = Palette.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        if (weekNumbers) Spacer(Modifier.width(22.dp))
        listOf("lun", "mar", "mer", "jeu", "ven", "sam", "dim").forEach {
            Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
        }
    }
}

@Composable
private fun MonthGrid(ym: YearMonth, selected: LocalDate, today: LocalDate, weekNumbers: Boolean, onDay: (LocalDate) -> Unit) {
    val c = Palette.colors
    val first = ym.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weeks = if (first.plusDays(35).month == ym.month) 6 else 5
    val data by load(ym) { repo.byDay(first, first.plusDays(weeks * 7L - 1)) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        for (w in 0 until weeks) {
            Row(Modifier.fillMaxWidth()) {
                if (weekNumbers) Text(first.plusWeeks(w.toLong()).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR).toString(), Modifier.width(22.dp).padding(top = 6.dp),
                    style = MaterialTheme.typography.labelSmall, color = c.textSecondary.copy(alpha = 0.7f), textAlign = TextAlign.Center)
                for (i in 0 until 7) {
                    val d = first.plusDays(w * 7L + i)
                    DayCell(d, d.month == ym.month, d == today, d == selected, data?.get(d).orEmpty(), Modifier.weight(1f)) { onDay(d) }
                }
            }
        }
    }
}

@Composable
private fun DayCell(d: LocalDate, inMonth: Boolean, isToday: Boolean, isSelected: Boolean, list: List<Occ>, modifier: Modifier, onClick: () -> Unit) {
    val c = Palette.colors
    val weekend = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY
    Column(
        modifier.height(64.dp).padding(1.dp).clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) c.accent.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick).padding(top = 3.dp, start = 2.dp, end = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(if (isToday) c.accent else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Text(d.dayOfMonth.toString(), fontSize = 12.5.sp, fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
                color = when { isToday -> c.onAccent; !inMonth -> c.textSecondary.copy(alpha = 0.45f); weekend -> c.textSecondary; else -> c.text })
        }
        Spacer(Modifier.height(2.dp))
        val shown = list.take(2)
        shown.forEach { o ->
            val col = Color(o.color)
            Box(
                Modifier.fillMaxWidth().padding(bottom = 2.dp).clip(RoundedCornerShape(4.dp))
                    .background(if (o.allDay || o.multiDay) col.copy(alpha = if (inMonth) 0.9f else 0.35f) else col.copy(alpha = if (inMonth) 0.18f else 0.08f))
                    .padding(horizontal = 3.dp),
            ) {
                Text(o.title, fontSize = 9.sp, lineHeight = 11.sp, maxLines = 1, overflow = TextOverflow.Clip,
                    color = if (o.allDay || o.multiDay) Color.White else if (inMonth) c.text else c.textSecondary)
            }
        }
        if (list.size > 2) Text("+${list.size - 2}", fontSize = 9.sp, lineHeight = 10.sp, color = c.textSecondary)
    }
}

// =================== Agenda ===================

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AgendaScreen(padding: PaddingValues) {
    val nav = LocalNav.current
    val c = Palette.colors
    val today = LocalNow.current.toLocalDate()
    var past by remember { mutableStateOf(false) }
    val from = if (past) today.minusDays(60) else today
    val days by load(past) { repo.byDay(from, today.plusDays(365)) }
    val state = rememberLazyListState()

    Column(Modifier.fillMaxSize()) {
        TabHeader("Agenda", sub = "Les 12 prochains mois")
        val data = days ?: return@Column
        val nonEmpty = data.filter { (d, l) -> l.isNotEmpty() || d == today }
        if (nonEmpty.values.all { it.isEmpty() }) {
            EmptyHint("Rien de prévu", "Touchez + pour ajouter un rendez-vous, ou importez votre agenda Google, Proton ou Apple dans l'onglet Calendriers.", Icons.Default.EventAvailable)
            return@Column
        }
        LazyColumn(state = state, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = padding.calculateBottomPadding() + 88.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { TextButton({ past = !past }) { Text(if (past) "Masquer les jours passés" else "Voir les 2 derniers mois", color = c.accent) } }
            var lastMonth: YearMonth? = null
            for ((d, list) in nonEmpty) {
                val ym = YearMonth.from(d)
                if (ym != lastMonth) {
                    val label = Fmt.monthYear(d)
                    item(key = "m$ym") { Text(label, style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.padding(top = 10.dp)) }
                    lastMonth = ym
                }
                stickyHeader(key = "d$d") {
                    Row(Modifier.fillMaxWidth().background(c.background).clickable { nav.show(d) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(34.dp).clip(CircleShape).background(if (d == today) c.accent else c.field), contentAlignment = Alignment.Center) {
                            Text(d.dayOfMonth.toString(), fontWeight = FontWeight.Bold, color = if (d == today) c.onAccent else c.text, fontSize = 14.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(Fmt.dayTitle(d, today), style = MaterialTheme.typography.labelLarge,
                            color = if (d == today) c.accent else c.textSecondary)
                    }
                }
                if (list.isEmpty()) item(key = "e$d") { Text("Rien de prévu aujourd'hui.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(start = 44.dp)) }
                items(list, key = { "$d/${it.key}" }) { OccRow(it, d) }
            }
        }
        LaunchedEffect(past) { if (past) { val i = nonEmpty.keys.indexOfFirst { it >= today }; if (i > 0) state.scrollToItem(i) } }
    }
}

// =================== Jour ===================

internal val HOUR: Dp = 60.dp

@Composable
fun DayScreen(padding: PaddingValues) {
    val nav = LocalNav.current
    val c = Palette.colors
    val today = LocalNow.current.toLocalDate()
    val pager = rememberPagerState(initialPage = MID + ChronoUnit.DAYS.between(today, nav.day).toInt()) { PAGES }
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.collect { nav.day = today.plusDays((it - MID).toLong()) } }
    LaunchedEffect(nav.day) {
        val target = MID + ChronoUnit.DAYS.between(today, nav.day).toInt()
        if (target != pager.currentPage) pager.scrollToPage(target)
    }
    Column(Modifier.fillMaxSize()) {
        TabHeader(Fmt.dayTitle(nav.day, today), sub = if (nav.day == today || nav.day == today.plusDays(1) || nav.day == today.minusDays(1)) Fmt.dayLong(nav.day, today) else null,
            showToday = nav.day != today, onToday = { nav.day = today }) {
            IconButton({ nav.day = nav.day.minusDays(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Jour précédent", tint = c.text) }
            IconButton({ nav.day = nav.day.plusDays(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Jour suivant", tint = c.text) }
        }
        WeekStrip(nav.day, today) { nav.day = it }
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            DayTimeline(today.plusDays((page - MID).toLong()), padding)
        }
    }
}

/** Les 7 jours de la semaine, pour sauter d'un jour à l'autre. */
@Composable
private fun WeekStrip(day: LocalDate, today: LocalDate, onDay: (LocalDate) -> Unit) {
    val c = Palette.colors
    val monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val data by load(monday) { repo.byDay(monday, monday.plusDays(6)) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        for (i in 0 until 7) {
            val d = monday.plusDays(i.toLong())
            val sel = d == day
            Column(
                Modifier.weight(1f).padding(2.dp).clip(RoundedCornerShape(12.dp)).background(if (sel) c.accent else Color.Transparent).clickable { onDay(d) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(listOf("L", "M", "M", "J", "V", "S", "D")[i], style = MaterialTheme.typography.labelSmall, color = if (sel) c.onAccent else c.textSecondary)
                Text(d.dayOfMonth.toString(), fontWeight = FontWeight.Bold, color = when { sel -> c.onAccent; d == today -> c.accent; else -> c.text })
                val n = data?.get(d)?.size ?: 0
                Box(Modifier.size(5.dp).clip(CircleShape).background(if (n > 0) (if (sel) c.onAccent else c.accent) else Color.Transparent))
            }
        }
    }
}

@Composable
private fun DayTimeline(day: LocalDate, padding: PaddingValues) {
    val c = Palette.colors
    val nav = LocalNav.current
    val list by load(day) { repo.occurrences(day, day) }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val hourPx = with(density) { HOUR.toPx() }
    LaunchedEffect(day, list != null) {
        if (list == null) return@LaunchedEffect
        val now = LocalTime.now()
        val first = list?.firstOrNull { !it.allDay && it.start.toLocalDate() == day }?.start?.toLocalTime()
        val h = if (day == LocalDate.now()) (now.hour - 1).coerceAtLeast(0) else (first?.hour?.minus(1) ?: 7).coerceIn(0, 20)
        delay(30)
        scroll.scrollTo((h * hourPx).toInt())
    }
    val all = list.orEmpty()
    val allDay = all.filter { it.allDay || (it.multiDay && it.start.toLocalDate() != day && it.lastDay != day) }
    val timed = all - allDay.toSet()
    Column(Modifier.fillMaxSize()) {
        if (allDay.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            allDay.forEach { o ->
                Text(o.title, Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(o.color))
                    .clickable(enabled = o.cal.id != -1L) { nav.push(Route.EventView(o.event.id, o.start)) }.padding(horizontal = 10.dp, vertical = 5.dp),
                    color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(HOUR * 24 + padding.calculateBottomPadding() + 80.dp)
                .pointerInput(day) {
                    detectTapGestures { pos ->
                        val minutes = (pos.y / hourPx * 60).toInt().coerceIn(0, 23 * 60 + 30)
                        nav.quickAdd = QuickAddRequest(day = day, time = LocalTime.of(minutes / 60, if (minutes % 60 < 30) 0 else 30))
                    }
                }) {
                val gutter = 52.dp
                // Lignes des heures
                for (h in 0..23) {
                    Row(Modifier.offset(y = HOUR * h).fillMaxWidth().height(HOUR)) {
                        Text(if (h == 0) "" else "${h}h", Modifier.width(gutter).offset(y = (-7).dp).padding(end = 8.dp), textAlign = TextAlign.End,
                            style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.separator))
                    }
                }
                // Évènements, en colonnes quand ils se chevauchent
                val laid = layout(timed, day)
                val width = maxWidth - gutter - 8.dp
                for (b in laid) {
                    val top = HOUR * (b.startMin / 60f)
                    val h = (HOUR * ((b.endMin - b.startMin) / 60f)).coerceAtLeast(22.dp)
                    val colW = width / b.cols
                    val col = Color(b.occ.color)
                    Column(
                        Modifier.offset(x = gutter + colW * b.col, y = top).width(colW - 2.dp).height(h - 2.dp)
                            .clip(RoundedCornerShape(8.dp)).background(col.copy(alpha = 0.22f))
                            .clickable { nav.push(Route.EventView(b.occ.event.id, b.occ.start)) },
                    ) {
                        Row(Modifier.fillMaxSize()) {
                            Box(Modifier.width(4.dp).fillMaxSize().background(col))
                            Column(Modifier.padding(horizontal = 6.dp, vertical = 3.dp)) {
                                Text(b.occ.title, style = MaterialTheme.typography.labelLarge, color = c.text, maxLines = if (h > 44.dp) 2 else 1, overflow = TextOverflow.Ellipsis)
                                if (h > 40.dp) Text(Fmt.range(b.occ) + if (b.occ.event.location.isNotBlank()) " · ${b.occ.event.location}" else "",
                                    style = MaterialTheme.typography.labelSmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                // Maintenant
                val clock = LocalNow.current
                if (day == clock.toLocalDate()) {
                    val now = clock.toLocalTime()
                    val y = HOUR * ((now.hour * 60 + now.minute) / 60f)
                    Row(Modifier.offset(x = gutter - 5.dp, y = y - 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(c.bad))
                        Box(Modifier.fillMaxWidth().height(2.dp).background(c.bad))
                    }
                }
            }
        }
    }
}

internal class Block(val occ: Occ, val startMin: Int, val endMin: Int, var col: Int = 0, var cols: Int = 1)

/** Place les évènements du jour en colonnes : ceux qui se chevauchent sont côte à côte. */
internal fun layout(list: List<Occ>, day: LocalDate): List<Block> {
    val blocks = list.map { o ->
        val s = if (o.start.toLocalDate() < day) 0 else o.start.hour * 60 + o.start.minute
        val e = if (o.end.toLocalDate() > day) 24 * 60 else o.end.hour * 60 + o.end.minute
        Block(o, s, maxOf(e, s + 20))
    }.sortedWith(compareBy({ it.startMin }, { -it.endMin }))
    var cluster = ArrayList<Block>()
    var clusterEnd = -1
    fun close() {
        val ends = ArrayList<Int>()
        for (b in cluster) {
            val free = ends.indexOfFirst { it <= b.startMin }
            if (free >= 0) { b.col = free; ends[free] = b.endMin } else { b.col = ends.size; ends += b.endMin }
        }
        cluster.forEach { it.cols = ends.size }
        cluster = ArrayList()
    }
    for (b in blocks) {
        if (b.startMin >= clusterEnd && cluster.isNotEmpty()) close()
        cluster += b
        clusterEnd = maxOf(clusterEnd, b.endMin)
    }
    if (cluster.isNotEmpty()) close()
    return blocks
}
