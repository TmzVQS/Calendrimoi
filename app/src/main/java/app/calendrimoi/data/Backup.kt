package app.calendrimoi.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import app.calendrimoi.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Erreur de sauvegarde à montrer telle quelle (déjà en français). */
class BackupException(message: String) : IOException(message)

/**
 * Chiffrement par mot de passe : PBKDF2-SHA256 → AES-256-GCM.
 * Format : « CALMOI01 » | itérations (4 octets) | sel (16) | IV (12) | données chiffrées (JSON compressé).
 */
object BackupCrypto {
    private val MAGIC = "CALMOI01".toByteArray()
    const val ITERATIONS = 210_000
    const val MIN_PASSWORD = 8

    /** Clé du dernier mot de passe (en mémoire seulement) : les sauvegardes suivantes ne refont pas les 210 000 tours. */
    private class Derived(val id: String, val salt: ByteArray, val key: SecretKey)
    @Volatile private var derived: Derived? = null

    fun encrypt(plain: ByteArray, password: CharArray, iterations: Int = ITERATIONS): ByteArray {
        val rnd = SecureRandom()
        // Même mot de passe : même sel et même clé ; le vecteur d'initialisation, lui, est toujours nouveau
        val id = java.security.MessageDigest.getInstance("SHA-256").digest(String(password).toByteArray()).joinToString("") { "%02x".format(it) } + "/$iterations"
        val d = derived?.takeIf { it.id == id } ?: run {
            val salt = ByteArray(16).also(rnd::nextBytes)
            Derived(id, salt, derive(password, salt, iterations)).also { derived = it }
        }
        val salt = d.salt
        val iv = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, d.key, GCMParameterSpec(128, iv))
        c.updateAAD(MAGIC)
        val ct = c.doFinal(plain)
        return ByteBuffer.allocate(MAGIC.size + 4 + 16 + 12 + ct.size).put(MAGIC).putInt(iterations).put(salt).put(iv).put(ct).array()
    }

    fun isBackup(data: ByteArray) = data.size > MAGIC.size + 32 && data.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

    /** Nombre de tours annoncé par un paquet (0 s'il n'en est pas un). */
    fun iterationsOf(data: ByteArray): Int = if (isBackup(data)) ByteBuffer.wrap(data, MAGIC.size, 4).int else 0

    fun decrypt(data: ByteArray, password: CharArray): ByteArray {
        if (!isBackup(data)) throw BackupException("Ce fichier n'est pas une sauvegarde Calendrimoi.")
        val b = ByteBuffer.wrap(data, MAGIC.size, data.size - MAGIC.size)
        val iterations = b.int
        if (iterations !in 1_000..10_000_000) throw BackupException("Sauvegarde abîmée ou d'un format inconnu.")
        val salt = ByteArray(16).also { b.get(it) }
        val iv = ByteArray(12).also { b.get(it) }
        val ct = ByteArray(b.remaining()).also { b.get(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, derive(password, salt, iterations), GCMParameterSpec(128, iv))
        c.updateAAD(MAGIC)
        return try { c.doFinal(ct) } catch (_: AEADBadTagException) {
            throw BackupException("Mot de passe incorrect (ou fichier abîmé).")
        }
    }

    private fun derive(password: CharArray, salt: ByteArray, iterations: Int): SecretKey {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally { spec.clearPassword() }
    }

    fun gzip(b: ByteArray): ByteArray = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()
    fun gunzip(b: ByteArray): ByteArray = GZIPInputStream(ByteArrayInputStream(b)).use { it.readBytes() }
}

/** Petits secrets (mot de passe de sauvegarde) chiffrés par une clé qui ne quitte pas le téléphone. */
object SecretBox {
    private const val ALIAS = "calendrimoi_secrets"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    fun seal(text: String): String {
        if (text.isEmpty()) return ""
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(c.iv + c.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    fun open(sealed: String): String? = runCatching {
        if (sealed.isEmpty()) return null
        val b = Base64.decode(sealed, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)) }
        String(c.doFinal(b, 12, b.size - 12))
    }.getOrNull()
}

/**
 * Sauvegarde de Calendrimoi : **un seul fichier** chiffré, réécrit quelques secondes après chaque changement.
 * Par défaut dans Téléchargements/Calendrimoi (il reste si l'appli est désinstallée) ; on peut choisir un autre fichier.
 */
class Backup(
    private val context: Context,
    private val prefs: Prefs,
    private val db: Db,
    private val scope: CoroutineScope,
    private val afterRestore: () -> Unit,
) {
    data class State(val running: Boolean = false, val last: Long = 0, val where: String = "", val error: String = "")

    private val _state = MutableStateFlow(State(last = prefs.backupLast, where = prefs.backupWhere, error = prefs.backupError))
    val state: StateFlow<State> = _state.asStateFlow()
    private val mutex = Mutex()
    private var pending: Job? = null

    val hasPassword: Boolean get() = SecretBox.open(prefs.backupSecret) != null
    val active: Boolean get() = hasPassword && prefs.backupAuto

    fun setPassword(pw: String) { prefs.backupSecret = SecretBox.seal(pw); prefs.backupHash = "" }

    /** Contenu de la sauvegarde (avant chiffrement). */
    /** Contenu sauvegardé, sans la date de création (pour savoir s'il a changé). */
    private fun content(): JSONObject = JSONObject()
        .put("format", FORMAT).put("app", BuildConfig.VERSION_NAME)
        .put("prefs", prefs.exportJson()).put("defaultCalendar", prefs.defaultCalendar)
        .put("data", db.toJson())
        // Pour DomoTech sur l'ordinateur : ses changements déjà appliqués ici
        .put("ordinateurs", JSONObject(prefs.computersApplied))

    fun snapshot(): ByteArray = snapshot(content())

    private fun snapshot(content: JSONObject): ByteArray =
        BackupCrypto.gzip(content.put("created", System.currentTimeMillis()).toString().toByteArray())

    private fun build(content: JSONObject): ByteArray {
        val pw = SecretBox.open(prefs.backupSecret) ?: throw BackupException("Choisissez d'abord un mot de passe de sauvegarde.")
        return BackupCrypto.encrypt(snapshot(content), pw.toCharArray())
    }

    private fun hash(o: JSONObject): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(o.toString().toByteArray()).joinToString("") { "%02x".format(it) }

    /** Après un changement : sauvegarde dans quelques secondes (regroupe les changements rapprochés). */
    fun schedule(delayMs: Long = 3000) {
        if (!active) return
        pending?.cancel()
        pending = scope.launch { delay(delayMs); runNow(onlyIfChanged = true) }
    }

    /**
     * Écrit la sauvegarde maintenant. [onlyIfChanged] (sauvegardes automatiques) : rien n'est réécrit, ni envoyé à
     * l'ordinateur, si le contenu est le même que la dernière fois.
     */
    suspend fun runNow(onlyIfChanged: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val content = content()
            val h = hash(content)
            if (onlyIfChanged && h == prefs.backupHash && prefs.backupError.isEmpty() && prefs.backupLast > 0) return@withLock true
            _state.value = _state.value.copy(running = true)
            val ok = try {
                val bytes = build(content)
                val where = write(bytes)
                prefs.backupLast = System.currentTimeMillis(); prefs.backupWhere = where; prefs.backupError = ""; prefs.backupHash = h
                // DomoTech l'envoie tout de suite à l'ordinateur (s'il est installé)
                PcSync.notifyDomoTech(context)
                true
            } catch (t: Throwable) {
                Log.w(TAG, "sauvegarde", t)
                prefs.backupError = message(t)
                false
            }
            _state.value = State(false, prefs.backupLast, prefs.backupWhere, prefs.backupError)
            ok
        }
    }

    /** Écrit dans le fichier choisi, sinon dans Téléchargements/Calendrimoi. Renvoie l'endroit, pour l'affichage. */
    private fun write(bytes: ByteArray): String {
        val cr = context.contentResolver
        prefs.backupUri.takeIf { it.isNotEmpty() }?.let { s ->
            val uri = Uri.parse(s)
            val ok = runCatching { cr.openOutputStream(uri, "wt")?.use { it.write(bytes) } != null }.getOrDefault(false)
            if (ok) return prefs.backupWhere.ifEmpty { displayName(uri) ?: FILE_NAME }
            // Fichier effacé ou plus accessible : on en recrée un
            prefs.backupUri = ""
        }
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, FILE_NAME)
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Calendrimoi")
            }
            val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw BackupException("Impossible de créer le fichier dans Téléchargements.")
            cr.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: throw BackupException("Impossible d'écrire la sauvegarde.")
            prefs.backupUri = uri.toString()
            val name = displayName(uri) ?: FILE_NAME
            return "Téléchargements › Calendrimoi › $name".also { prefs.backupWhere = it }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Calendrimoi").apply { mkdirs() }
            val f = File(dir, FILE_NAME)
            try { f.writeBytes(bytes) } catch (_: IOException) { throw BackupException("Autorisez l'accès au stockage dans les paramètres du téléphone, ou choisissez un autre emplacement.") }
            prefs.backupUri = Uri.fromFile(f).toString()
            return "Téléchargements › Calendrimoi › $FILE_NAME".also { prefs.backupWhere = it }
        }
    }

    /** Utiliser un fichier choisi (« Enregistrer sous » ou une sauvegarde restaurée) pour les prochaines sauvegardes. */
    fun useFile(uri: Uri) {
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        prefs.backupUri = uri.toString()
        prefs.backupWhere = displayName(uri) ?: FILE_NAME
        prefs.backupHash = ""
    }

    /** Revenir au fichier par défaut (Téléchargements). */
    fun useDefault() { prefs.backupUri = ""; prefs.backupWhere = ""; prefs.backupHash = "" }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    /** Copie à partager (Proton Drive, e-mail…). */
    suspend fun buildForSharing(): File = withContext(Dispatchers.IO) {
        mutex.withLock {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            File(dir, FILE_NAME).apply { writeBytes(build(content())) }
        }
    }

    data class Restored(val events: Int, val calendars: Int, val created: Long)

    /** Lit une sauvegarde et remplace toutes les données. Le fichier lu devient celui des prochaines sauvegardes. */
    suspend fun restore(uri: Uri, password: String): Restored = withContext(Dispatchers.IO) {
        mutex.withLock {
            val data = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw BackupException("Impossible d'ouvrir ce fichier.")
            val r = restoreBytes(data, password)
            // Si on peut y écrire, c'est ce fichier qui sera tenu à jour (pas de doublon dans Téléchargements)
            if (runCatching { context.contentResolver.openOutputStream(uri, "wa")?.close() != null }.getOrDefault(false)) useFile(uri)
            r
        }
    }

    fun restoreBytes(data: ByteArray, password: String): Restored {
        val plain = BackupCrypto.gunzip(BackupCrypto.decrypt(data, password.toCharArray()))
        val o = JSONObject(String(plain))
        if (o.optInt("format") > FORMAT) throw BackupException("Sauvegarde faite par une version plus récente de Calendrimoi : mettez l'appli à jour.")
        val n = db.fromJson(o.getJSONObject("data"))
        o.optJSONObject("prefs")?.let { prefs.importJson(it) }
        // Le calendrier par défaut a changé d'identifiant : on prend le premier modifiable
        prefs.defaultCalendar = 0
        if (!hasPassword) setPassword(password)
        prefs.onboarded = true
        afterRestore()
        return Restored(n, db.calendars().size, o.optLong("created"))
    }

    private fun message(t: Throwable) = when (t) {
        is BackupException -> t.message.orEmpty()
        is SecurityException -> "Le fichier de sauvegarde n'est plus accessible : choisissez-le à nouveau."
        else -> t.message ?: t.javaClass.simpleName
    }

    companion object {
        private const val TAG = "Calendrimoi"
        const val FORMAT = 1
        const val FILE_NAME = "Calendrimoi.sauvegarde"
    }
}
