package app.calendrimoi.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// =================== Recherche ===================

@Composable
fun SearchScreen(padding: PaddingValues) {
    val c = Palette.colors
    var q by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val results by load(q) { repo.search(q) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Field(q, { q = it }, "Titre, lieu, note…", Modifier.focusRequester(focus), trailing = { Icon(Icons.Default.Search, null, tint = c.textSecondary) })
        Spacer(Modifier.height(8.dp))
        val list = results.orEmpty()
        if (q.trim().length >= 2 && list.isEmpty()) Text("Rien trouvé.", color = c.textSecondary, modifier = Modifier.padding(vertical = 12.dp))
        LazyColumn(contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.key }) { OccRow(it, showDate = true) }
        }
    }
}

// =================== Premier lancement ===================

@Composable
fun Onboarding(onDone: () -> Unit) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val c = Palette.colors
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val restore = rememberRestore {
        app.prefs.onboarded = true
        app.prefs.askedNotifications = true; if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
        onDone()
    }

    fun start(connect: Boolean) {
        app.repo.ensureLocalCalendar()
        app.prefs.onboarded = true
        app.prefs.askedNotifications = true; if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
        onDone()
        if (connect) { nav.tab = Tab.CALENDARS; nav.push(Route.Connect) }
    }

    Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Spacer(Modifier.height(24.dp))
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(c.accent), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.CalendarMonth, null, tint = c.onAccent, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("Calendrimoi", style = MaterialTheme.typography.displaySmall, color = c.text)
        Text("Votre agenda, simple et à vous.", style = MaterialTheme.typography.titleMedium, color = c.textSecondary)
        Spacer(Modifier.height(24.dp))
        Feature(Icons.Default.AutoAwesome, "Écrivez comme vous parlez", "« Dentiste mardi à 9h30 » : la date se remplit toute seule, et vos rendez-vous habituels sont proposés.")
        Feature(Icons.Default.SyncAlt, "Vos agendas existants", "Google Agenda dans les deux sens ; Proton et Apple par un lien ou un fichier. Ou rien du tout : tout marche hors ligne.")
        Feature(Icons.Default.Widgets, "Des widgets", "Prochain rendez-vous, agenda, mois, aujourd'hui : posez-les sur l'écran d'accueil.")
        Feature(Icons.Default.Backup, "Sauvegarde chiffrée", "Un seul fichier protégé par votre mot de passe, mis à jour à chaque changement.")
        Spacer(Modifier.height(24.dp))
        PrimaryButton("Commencer", { start(false) })
        Spacer(Modifier.height(8.dp))
        SecondaryButton("Importer Google, Proton ou Apple", { start(true) }, icon = Icons.Default.SyncAlt)
        Spacer(Modifier.height(8.dp))
        SecondaryButton("J'ai déjà une sauvegarde", restore, icon = Icons.Default.Restore)
        Spacer(Modifier.height(8.dp))
        Text("Rien n'est envoyé nulle part sans que vous le demandiez.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, text: String) {
    val c = Palette.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.accent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.text, fontWeight = FontWeight.SemiBold)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        }
    }
}
