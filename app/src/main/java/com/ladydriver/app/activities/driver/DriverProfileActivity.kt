package com.ladydriver.app.activities.driver

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.ladydriver.app.activities.auth.LoginActivity
import com.ladydriver.app.activities.passenger.PassengerHistoryActivity
import com.ladydriver.app.databinding.ActivityDriverProfileBinding
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

class DriverProfileActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDriverProfileBinding
    private val repository = FirebaseRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDriverProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        loadUserInfo()
        setupClickListeners()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun loadUserInfo() {
        val user = repository.getCurrentUser()
        if (user != null) {
            val displayName = user.displayName ?: "Chauffeur"
            val email = user.email ?: "email@example.com"
            val phone = user.phoneNumber ?: "Numéro non renseigné"

            val initials = if (displayName.contains(" ")) {
                "${displayName.first()}${displayName.split(" ").last().first()}"
            } else {
                displayName.take(2).uppercase()
            }
            binding.tvAvatar.text = initials
            binding.tvName.text = displayName
            binding.tvEmail.text = email
            binding.tvPhone.text = phone
        }
    }

    private fun setupClickListeners() {
        binding.layoutEditProfile.setOnClickListener {
            Toast.makeText(this, "Modification du profil (bientôt disponible)", Toast.LENGTH_SHORT).show()
        }

        binding.layoutPayment.setOnClickListener {
            Toast.makeText(this, "Paiement : Virement bancaire", Toast.LENGTH_SHORT).show()
        }

        binding.layoutHistory.setOnClickListener {
            startActivity(Intent(this, PassengerHistoryActivity::class.java))
        }

        binding.layoutSettings.setOnClickListener {
            Toast.makeText(this, "Paramètres (bientôt disponible)", Toast.LENGTH_SHORT).show()
        }

        binding.layoutLogout.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Déconnexion")
                .setMessage("Voulez-vous vous déconnecter ?")
                .setPositiveButton("Se déconnecter") { _, _ ->
                    lifecycleScope.launch {
                        try {
                            repository.logout()
                            getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE).edit().clear().apply()
                        } catch (_: Exception) {}
                        startActivity(Intent(this@DriverProfileActivity, LoginActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        })
                        finish()
                    }
                }
                .setNegativeButton("Annuler", null)
                .show()
        }
    }
}
