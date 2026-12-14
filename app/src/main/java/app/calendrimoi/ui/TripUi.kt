package app.calendrimoi.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Place
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.calendrimoi.data.Fmt
import app.calendrimoi.net.Travel
import kotlinx.coroutines.delay
import java.time.LocalDateTime

/** Heure à laquelle partir : début moins le trajet, arrondi aux 5 minutes d'avant. */
fun leaveAt(start: LocalDateTime, minutes: Int): LocalDateTime =
    start.minusMinutes(minutes.toLong()).let { it.withMinute(it.minute / 5 * 5).withSecond(0).withNano(0) }

val Travel.Mode.icon: ImageVector get() = when (this) {
    Travel.Mode.CAR -> Icons.Default.DirectionsCar
    Travel.Mode.BIKE -> Icons.AutoMirrored.Filled.DirectionsBike
    Travel.Mode.FOOT -> Icons.AutoMirrored.Filled.DirectionsWalk
}

/** Choix : en voiture, à vélo, à pied. */
@Composable
fun ModeChips(mode: Travel.Mode, onChange: (Travel.Mode) -> Unit) {
    ChipFlow { Travel.Mode.entries.forEach { m -> Chip(m.label, m == mode, { onChange(m) }, icon = m.icon) } }
}

/**
 * Champ d'adresse avec des suggestions (OpenStreetMap) pendant la saisie, les plus proches de [near] d'abord :
 * « Avenue de Gaulle » propose celles du coin avec leur code postal et leur ville.
 */
@Composable
fun PlaceField(
    value: String, onChange: (String) -> Unit, label: String, near: Travel.Place?, placeholder: String? = null,
    supporting: String? = null, trailing: (@Composable () -> Unit)? = null,
) {
    val c = Palette.colors
    var typed by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Travel.Place>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    Field(value, { onChange(it); typed = true }, label, placeholder = placeholder, supporting = supporting, trailing = trailing)
    LaunchedEffect(value, typed) {
        results = emptyList()
        if (!typed || value.trim().length < 3 || Travel.isHere(value)) return@LaunchedEffect
        delay(450)
        searching = true
        results = try { Travel.suggest(value, near) } finally { searching = false }
    }
    if (typed && (results.isNotEmpty() || searching)) Column(
        Modifier.fillMaxWidth().padding(top = 4.dp).clip(RoundedCornerShape(14.dp)).background(c.field),
    ) {
        if (results.isEmpty()) Text("Recherche d'adresses…", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(12.dp))
        results.forEach { p ->
            Row(
                Modifier.fillMaxWidth().clickable { Travel.remember(p.label, p); onChange(p.label); typed = false; results = emptyList() }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Place, null, tint = c.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(p.label, style = MaterialTheme.typography.bodyMedium, color = c.text)
            }
        }
        if (results.isNotEmpty()) Text("Garder « ${value.trim()} »", style = MaterialTheme.typography.labelMedium, color = c.textSecondary,
            modifier = Modifier.fillMaxWidth().clickable { typed = false; results = emptyList() }.padding(12.dp))
    }
}

/** Départ lisible : « Hyères », « votre position ». */
fun departureLabel(from: String) = if (Travel.isHere(from)) "votre position" else from.trim()

/**
 * Temps de trajet de [from] à [to] (calculé en arrière-plan, attendu [debounceMs] pendant la saisie).
 * [start] : début du rendez-vous, pour dire quand partir. [gps] : bouton pour lancer l'appli de GPS.
 */
@Composable
fun TripInfo(from: String, to: String, start: LocalDateTime?, mode: Travel.Mode = Travel.Mode.CAR, debounceMs: Long = 0, gps: Boolean = false, onTrip: (Travel.Trip?) -> Unit = {}) {
    val ctx = LocalContext.current
    val c = Palette.colors
    var retry by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var trip by remember { mutableStateOf<Travel.Trip?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val needsPermission = Travel.isHere(from) && !remember(retry) { Travel.hasLocationPermission(ctx) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { retry++ }

    LaunchedEffect(from.trim(), to.trim(), mode, retry) {
        trip = null; error = null; onTrip(null)
        if (from.isBlank() || to.isBlank() || needsPermission) return@LaunchedEffect
        if (debounceMs > 0) delay(debounceMs)
        loading = true
        try {
            val t = Travel.estimate(ctx, from, to, mode)
            trip = t; onTrip(t)
        } catch (e: Travel.TravelException) {
            error = e.message
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "Calcul impossible pour l'instant (pas de réseau ?)."
        } finally {
            loading = false
        }
    }

    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Icon(mode.icon, null, tint = c.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val t = trip
            when {
                needsPermission -> {
                    Text("Trajet depuis votre position", style = MaterialTheme.typography.bodyLarge, color = c.text)
                    Text("Autoriser la position", style = MaterialTheme.typography.labelMedium, color = c.accent,
                        modifier = Modifier.clickable { permission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) }.padding(vertical = 4.dp))
                }
                t != null -> {
                    Text("${Fmt.duration(t.minutes.toLong())} ${if (mode == Travel.Mode.CAR) "de route" else mode.label.lowercase()} · ${t.km} km", style = MaterialTheme.typography.bodyLarge, color = c.text)
                    Text(
                        (if (!t.byRoad) "Estimation à vol d'oiseau (itinéraire indisponible)" else if (mode == Travel.Mode.CAR) "En voiture, hors circulation" else mode.label) + ", depuis ${departureLabel(from)}",
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                    )
                    if (start != null && start.isAfter(LocalDateTime.now())) {
                        Text("Partir vers ${Fmt.time(leaveAt(start, t.minutes))}", style = MaterialTheme.typography.labelLarge, color = c.accent)
                    }
                }
                loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = c.accent)
                    Spacer(Modifier.width(8.dp))
                    Text("Calcul du trajet depuis ${departureLabel(from)}…", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                }
                error != null -> {
                    Text(error.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                    Text("Réessayer", style = MaterialTheme.typography.labelMedium, color = c.accent, modifier = Modifier.clickable { retry++ }.padding(vertical = 4.dp))
                }
                else -> Text("Trajet depuis ${departureLabel(from)}", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            }
            if (gps) Row(
                Modifier.clickable { runCatching { ctx.startActivity(Travel.navigationIntent(to, trip?.to)) } }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Navigation, null, tint = c.accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Y aller avec mon GPS", style = MaterialTheme.typography.labelLarge, color = c.accent)
            }
        }
    }
}
