package com.ladydriver.app.activities.passenger

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RadioButton
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.ladydriver.app.R
import com.ladydriver.app.data.MobileMoneyClient
import com.ladydriver.app.databinding.ActivityPaymentBinding
import com.ladydriver.app.models.Payment
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Écran de paiement : Orange Money, MTN MoMo ou espèces.
 *
 * Sécurité : l'application ne fait qu'initier la demande auprès du backend.
 * Aucun montant ni statut n'est écrit directement dans Firestore. Le statut
 * « réussi » est posé exclusivement par les Cloud Functions après confirmation
 * de l'opérateur.
 */
class PaymentActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_AUTHORIZE = "preauth"
        const val MODE_PAY = "pay"
    }

    private lateinit var binding: ActivityPaymentBinding
    private val repository = FirebaseRepository()

    private var rideId: String? = null
    private var driverId: String? = null
    private var estimatedPrice: Double = 0.0
    private var currentMethod: String = Constants.PAYMENT_METHOD_ORANGE
    private var mode: String = MODE_PAY

    private var listenJob: Job? = null
    private var pollJob: Job? = null
    private var completed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPaymentBinding.inflate(layoutInflater)
        setContentView(binding.root)

        rideId = intent.getStringExtra("ride_id")
        estimatedPrice = intent.getDoubleExtra("estimated_price", 0.0)
        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_PAY
        if (mode == MODE_AUTHORIZE) {
            binding.btnPay.text = "Autoriser le paiement"
            binding.tvStatus.text = "Aucun débit maintenant : le montant sera pré-autorisé puis capturé à la fin de la course."
            binding.tvStatus.visibility = View.VISIBLE
        }

        if (rideId.isNullOrBlank()) {
            Toast.makeText(this, "Aucun paiement en cours", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setupToolbar()
        loadRideDetails()
        setupPaymentSelection()
        setupPayButton()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun loadRideDetails() {
        binding.tvTotalAmount.text = Constants.formatAmount(estimatedPrice.coerceAtLeast(0.0))
        lifecycleScope.launch {
            val result = repository.getRideById(rideId!!)
            if (result.isSuccess) {
                val ride = result.getOrNull()
                driverId = ride?.chauffeuseId
                if (estimatedPrice <= 0.0) {
                    estimatedPrice = (ride?.prixFinal ?: ride?.prixEstime ?: 0.0).coerceAtLeast(0.0)
                    binding.tvTotalAmount.text = Constants.formatAmount(estimatedPrice)
                }
            }
        }
    }

    private fun setupPaymentSelection() {
        (binding.paymentMethodGroup.getChildAt(0) as? RadioButton)?.isChecked = true
        updatePhoneVisibility()
        binding.paymentMethodGroup.setOnCheckedChangeListener { _, _ ->
            updatePhoneVisibility()
        }
    }

    private fun updatePhoneVisibility() {
        val isCash = binding.paymentMethodGroup.checkedRadioButtonId == R.id.radioCash
        binding.cardPhone.visibility = if (isCash) View.GONE else View.VISIBLE
    }

    private fun selectedProvider(): String = when (binding.paymentMethodGroup.checkedRadioButtonId) {
        R.id.radioMtn -> Constants.PAYMENT_METHOD_MTN
        R.id.radioCash -> Constants.PAYMENT_METHOD_CASH
        else -> Constants.PAYMENT_METHOD_ORANGE
    }

    private fun setupPayButton() {
        binding.btnPay.setOnClickListener {
            if (completed) return@setOnClickListener

            currentMethod = selectedProvider()
            val isCash = currentMethod == Constants.PAYMENT_METHOD_CASH

            val phone = if (isCash) "" else normalizePhone(binding.etPhone.text?.toString().orEmpty())
            if (!isCash && phone == null) {
                binding.tilPhone.error = "Numéro invalide (ex. 6XX XXX XXX)"
                return@setOnClickListener
            }
            binding.tilPhone.error = null

            if (mode == MODE_AUTHORIZE) {
                authorizePayment(phone.orEmpty(), isCash)
            } else {
                payNow(phone.orEmpty(), isCash)
            }
        }
    }

    /** Avant la course : on ne fait que pré-autoriser, sans débit immédiat. */
    private fun authorizePayment(phone: String, isCash: Boolean) {
        setLoading(
            true,
            if (isCash) "Enregistrement du paiement en espèces…" else "Pré-autorisation en cours…"
        )
        lifecycleScope.launch {
            val result = MobileMoneyClient.authorizePayment(rideId!!, currentMethod, phone)
            result.onSuccess { response ->
                completed = true
                setLoading(false, null)
                val message = if (response.status == Constants.PAYMENT_STATUS_AUTHORIZED) {
                    "Paiement autorisé. Il sera débité à la fin de la course."
                } else {
                    response.message.ifBlank { "Moyen de paiement enregistré." }
                }
                Toast.makeText(this@PaymentActivity, message, Toast.LENGTH_LONG).show()
                setResult(RESULT_OK)
                finish()
            }.onFailure { error ->
                setLoading(false, error.message ?: "Pré-autorisation impossible")
            }
        }
    }

    /** Parcours historique (paiement après course) conservé pour compatibilité. */
    private fun payNow(phone: String, isCash: Boolean) {
        setLoading(
            true,
            if (isCash) "Enregistrement du paiement en espèces…" else "Envoi de la demande à l'opérateur…"
        )
        lifecycleScope.launch {
            val result = MobileMoneyClient.createPayment(rideId!!, currentMethod, phone)
            result.onSuccess { response ->
                if (isCash) {
                    openSuccessScreen(isCash = true, paymentId = response.paymentId)
                } else {
                    watchPayment(response.paymentId)
                }
            }.onFailure { error ->
                setLoading(false, null)
                Toast.makeText(
                    this@PaymentActivity,
                    error.message ?: "Impossible d'initier le paiement",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    /** Écoute le document payments/{paymentId} et interroge périodiquement le serveur. */
    private fun watchPayment(paymentId: String) {
        binding.tvStatus.text = "En attente de confirmation sur votre téléphone…"
        binding.tvStatus.visibility = View.VISIBLE

        listenJob?.cancel()
        listenJob = lifecycleScope.launch {
            repository.observePayment(paymentId).collect { payment -> handlePaymentUpdate(payment) }
        }

        pollJob?.cancel()
        pollJob = lifecycleScope.launch {
            repeat(40) {
                if (completed) return@launch
                delay(3000)
                if (completed) return@launch
                val status = MobileMoneyClient.checkPaymentStatus(paymentId).getOrNull()
                when (status) {
                    Constants.PAYMENT_STATUS_SUCCESS -> {
                        openSuccessScreen(isCash = false, paymentId = paymentId)
                        return@launch
                    }
                    Constants.PAYMENT_STATUS_FAILED,
                    Constants.PAYMENT_STATUS_EXPIRED -> {
                        setLoading(false, "Le paiement a échoué. Vous pouvez réessayer.")
                        return@launch
                    }
                }
            }
            if (!completed) {
                setLoading(false, "Délai dépassé. Vérifiez votre téléphone puis réessayez.")
            }
        }
    }

    private fun handlePaymentUpdate(payment: Payment?) {
        if (payment == null || completed) return
        when (payment.statut) {
            Constants.PAYMENT_STATUS_AUTHORIZED -> {
                setLoading(false, "Paiement autorisé. Il sera débité à la fin de la course.")
            }
            Constants.PAYMENT_STATUS_RELEASED -> {
                setLoading(false, "Autorisation levée : la course a été annulée.")
            }
            Constants.PAYMENT_STATUS_SUCCESS -> {
                openSuccessScreen(isCash = false, paymentId = payment.id.ifBlank { rideId!! })
            }
            Constants.PAYMENT_STATUS_FAILED -> {
                setLoading(false, payment.messageErreur.ifBlank { "Paiement refusé ou annulé." })
            }
            Constants.PAYMENT_STATUS_EXPIRED -> {
                setLoading(false, "Demande expirée. Vous pouvez réessayer.")
            }
            Constants.PAYMENT_STATUS_PROCESSING -> {
                binding.tvStatus.text = "Confirmation en cours…"
            }
        }
    }

    private fun openSuccessScreen(isCash: Boolean, paymentId: String) {
        if (completed) return
        completed = true
        stopWatching()
        startActivity(Intent(this, PaymentSuccessActivity::class.java).apply {
            putExtra("ride_id", rideId)
            putExtra("driver_id", driverId ?: "")
            putExtra("payment_id", paymentId)
            putExtra("amount", estimatedPrice)
            putExtra("method", currentMethod)
            putExtra("is_cash", isCash)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP
        })
        finish()
    }

    private fun setLoading(loading: Boolean, message: String?) {
        binding.btnPay.isEnabled = !loading
        binding.progressPayment.visibility = if (loading) View.VISIBLE else View.GONE
        if (message != null) {
            binding.tvStatus.text = message
            binding.tvStatus.visibility = View.VISIBLE
        }
    }

    private fun stopWatching() {
        listenJob?.cancel()
        listenJob = null
        pollJob?.cancel()
        pollJob = null
    }

    private fun normalizePhone(raw: String): String? {
        var digits = raw.filter { it.isDigit() }
        if (digits.startsWith("237")) digits = digits.substring(3)
        if (digits.startsWith("00237")) digits = digits.substring(5)
        return if (digits.length == 9 && digits.startsWith("6")) digits else null
    }

    override fun onDestroy() {
        stopWatching()
        super.onDestroy()
    }
}
