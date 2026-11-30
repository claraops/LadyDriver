package com.ladydriver.app.services

import com.ladydriver.app.utils.Constants
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

data class DirectionsResponse(
    val status: String?,
    val error_message: String?,
    val routes: List<Route>?
)

data class Route(
    val legs: List<Leg>?,
    val overview_polyline: Polyline?
)

data class Leg(
    val distance: TextValue?,
    val duration: TextValue?,
    val start_location: LatLng?,
    val end_location: LatLng?
)

data class Polyline(
    val points: String
)

data class TextValue(
    val text: String,
    val value: Int
)

data class LatLng(
    val lat: Double,
    val lng: Double
)

interface DirectionsApi {
    @GET("maps/api/directions/json")
    suspend fun getDirections(
        @Query("origin") origin: String,
        @Query("destination") destination: String,
        @Query("mode") mode: String = "driving",
        @Query("language") language: String = "fr",
        @Query("key") key: String = Constants.MAPS_WEB_API_KEY
    ): DirectionsResponse
}

object DirectionsService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        })
        .build()

    private val retrofit = Retrofit.Builder()
        .baseUrl("https://maps.googleapis.com/")
        .client(client)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val api: DirectionsApi = retrofit.create(DirectionsApi::class.java)
}
