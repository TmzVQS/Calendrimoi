package app.calendrimoi.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.semantics.*
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight

// =================== Recherche ===================

@Composable
fun SearchScreen(padding: PaddingValues) {
    val c = Palette.colors
    var q by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val results by load(q) { repo.search(q) }
    val list = results.orEmpty()
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).focusRequester(focus).semantics { contentDescription = "Titre, lieu, note, jour férié" }, placeholder = { Text("Titre, lieu, note, jour férié…") }, singleLine = true, shape = SearchShape,
            leadingIcon = { Icon(Icons.Rounded.Search, null) }, trailingIcon = if (q.isNotEmpty()) ({ SoftClose("Effacer") { q = "" } }) else null)
        if (q.trim().length >= 2 && results != null && list.isEmpty()) Text("Rien trouvé.", color = c.textSecondary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp))
        LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = padding.calculateBottomPadding() + 24.dp)) {
            itemsIndexed(list, key = { _, o -> o.key }) { i, o -> OccRow(o, showDate = true, first = i == 0, last = i == list.lastIndex) }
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

    Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Spacer(Modifier.height(20.dp))
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(c.accent), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.CalendarMonth, null, tint = c.onAccent, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("Calendrimoi", style = MaterialTheme.typography.displaySmall, color = c.text)
        Text("Votre agenda, simple et à vous.", style = MaterialTheme.typography.titleMedium, color = c.textSecondary)
        Spacer(Modifier.height(24.dp))
        MenuCard(inset = 66.dp) {
            Feature(Icons.Rounded.AutoAwesome, Tint.violet, "Écrivez comme vous parlez", "« Dentiste mardi à 9h30 » : la date se remplit toute seule, et vos rendez-vous habituels sont proposés.")
            Feature(Icons.Rounded.SyncAlt, Tint.blue, "Vos agendas existants", "Google Agenda dans les deux sens ; Proton et Apple par un lien ou un fichier. Ou rien du tout : tout marche hors ligne.")
            Feature(Icons.Rounded.Widgets, Tint.orange, "Des widgets", "Prochain rendez-vous, agenda, mois, aujourd'hui : posez-les sur l'écran d'accueil.")
            Feature(Icons.Rounded.Backup, Tint.green, "Sauvegarde chiffrée", "Un seul fichier protégé par votre mot de passe, mis à jour à chaque changement.")
        }
        Spacer(Modifier.height(24.dp))
        PrimaryButton("Commencer", { start(false) })
        Spacer(Modifier.height(8.dp))
        SecondaryButton("Importer Google, Proton ou Apple", { start(true) }, icon = Icons.Rounded.SyncAlt)
        Spacer(Modifier.height(8.dp))
        SecondaryButton("J'ai déjà une sauvegarde", restore, icon = Icons.Rounded.Restore)
        Spacer(Modifier.height(8.dp))
        Text("Rien n'est envoyé nulle part sans que vous le demandiez.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    }
}

@Composable
private fun Feature(icon: ImageVector, tint: Color, title: String, text: String) {
    val c = Palette.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.Top) {
        IconBadge(icon, tint)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.text, fontWeight = FontWeight.SemiBold)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        }
    }
}
