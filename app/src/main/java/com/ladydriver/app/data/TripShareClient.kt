package com.ladydriver.app.data

import android.content.Context
import android.net.Uri
import com.google.firebase.auth.FirebaseAuth
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Création, mémorisation et révocation d'un lien de suivi public à token opaque. */
object TripShareClient {

    private const val PREFS_NAME = "ladydriver_trip_shares"
    private const val PREFIX = "link_"

    private val client = OkHttpClient()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun createLink(rideId: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val idToken = FirebaseAuth.getInstance().currentUser
                ?.getIdToken(false)?.await()?.token
                ?: return@withContext Result.failure(IllegalStateException("Session expirée, reconnectez-vous."))

            val request = Request.Builder()
                .url("${Constants.MOBILE_MONEY_BACKEND_URL}/createTripShareLink")
                .header("Authorization", "Bearer $idToken")
                .post(JSONObject().put("rideId", rideId).toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val message = runCatching { JSONObject(body).optString("error") }
                        .getOrDefault("Impossible de créer le lien de suivi.")
                    return@withContext Result.failure(IllegalStateException(message.ifBlank { "Erreur serveur" }))
                }
                val url = JSONObject(body).optString("url")
                if (url.isBlank()) Result.failure(IllegalStateException("Lien de suivi vide."))
                else Result.success(url)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun revokeLink(url: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val token = tokenFromUrl(url)
                ?: return@withContext Result.failure(IllegalStateException("Lien de suivi invalide."))
            val idToken = FirebaseAuth.getInstance().currentUser
                ?.getIdToken(false)?.await()?.token
                ?: return@withContext Result.failure(IllegalStateException("Session expirée, reconnectez-vous."))

            val request = Request.Builder()
                .url("${Constants.MOBILE_MONEY_BACKEND_URL}/revokeTripShare")
                .header("Authorization", "Bearer $idToken")
                .post(JSONObject().put("token", token).toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val message = runCatching { JSONObject(body).optString("error") }
                        .getOrDefault("Impossible de révoquer le lien.")
                    return@withContext Result.failure(IllegalStateException(message.ifBlank { "Erreur serveur" }))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun tokenFromUrl(url: String): String? = runCatching {
        Uri.parse(url).getQueryParameter("token")?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun saveLink(context: Context, rideId: String, url: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(PREFIX + rideId, url).apply()
    }

    fun savedLink(context: Context, rideId: String): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(PREFIX + rideId, null)?.takeIf { it.isNotBlank() }

    fun clearLink(context: Context, rideId: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().remove(PREFIX + rideId).apply()
    }
}
