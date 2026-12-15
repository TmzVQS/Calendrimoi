package app.calendrimoi.ui

import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.calendrimoi.data.Fmt
import app.calendrimoi.data.Occ
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters

private val SHORT = listOf("lun", "mar", "mer", "jeu", "ven", "sam", "dim")

private fun mondayOf(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** « 14 – 20 déc. », « 28 déc. – 3 janv. 2027 » */
private fun weekRange(monday: LocalDate, today: LocalDate): String {
    val sunday = monday.plusDays(6)
    val names = listOf("janv.", "févr.", "mars", "avr.", "mai", "juin", "juil.", "août", "sept.", "oct.", "nov.", "déc.")
    val m = { d: LocalDate -> names[d.monthValue - 1] }
    val year = if (sunday.year != today.year) " ${sunday.year}" else ""
    return if (monday.month == sunday.month) "${monday.dayOfMonth} – ${sunday.dayOfMonth} ${m(sunday)}$year"
    else "${monday.dayOfMonth} ${m(monday)} – ${sunday.dayOfMonth} ${m(sunday)}$year"
}

/** Semaine : 7 colonnes heure par heure (comme la vue Jour), les journées entières en haut. */
@Composable
fun WeekScreen(padding: PaddingValues) {
    val nav = LocalNav.current
    val c = Palette.colors
    val today = LocalNow.current.toLocalDate()
    val base = mondayOf(today)
    val pager = rememberPagerState(initialPage = MID + ChronoUnit.WEEKS.between(base, mondayOf(nav.day)).toInt()) { PAGES }
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.collect { p ->
            val monday = base.plusWeeks((p - MID).toLong())
            if (mondayOf(nav.day) != monday) nav.day = if (monday == base) today else monday
        }
    }
    LaunchedEffect(nav.day) {
        val target = MID + ChronoUnit.WEEKS.between(base, mondayOf(nav.day)).toInt()
        if (target != pager.currentPage) pager.scrollToPage(target)
    }
    val monday = base.plusWeeks((pager.currentPage - MID).toLong())
    Column(Modifier.fillMaxSize()) {
        TabHeader(weekRange(monday, today), sub = "Semaine ${monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}",
            showToday = mondayOf(nav.day) != base, onToday = { nav.day = today }) {
            IconButton({ nav.day = mondayOf(nav.day).minusWeeks(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Semaine précédente", tint = c.text) }
            IconButton({ nav.day = mondayOf(nav.day).plusWeeks(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Semaine suivante", tint = c.text) }
        }
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            WeekTimeline(base.plusWeeks((page - MID).toLong()), today, padding)
        }
    }
}

@Composable
private fun WeekTimeline(monday: LocalDate, today: LocalDate, padding: PaddingValues) {
    val c = Palette.colors
    val nav = LocalNav.current
    val days = (0L until 7L).map { monday.plusDays(it) }
    val data by load(monday) { repo.byDay(monday, monday.plusDays(6)) }
    val scroll = rememberScrollState()
    val hourPx = with(LocalDensity.current) { HOUR.toPx() }
    LaunchedEffect(monday, data != null) {
        if (data == null) return@LaunchedEffect
        val first = data?.values?.flatten()?.filter { !it.allDay }?.minOfOrNull { it.start.hour }
        val h = if (monday == mondayOf(today)) (LocalTime.now().hour - 1).coerceAtLeast(0) else ((first ?: 8) - 1).coerceIn(0, 20)
        delay(30)
        scroll.scrollTo((h * hourPx).toInt())
    }
    val gutter = 40.dp
    Column(Modifier.fillMaxSize()) {
    // En-tête : jour et numéro (toucher : la journée)
    Row(Modifier.fillMaxWidth().padding(end = 4.dp)) {
        Spacer(Modifier.width(gutter))
        days.forEach { d ->
            val isToday = d == today
            Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { nav.day = d; nav.tab = Tab.DAY }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(SHORT[d.dayOfWeek.value - 1], style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                Box(Modifier.size(28.dp).clip(CircleShape).background(if (isToday) c.accent else Color.Transparent), contentAlignment = Alignment.Center) {
                    Text(d.dayOfMonth.toString(), fontWeight = FontWeight.Bold, color = if (isToday) c.onAccent else c.text)
                }
            }
        }
    }
    // Journées entières et évènements sur plusieurs jours : une bande par jour (3 au plus)
    val allDay = days.map { d -> data?.get(d).orEmpty().filter { it.allDay || (it.multiDay && it.start.toLocalDate() != d && it.lastDay != d) } }
    if (allDay.any { it.isNotEmpty() }) Row(Modifier.fillMaxWidth().padding(end = 4.dp, bottom = 2.dp)) {
        Spacer(Modifier.width(gutter))
        allDay.forEach { list ->
            Column(Modifier.weight(1f).padding(horizontal = 1.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                list.take(3).forEach { o ->
                    Text(o.title, Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(Color(o.color))
                        .clickable(enabled = o.cal.id != -1L) { nav.push(Route.EventView(o.event.id, o.start)) }.padding(horizontal = 3.dp, vertical = 1.dp),
                        color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Clip)
                }
                if (list.size > 3) Text("+${list.size - 3}", fontSize = 10.sp, color = c.textSecondary)
            }
        }
    }
    Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(HOUR * 24 + padding.calculateBottomPadding() + 80.dp)
            .pointerInput(monday) {
                detectTapGestures { pos ->
                    val colW = (size.width - gutter.toPx() - 4.dp.toPx()) / 7f
                    val i = ((pos.x - gutter.toPx()) / colW).toInt()
                    if (i !in 0..6) return@detectTapGestures
                    val minutes = (pos.y / hourPx * 60).toInt().coerceIn(0, 23 * 60 + 30)
                    nav.quickAdd = QuickAddRequest(day = days[i], time = LocalTime.of(minutes / 60, if (minutes % 60 < 30) 0 else 30))
                }
            }) {
            val colW = (maxWidth - gutter - 4.dp) / 7
            for (h in 0..23) {
                Row(Modifier.offset(y = HOUR * h).fillMaxWidth().height(HOUR)) {
                    Text(if (h == 0) "" else "${h}h", Modifier.width(gutter).offset(y = (-7).dp).padding(end = 6.dp), textAlign = TextAlign.End,
                        style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.separator))
                }
            }
            // Séparations des jours
            for (i in 1..6) Box(Modifier.offset(x = gutter + colW * i).width(1.dp).height(HOUR * 24).background(c.separator.copy(alpha = 0.5f)))
            days.forEachIndexed { i, d ->
                val timed = data?.get(d).orEmpty().filter { !(it.allDay || (it.multiDay && it.start.toLocalDate() != d && it.lastDay != d)) }
                for (b in layout(timed, d)) {
                    val top = HOUR * (b.startMin / 60f)
                    val h = (HOUR * ((b.endMin - b.startMin) / 60f)).coerceAtLeast(18.dp)
                    val w = colW / b.cols
                    val col = Color(b.occ.color)
                    Box(
                        Modifier.offset(x = gutter + colW * i + w * b.col + 1.dp, y = top).width(w - 2.dp).height(h - 1.dp)
                            .clip(RoundedCornerShape(5.dp)).background(col.copy(alpha = 0.25f))
                            .clickable { nav.push(Route.EventView(b.occ.event.id, b.occ.start)) }
                            .semantics { contentDescription = "${b.occ.title}, ${Fmt.dayShort(d)} ${Fmt.range(b.occ)}" },
                    ) {
                        Box(Modifier.width(3.dp).fillMaxSize().background(col))
                        Column(Modifier.padding(start = 5.dp, end = 2.dp, top = 1.dp)) {
                            Text(b.occ.title, fontSize = 10.sp, lineHeight = 12.sp, color = c.text, fontWeight = FontWeight.Medium,
                                maxLines = ((h.value - 4) / 12).toInt().coerceAtLeast(1), overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            // Maintenant
            if (today in days) {
                val now = LocalNow.current.toLocalTime()
                val i = days.indexOf(today)
                val y = HOUR * ((now.hour * 60 + now.minute) / 60f)
                Box(Modifier.offset(x = gutter, y = y).width(colW * 7).height(1.dp).background(c.bad.copy(alpha = 0.4f)))
                Row(Modifier.offset(x = gutter + colW * i - 4.dp, y = y - 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(c.bad))
                    Box(Modifier.width(colW).height(2.dp).background(c.bad))
                }
            }
        }
    }
    }
}

/** Année : les 12 mois en petit, les jours chargés marqués ; toucher un mois l'ouvre. */
@Composable
fun YearScreen(padding: PaddingValues) {
    val nav = LocalNav.current
    val c = Palette.colors
    val today = LocalNow.current.toLocalDate()
    val pager = rememberPagerState(initialPage = MID + (nav.day.year - today.year)) { PAGES }
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.collect { p ->
            val y = today.year + (p - MID)
            if (nav.day.year != y) nav.day = if (y == today.year) today else LocalDate.of(y, 1, 1)
        }
    }
    LaunchedEffect(nav.day.year) {
        val target = MID + (nav.day.year - today.year)
        if (target != pager.currentPage) pager.scrollToPage(target)
    }
    val year = today.year + (pager.currentPage - MID)
    Column(Modifier.fillMaxSize()) {
        TabHeader(year.toString(), sub = "Touchez un mois pour l'ouvrir", showToday = year != today.year, onToday = { nav.day = today }) {
            IconButton({ nav.day = LocalDate.of(year - 1, 1, 1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Année précédente", tint = c.text) }
            IconButton({ nav.day = LocalDate.of(year + 1, 1, 1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Année suivante", tint = c.text) }
        }
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            YearGrid(today.year + (page - MID), today, padding) { ym ->
                nav.day = if (ym == YearMonth.from(today)) today else ym.atDay(1)
                nav.showYear = false
            }
        }
    }
}

@Composable
private fun YearGrid(year: Int, today: LocalDate, padding: PaddingValues, onMonth: (YearMonth) -> Unit) {
    val c = Palette.colors
    val first = LocalDate.of(year, 1, 1)
    // Nombre de rendez-vous par jour, et jours fériés (un seul calcul pour l'année)
    val marks by load(year) {
        val all = repo.byDay(first, first.plusYears(1).minusDays(1))
        all.mapValues { (_, l) -> l.count { it.cal.id != -1L } } to all.filterValues { l -> l.any { it.cal.id == -1L } }.keys
    }
    val busy = marks?.first
    val holidays = marks?.second
    val cols = if (LocalConfiguration.current.screenWidthDp >= 600) 4 else 3
    // Numéros 1 à 31 mesurés une seule fois pour les 12 mois (et non à chaque mois affiché)
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val nums = remember(measurer) { (1..31).map { measurer.measure(it.toString(), TextStyle(fontSize = 8.sp, lineHeight = 9.sp)) } }
    LazyVerticalGrid(GridCells.Fixed(cols), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 88.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items((1..12).map { YearMonth.of(year, it) }) { ym ->
            val isCurrent = ym == YearMonth.from(today)
            Column(Modifier.clip(RoundedCornerShape(10.dp)).clickable { onMonth(ym) }.padding(4.dp)
                .semantics { contentDescription = Fmt.monthYear(ym.atDay(1)) }) {
                Text(Fmt.month(ym.atDay(1)).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleSmall,
                    color = if (isCurrent) c.accent else c.text, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                MiniMonth(ym, today, busy, holidays, nums)
            }
        }
    }
}

/**
 * Un mois de la vue Année, dessiné d'un bloc (au lieu d'une quarantaine de cases chacune avec son texte) :
 * 36 mois à l'écran restent légers à afficher et à faire défiler.
 */
@Composable
private fun MiniMonth(ym: YearMonth, today: LocalDate, busy: Map<LocalDate, Int>?, holidays: Set<LocalDate>?, nums: List<TextLayoutResult>) {
    val c = Palette.colors
    val start = ym.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weeks = ((ChronoUnit.DAYS.between(start, ym.atEndOfMonth()) / 7) + 1).toInt()
    Canvas(Modifier.fillMaxWidth().aspectRatio(7f / weeks)) {
        val cell = size.width / 7f
        val r = minOf(cell, 15.dp.toPx()) / 2f
        for (w in 0 until weeks) for (i in 0 until 7) {
            val d = start.plusDays((w * 7 + i).toLong())
            if (d.month != ym.month) continue
            val center = Offset(cell * i + cell / 2f, cell * w + cell / 2f)
            val n = busy?.get(d) ?: 0
            val isToday = d == today
            val bg = when {
                isToday -> c.accent
                n >= 3 -> c.accent.copy(alpha = 0.45f)
                n > 0 -> c.accent.copy(alpha = 0.22f)
                else -> Color.Transparent
            }
            if (bg != Color.Transparent) drawCircle(bg, r, center)
            val color = when { isToday -> c.onAccent; holidays?.contains(d) == true -> c.bad; i >= 5 -> c.textSecondary; else -> c.text }
            val t = nums[d.dayOfMonth - 1]
            drawText(t, color, Offset(center.x - t.size.width / 2f, center.y - t.size.height / 2f))
        }
    }
}
