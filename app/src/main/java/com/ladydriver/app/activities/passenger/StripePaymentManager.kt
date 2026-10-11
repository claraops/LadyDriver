package com.ladydriver.app.activities.passenger

import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.ladydriver.app.utils.Constants
import com.stripe.android.PaymentConfiguration
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheetResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

class StripePaymentManager(
    private val activity: ComponentActivity,
    private val onCompleted: () -> Unit,
    private val onCancelled: () -> Unit,
    private val onFailed: (String) -> Unit
) {

    private val publishableKey = Constants.STRIPE_PUBLISHABLE_KEY
    private val backendUrl = Constants.STRIPE_BACKEND_URL

    val isConfigured: Boolean = publishableKey.isNotBlank() && backendUrl.isNotBlank()

    private var paymentSheet: PaymentSheet? = null

    fun present(amountCents: Long, rideId: String) {
        if (!isConfigured) {
            onFailed("Paiement par carte indisponible pour le moment")
            return
        }
        activity.lifecycleScope.launch {
            val clientSecret = requestClientSecret(amountCents, rideId)
            if (clientSecret == null) {
                onFailed("Impossible de preparer le paiement (backend indisponible)")
                return@launch
            }
            if (paymentSheet == null) {
                PaymentConfiguration.init(activity.applicationContext, publishableKey)
                paymentSheet = PaymentSheet(activity) { result ->
                    when (result) {
                        is PaymentSheetResult.Completed -> onCompleted()
                        PaymentSheetResult.Canceled -> onCancelled()
                        is PaymentSheetResult.Failed ->
                            onFailed(result.error.message ?: "Paiement echoue")
                    }
                }
            }
            paymentSheet?.presentWithPaymentIntent(clientSecret)
        }
    }

    private suspend fun requestClientSecret(amountCents: Long, rideId: String): String? {
        return withContext(Dispatchers.IO) {
            try {
                val client = OkHttpClient()
                val body = JSONObject()
                    .put("amount", amountCents)
                    .put("currency", "eur")
                    .put("rideId", rideId)
                    .toString()
                    .toRequestBody("application/json; charset=utf-8".toMediaType())
                val request = Request.Builder()
                    .url(backendUrl)
                    .post(body)
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val raw = response.body?.string().orEmpty()
                    JSONObject(raw).optString("clientSecret").takeIf { it.isNotBlank() }
                }
            } catch (e: Exception) {
                null
            }
        }
    }
}