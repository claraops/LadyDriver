package com.ladydriver.app.activities.passenger

import android.content.Intent
import android.os.Bundle
import android.widget.RadioButton
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.firebase.Timestamp
import com.ladydriver.app.R
import com.ladydriver.app.databinding.ActivityPaymentBinding
import com.ladydriver.app.models.Payment
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

class PaymentActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPaymentBinding
    private val repository = FirebaseRepository()
    private var rideId: String? = null
    private var driverId: String? = null
    private var estimatedPrice: Double = 0.0
    private var currentMethod: String = Constants.PAYMENT_METHOD_CARD
    private lateinit var stripePaymentManager: StripePaymentManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPaymentBinding.inflate(layoutInflater)
        setContentView(binding.root)

        rideId = intent.getStringExtra("ride_id")
        estimatedPrice = intent.getDoubleExtra("estimated_price", 0.0)

        setupToolbar()
        loadRideDetails()
        setupPaymentSelection()
        setupStripeManager()
        setupPayButton()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun loadRideDetails() {
        binding.tvTotalAmount.text = String.format("%.2f €", estimatedPrice.coerceAtLeast(0.0))
        lifecycleScope.launch {
            rideId?.let { id ->
                val result = repository.getRideById(id)
                if (result.isSuccess) {
                    driverId = result.getOrNull()?.chauffeuseId
                }
            }
        }
    }

    private fun setupPaymentSelection() {
        (binding.paymentMethodGroup.getChildAt(0) as? RadioButton)?.isChecked = true
    }

    private fun setupStripeManager() {
        stripePaymentManager = StripePaymentManager(
            activity = this,
            onCompleted = {
                Toast.makeText(this, "Paiement reussi", Toast.LENGTH_SHORT).show()
                finalizePayment(isCash = false, transactionId = "stripe_${rideId ?: ""}")
            },
            onCancelled = {
                binding.btnPay.isEnabled = true
                Toast.makeText(this, "Paiement annule", Toast.LENGTH_SHORT).show()
            },
            onFailed = { message ->
                binding.btnPay.isEnabled = true
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        )
    }

    private fun setupPayButton() {
        binding.btnPay.setOnClickListener {
            val selectedId = binding.paymentMethodGroup.checkedRadioButtonId
            currentMethod = when (selectedId) {
                R.id.radioCard -> Constants.PAYMENT_METHOD_CARD
                R.id.radioWallet -> Constants.PAYMENT_METHOD_WALLET
                R.id.radioCash -> Constants.PAYMENT_METHOD_CASH
                else -> Constants.PAYMENT_METHOD_CARD
            }
            val isCash = currentMethod == Constants.PAYMENT_METHOD_CASH

            if (rideId == null) {
                Toast.makeText(this, "Erreur : course introuvable", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (!isCash && currentMethod == Constants.PAYMENT_METHOD_CARD) {
                binding.btnPay.isEnabled = false
                if (stripePaymentManager.isConfigured) {
                    stripePaymentManager.present(
                        amountCents = Math.round(estimatedPrice.coerceAtLeast(0.0) * 100.0),
                        rideId = rideId!!
                    )
                } else {
                    Toast.makeText(this, "Mode demo : paiement par carte simule (Stripe non configure)", Toast.LENGTH_LONG).show()
                    finalizePayment(isCash = false, transactionId = "demo_${rideId ?: ""}")
                }
            } else {
                binding.btnPay.isEnabled = false
                finalizePayment(isCash = isCash, transactionId = "")
            }
        }
    }

    private fun finalizePayment(isCash: Boolean, transactionId: String) {
        lifecycleScope.launch {
            val currentUser = repository.getCurrentUser()
            if (currentUser == null) {
                binding.btnPay.isEnabled = true
                Toast.makeText(this@PaymentActivity, "Veuillez vous reconnecter", Toast.LENGTH_SHORT).show()
                return@launch
            }
            if (rideId == null) {
                binding.btnPay.isEnabled = true
                Toast.makeText(this@PaymentActivity, "Erreur : course introuvable", Toast.LENGTH_SHORT).show()
                return@launch
            }

            val paymentStatus = if (isCash) Constants.PAYMENT_STATUS_PENDING else Constants.PAYMENT_STATUS_SUCCESS

            val payment = Payment(
                rideId = rideId!!,
                passagerId = currentUser.uid,
                chauffeuseId = driverId ?: "",
                montant = estimatedPrice,
                montantChauffeur = estimatedPrice * (1 - Constants.PLATFORM_COMMISSION),
                commissionPlateforme = estimatedPrice * Constants.PLATFORM_COMMISSION,
                methode = currentMethod,
                statut = paymentStatus,
                transactionId = transactionId,
                dateCreation = Timestamp.now(),
                datePaiement = if (isCash) null else Timestamp.now()
            )

            val paymentResult = repository.createPayment(payment)
            if (paymentResult.isSuccess) {
                repository.updateRide(
                    rideId!!,
                    mapOf(
                        "prixFinal" to estimatedPrice,
                        "paiementId" to (paymentResult.getOrNull() ?: ""),
                        "paiementStatut" to paymentStatus
                    )
                )
                startActivity(Intent(this@PaymentActivity, PaymentSuccessActivity::class.java).apply {
                    putExtra("ride_id", rideId)
                    putExtra("driver_id", driverId ?: "")
                    putExtra("amount", estimatedPrice)
                    putExtra("method", currentMethod)
                    putExtra("is_cash", isCash)
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP
                })
                finish()
            } else {
                binding.btnPay.isEnabled = true
                Toast.makeText(this@PaymentActivity, "Paiement echoue : ${paymentResult.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
}