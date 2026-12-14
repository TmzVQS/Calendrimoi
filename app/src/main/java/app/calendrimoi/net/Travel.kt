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
 * Temps de trajet en voiture, hors circulation.
 *
 * - Les adresses sont trouvées par OpenStreetMap (Nominatim), sinon par le géocodeur d'Android.
 * - Le trajet est calculé sur les routes par OSRM (vitesses normales, sans bouchons).
 * - Sans réseau pour l'itinéraire : estimation à vol d'oiseau (signalée comme approximative).
 * - « Ma position » : la position du téléphone (GPS ou réseau), jamais enregistrée.
 * Rien n'est envoyé sans que l'utilisateur ait donné un départ et un lieu ; aucun identifiant.
 */
object Travel {
    /** Départ spécial : la position actuelle du téléphone. */
    const val HERE = "Ma position"

    data class Place(val lat: Double, val lon: Double, val label: String)

    data class Trip(val minutes: Int, val km: Int, val from: Place, val to: Place, /** false : estimation à vol d'oiseau. */ val byRoad: Boolean)

    class TravelException(message: String) : Exception(message)

    fun isHere(s: String) = fold(s.trim()) == fold(HERE)

    private val places = ConcurrentHashMap<String, Place>()
    private val trips = ConcurrentHashMap<String, Trip>()

    /** Trajet de [from] (adresse ou [HERE]) à [to]. Lève [TravelException] avec un message à montrer. */
    suspend fun estimate(context: Context, from: String, to: String): Trip = withContext(Dispatchers.IO) {
        if (from.isBlank() || to.isBlank()) throw TravelException("Indiquez un départ et un lieu.")
        val a = if (isHere(from)) here(context) else place(context, from)
        val b = place(context, to)
        route(a, b)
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
        val found = runCatching { nominatim(query) }.getOrNull() ?: runCatching { android(context, query) }.getOrNull()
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

    @Suppress("DEPRECATION")
    private fun android(context: Context, query: String): Place? {
        if (!Geocoder.isPresent()) return null
        val a = Geocoder(context, Locale.FRANCE).getFromLocationName(query, 1)?.firstOrNull() ?: return null
        return Place(a.latitude, a.longitude, a.getAddressLine(0) ?: query)
    }

    // ---------- Itinéraire ----------

    private fun route(a: Place, b: Place): Trip {
        val key = "%.4f,%.4f;%.4f,%.4f".format(Locale.US, a.lat, a.lon, b.lat, b.lon)
        trips[key]?.let { return it.copy(from = a, to = b) }
        val url = "https://router.project-osrm.org/route/v1/driving/" +
            "%.6f,%.6f;%.6f,%.6f".format(Locale.US, a.lon, a.lat, b.lon, b.lat) + "?overview=false"
        val road = runCatching {
            val r = JSONObject(get(url)!!)
            if (r.optString("code") != "Ok") null
            else r.getJSONArray("routes").getJSONObject(0).let { Trip((it.getDouble("duration") / 60).roundToInt(), (it.getDouble("distance") / 1000).roundToInt(), a, b, true) }
        }.getOrNull()
        val crow = distanceKm(a, b)
        // Un itinéraire plus court que la ligne droite : points rattachés à de mauvaises routes (mer, autre continent)
        if (road != null && road.km >= crow * 0.9) { trips[key] = road; return road }
        if (crow > 1000) throw TravelException("Pas d'itinéraire en voiture entre ces deux lieux.")
        return crowFlies(a, b)
    }

    /** Sans itinéraire : distance à vol d'oiseau × 1,3, à 70 km/h de moyenne. */
    fun crowFlies(a: Place, b: Place): Trip {
        val km = distanceKm(a, b) * 1.3
        return Trip((km / 70.0 * 60).roundToInt(), km.roundToInt(), a, b, false)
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
