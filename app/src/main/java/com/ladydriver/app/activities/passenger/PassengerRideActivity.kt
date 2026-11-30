package com.ladydriver.app.activities.passenger

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.ladydriver.app.databinding.ActivityPassengerRideBinding
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import com.ladydriver.app.utils.ReverseGeocodingUtils
import kotlinx.coroutines.launch

class PassengerRideActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPassengerRideBinding
    private val repository = FirebaseRepository()
    private var rideId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPassengerRideBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        rideId = intent.getStringExtra("ride_id")
        if (rideId == null) {
            Toast.makeText(this, "Course introuvable", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        loadRideDetails()
        setupCancelButton()
    }

    private fun loadRideDetails() {
        lifecycleScope.launch {
            val ride = repository.getRideById(rideId!!)
            if (ride.isSuccess) {
                val r = ride.getOrNull()!!
                binding.tvDepart.text = ReverseGeocodingUtils.formatDisplayAddress(r.depart.adresse, r.depart.lat, r.depart.lng)
                binding.tvArrivee.text = ReverseGeocodingUtils.formatDisplayAddress(r.arrivee.adresse, r.arrivee.lat, r.arrivee.lng)
                binding.tvPrice.text = Constants.formatAmount((r.prixFinal ?: r.prixEstime).coerceAtLeast(0.0))
                val rideStatus = when (r.statut) {
                    Constants.RIDE_STATUS_WAITING -> "En attente de chauffeur"
                    Constants.RIDE_STATUS_ACCEPTED -> "Acceptée"
                    Constants.RIDE_STATUS_STARTED -> "En cours"
                    Constants.RIDE_STATUS_COMPLETED -> "Terminée"
                    Constants.RIDE_STATUS_CANCELLED -> "Annulée"
                    else -> r.statut
                }
                val paymentStatus = when (r.paiementStatut) {
                    Constants.PAYMENT_STATUS_AUTHORIZED -> " · paiement pré-autorisé"
                    Constants.PAYMENT_STATUS_SUCCESS -> " · payé"
                    Constants.PAYMENT_STATUS_RELEASED -> " · paiement libéré"
                    Constants.PAYMENT_STATUS_FAILED -> " · paiement refusé"
                    Constants.PAYMENT_STATUS_PENDING -> " · à payer en espèces"
                    else -> ""
                }
                binding.tvStatus.text = rideStatus + paymentStatus
            } else {
                Toast.makeText(this@PassengerRideActivity, "Erreur chargement", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupCancelButton() {
        binding.btnCancelRide.setOnClickListener {
            lifecycleScope.launch {
                val result = repository.cancelRide(rideId!!, "Annulée par passager", "passager")
                if (result.isSuccess) {
                    Toast.makeText(this@PassengerRideActivity, "Course annulée", Toast.LENGTH_SHORT).show()
                    finish()
                } else {
                    Toast.makeText(this@PassengerRideActivity, "Impossible d'annuler", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
