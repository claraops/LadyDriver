package com.ladydriver.app.activities.passenger

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.ladydriver.app.databinding.ActivityPaymentSuccessBinding
import com.ladydriver.app.utils.Constants

class PaymentSuccessActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPaymentSuccessBinding
    private var rideId: String? = null
    private var driverId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPaymentSuccessBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val amount = intent.getDoubleExtra("amount", 0.0)
        val method = intent.getStringExtra("method") ?: "Mobile Money"
        val isCash = intent.getBooleanExtra("is_cash", false)
        rideId = intent.getStringExtra("ride_id")
        driverId = intent.getStringExtra("driver_id")

        binding.tvAmount.text = Constants.formatAmount(amount.coerceAtLeast(0.0))
        binding.tvMethod.text = when (method) {
            Constants.PAYMENT_METHOD_CASH -> "Espèces"
            Constants.PAYMENT_METHOD_ORANGE -> "Orange Money"
            Constants.PAYMENT_METHOD_MTN -> "MTN MoMo"
            else -> method
        }

        if (isCash) {
            binding.tvPaymentInfo.text = "Vous paierez en espèces à la fin de la course"
            binding.tvStatus.text = "À payer en espèces"
            binding.tvStatus.setTextColor(android.graphics.Color.parseColor("#F59E0B"))
        } else {
            binding.tvStatus.text = "Payé"
            binding.tvStatus.setTextColor(android.graphics.Color.parseColor("#10B981"))
        }

        binding.btnBackHome.setOnClickListener {
            val intent = Intent(this, PassengerHomeActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            }
            startActivity(intent)
            finish()
        }

        binding.btnRate.setOnClickListener {
            val ratingId = rideId
            val ratingDriver = driverId
            if (ratingId != null && ratingDriver != null) {
                startActivity(Intent(this, RatingActivity::class.java).apply {
                    putExtra("ride_id", ratingId)
                    putExtra("driver_id", ratingDriver)
                })
            }
            finish()
        }
    }
}
