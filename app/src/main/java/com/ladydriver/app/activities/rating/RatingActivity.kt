package com.ladydriver.app.activities.rating

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.ladydriver.app.databinding.ActivityRatingBinding
import com.ladydriver.app.repository.FirebaseRepository
import kotlinx.coroutines.launch

class RatingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRatingBinding
    private val repository = FirebaseRepository()
    private var selectedRating = 0
    private var selectedTags = mutableListOf<String>()

    private val tags = listOf("Conduite agréable", "Ponctuelle", "Véhicule propre", "Très aimable", "Trajet rapide", "Musique agréable")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRatingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val rideId = intent.getStringExtra("ride_id") ?: ""
        val price = intent.getDoubleExtra("price", 0.0)

        binding.tvPrice.text = String.format("%.2f €", price.coerceAtLeast(0.0))
        setupRating()
        setupTags()
        setupSubmit(rideId)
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
            if (index < selectedRating) {
                star.setTextColor(android.graphics.Color.parseColor("#FBBF24"))
            } else {
                star.setTextColor(android.graphics.Color.parseColor("#D1D5DB"))
            }
        }
        if (selectedRating > 0) {
            binding.layoutTags.visibility = android.view.View.VISIBLE
            binding.layoutComment.visibility = android.view.View.VISIBLE
        }
    }

    private fun setupTags() {
        val tagViews = listOf(binding.tag1, binding.tag2, binding.tag3, binding.tag4, binding.tag5, binding.tag6)
        tagViews.forEachIndexed { index, tag ->
            tag.text = tags[index]
            tag.setOnClickListener {
                if (selectedTags.contains(tags[index])) {
                    selectedTags.remove(tags[index])
                    tag.setBackgroundResource(android.R.color.white)
                    tag.setTextColor(android.graphics.Color.parseColor("#6B7280"))
                } else {
                    selectedTags.add(tags[index])
                    tag.setBackgroundColor(android.graphics.Color.parseColor("#1E88E5"))
                    tag.setTextColor(android.graphics.Color.WHITE)
                }
            }
        }
    }

    private fun setupSubmit(rideId: String) {
        binding.btnSubmitRating.isEnabled = false
        binding.btnSubmitRating.alpha = 0.5f

        val observer = object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                if (selectedRating > 0) {
                    binding.btnSubmitRating.isEnabled = true
                    binding.btnSubmitRating.alpha = 1f
                }
            }
        }
        binding.root.viewTreeObserver.addOnGlobalLayoutListener(observer)

        binding.btnSubmitRating.setOnClickListener {
            if (selectedRating == 0) return@setOnClickListener
            lifecycleScope.launch {
                try {
                    if (rideId.isNotEmpty()) {
                        repository.submitRating(rideId, selectedRating, selectedTags.joinToString(","))
                    }
                    Toast.makeText(this@RatingActivity, "Merci pour votre évaluation !", Toast.LENGTH_SHORT).show()
                    finish()
                } catch (e: Exception) {
                    Toast.makeText(this@RatingActivity, "Erreur", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }

        binding.btnSkip.setOnClickListener { finish() }
    }
}
