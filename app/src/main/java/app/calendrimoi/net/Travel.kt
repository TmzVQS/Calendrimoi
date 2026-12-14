package app.calendrimoi.net

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import app.calendrimoi.data.fold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Temps de trajet en voiture (hors circulation), à vélo ou à pied.
 *
 * - Les adresses sont trouvées par OpenStreetMap (Nominatim), sinon par le géocodeur d'Android.
 * - Le trajet est calculé par OSRM sur les serveurs OpenStreetMap de FOSSGIS (voiture, vélo, à pied ; sans bouchons).
 * - Suggestions d'adresses pendant la saisie : Photon (OpenStreetMap), classées par proximité.
 * - Sans réseau pour l'itinéraire : estimation à vol d'oiseau (signalée comme approximative).
 * - « Ma position » : la position du téléphone (GPS ou réseau), jamais enregistrée.
 * Rien n'est envoyé sans que l'utilisateur ait donné un départ et un lieu ; aucun identifiant.
 */
object Travel {
    /** Départ spécial : la position actuelle du téléphone. */
    const val HERE = "Ma position"

    data class Place(val lat: Double, val lon: Double, val label: String)

    /** Façon de se déplacer ([id] : enregistré dans l'évènement). */
    enum class Mode(val id: String, val label: String, val profile: String, val crowKmh: Double, val detour: Double) {
        CAR("car", "En voiture", "car", 70.0, 1.3), BIKE("bike", "À vélo", "bike", 15.0, 1.25), FOOT("foot", "À pied", "foot", 4.5, 1.2);
        companion object { fun of(id: String?): Mode = entries.firstOrNull { it.id == id } ?: CAR }
    }

    data class Trip(val minutes: Int, val km: Int, val from: Place, val to: Place, /** false : estimation à vol d'oiseau. */ val byRoad: Boolean, val mode: Mode = Mode.CAR)

    class TravelException(message: String) : Exception(message)

    fun isHere(s: String) = fold(s.trim()) == fold(HERE)

    private val places = ConcurrentHashMap<String, Place>()
    private val trips = ConcurrentHashMap<String, Trip>()

    /** Trajet de [from] (adresse ou [HERE]) à [to]. Lève [TravelException] avec un message à montrer. */
    suspend fun estimate(context: Context, from: String, to: String, mode: Mode = Mode.CAR): Trip = withContext(Dispatchers.IO) {
        if (from.isBlank() || to.isBlank()) throw TravelException("Indiquez un départ et un lieu.")
        val a = if (isHere(from)) here(context) else place(context, from)
        var b = place(context, to)
        // « Avenue de Gaulle » trouvée à l'autre bout du monde : on cherche plutôt près du départ
        if (distanceKm(a, b) > 1000) runCatching { photonNear(to, a) }.getOrNull()?.let { b = it }
        route(a, b, mode)
    }

    /** Coordonnées d'un départ ou d'un lieu (null si introuvable ou sans réseau). */
    suspend fun locate(context: Context, text: String): Place? = withContext(Dispatchers.IO) {
        if (text.isBlank()) null else runCatching { if (isHere(text)) here(context) else place(context, text) }.getOrNull()
    }

    /** Adresse choisie dans les suggestions : ses coordonnées servent directement au calcul. */
    fun remember(label: String, p: Place) { places[fold(label.trim())] = p }

    /** Coordonnées déjà connues pour un texte (sans réseau). */
    fun known(label: String): Place? = places[fold(label.trim())]

    /** Suggestions d'adresses pour [query], les plus proches de [near] d'abord. */
    suspend fun suggest(query: String, near: Place?): List<Place> = withContext(Dispatchers.IO) {
        if (query.trim().length < 3) return@withContext emptyList()
        val b = "https://photon.komoot.io/api/".toHttpUrl().newBuilder()
            .addQueryParameter("q", query.trim()).addQueryParameter("limit", "7").addQueryParameter("lang", "fr")
        if (near != null) b.addQueryParameter("lat", "%.3f".format(Locale.US, near.lat)).addQueryParameter("lon", "%.3f".format(Locale.US, near.lon))
        val body = runCatching { get(b.build().toString()) }.getOrNull() ?: return@withContext emptyList()
        val features = runCatching { JSONObject(body).getJSONArray("features") }.getOrNull() ?: return@withContext emptyList()
        (0 until features.length()).mapNotNull { i ->
            val f = features.getJSONObject(i)
            val c = f.getJSONObject("geometry").getJSONArray("coordinates")
            val label = photonLabel(f.getJSONObject("properties")) ?: return@mapNotNull null
            Place(c.getDouble(1), c.getDouble(0), label)
        }.distinctBy { it.label }
    }

    /** « 12 Avenue Charles de Gaulle, 83400 Hyères », « Gare de Nice-Ville, 06000 Nice », « Nice (Alpes-Maritimes) ». */
    fun photonLabel(o: JSONObject): String? {
        val name = o.optString("name"); val street = o.optString("street"); val num = o.optString("housenumber")
        val city = o.optString("city").ifBlank { o.optString("county") }; val pc = o.optString("postcode")
        val country = o.optString("countrycode")
        val first = when {
            street.isNotBlank() && num.isNotBlank() -> "$num $street".let { if (name.isNotBlank() && name != street) "$name, $it" else it }
            street.isNotBlank() && name.isNotBlank() && name != street -> "$name, $street"
            name.isNotBlank() -> name
            street.isNotBlank() -> street
            else -> return null
        }
        val place = listOf(pc, city).filter { it.isNotBlank() }.joinToString(" ")
        val tail = when {
            first == city -> o.optString("state").takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            place.isNotBlank() -> ", $place"
            else -> ""
        }
        return first + tail + if (country.isNotBlank() && !country.equals("FR", true)) ", " + o.optString("country") else ""
    }

    /** Lien pour ouvrir le lieu dans l'appli de GPS de son choix (Waze, Google Maps, OsmAnd, Organic Maps…). */
    fun navigationIntent(to: String, place: Place?): Intent {
        val uri = if (place != null) "geo:${place.lat},${place.lon}?q=" + Uri.encode(to) else "geo:0,0?q=" + Uri.encode(to)
        return Intent.createChooser(Intent(Intent.ACTION_VIEW, Uri.parse(uri)), "Y aller avec…")
    }

    // ---------- Adresses ----------

    private fun place(context: Context, query: String): Place {
        val key = fold(query.trim())
        places[key]?.let { return it }
        val found = runCatching { nominatim(query) }.getOrNull() ?: runCatching { photonFirst(query) }.getOrNull() ?: runCatching { android(context, query) }.getOrNull()
            ?: throw TravelException("Lieu introuvable : « ${query.trim()} ». Essayez avec la ville.")
        places[key] = found
        return found
    }

    private fun nominatim(query: String): Place? {
        val url = "https://nominatim.openstreetmap.org/search".toHttpUrl().newBuilder()
            .addQueryParameter("format", "jsonv2").addQueryParameter("limit", "1")
            .addQueryParameter("accept-language", "fr").addQueryParameter("q", query.trim()).build()
        val body = get(url.toString()) ?: return null
        val o = JSONArray(body).optJSONObject(0) ?: return null
        return Place(o.getString("lat").toDouble(), o.getString("lon").toDouble(), o.optString("display_name", query))
    }

    private fun photonNear(query: String, near: Place): Place? {
        val url = "https://photon.komoot.io/api/".toHttpUrl().newBuilder().addQueryParameter("q", query.trim()).addQueryParameter("limit", "1")
            .addQueryParameter("lang", "fr").addQueryParameter("lat", "%.3f".format(Locale.US, near.lat)).addQueryParameter("lon", "%.3f".format(Locale.US, near.lon)).build()
        val f = JSONObject(get(url.toString()) ?: return null).getJSONArray("features").optJSONObject(0) ?: return null
        val c = f.getJSONObject("geometry").getJSONArray("coordinates")
        return Place(c.getDouble(1), c.getDouble(0), query)
    }

    private fun photonFirst(query: String): Place? {
        val url = "https://photon.komoot.io/api/".toHttpUrl().newBuilder().addQueryParameter("q", query.trim()).addQueryParameter("limit", "1").addQueryParameter("lang", "fr").build()
        val f = JSONObject(get(url.toString()) ?: return null).getJSONArray("features").optJSONObject(0) ?: return null
        val c = f.getJSONObject("geometry").getJSONArray("coordinates")
        return Place(c.getDouble(1), c.getDouble(0), query)
    }

    @Suppress("DEPRECATION")
    private fun android(context: Context, query: String): Place? {
        if (!Geocoder.isPresent()) return null
        val a = Geocoder(context, Locale.FRANCE).getFromLocationName(query, 1)?.firstOrNull() ?: return null
        return Place(a.latitude, a.longitude, a.getAddressLine(0) ?: query)
    }

    // ---------- Itinéraire ----------

    private fun route(a: Place, b: Place, mode: Mode): Trip {
        val key = mode.id + ":" + "%.4f,%.4f;%.4f,%.4f".format(Locale.US, a.lat, a.lon, b.lat, b.lon)
        trips[key]?.let { return it.copy(from = a, to = b) }
        val coords = "%.6f,%.6f;%.6f,%.6f".format(Locale.US, a.lon, a.lat, b.lon, b.lat) + "?overview=false"
        val urls = listOf("https://routing.openstreetmap.de/routed-${mode.profile}/route/v1/driving/$coords") +
            if (mode == Mode.CAR) listOf("https://router.project-osrm.org/route/v1/driving/$coords") else emptyList()
        val crow = distanceKm(a, b)
        for (url in urls) {
            val road = runCatching {
                val r = JSONObject(get(url)!!)
                if (r.optString("code") != "Ok") null
                else r.getJSONArray("routes").getJSONObject(0).let {
                    Trip(maxOf(1, (it.getDouble("duration") / 60).roundToInt()), (it.getDouble("distance") / 1000).roundToInt(), a, b, true, mode)
                }
            }.getOrNull()
            // Un itinéraire plus court que la ligne droite : points rattachés à de mauvaises routes (mer, autre continent)
            if (road != null && road.km >= crow * 0.9 - 1) { trips[key] = road; return road }
        }
        if (crow > 1000) throw TravelException("Pas d'itinéraire entre ces deux lieux.")
        return crowFlies(a, b, mode)
    }

    /** Sans itinéraire : distance à vol d'oiseau, allongée des détours, à la vitesse moyenne du mode. */
    fun crowFlies(a: Place, b: Place, mode: Mode = Mode.CAR): Trip {
        val km = distanceKm(a, b) * mode.detour
        return Trip(maxOf(1, (km / mode.crowKmh * 60).roundToInt()), km.roundToInt(), a, b, false, mode)
    }

    fun distanceKm(a: Place, b: Place): Double {
        val r = 6371.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2).let { it * it } + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).let { it * it }
        return 2 * r * asin(sqrt(h))
    }

    private fun get(url: String): String? {
        val req = Request.Builder().url(url).header("User-Agent", Http.userAgent).build()
        return Http.client.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
    }

    // ---------- Position du téléphone ----------

    fun hasLocationPermission(context: Context) =
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private suspend fun here(context: Context): Place {
        if (!hasLocationPermission(context)) throw TravelException("Autorisez la position pour partir d'où vous êtes.")
        val lm = context.getSystemService(LocationManager::class.java)
        val providers = lm.getProviders(true)
        if (providers.isEmpty()) throw TravelException("La localisation du téléphone est coupée.")
        // Position actuelle ; à défaut (Android 9-10, pas de signal), la dernière connue
        val loc = fresh(lm, providers) ?: providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
            ?: throw TravelException("Position introuvable pour l'instant. Réessayez dans un moment.")
        return Place(loc.latitude, loc.longitude, HERE)
    }

    @SuppressLint("MissingPermission")
    private suspend fun fresh(lm: LocationManager, providers: List<String>): Location? {
        if (Build.VERSION.SDK_INT < 30) return null
        val provider = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull { it in providers } ?: return null
        return withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine { cont ->
                val cancel = CancellationSignal()
                cont.invokeOnCancellation { cancel.cancel() }
                lm.getCurrentLocation(provider, cancel, { it.run() }) { cont.resume(it) }
            }
        }
    }
}
