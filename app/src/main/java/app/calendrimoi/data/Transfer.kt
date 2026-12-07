package app.calendrimoi.data

import android.content.Context
import android.net.Uri
import android.util.Log
import app.calendrimoi.net.Http
import okhttp3.Request
import java.io.File
import java.io.IOException

/** Imports et exports : fichiers .ics, abonnements par lien (Google, Proton, iCloud). */
class Transfer(private val context: Context, private val db: Db) {

    /** Adresse d'abonnement utilisable : webcal:// devient https://. */
    fun normalizeUrl(raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        val u = when {
            s.startsWith("webcals://", true) -> "https://" + s.substring(10)
            s.startsWith("webcal://", true) -> "https://" + s.substring(9)
            s.startsWith("http://", true) -> "https://" + s.substring(7)
            s.startsWith("https://", true) -> s
            else -> "https://$s"
        }
        return u.takeIf { Uri.parse(it).host?.contains('.') == true }
    }

    /** D'où vient un lien (pour l'afficher). */
    fun providerOf(url: String): String {
        val h = Uri.parse(url).host.orEmpty()
        return when {
            h.contains("google") -> "Google"
            h.contains("proton") -> "Proton"
            h.contains("icloud") || h.contains("apple") -> "iCloud"
            h.contains("outlook") || h.contains("office") || h.contains("live.com") -> "Outlook"
            else -> h.removePrefix("www.")
        }
    }

    private fun download(url: String): String {
        val req = Request.Builder().url(url).header("User-Agent", Http.userAgent).header("Accept", "text/calendar, */*").build()
        Http.client.newCall(req).execute().use { r ->
            if (r.code == 404) throw IOException("Lien introuvable (404) : le calendrier n'est peut-être plus partagé.")
            if (r.code == 401 || r.code == 403) throw IOException("Accès refusé : ce lien demande un compte. Utilisez le lien « secret » ou « public ».")
            if (!r.isSuccessful) throw IOException("Le serveur a répondu ${r.code}.")
            val body = r.body.string()
            if (!body.contains("BEGIN:VCALENDAR")) throw IOException("Ce lien ne donne pas un calendrier (.ics). Vérifiez qu'il s'agit bien du lien iCal.")
            return body
        }
    }

    /** Teste un lien et renvoie son nom et son nombre d'évènements. */
    fun probe(url: String): Ics.Result = Ics.parse(download(url))

    /** Crée l'abonnement et charge ses évènements. */
    fun subscribe(url: String, name: String, color: Int): Long {
        val res = Ics.parse(download(url))
        val id = db.save(Cal(name = name, color = color, kind = CalKind.SUBSCRIPTION, source = url, account = providerOf(url), readOnly = true,
            lastSync = System.currentTimeMillis(), position = db.calendars().size))
        db.replaceEvents(id, res.events, removeMissing = true)
        return id
    }

    /** Recharge un abonnement ; false en cas d'échec (l'erreur est gardée dans le calendrier, les anciens évènements restent). */
    fun refresh(cal: Cal): Boolean {
        if (cal.kind != CalKind.SUBSCRIPTION) return false
        return try {
            val res = Ics.parse(download(cal.source))
            db.replaceEvents(cal.id, res.events, removeMissing = true)
            db.save(cal.copy(lastSync = System.currentTimeMillis(), syncError = ""))
            true
        } catch (t: Throwable) {
            Log.w("Calendrimoi", "abonnement", t)
            db.save(cal.copy(syncError = (t as? IOException)?.message ?: "Pas de connexion ou lien invalide."))
            false
        }
    }

    /** Lit un fichier .ics choisi par l'utilisateur. */
    fun readFile(uri: Uri): Ics.Result {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.toString(Charsets.UTF_8)
            ?: throw IOException("Impossible d'ouvrir ce fichier.")
        if (!text.contains("BEGIN:VCALENDAR")) throw IOException("Ce fichier n'est pas un calendrier (.ics).")
        return Ics.parse(text)
    }

    /**
     * Ajoute les évènements d'un fichier dans un calendrier (nouveau si [calendarId] = 0).
     * Réimporter le même fichier ne crée pas de doublons (même UID = mis à jour).
     */
    fun importInto(res: Ics.Result, calendarId: Long, newName: String, color: Int): Pair<Long, Int> {
        val target = if (calendarId != 0L) calendarId else db.save(Cal(name = newName, color = color, position = db.calendars().size))
        val cal = db.calendar(target)
        val (added, changed, _) = db.replaceEvents(target, res.events, removeMissing = false)
        // Calendrier lié au téléphone : les nouveaux évènements seront envoyés
        if (cal?.kind == CalKind.DEVICE) db.events(target).filter { it.externalId == null }.forEach { db.save(it.copy(dirty = true)) }
        return target to (added + changed)
    }

    /** Fichier .ics de calendriers entiers, à envoyer vers Proton, Apple, Google… */
    fun exportCalendars(cals: List<Cal>): File {
        val events = cals.flatMap { db.events(it.id) }
        val name = if (cals.size == 1) cals[0].name else "Calendrimoi"
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.filter { it.name.endsWith(".ics") }?.forEach { it.delete() }
        return File(dir, safeName(name) + ".ics").apply { writeText(Ics.write(name, events, color = cals.singleOrNull()?.color)) }
    }

    /** Fichier .ics d'un seul évènement (invitation à partager). */
    fun exportEvent(e: Event): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.filter { it.name.endsWith(".ics") }?.forEach { it.delete() }
        return File(dir, safeName(e.title.ifBlank { "Evenement" }) + ".ics").apply { writeText(Ics.write(e.title, listOf(e))) }
    }

    private fun safeName(s: String) = s.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(40).ifEmpty { "Calendrier" }
}
