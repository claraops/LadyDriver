package com.ladydriver.app.activities.passenger

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.ladydriver.app.activities.auth.LoginActivity
import com.ladydriver.app.databinding.ActivityProfileBinding
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

class ProfileActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProfileBinding
    private val repository = FirebaseRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        loadUserInfo()
        setupClickListeners()
    }

    private fun loadUserInfo() {
        val user = repository.getCurrentUser()
        if (user != null) {
            binding.profileName.text = user.displayName ?: "Utilisateur"
            binding.profileEmail.text = user.email ?: "email@example.com"
            binding.profilePhone.text = user.phoneNumber ?: "Numéro non renseigné"
        }
    }

    private fun setupClickListeners() {
        binding.layoutEditProfile.setOnClickListener {
            Toast.makeText(this, "Modification du profil (bientôt disponible)", Toast.LENGTH_SHORT).show()
        }

        binding.layoutPayment.setOnClickListener {
            Toast.makeText(this, "Paiement : Orange Money, MTN MoMo ou espèces", Toast.LENGTH_SHORT).show()
        }

        binding.layoutHistory.setOnClickListener {
            startActivity(Intent(this, PassengerHistoryActivity::class.java))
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
                        startActivity(Intent(this@ProfileActivity, LoginActivity::class.java).apply {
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
