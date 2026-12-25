package app.calendrimoi.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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

/** En-tête commun des onglets : petite ligne, grand titre, puis boutons ronds (aujourd'hui, recherche, réglages). */
@Composable
fun TabHeader(title: String, sub: String? = null, onTitle: (() -> Unit)? = null, showToday: Boolean = false, onToday: () -> Unit = {}, extra: @Composable () -> Unit = {}) {
    val c = Palette.colors
    val nav = LocalNav.current
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, end = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f).padding(end = 4.dp).clip(RoundedCornerShape(14.dp)).then(if (onTitle != null) Modifier.clickable(onClickLabel = "Voir l'année", role = Role.Button, onClick = onTitle) else Modifier).padding(horizontal = 8.dp, vertical = 2.dp)) {
            if (sub != null) OneLine(sub.uppercase(Fmt.fr), TextStyle(fontWeight = FontWeight.SemiBold, color = c.textSecondary), max = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f, fill = false).height(with(LocalDensity.current) { 42.sp.toDp() }).semantics { heading() }, contentAlignment = Alignment.CenterStart) {
                    OneLine(title, TextStyle(fontWeight = FontWeight.Bold, letterSpacing = (-0.025).em, color = c.text), max = 34.sp)
                }
                if (onTitle != null) Icon(Icons.Rounded.KeyboardArrowDown, null, tint = c.textSecondary, modifier = Modifier.padding(start = 2.dp, top = 4.dp).size(22.dp))
            }
        }
        extra()
        CompositionLocalProvider(LocalInBar provides true) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showToday) IconButton(onToday) { Icon(Icons.Rounded.Today, "Aujourd'hui", tint = c.accent) }
                IconButton({ nav.push(Route.Search) }) { Icon(Icons.Rounded.Search, "Rechercher", tint = c.text) }
                IconButton({ nav.push(Route.Settings) }) { Icon(Icons.Rounded.Settings, "Réglages", tint = c.text) }
            }
        }
    }
}

/** Une ligne d'évènement dans une liste (jour, agenda, recherche) ; les lignes d'un même jour forment une carte. */
@Composable
fun OccRow(o: Occ, day: LocalDate? = null, showDate: Boolean = false, first: Boolean = true, last: Boolean = true) {
    val c = Palette.colors
    val nav = LocalNav.current
    val now = LocalNow.current
    val past = o.end <= now
    // Colonne des heures : plus large avec un gros texte, pour ne pas toucher le trait de couleur
    val hours = 62.dp + 40.dp * (LocalDensity.current.fontScale - 1f).coerceIn(0f, 1f)
    GroupRow(first, last, inset = hours + 32.dp, onClick = when {
        o.cal.id != -1L -> ({ nav.push(Route.EventView(o.event.id, o.start)) })
        // Jour férié trouvé par la recherche : montre ce jour (rien à ouvrir de plus)
        showDate -> ({ nav.show(o.start.toLocalDate()) })
        else -> null
    }) {
        Column(Modifier.width(hours).padding(end = 6.dp)) {
            when {
                o.allDay -> FitLabel("Journée", MaterialTheme.typography.labelMedium, c.textSecondary)
                day != null && o.multiDay && o.start.toLocalDate() != day -> FitLabel(if (o.lastDay == day) "→ ${Fmt.time(o.end)}" else "Journée", MaterialTheme.typography.labelMedium, c.textSecondary)
                else -> {
                    FitLabel(Fmt.time(o.start), MaterialTheme.typography.labelLarge, if (past) c.textSecondary else c.text)
                    if (o.end > o.start) FitLabel(Fmt.time(o.end), MaterialTheme.typography.labelMedium, c.textSecondary)
                }
            }
        }
        Box(Modifier.width(4.dp).height(36.dp).clip(CircleShape).background(Color(o.color).copy(alpha = if (past) 0.45f else 1f)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(o.title, color = if (past) c.textSecondary else c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                // Trouvé par la recherche : l'année aussi si ce n'est pas celle-ci (« Jour de l'an » revient chaque année)
                if (showDate) o.start.toLocalDate().let { d -> Fmt.dayShort(d) + if (d.year != now.year) " ${d.year}" else "" } else null,
                o.event.location.takeIf { it.isNotBlank() },
                o.cal.name.takeIf { o.cal.id == -1L },
            ).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (o.event.recurring) Icon(Icons.Rounded.Repeat, "Répété", tint = c.textSecondary, modifier = Modifier.padding(start = 8.dp).size(16.dp))
    }
}

/** Ligne vide d'une liste. */
@Composable
private fun NothingRow(text: String) = GroupRow(true, true) { Text(text, color = Palette.colors.textSecondary) }

/** Flèche nue (jour, semaine ou année d'avant et d'après). */
@Composable
internal fun Arrow(next: Boolean, label: String, width: Dp = 44.dp, onClick: () -> Unit) =
    Box(Modifier.size(width, 48.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(if (next) Icons.AutoMirrored.Rounded.KeyboardArrowRight else Icons.AutoMirrored.Rounded.KeyboardArrowLeft, label, tint = Palette.colors.textSecondary)
    }

// =================== Mois ===================

@Composable
fun MonthScreen() {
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

    val name = Fmt.month(month.atDay(1)).replaceFirstChar { it.uppercase() }
    // La carte suit le nombre de semaines du mois affiché
    val gridHeight by animateDpAsState(cellHeight() * weeksShown(month), tween(220), label = "hauteur du mois")
    val state = rememberLazyListState()
    val density = LocalDensity.current
    val bar = with(density) { 44.dp.toPx() }
    // Grille et nom du jour sortis de l'écran : la petite barre dit de quel jour est la liste
    val pastHeader by remember(state) { derivedStateOf { (state.layoutInfo.visibleItemsInfo.firstOrNull { it.offset + it.size > bar }?.index ?: 0) > 2 } }
    // Jour touché dans la grille : sa liste ne doit pas rester cachée sous la barre (petit écran, gros texte)
    var reveal by remember { mutableStateOf<LocalDate?>(null) }
    val cell = cellHeight()
    LaunchedEffect(reveal, dayList) {
        val d = reveal ?: return@LaunchedEffect
        if (dayList == null) return@LaunchedEffect
        withFrameNanos { }
        val info = state.layoutInfo
        val grid = info.visibleItemsInfo.firstOrNull { it.index == 1 }
        if (grid != null) with(density) {
            val head = info.visibleItemsInfo.firstOrNull { it.index == 2 }
            val end = if (head != null) head.offset + head.size else grid.offset + grid.size + 76.dp.roundToPx()
            val hidden = end + 60.dp.toPx() - (info.viewportEndOffset - info.afterContentPadding)
            // La semaine du jour choisi reste visible
            val monday = d.withDayOfMonth(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val room = grid.offset + 28.dp.toPx() + cell.toPx() * (ChronoUnit.DAYS.between(monday, d) / 7) - bar
            val by = minOf(hidden, room)
            if (by > 0) state.animateScrollBy(by)
        }
        reveal = null
    }
    TitledList(if (pastHeader) Fmt.dayTitle(nav.day, today) else Fmt.monthYear(month.atDay(1)), state = state) {
        item { TabHeader(name, sub = month.year.toString(), onTitle = { nav.showYear = true }, showToday = nav.day != today, onToday = { nav.day = today }) }
        item {
            Column(Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(22.dp)).background(c.card).padding(horizontal = 4.dp, vertical = 10.dp)) {
                WeekdayLabels(app.prefs.showWeekNumbers)
                HorizontalPager(pager, Modifier.fillMaxWidth().height(gridHeight), beyondViewportPageCount = 1, verticalAlignment = Alignment.Top) { page ->
                    MonthGrid(base.plusMonths((page - MID).toLong()), nav.day, today, app.prefs.showWeekNumbers) { d ->
                        if (d == nav.day) { nav.tab = Tab.DAY } else { nav.day = d; reveal = d }
                    }
                }
            }
        }
        // Liste du jour choisi
        item {
            Row(Modifier.padding(start = 20.dp, end = 16.dp, top = 18.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                val near = Fmt.dayTitle(nav.day, today).takeIf { it == "Aujourd'hui" || it == "Demain" || it == "Hier" }
                Column(Modifier.weight(1f)) {
                    Text(near ?: Fmt.dayLong(nav.day, today), style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.semantics { heading() })
                    if (near != null) Text(Fmt.dayLong(nav.day, today), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
                Spacer(Modifier.width(8.dp))
                TextButton({ nav.quickAdd = QuickAddRequest(day = nav.day) }) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Ajouter")
                }
            }
        }
        val list = dayList.orEmpty()
        if (list.isEmpty()) item { NothingRow("Rien de prévu.") }
        itemsIndexed(list, key = { _, o -> o.key }) { i, o -> OccRow(o, nav.day, first = i == 0, last = i == list.lastIndex) }
    }
}

/** Hauteur d'une case du mois, plus grande avec un gros texte (le « +2 » reste visible). */
@Composable
private fun cellHeight(): Dp = 68.dp + 44.dp * (LocalDensity.current.fontScale - 1f).coerceAtLeast(0f)

/** Lignes affichées pour un mois (5 ou 6 semaines). */
private fun weeksShown(ym: YearMonth): Int =
    if (ym.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusDays(35).month == ym.month) 6 else 5

@Composable
private fun WeekdayLabels(weekNumbers: Boolean) {
    val c = Palette.colors
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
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
    val weeks = weeksShown(ym)
    val data by load(ym) { repo.byDay(first, first.plusDays(weeks * 7L - 1)) }
    Column(Modifier.fillMaxWidth()) {
        for (w in 0 until weeks) {
            Row(Modifier.fillMaxWidth()) {
                if (weekNumbers) Text(first.plusWeeks(w.toLong()).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR).toString(), Modifier.width(22.dp).padding(top = 6.dp),
                    style = MaterialTheme.typography.labelSmall, color = c.textSecondary.copy(alpha = 0.7f), textAlign = TextAlign.Center)
                for (i in 0 until 7) {
                    val d = first.plusDays(w * 7L + i)
                    DayCell(d, today, d.month == ym.month, d == selected, data?.get(d).orEmpty(), Modifier.weight(1f)) { onDay(d) }
                }
            }
        }
    }
}

@Composable
private fun DayCell(d: LocalDate, today: LocalDate, inMonth: Boolean, isSelected: Boolean, list: List<Occ>, modifier: Modifier, onClick: () -> Unit) {
    val c = Palette.colors
    val isToday = d == today
    val weekend = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY
    Column(
        modifier.height(cellHeight()).padding(1.dp).clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) c.accent.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClickLabel = if (isSelected) "Ouvrir la journée" else "Choisir ce jour", role = Role.Button, onClick = onClick)
            .semantics {
                selected = isSelected
                contentDescription = Fmt.dayLong(d, today) + (if (isToday) ", aujourd'hui" else "") + when (list.size) { 0 -> ""; 1 -> ", 1 évènement"; else -> ", ${list.size} évènements" }
            }.padding(top = 3.dp, start = 2.dp, end = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(25.dp).clip(CircleShape).background(if (isToday) c.accent else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Text(d.dayOfMonth.toString(), fontSize = 14.sp, lineHeight = 18.sp, fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Medium,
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

@Composable
fun AgendaScreen() {
    val nav = LocalNav.current
    val c = Palette.colors
    val today = LocalNow.current.toLocalDate()
    var past by remember { mutableStateOf(false) }
    val from = if (past) today.minusDays(60) else today
    val days by load(past) { repo.byDay(from, today.plusDays(365)) }
    val state = rememberLazyListState()
    val bar = with(LocalDensity.current) { 44.dp.toPx() }
    // La petite barre du haut dit de quel jour sont les lignes affichées
    val shown by remember(state) {
        derivedStateOf {
            val k = state.layoutInfo.visibleItemsInfo.firstOrNull { it.offset + it.size > bar }?.key as? String
            k?.takeIf { it.startsWith("d") || it.startsWith("e") }?.drop(1)?.substringBefore('/')?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        }
    }

    val data = days
    val nonEmpty = remember(data, today) { data.orEmpty().filter { (d, l) -> l.isNotEmpty() || d == today } }
    val nothing = data != null && nonEmpty.values.all { it.isEmpty() }
    TitledList(shown?.let { Fmt.dayTitle(it, today) } ?: "Agenda", state = state) {
        item { TabHeader("Agenda", sub = "Les 12 prochains mois") }
        if (data == null) return@TitledList
        if (nothing) {
            item { EmptyHint("Rien de prévu", "Touchez + pour ajouter un rendez-vous, ou importez votre agenda Google, Proton ou Apple dans l'onglet Calendriers.", Icons.Rounded.EventAvailable) }
            return@TitledList
        }
        item { TextButton({ past = !past }, Modifier.padding(start = 16.dp, top = 4.dp)) { Text(if (past) "Masquer les jours passés" else "Voir les 2 derniers mois") } }
        var lastMonth: YearMonth? = null
        for ((d, list) in nonEmpty) {
            val ym = YearMonth.from(d)
            if (ym != lastMonth) {
                val label = Fmt.monthYear(d)
                item(key = "m$ym") { SectionLabel(label) }
                lastMonth = ym
            }
            item(key = "d$d") {
                Row(Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { nav.show(d) }.padding(start = 6.dp, end = 14.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(if (d == today) c.accent else c.card), contentAlignment = Alignment.Center) {
                        Text(d.dayOfMonth.toString(), fontWeight = FontWeight.Bold, color = if (d == today) c.onAccent else c.text, fontSize = 15.sp, lineHeight = 19.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(Fmt.dayTitle(d, today), style = MaterialTheme.typography.labelLarge, color = if (d == today) c.accent else c.textSecondary)
                }
            }
            if (list.isEmpty()) item(key = "e$d") { NothingRow("Rien de prévu aujourd'hui.") }
            itemsIndexed(list, key = { _, o -> "d$d/${o.key}" }) { i, o -> OccRow(o, d, first = i == 0, last = i == list.lastIndex) }
        }
    }
    // Jours passés demandés : on reste sur aujourd'hui, le passé est au-dessus
    var placed by remember { mutableStateOf(false) }
    LaunchedEffect(past, data) {
        if (!past) { placed = false; return@LaunchedEffect }
        // Les données d'avant restent affichées le temps de charger les nouvelles : on attend celles qui remontent au passé
        if (placed || data == null || data.keys.none { it < today }) return@LaunchedEffect
        placed = true
        var i = 2; var m: YearMonth? = null
        for ((d, list) in nonEmpty) {
            if (YearMonth.from(d) != m) { m = YearMonth.from(d); i++ }
            if (d >= today) break
            i += 1 + list.size
        }
        state.scrollToItem(i, -bar.toInt())
    }
}

// =================== Jour ===================

internal val HOUR: Dp = 60.dp

/** Feuille blanche des heures : arrondie en haut, elle va jusqu'en bas de l'écran. */
internal val SheetTop = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)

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
            showToday = nav.day != today, onToday = { nav.day = today })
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
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Arrow(false, "Jour précédent", 32.dp) { onDay(day.minusDays(1)) }
        for (i in 0 until 7) {
            val d = monday.plusDays(i.toLong())
            val sel = d == day
            val n = data?.get(d)?.size ?: 0
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).selectable(sel, role = Role.Tab) { onDay(d) }.semantics { contentDescription = Fmt.dayLong(d, today) }.padding(vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(listOf("L", "M", "M", "J", "V", "S", "D")[i], style = MaterialTheme.typography.labelSmall, color = if (sel) c.text else c.textSecondary)
                Box(Modifier.padding(vertical = 3.dp).size(34.dp).clip(CircleShape).background(if (sel) c.accent else Color.Transparent), contentAlignment = Alignment.Center) {
                    Text(d.dayOfMonth.toString(), fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = when { sel -> c.onAccent; d == today -> c.accent; else -> c.text })
                }
                Box(Modifier.size(5.dp).clip(CircleShape).background(if (n > 0) c.accent else Color.Transparent))
            }
        }
        Arrow(true, "Jour suivant", 32.dp) { onDay(day.plusDays(1)) }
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
    Column(Modifier.fillMaxSize().clip(SheetTop).background(c.card)) {
        if (allDay.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            allDay.forEach { o ->
                Text(o.title, Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(o.color))
                    .clickable(enabled = o.cal.id != -1L) { nav.push(Route.EventView(o.event.id, o.start)) }.padding(horizontal = 12.dp, vertical = 7.dp),
                    color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
            BoxWithConstraints(Modifier.padding(top = 10.dp).fillMaxWidth().height(HOUR * 24 + padding.calculateBottomPadding() + 80.dp)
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
                        Box(Modifier.fillMaxWidth().height(.5.dp).background(c.separator))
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
                            .clip(RoundedCornerShape(10.dp)).background(col.copy(alpha = 0.2f))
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
