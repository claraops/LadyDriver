package com.ladydriver.app.activities.driver

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.firebase.Timestamp
import com.ladydriver.app.R
import com.ladydriver.app.databinding.ActivityRatingBinding
import com.ladydriver.app.models.Review
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

class DriverRatingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRatingBinding
    private val repository = FirebaseRepository()
    private var rideId: String? = null
    private var passengerId: String? = null
    private var selectedRating = 0
    private val stars = mutableListOf<TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRatingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        rideId = intent.getStringExtra("ride_id")
        passengerId = intent.getStringExtra("passenger_id")

        if (rideId == null || passengerId == null) {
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
            goToDriverHome()
        }
    }

    private fun goToDriverHome() {
        val intent = Intent(this, DriverMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(intent)
        finish()
    }

    private fun loadRideDetails() {
        lifecycleScope.launch {
            val userResult = repository.getUserData(passengerId!!)
            if (userResult.isSuccess) {
                val user = userResult.getOrNull()!!
                binding.driverName.text = "Avec ${user.prenom} ${user.nom}"
            }
            val rideResult = repository.getRideById(rideId!!)
            if (rideResult.isSuccess) {
                val ride = rideResult.getOrNull()!!
                binding.tvPrice.text = Constants.formatAmount((ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0))
                binding.rideInfo.text = String.format(
                    "%.1f km · %d min",
                    ride.distanceKm, ride.dureeEstimeeMinutes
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
            5 -> "Excellente passagère !"
            else -> ""
        }
        binding.btnSubmitRating.isEnabled = true
    }

    private fun setupSubmit() {
        binding.btnSubmitRating.setOnClickListener {
            val comment = binding.etComment.text.toString().trim()
            lifecycleScope.launch {
                if (repository.hasReviewForRideAndAuthor(rideId!!, repository.getCurrentUser()?.uid ?: "")) {
                    Toast.makeText(this@DriverRatingActivity, "Avis déjà envoyé pour cette course", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val review = Review(
                    rideId = rideId!!,
                    auteurId = repository.getCurrentUser()?.uid ?: "",
                    destinataireId = passengerId!!,
                    note = selectedRating,
                    commentaire = comment,
                    dateCreation = Timestamp.now()
                )

                binding.btnSubmitRating.isEnabled = false
                binding.progressBar.visibility = View.VISIBLE

                val result = repository.addReview(review)
                if (result.isSuccess) {
                    repository.updatePassengerRating(passengerId!!)
                    Toast.makeText(this@DriverRatingActivity, "Merci pour votre avis !", Toast.LENGTH_SHORT).show()
                    goToDriverHome()
                } else {
                    binding.btnSubmitRating.isEnabled = true
                    binding.progressBar.visibility = View.GONE
                    Toast.makeText(this@DriverRatingActivity, "Erreur lors de l'envoi", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}