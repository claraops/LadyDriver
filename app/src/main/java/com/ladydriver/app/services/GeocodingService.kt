package com.ladydriver.app.services

import com.ladydriver.app.utils.Constants
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

data class GeocodeResponse(
    val status: String?,
    val results: List<GeocodeResult>?
)

data class GeocodeResult(
    val formatted_address: String?,
    val geometry: GeocodeGeometry?
)

data class GeocodeGeometry(
    val location: GeocodeLocation?
)

data class GeocodeLocation(
    val lat: Double,
    val lng: Double
)

interface GeocodingApi {
    @GET("maps/api/geocode/json")
    suspend fun reverseGeocode(
        @Query("latlng") latlng: String,
        @Query("language") language: String = "fr",
        @Query("key") key: String = Constants.MAPS_WEB_API_KEY
    ): GeocodeResponse

    @GET("maps/api/geocode/json")
    suspend fun forwardGeocode(
        @Query("address") address: String,
        @Query("language") language: String = "fr",
        @Query("key") key: String = Constants.MAPS_WEB_API_KEY
    ): GeocodeResponse
}

object GeocodingService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val retrofit = Retrofit.Builder()
        .baseUrl("https://maps.googleapis.com/")
        .client(client)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val api: GeocodingApi = retrofit.create(GeocodingApi::class.java)
}