package com.ladydriver.app.services

import com.ladydriver.app.utils.Constants
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

// ========== Requête Routes API (Google Maps Platform - format moderne) ==========
// POST https://routes.googleapis.com/directions/v2:computeRoutes
// Authentification : en-tete X-Goog-Api-Key (et non ?key= comme l'ancienne Directions API)

data class RouteCoords(val latitude: Double, val longitude: Double)
data class RouteLatLng(val latLng: RouteCoords)
data class RouteLocation(val location: RouteLatLng)

data class RoutesRequest(
    val origin: RouteLocation,
    val destination: RouteLocation,
    val travelMode: String = "DRIVE",
    val units: String = "METRIC",
    val languageCode: String = "fr"
)

// ========== Réponse Routes API ==========
// routes[0].duration = "1234s", distanceMeters = 12345,
// polyline.encodedPolyline = polyline encodé (décodé par RouteUtils.decodePolyline)

data class RoutesPolyline(val encodedPolyline: String?)

data class RoutesRoute(
    val duration: String?,
    val distanceMeters: Long?,
    val polyline: RoutesPolyline?
)

data class RoutesResponse(val routes: List<RoutesRoute>?)

interface RoutesApi {
    @POST("directions/v2:computeRoutes")
    suspend fun computeRoutes(
        @Header("X-Goog-Api-Key") key: String = Constants.MAPS_WEB_API_KEY,
        @Header("X-Goog-FieldMask") fieldMask: String,
        @Body body: RoutesRequest
    ): RoutesResponse
}

object RoutesService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()

    private val retrofit = Retrofit.Builder()
        .baseUrl("https://routes.googleapis.com/")
        .client(client)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val api: RoutesApi = retrofit.create(RoutesApi::class.java)
}