package com.ladydriver.app.activities.rating

import android.content.Intent
import android.os.Bundle
import android.view.View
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

class RatingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRatingBinding
    private val repository = FirebaseRepository()
    private var selectedRating = 0
    private val selectedTags = mutableListOf<String>()
    private var rideId: String? = null
    private var driverId: String? = null

    private val tags = listOf("Conduite agréable", "Ponctuelle", "Véhicule propre", "Très aimable", "Trajet rapide", "Musique agréable")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRatingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        rideId = intent.getStringExtra("ride_id")
        driverId = intent.getStringExtra("driver_id")

        if (rideId == null) {
            Toast.makeText(this, "Erreur : course introuvable", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        loadRideDetails()
        setupRating()
        setupTags()
        setupSubmit()
        binding.btnSkip.setOnClickListener { finish() }
    }

    private fun loadRideDetails() {
        lifecycleScope.launch {
            val rideResult = repository.getRideById(rideId!!)
            if (rideResult.isSuccess) {
                val ride = rideResult.getOrNull()!!
                binding.tvPrice.text = Constants.formatAmount((ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0))
                binding.rideInfo.text = String.format("%.1f km · %d min", ride.distanceKm, ride.dureeEstimeeMinutes)
                if (driverId.isNullOrBlank()) driverId = ride.chauffeuseId
            }
            driverId?.let { did ->
                val driverResult = repository.getDriverData(did)
                if (driverResult.isSuccess) {
                    val driver = driverResult.getOrNull()
                    if (driver != null && driver.nomComplet.isNotBlank()) {
                        binding.driverName.text = "Avec ${driver.nomComplet}"
                    }
                }
            }
        }
    }

    private fun setupRating() {
        val stars = listOf(binding.star1, binding.star2, binding.star3, binding.star4, binding.star5)
        stars.forEachIndexed { index, star ->
            star.setOnClickListener {
                selectedRating = index + 1
                updateStars()
            }
        }
    }

    private fun updateStars() {
        val stars = listOf(binding.star1, binding.star2, binding.star3, binding.star4, binding.star5)
        stars.forEachIndexed { index, star ->
            star.setTextColor(ContextCompat.getColor(this, R.color.warning))
            if (index >= selectedRating) {
                star.setTextColor(ContextCompat.getColor(this, R.color.gray_300))
            }
        }
        binding.ratingLabel.text = when (selectedRating) {
            1 -> "Très insatisfaite"
            2 -> "Insatisfaite"
            3 -> "Correct"
            4 -> "Satisfaite"
            5 -> "Excellente chauffeur !"
            else -> ""
        }
        if (selectedRating > 0) {
            binding.layoutTags.visibility = View.VISIBLE
            binding.layoutComment.visibility = View.VISIBLE
        }
    }

    private fun setupTags() {
        val tagViews = listOf(binding.tag1, binding.tag2, binding.tag3, binding.tag4, binding.tag5, binding.tag6)
        tagViews.forEachIndexed { index, tag ->
            tag.text = tags[index]
            tag.setOnClickListener {
                if (selectedTags.contains(tags[index])) {
                    selectedTags.remove(tags[index])
                    tag.setBackgroundColor(ContextCompat.getColor(this, R.color.gray_100))
                    tag.setTextColor(ContextCompat.getColor(this, R.color.on_surface_secondary))
                } else {
                    selectedTags.add(tags[index])
                    tag.setBackgroundColor(ContextCompat.getColor(this, R.color.brand_primary))
                    tag.setTextColor(android.graphics.Color.WHITE)
                }
            }
        }
    }

    private fun setupSubmit() {
        binding.btnSubmitRating.isEnabled = false
        binding.btnSubmitRating.alpha = 0.5f

        binding.btnSubmitRating.setOnClickListener {
            if (selectedRating == 0) return@setOnClickListener
            val comment = binding.etComment.text.toString().trim()
            val auteurId = repository.getCurrentUser()?.uid ?: ""
            lifecycleScope.launch {
                if (repository.hasReviewForRideAndAuthor(rideId!!, auteurId)) {
                    Toast.makeText(this@RatingActivity, "Avis déjà envoyé pour cette course", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val review = Review(
                    rideId = rideId!!,
                    auteurId = auteurId,
                    destinataireId = driverId ?: "",
                    note = selectedRating,
                    tags = selectedTags.joinToString(","),
                    commentaire = comment,
                    dateCreation = Timestamp.now()
                )

                binding.btnSubmitRating.isEnabled = false
                binding.progressBar.visibility = View.VISIBLE

                val result = repository.addReview(review)
                if (result.isSuccess) {
                    driverId?.let { repository.updateDriverRating(it) }
                    Toast.makeText(this@RatingActivity, "Merci pour votre avis !", Toast.LENGTH_SHORT).show()
                    goHome()
                } else {
                    binding.btnSubmitRating.isEnabled = true
                    binding.progressBar.visibility = View.GONE
                    Toast.makeText(this@RatingActivity, "Erreur lors de l'envoi", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun goHome() {
        val intent = Intent(this, com.ladydriver.app.activities.passenger.PassengerHomeActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(intent)
        finish()
    }
}