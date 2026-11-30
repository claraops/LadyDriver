package com.ladydriver.app.data

import com.google.firebase.auth.FirebaseAuth
import com.ladydriver.app.models.VehicleType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Catalogue dynamique servi par la Cloud Function `getCatalog`.
 * Le client n'a pas besoin de lire la collection `config` directement.
 */
object CatalogClient {

    private const val ENDPOINT =
        "https://us-central1-uberkms-b05fa.cloudfunctions.net/getCatalog"

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val JSON = "application/json; charset=utf-8".toMediaType()

    suspend fun getVehicleTypes(): List<VehicleType> = withContext(Dispatchers.IO) {
        val user = FirebaseAuth.getInstance().currentUser ?: return@withContext emptyList()
        val token = user.getIdToken(false).await().token ?: return@withContext emptyList()
        val body = "{\"data\":{}}".toRequestBody(JSON)
        val request = Request.Builder()
            .url(ENDPOINT)
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Content-Type", "application/json")
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext emptyList()
            val root = JSONObject(response.body?.string().orEmpty())
            val types = root.optJSONObject("result")?.optJSONArray("vehicleTypes")
                ?: return@withContext emptyList()
            (0 until types.length()).mapNotNull { i ->
                val item = types.optJSONObject(i) ?: return@mapNotNull null
                val id = item.optString("id")
                if (id.isBlank()) return@mapNotNull null
                VehicleType(
                    id = id,
                    name = item.optString("name").ifBlank { id },
                    iconRes = iconFor(id),
                    basePrice = item.optDouble("basePrice", 0.0),
                    pricePerKm = item.optDouble("pricePerKm", 0.0),
                    seats = item.optInt("seats", 4),
                    etaMinutes = item.optInt("etaMinutes", 5)
                )
            }
        }
    }

    private fun iconFor(id: String): Int = when (id.lowercase()) {
        "berline" -> com.ladydriver.app.R.drawable.bmw
        else -> com.ladydriver.app.R.drawable.ic_car_berline
    }
}
