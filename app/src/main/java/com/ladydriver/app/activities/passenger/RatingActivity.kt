package com.ladydriver.app.activities.passenger

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.firebase.Timestamp
import com.ladydriver.app.R
import com.ladydriver.app.databinding.ActivityRatingBinding
import com.ladydriver.app.models.Review
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

class RatingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRatingBinding
    private val repository = FirebaseRepository()
    private var rideId: String? = null
    private var driverId: String? = null
    private var selectedRating = 0
    private val stars = mutableListOf<TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRatingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        rideId = intent.getStringExtra("ride_id")
        driverId = intent.getStringExtra("driver_id")

        if (rideId == null || driverId == null) {
            Toast.makeText(this, "Erreur : course introuvable", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        loadRideDetails()
        setupStars()
        setupSubmit()
        setupSkip()
    }

    private fun setupSkip() {
        binding.btnSkip.setOnClickListener {
            val intent = Intent(this, PassengerHomeActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            }
            startActivity(intent)
            finish()
        }
    }

    private fun loadRideDetails() {
        lifecycleScope.launch {
            val driverResult = repository.getDriverData(driverId!!)
            if (driverResult.isSuccess) {
                binding.driverName.text = "Votre conducteur"
            }
            val rideResult = repository.getRideById(rideId!!)
            if (rideResult.isSuccess) {
                val ride = rideResult.getOrNull()!!
                binding.rideInfo.text = String.format(
                    "%.1f km · %d min · %s",
                    ride.distanceKm, ride.dureeEstimeeMinutes, Constants.formatAmount((ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0))
                )
            }
        }
    }

    private fun setupStars() {
        stars.addAll(listOf(
            binding.star1, binding.star2, binding.star3, binding.star4, binding.star5
        ))
        stars.forEachIndexed { index, star ->
            star.setOnClickListener { setRating(index + 1) }
        }
    }

    private fun setRating(rating: Int) {
        selectedRating = rating
        stars.forEachIndexed { index, star ->
            if (index < rating) {
                star.setTextColor(ContextCompat.getColor(this, R.color.blue_primary))
            } else {
                star.setTextColor(ContextCompat.getColor(this, R.color.gray_300))
            }
        }
        binding.ratingLabel.text = when (rating) {
            1 -> "Très insatisfait"
            2 -> "Insatisfait"
            3 -> "Correct"
            4 -> "Satisfait"
            5 -> "Excellent !"
            else -> ""
        }
        binding.btnSubmitRating.isEnabled = true
    }

    private fun setupSubmit() {
        binding.btnSubmitRating.setOnClickListener {
            val comment = binding.etComment.text.toString().trim()
            val review = Review(
                rideId = rideId!!,
                auteurId = repository.getCurrentUser()?.uid ?: "",
                destinataireId = driverId!!,
                note = selectedRating,
                commentaire = comment,
                dateCreation = Timestamp.now()
            )

            binding.btnSubmitRating.isEnabled = false
            binding.progressBar.visibility = android.view.View.VISIBLE

            lifecycleScope.launch {
                val result = repository.addReview(review)
                if (result.isSuccess) {
                    repository.updateDriverRating(driverId!!)
                    Toast.makeText(this@RatingActivity, "Merci pour votre avis !", Toast.LENGTH_SHORT).show()
                    val intent = Intent(this@RatingActivity, PassengerHomeActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    startActivity(intent)
                    finish()
                } else {
                    binding.btnSubmitRating.isEnabled = true
                    binding.progressBar.visibility = android.view.View.GONE
                    Toast.makeText(this@RatingActivity, "Erreur lors de l'envoi", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
