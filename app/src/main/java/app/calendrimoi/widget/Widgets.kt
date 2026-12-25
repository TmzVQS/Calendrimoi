package app.calendrimoi.widget

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.provideContent
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.runComposition
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.calendrimoi.CalendrimoiApp
import app.calendrimoi.MainActivity
import app.calendrimoi.data.Fmt
import app.calendrimoi.data.Occ
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** Couleurs des widgets : suivent le thème clair / sombre du téléphone. */
private object W {
    val bg = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF1C1C1E))
    val card = ColorProvider(day = Color(0xFFF2F2F7), night = Color(0xFF2C2C2E))
    val text = ColorProvider(day = Color(0xFF000000), night = Color(0xFFFFFFFF))
    val sub = ColorProvider(day = Color(0xFF64646B), night = Color(0xFFAEAEB6))
    val accent = ColorProvider(day = Color(0xFF4A55D6), night = Color(0xFF9BA6FF))
    val onAccent = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF111640))
    val faint = ColorProvider(day = Color(0xFFB9BDC7), night = Color(0xFF4A505C))
    fun of(c: Int) = ColorProvider(Color(c))
}

object Widgets {
    /**
     * Change à chaque mise à jour demandée. Un widget déjà affiché n'est que recomposé par Glance
     * (provideGlance n'est pas rappelé) : ses données doivent donc être relues dans la composition.
     */
    val tick = MutableStateFlow(0L)

    suspend fun updateAll(context: Context) {
        tick.value = tick.value + 1
        // Les quatre en même temps : le dernier n'attend plus les trois autres
        coroutineScope {
            launch { render(context, NextWidget(), NextWidgetReceiver::class.java) }
            launch { render(context, AgendaWidget(), AgendaWidgetReceiver::class.java) }
            launch { render(context, MonthWidget(), MonthWidgetReceiver::class.java) }
            launch { render(context, TodayWidget(), TodayWidgetReceiver::class.java) }
        }
    }

    /**
     * Dessine les widgets en une fois et s'arrête. La mise à jour habituelle de Glance garde une « session »
     * ouverte ~45 s après chaque dessin (téléphone tenu éveillé) : mesuré à 10 min d'éveil sur 7 h de batterie.
     * Les widgets n'ont que des boutons qui ouvrent l'appli : aucune session n'est utile.
     */
    @OptIn(ExperimentalGlanceApi::class)
    suspend fun render(context: Context, widget: GlanceAppWidget, receiver: Class<*>, only: IntArray? = null) {
        val mgr = AppWidgetManager.getInstance(context)
        val glance = GlanceAppWidgetManager(context)
        for (id in only ?: mgr.getAppWidgetIds(ComponentName(context, receiver))) {
            runCatching {
                val views = widget.runComposition(context, glance.getGlanceIdBy(id), mgr.getAppWidgetOptions(id)).first()
                mgr.updateAppWidget(id, views)
            }
        }
    }

    /** Y a-t-il au moins un widget posé ? */
    /**
     * Un widget est-il posé ? On demande à Android : la liste de Glance (getGlanceIds) n'est remplie que par
     * le onUpdate de Glance, que [OneShotReceiver] n'appelle plus, et restait vide sur un vrai téléphone.
     */
    fun any(context: Context): Boolean {
        val mgr = AppWidgetManager.getInstance(context)
        return listOf(NextWidgetReceiver::class.java, AgendaWidgetReceiver::class.java, MonthWidgetReceiver::class.java, TodayWidgetReceiver::class.java)
            .any { mgr.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
    }
}

// ---------- Actions ----------

private fun openApp(context: Context, extra: (Intent) -> Unit = {}, key: String = "app"): Action {
    val i = Intent(context, MainActivity::class.java).setData(Uri.parse("calendrimoi://widget/$key"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    extra(i)
    return actionStartActivity(i)
}

/** Un évènement : sa fiche. Un jour férié (pas d'évènement derrière) : la journée. */
private fun openOcc(context: Context, o: Occ) = if (o.cal.id == -1L) openDay(context, o.start.toLocalDate()) else openApp(context, { it.putExtra(MainActivity.EXTRA_EVENT, o.event.id).putExtra(MainActivity.EXTRA_START, o.start.toString()) }, "occ/${o.key}")
private fun openDay(context: Context, d: LocalDate) = openApp(context, { it.putExtra(MainActivity.EXTRA_DAY, d.toEpochDay()) }, "day/$d")
private fun quickAdd(context: Context, d: LocalDate? = null) = openApp(context, { i -> i.putExtra(MainActivity.EXTRA_QUICK_ADD, true); d?.let { i.putExtra(MainActivity.EXTRA_DAY, it.toEpochDay()) } }, "add/${d ?: ""}")

private fun app(context: Context) = context.applicationContext as CalendrimoiApp

// ---------- Petits éléments ----------

@Composable
private fun Bar(color: Int, height: Int = 32) {
    Box(GlanceModifier.width(4.dp).height(height.dp).cornerRadius(2.dp).background(W.of(color))) {}
}

@Composable
private fun AddButton(context: Context, size: Int = 32) {
    Box(
        GlanceModifier.size(size.dp).cornerRadius((size / 2).dp).background(W.accent).clickable(quickAdd(context)),
        contentAlignment = Alignment.Center,
    ) { Text("+", style = TextStyle(color = W.onAccent, fontSize = (size * 0.6).sp, fontWeight = FontWeight.Bold)) }
}

@Composable
private fun OccLine(context: Context, o: Occ, showDay: Boolean = false) {
    Row(
        GlanceModifier.fillMaxWidth().padding(vertical = 4.dp).clickable(openOcc(context, o)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Bar(o.color, 30)
        Spacer(GlanceModifier.width(8.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(o.title, maxLines = 1, style = TextStyle(color = W.text, fontSize = 14.sp, fontWeight = FontWeight.Medium))
            val whenText = (if (showDay) Fmt.dayTitle(o.start.toLocalDate()).let { if (it.length > 12) Fmt.dayShort(o.start.toLocalDate()) else it } + " · " else "") +
                (if (o.allDay) "Journée" else Fmt.range(o)) + (if (o.event.location.isNotBlank()) " · ${o.event.location}" else "")
            Text(whenText, maxLines = 1, style = TextStyle(color = W.sub, fontSize = 12.sp))
        }
    }
}

@Composable
private fun Frame(content: @Composable () -> Unit) {
    Box(GlanceModifier.fillMaxSize().cornerRadius(22.dp).background(W.bg).padding(12.dp)) { content() }
}

/** Données relues à chaque changement de la base ou mise à jour demandée (voir [Widgets.tick]). */
@Composable
private fun <T> fresh(context: Context, read: app.calendrimoi.data.Repo.() -> T): T {
    val repo = app(context).repo
    val version by repo.version.collectAsState()
    val tick by Widgets.tick.collectAsState()
    return remember(version, tick) { repo.read() }
}

// ---------- Prochain rendez-vous (2×2 et plus) ----------

class NextWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            // Jours fériés compris (Noël…) : sinon « Rien de prévu » alors que le mois en montre
            val items = fresh(context) { upcoming(limit = 4, withHolidays = true) }
            GlanceTheme { NextContent(context, items) }
        }
    }
}

@Composable
private fun NextContent(context: Context, items: List<Occ>) {
    val size = LocalSize.current
    val compact = size.height < 130.dp
    val o = items.firstOrNull()
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (compact && o != null) {
                    Row(GlanceModifier.defaultWeight().clickable(openOcc(context, o)), verticalAlignment = Alignment.CenterVertically) {
                        Box(GlanceModifier.size(8.dp).cornerRadius(4.dp).background(W.of(o.color))) {}
                        Spacer(GlanceModifier.width(6.dp))
                        Text(Fmt.relative(o.start, o.end, o.allDay), maxLines = 1, style = TextStyle(color = W.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                    }
                } else Text("PROCHAIN", modifier = GlanceModifier.defaultWeight().clickable(openApp(context)), style = TextStyle(color = W.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                AddButton(context, 26)
            }
            if (o == null) {
                Spacer(GlanceModifier.height(if (compact) 2.dp else 8.dp))
                Text("Rien de prévu", style = TextStyle(color = W.text, fontSize = 16.sp, fontWeight = FontWeight.Bold))
                Text("Touchez + pour ajouter.", maxLines = 1, style = TextStyle(color = W.sub, fontSize = 12.sp))
                return@Column
            }
            Spacer(GlanceModifier.height(if (compact) 2.dp else 6.dp))
            Column(GlanceModifier.fillMaxWidth().clickable(openOcc(context, o))) {
                if (!compact) Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(GlanceModifier.size(8.dp).cornerRadius(4.dp).background(W.of(o.color))) {}
                    Spacer(GlanceModifier.width(6.dp))
                    Text(Fmt.relative(o.start, o.end, o.allDay), style = TextStyle(color = W.sub, fontSize = 12.sp, fontWeight = FontWeight.Medium))
                }
                Text(o.title, maxLines = if (size.height < 150.dp) 1 else 2, style = TextStyle(color = W.text, fontSize = if (compact) 16.sp else 18.sp, fontWeight = FontWeight.Bold))
                Text(
                    (if (o.start.toLocalDate() == LocalDate.now()) "" else Fmt.dayShort(o.start.toLocalDate()) + " · ") + (if (o.allDay) "Toute la journée" else Fmt.range(o)),
                    maxLines = 1, style = TextStyle(color = W.sub, fontSize = 12.sp),
                )
                if (!compact && o.event.location.isNotBlank()) Text(o.event.location, maxLines = 1, style = TextStyle(color = W.sub, fontSize = 12.sp))
            }
            // Plus de place : les suivants
            val more = when { size.height >= 260.dp -> 3; size.height >= 200.dp -> 2; size.height >= 170.dp -> 1; else -> 0 }
            if (more > 0 && items.size > 1) {
                Spacer(GlanceModifier.height(8.dp))
                items.drop(1).take(more).forEach { OccLine(context, it, showDay = true) }
            }
        }
    }
}

class NextWidgetReceiver : OneShotReceiver() { override val glanceAppWidget: GlanceAppWidget = NextWidget() }

// ---------- Agenda (4×2 et plus, défile) ----------

class AgendaWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val items = fresh(context) { upcoming(limit = 60, days = 60, withHolidays = true) }
            GlanceTheme { AgendaContent(context, items) }
        }
    }
}

@Composable
private fun AgendaContent(context: Context, items: List<Occ>) {
    val today = LocalDate.now()
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth().clickable(openApp(context)), verticalAlignment = Alignment.CenterVertically) {
                Text(today.dayOfMonth.toString(), style = TextStyle(color = W.accent, fontSize = 30.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.width(8.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text(Fmt.weekdayName(today.dayOfWeek).replaceFirstChar { it.uppercase() }, style = TextStyle(color = W.text, fontSize = 15.sp, fontWeight = FontWeight.Bold))
                    Text(Fmt.monthYear(today), style = TextStyle(color = W.sub, fontSize = 12.sp))
                }
                AddButton(context)
            }
            Spacer(GlanceModifier.height(6.dp))
            if (items.isEmpty()) {
                Text("Aucun rendez-vous dans les 2 mois.", style = TextStyle(color = W.sub, fontSize = 13.sp))
                return@Column
            }
            // Jours avec leurs évènements (un évènement sur plusieurs jours apparaît le premier jour affiché)
            val groups = items.groupBy { maxOf(it.start.toLocalDate(), today) }.toSortedMap()
            LazyColumn(GlanceModifier.fillMaxSize()) {
                groups.forEach { (day, list) ->
                    item(day.toEpochDay()) {
                        Text(
                            Fmt.dayTitle(day).let { if (day.isAfter(today.plusDays(1))) Fmt.dayShort(day) else it },
                            modifier = GlanceModifier.padding(top = 6.dp, bottom = 2.dp).clickable(openDay(context, day)),
                            style = TextStyle(color = if (day == today) W.accent else W.sub, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        )
                    }
                    list.forEach { o -> item(o.key.hashCode().toLong() * 31 + day.toEpochDay()) { OccLine(context, o) } }
                }
            }
        }
    }
}

class AgendaWidgetReceiver : OneShotReceiver() { override val glanceAppWidget: GlanceAppWidget = AgendaWidget() }

// ---------- Mois (4×4) ----------

class MonthWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val (today, first, data) = fresh(context) {
                val today = LocalDate.now()
                val first = YearMonth.from(today).atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                Triple(today, first, byDay(first, first.plusDays(41)) to upcoming(limit = 3, withHolidays = true))
            }
            GlanceTheme { MonthContent(context, today, first, data.first, data.second) }
        }
    }
}

@Composable
private fun MonthContent(context: Context, today: LocalDate, first: LocalDate, days: Map<LocalDate, List<Occ>>, next: List<Occ>) {
    val size = LocalSize.current
    val weeks = if (first.plusDays(35).month == today.month) 6 else 5
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(Fmt.monthYear(today), modifier = GlanceModifier.defaultWeight().clickable(openApp(context)), style = TextStyle(color = W.text, fontSize = 16.sp, fontWeight = FontWeight.Bold))
                AddButton(context, 28)
            }
            Spacer(GlanceModifier.height(4.dp))
            Row(GlanceModifier.fillMaxWidth()) {
                listOf("L", "M", "M", "J", "V", "S", "D").forEach { l ->
                    Text(l, modifier = GlanceModifier.defaultWeight(), style = TextStyle(color = W.sub, fontSize = 11.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center))
                }
            }
            val showNext = size.height >= 330.dp && next.isNotEmpty()
            val cellH = ((size.height.value - 64 - (if (showNext) 84 else 0)) / weeks).coerceIn(22f, 48f)
            // Dans sa propre colonne : au-delà de 10 éléments, Glance n'affiche pas la suite (les prochains rendez-vous manquaient)
            Column(GlanceModifier.fillMaxWidth()) { for (w in 0 until weeks) {
                Row(GlanceModifier.fillMaxWidth()) {
                    for (i in 0 until 7) {
                        val d = first.plusDays(w * 7L + i)
                        val inMonth = d.month == today.month
                        val list = days[d].orEmpty()
                        Column(
                            GlanceModifier.defaultWeight().height(cellH.dp).clickable(openDay(context, d)),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val isToday = d == today
                            Box(
                                GlanceModifier.size(24.dp).cornerRadius(12.dp).background(if (isToday) W.accent else ColorProvider(Color.Transparent)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(d.dayOfMonth.toString(), style = TextStyle(
                                    color = when { isToday -> W.onAccent; inMonth -> W.text; else -> W.faint },
                                    fontSize = 12.sp, fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center,
                                ))
                            }
                            Row {
                                list.take(3).forEach { o ->
                                    Box(GlanceModifier.size(4.dp).cornerRadius(2.dp).background(if (inMonth) W.of(o.color) else W.faint)) {}
                                    Spacer(GlanceModifier.width(2.dp))
                                }
                            }
                        }
                    }
                }
            } }
            if (showNext) {
                Spacer(GlanceModifier.height(4.dp))
                next.take(2).forEach { OccLine(context, it, showDay = true) }
            }
        }
    }
}

class MonthWidgetReceiver : OneShotReceiver() { override val glanceAppWidget: GlanceAppWidget = MonthWidget() }

// ---------- Aujourd'hui (bandeau 4×1) ----------

class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val (now, data) = fresh(context) {
                val now = LocalDateTime.now()
                now to (occurrences(now.toLocalDate(), now.toLocalDate()) to upcoming(now, limit = 1, withHolidays = true))
            }
            GlanceTheme { TodayContent(context, now, data.first, data.second.firstOrNull()) }
        }
    }
}

@Composable
private fun TodayContent(context: Context, now: LocalDateTime, today: List<Occ>, next: Occ?) {
    val d = now.toLocalDate()
    Box(GlanceModifier.fillMaxSize().cornerRadius(22.dp).background(W.bg).padding(horizontal = 14.dp, vertical = 8.dp).clickable(openApp(context))) {
        Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(Fmt.weekdayName(d.dayOfWeek).take(3).uppercase(), style = TextStyle(color = W.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                Text(d.dayOfMonth.toString(), style = TextStyle(color = W.text, fontSize = 24.sp, fontWeight = FontWeight.Bold))
            }
            Spacer(GlanceModifier.width(12.dp))
            Box(GlanceModifier.width(1.dp).fillMaxHeight().background(W.card)) {}
            Spacer(GlanceModifier.width(12.dp))
            Column(GlanceModifier.defaultWeight()) {
                val left = today.count { it.cal.id != -1L && it.end > now }
                Text(
                    when (left) { 0 -> "Plus rien aujourd'hui"; 1 -> "1 évènement aujourd'hui"; else -> "$left évènements aujourd'hui" },
                    maxLines = 1, style = TextStyle(color = W.sub, fontSize = 12.sp),
                )
                if (next != null) Text(
                    (if (next.start.toLocalDate() == d) (if (next.allDay) "" else Fmt.time(next.start) + " · ") else Fmt.dayTitle(next.start.toLocalDate()) + " · ") + next.title,
                    maxLines = 1, modifier = GlanceModifier.clickable(openOcc(context, next)),
                    style = TextStyle(color = W.text, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                ) else Text("Rien de prévu", style = TextStyle(color = W.text, fontSize = 15.sp, fontWeight = FontWeight.Bold))
            }
            AddButton(context, 30)
        }
    }
}

class TodayWidgetReceiver : OneShotReceiver() { override val glanceAppWidget: GlanceAppWidget = TodayWidget() }


/** Récepteur commun : Android demande un dessin (pose, redimensionnement…) → dessin en une fois, sans session. */
abstract class OneShotReceiver : GlanceAppWidgetReceiver() {
    // Sans super : celui de Glance ouvrirait justement la session qui tient le téléphone éveillé
    @SuppressLint("MissingSuperCall")
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = draw(context, appWidgetIds)

    @SuppressLint("MissingSuperCall")
    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) =
        draw(context, intArrayOf(appWidgetId))

    private fun draw(context: Context, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try { Widgets.render(context.applicationContext, glanceAppWidget, javaClass, ids) } finally { pending.finish() }
        }
    }
}
