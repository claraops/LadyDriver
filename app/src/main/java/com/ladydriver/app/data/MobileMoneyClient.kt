package com.ladydriver.app.data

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
import java.util.concurrent.TimeUnit

/**
 * Client HTTP vers les Cloud Functions de paiement.
 *
 * L'application n'appelle JAMAIS Orange Money ou MTN MoMo directement : elle
 * envoie sa requête au backend Firebase, qui seul détient les secrets
 * opérateurs et recalcule les montants.
 */
object MobileMoneyClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val JSON = "application/json; charset=utf-8".toMediaType()

    data class CreatePaymentResult(
        val paymentId: String,
        val status: String,
        val message: String
    )

    data class PayoutResult(
        val payoutId: String,
        val status: String,
        val message: String
    )

    data class AuthorizePaymentResult(
        val paymentId: String,
        val status: String,
        val message: String
    )

    private suspend fun post(endpoint: String, body: JSONObject): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            try {
                val token = FirebaseAuth.getInstance().currentUser
                    ?.getIdToken(false)
                    ?.await()
                    ?.token
                    ?: return@withContext Result.failure(Exception("Utilisateur non connecté"))

                val request = Request.Builder()
                    .url("${Constants.MOBILE_MONEY_BACKEND_URL}/$endpoint")
                    .addHeader("Authorization", "Bearer $token")
                    .post(body.toString().toRequestBody(JSON))
                    .build()

                client.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    val json = if (raw.isBlank()) JSONObject() else JSONObject(raw)
                    if (!response.isSuccessful) {
                        val message = json.optString("error")
                            .ifBlank { "Erreur serveur (${response.code})" }
                        return@withContext Result.failure(Exception(message))
                    }
                    Result.success(json)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Crée (ou reprend) un paiement pour une course.
     * @param provider "orange", "mtn" ou "especes".
     */
    suspend fun createPayment(
        rideId: String,
        provider: String,
        phoneNumber: String
    ): Result<CreatePaymentResult> {
        val body = JSONObject().apply {
            put("rideId", rideId)
            put("provider", provider)
            put("phoneNumber", phoneNumber)
        }
        return post(Constants.ENDPOINT_CREATE_PAYMENT, body).map { json ->
            CreatePaymentResult(
                paymentId = json.optString("paymentId"),
                status = json.optString("status", Constants.PAYMENT_STATUS_PENDING),
                message = json.optString("message")
            )
        }
    }

    /**
     * Pré-autorise le montant avant la course : aucun débit, aucune écriture
     * comptable tant que la chauffeuse n'a pas capturé le paiement.
     */
    suspend fun authorizePayment(
        rideId: String,
        provider: String,
        phoneNumber: String
    ): Result<AuthorizePaymentResult> {
        val body = JSONObject().apply {
            put("rideId", rideId)
            put("provider", provider)
            put("phoneNumber", phoneNumber)
        }
        return post(Constants.ENDPOINT_AUTHORIZE_PAYMENT, body).map { json ->
            AuthorizePaymentResult(
                paymentId = json.optString("paymentId"),
                status = json.optString("status", Constants.PAYMENT_STATUS_AUTHORIZED),
                message = json.optString("message")
            )
        }
    }

    /** Capture le paiement à la fin de la course (appelé par la chauffeuse). */
    suspend fun capturePayment(rideId: String): Result<String> {
        val body = JSONObject().apply { put("rideId", rideId) }
        return post(Constants.ENDPOINT_CAPTURE_PAYMENT, body).map { json ->
            json.optString("status", Constants.PAYMENT_STATUS_SUCCESS)
        }
    }

    /** Libère une autorisation non capturée après annulation. */
    suspend fun releasePayment(rideId: String): Result<String> {
        val body = JSONObject().apply { put("rideId", rideId) }
        return post(Constants.ENDPOINT_RELEASE_PAYMENT, body).map { json ->
            json.optString("status", Constants.PAYMENT_STATUS_RELEASED)
        }
    }

    /** Demande au serveur de vérifier le statut réel auprès de l'opérateur. */
    suspend fun checkPaymentStatus(paymentId: String): Result<String> {
        val body = JSONObject().apply { put("paymentId", paymentId) }
        return post(Constants.ENDPOINT_CHECK_PAYMENT, body).map { json ->
            json.optString("status", Constants.PAYMENT_STATUS_PENDING)
        }
    }

    /** Demande un reversement des gains (chauffeuse). */
    suspend fun requestPayout(
        amount: Double,
        provider: String,
        phoneNumber: String
    ): Result<PayoutResult> {
        val body = JSONObject().apply {
            put("amount", amount)
            put("provider", provider)
            put("phoneNumber", phoneNumber)
        }
        return post(Constants.ENDPOINT_REQUEST_PAYOUT, body).map { json ->
            PayoutResult(
                payoutId = json.optString("payoutId"),
                status = json.optString("status", Constants.PAYOUT_STATUS_PENDING),
                message = json.optString("message")
            )
        }
    }

    /** Vérifie le statut d'un reversement. */
    suspend fun checkPayoutStatus(payoutId: String): Result<String> {
        val body = JSONObject().apply { put("payoutId", payoutId) }
        return post(Constants.ENDPOINT_CHECK_PAYOUT, body).map { json ->
            json.optString("status", Constants.PAYOUT_STATUS_PENDING)
        }
    }

    /**
     * Confirme, côté chauffeuse, qu'elle a bien reçu les espèces.
     * Le serveur vérifie qu'elle est bien la chauffeuse de la course : le
     * passager ne peut jamais confirmer un paiement en espèces.
     */
    suspend fun confirmCashPayment(paymentId: String): Result<String> {
        val body = JSONObject().apply { put("paymentId", paymentId) }
        return post(Constants.ENDPOINT_CONFIRM_CASH, body).map { json ->
            json.optString("status", Constants.PAYMENT_STATUS_SUCCESS)
        }
    }
}
