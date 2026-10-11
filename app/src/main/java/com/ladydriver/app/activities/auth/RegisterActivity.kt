package com.ladydriver.app.activities.auth

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.firebase.Timestamp
import com.ladydriver.app.databinding.ActivityRegisterBinding
import com.ladydriver.app.models.Driver
import com.ladydriver.app.models.User
import com.ladydriver.app.repository.FirebaseRepository
import kotlinx.coroutines.launch

class RegisterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRegisterBinding
    private val repository = FirebaseRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRegisterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val role = intent.getStringExtra("role") ?: "passenger"
        binding.switchRole.isChecked = role == "driver"

        binding.btnBack.setOnClickListener { finish() }
        binding.btnRegister.setOnClickListener { register() }
        binding.tvLogin.setOnClickListener { finish() }
    }

    private fun register() {
        val nomComplet = binding.etNom.text.toString().trim()
        val email = binding.etEmail.text.toString().trim()
        val telephone = binding.etTelephone.text.toString().trim()
        val password = binding.etPassword.text.toString()
        val confirm = binding.etConfirmPassword.text.toString()
        val isDriver = binding.switchRole.isChecked

        if (nomComplet.isEmpty() || email.isEmpty() || telephone.isEmpty()) {
            Toast.makeText(this, "Veuillez remplir tous les champs", Toast.LENGTH_SHORT).show()
            return
        }

        if (password != confirm) {
            Toast.makeText(this, "Les mots de passe ne correspondent pas", Toast.LENGTH_SHORT).show()
            return
        }

        if (password.length < 6) {
            Toast.makeText(this, "Mot de passe trop court (minimum 6 caractères)", Toast.LENGTH_SHORT).show()
            return
        }

        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            Toast.makeText(this, "Email invalide", Toast.LENGTH_SHORT).show()
            return
        }

        if (telephone.length < 8) {
            Toast.makeText(this, "Numéro de téléphone invalide", Toast.LENGTH_SHORT).show()
            return
        }

        binding.btnRegister.isEnabled = false
        binding.progressBar.visibility = android.view.View.VISIBLE

        val prenom = nomComplet.split(" ").firstOrNull() ?: nomComplet
        val nom = if (nomComplet.contains(" ")) nomComplet.substringAfter(" ") else ""

        val user = User(
            nom = nom,
            prenom = prenom,
            email = email,
            telephone = telephone,
            role = if (isDriver) "driver" else "passenger",
            dateInscription = Timestamp.now(),
            estVerifiee = false,
            notificationsActivees = true
        )

        lifecycleScope.launch {
            val result = repository.registerUser(email, password, user)

            binding.btnRegister.isEnabled = true
            binding.progressBar.visibility = android.view.View.GONE

            if (result.isSuccess) {
                val firebaseUser = result.getOrNull()

                if (isDriver && firebaseUser != null) {
                    val driver = Driver(
                        userId = firebaseUser.uid,
                        nomComplet = nomComplet,
                        numeroLicence = "",
                        documentsValides = false
                    )
                    repository.registerDriver(driver)
                }

                Toast.makeText(
                    this@RegisterActivity,
                    "Inscription réussie ! Vous pouvez maintenant vous connecter.",
                    Toast.LENGTH_LONG
                ).show()
                finish()
            } else {
                val error = result.exceptionOrNull()
                Toast.makeText(
                    this@RegisterActivity,
                    "Erreur inscription: ${error?.message ?: "Erreur inconnue"}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
}
