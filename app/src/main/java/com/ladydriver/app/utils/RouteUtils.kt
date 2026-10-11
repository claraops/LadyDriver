package com.ladydriver.app.utils

import android.util.Log
import com.google.android.gms.maps.model.LatLng
import com.ladydriver.app.services.DirectionsService
import com.ladydriver.app.services.RouteCoords
import com.ladydriver.app.services.RouteLatLng
import com.ladydriver.app.services.RouteLocation
import com.ladydriver.app.services.RoutesRequest
import com.ladydriver.app.services.RoutesService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class RouteInfo(
    val points: List<LatLng>,
    val durationMinutes: Int,
    val distanceKm: Double
)

object RouteUtils {

    /**
     * Dernière erreur de routage (null si le dernier appel a réussi).
     * Sert au diagnostic dans l'interface : affiché quand l'itinéraire ne
     * s'affiche pas.
     */
    @Volatile
    var lastError: String? = null
        private set

    /**
     * Retourne la liste des points de la route routiere reelle.
     * Essaie Google Directions, puis Routes API, puis OSRM : jamais une ligne
     * droite mensongere depart -> arrivee.
     */
    suspend fun fetchRoute(start: LatLng, end: LatLng): List<LatLng> {
        val google = runGoogleDirections(start, end)
        val googlePoints = google?.points.orEmpty()
        if (googlePoints.isNotEmpty()) return googlePoints
        val routes = runRoutesApi(start, end)
        val routesPoints = routes?.points.orEmpty()
        if (routesPoints.isNotEmpty()) return routesPoints
        return fetchOsrm(start, end)?.points ?: emptyList()
    }

    /**
     * Itineraire complet (points + duree + distance) ou null.
     * Google Directions, puis Routes API, puis OSRM.
     */
    suspend fun fetchRouteInfo(start: LatLng, end: LatLng): RouteInfo? {
        val google = runGoogleDirections(start, end)
        if (google != null) return google
        val routes = runRoutesApi(start, end)
        if (routes != null) return routes
        return fetchOsrm(start, end)
    }

    private suspend fun runGoogleDirections(start: LatLng, end: LatLng): RouteInfo? {
        val info = try {
            runDirections(start, end)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = "Directions: ${e.message}"
            Log.w("RouteUtils", "Directions error: ${e.message}")
            null
        }
        if (info != null) {
            lastError = null
        } else if (lastError == null) {
            lastError = "Directions: aucune route (clé refusée / API non activée ?)"
        }
        return info
    }

    private suspend fun runDirections(start: LatLng, end: LatLng): RouteInfo? {
        val res = DirectionsService.api.getDirections(
            origin = "${start.latitude},${start.longitude}",
            destination = "${end.latitude},${end.longitude}"
        )
        val route = res.routes?.firstOrNull()
        if (route == null) {
            val msg = "Directions: ${res.status ?: "vide"}" +
                (res.error_message?.take(140)?.let { " - $it" } ?: "")
            lastError = msg
            Log.w("RouteUtils", msg)
            return null
        }
        val encoded = route.overview_polyline?.points
        if (encoded.isNullOrEmpty()) {
            lastError = "Directions: response sans geometry"
            Log.w("RouteUtils", lastError!!)
            return null
        }
        val points = decodePolyline(encoded)
        val leg = route.legs?.firstOrNull()
        val durationMinutes = ((leg?.duration?.value ?: 0) / 60).coerceAtLeast(1)
        val distanceKm = (leg?.distance?.value ?: 0) / 1000.0
        return RouteInfo(points, durationMinutes, distanceKm)
    }

    /**
     * Routes API (Google Maps Platform moderne, remplace peu a peu l'ancienne
     * Directions API). Authentification via l'en-tete X-Goog-Api-Key.
     * Response : routes[0].polyline.encodedPolyline, duration = "1234s".
     */
    private suspend fun runRoutesApi(start: LatLng, end: LatLng): RouteInfo? {
        val info = try {
            val res = RoutesService.api.computeRoutes(
                fieldMask = "routes.duration,routes.distanceMeters,routes.polyline.encodedPolyline",
                body = RoutesRequest(
                    origin = RouteLocation(RouteLatLng(RouteCoords(start.latitude, start.longitude))),
                    destination = RouteLocation(RouteLatLng(RouteCoords(end.latitude, end.longitude)))
                )
            )
            val route = res.routes?.firstOrNull()
            if (route == null) {
                lastError = "Routes API: aucune route"
                Log.w("RouteUtils", lastError!!)
                return null
            }
            val encoded = route.polyline?.encodedPolyline
            if (encoded.isNullOrEmpty()) {
                lastError = "Routes API: response sans geometry"
                Log.w("RouteUtils", lastError!!)
                return null
            }
            val points = decodePolyline(encoded)
            val durationMinutes = (route.duration?.removeSuffix("s")?.toDoubleOrNull()
                ?.let { (it / 60).toInt() } ?: 1).coerceAtLeast(1)
            val distanceKm = (route.distanceMeters ?: 0) / 1000.0
            RouteInfo(points, durationMinutes, distanceKm)
        } catch (e: CancellationException) {
            throw e
        } catch (e: retrofit2.HttpException) {
            val detail = try {
                e.response()?.errorBody()?.string()?.let { body ->
                    JSONObject(body).optJSONObject("error")?.optString("message") ?: body
                }
            } catch (_: Exception) {
                null
            }
            lastError = "Routes API HTTP ${e.code()}: ${detail?.take(160) ?: e.message}"
            Log.w("RouteUtils", lastError!!)
            null
        } catch (e: Exception) {
            lastError = "Routes API: ${e.message?.take(140) ?: "erreur réseau"}"
            Log.w("RouteUtils", "Routes API error: ${e.message}")
            null
        }
        if (info != null) lastError = null
        return info
    }

    /**
     * Routage de secours via OSRM (aucune cle requise), avec plusieurs miroirs
     * publics : si l'un est down/bloque, le suivant prend le relais.
     * Response : routes[0].geometry.coordinates = [[lng, lat], ...]
     */
    private val OSRM_HOSTS = listOf(
        "https://router.project-osrm.org",
        "https://routing.openstreetmap.de/routed-car"
    )

    private suspend fun fetchOsrm(start: LatLng, end: LatLng): RouteInfo? {
        for (host in OSRM_HOSTS) {
            val info = fetchOsrmFromHost(host, start, end)
            if (info != null) {
                lastError = null
                return info
            }
            Log.w("RouteUtils", "OSRM host indisponible: $host")
            lastError = "OSRM indisponible: $host"
        }
        return null
    }

    private suspend fun fetchOsrmFromHost(host: String, start: LatLng, end: LatLng): RouteInfo? =
        withContext(Dispatchers.IO) {
            val url = URL(
                "$host/route/v1/driving/" +
                    "${start.longitude},${start.latitude};${end.longitude},${end.latitude}" +
                    "?overview=full&geometries=geojson&steps=false"
            )
        try {
            val connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 20000
            connection.readTimeout = 20000
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    Log.w("RouteUtils", "OSRM HTTP ${connection.responseCode}")
                    return@withContext null
                }
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val root = JSONObject(body)
                if (root.optString("code") != "Ok") return@withContext null
                val route = root.optJSONArray("routes")?.optJSONObject(0) ?: return@withContext null
                val coords = route.optJSONObject("geometry")?.optJSONArray("coordinates")
                val points = mutableListOf<LatLng>()
                if (coords != null) {
                    for (i in 0 until coords.length()) {
                        val pair = coords.optJSONArray(i) ?: continue
                        if (pair.length() >= 2) points.add(LatLng(pair.getDouble(1), pair.getDouble(0)))
                    }
                }
                if (points.isEmpty()) return@withContext null
                val leg = route.optJSONArray("legs")?.optJSONObject(0)
                val durationSec = leg?.optDouble("duration") ?: 0.0
                val distanceM = leg?.optDouble("distance") ?: 0.0
                RouteInfo(points, (durationSec / 60.0).toInt().coerceAtLeast(1), distanceM / 1000.0)
            } finally {
                connection.disconnect()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("RouteUtils", "OSRM error: ${e.message}")
            null
        }
    }

    /** Indice du point de l'itineraire le plus proche de [point], avec la distance en km. */
    fun nearestPointIndex(points: List<LatLng>, point: LatLng): Pair<Int, Double> {
        if (points.isEmpty()) return 0 to Double.MAX_VALUE
        var bestIndex = 0
        var bestDistance = Double.MAX_VALUE
        for (i in points.indices) {
            val d = distanceKm(points[i], point)
            if (d < bestDistance) {
                bestDistance = d
                bestIndex = i
            }
        }
        return bestIndex to bestDistance
    }

    fun distanceKm(a: LatLng, b: LatLng): Double {
        val R = 6371.0
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLng = Math.toRadians(b.longitude - a.longitude)
        val s = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(a.latitude)) * Math.cos(Math.toRadians(b.latitude)) *
                Math.sin(dLng / 2) * Math.sin(dLng / 2)
        return R * 2 * Math.atan2(Math.sqrt(s), Math.sqrt(1 - s))
    }

    private fun decodePolyline(encoded: String): List<LatLng> {
        val poly = mutableListOf<LatLng>()
        var index = 0
        var lat = 0
        var lng = 0

        while (index < encoded.length) {
            var sum = 0
            var shift = 0
            var byte: Int
            do {
                byte = encoded[index++].code - 63
                sum = sum or (byte and 0x1f shl shift)
                shift += 5
            } while (byte >= 0x20)
            val dlat = if (sum and 1 != 0) (sum shr 1).inv() else sum shr 1
            lat += dlat

            sum = 0
            shift = 0
            do {
                byte = encoded[index++].code - 63
                sum = sum or (byte and 0x1f shl shift)
                shift += 5
            } while (byte >= 0x20)
            val dlng = if (sum and 1 != 0) (sum shr 1).inv() else sum shr 1
            lng += dlng

            poly.add(LatLng(lat / 1e5, lng / 1e5))
        }
        return poly
    }
}