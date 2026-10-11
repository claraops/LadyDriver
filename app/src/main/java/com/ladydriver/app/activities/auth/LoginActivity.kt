package com.ladydriver.app.activities.auth

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.ladydriver.app.activities.admin.AdminDashboardActivity
import com.ladydriver.app.activities.driver.DriverMainActivity
import com.ladydriver.app.activities.passenger.PassengerMainActivity
import com.ladydriver.app.databinding.ActivityLoginBinding
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private val repository = FirebaseRepository()
    private var selectedRole: String = "passenger"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        selectedRole = intent.getStringExtra("role") ?: "passenger"
        binding.tvRole.text = if (selectedRole == "driver") "Espace Chauffeur" else "Espace Client"

        setupClickListeners()
    }

    private fun setupClickListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnLogin.setOnClickListener { performLogin() }

        binding.tvForgotPassword.setOnClickListener {
            startActivity(Intent(this, ForgotPasswordActivity::class.java))
        }

        binding.tvCreateAccount.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java).apply {
                putExtra("role", selectedRole)
            })
        }
    }

    private fun performLogin() {
        val email = binding.etEmail.text.toString().trim()
        val password = binding.etPassword.text.toString()

        if (email.isEmpty() || password.isEmpty()) {
            Toast.makeText(this, "Veuillez remplir tous les champs", Toast.LENGTH_SHORT).show()
            return
        }

        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            Toast.makeText(this, "Email invalide", Toast.LENGTH_SHORT).show()
            return
        }

        binding.btnLogin.isEnabled = false
        binding.progressBar.visibility = android.view.View.VISIBLE

        lifecycleScope.launch {
            val result = withTimeoutOrNull(30_000L) {
                attemptLogin(email, password)
            }

            binding.btnLogin.isEnabled = true
            binding.progressBar.visibility = android.view.View.GONE

            when {
                result == null -> Toast.makeText(
                    this@LoginActivity,
                    "Connexion trop longue. Vérifiez votre connexion Internet et réessayez.",
                    Toast.LENGTH_LONG
                ).show()

                result.isSuccess -> handleLoginSuccess(result.getOrNull()!!)

                else -> {
                    val error = result.exceptionOrNull()
                    Toast.makeText(
                        this@LoginActivity,
                        "Échec connexion: ${error?.message ?: "Erreur inconnue"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private suspend fun attemptLogin(
        email: String,
        password: String
    ): Result<com.google.firebase.auth.FirebaseUser> {
        // Admin auto-creation: if admin email fails login, try to create account
        if (email == "admin@safefride.com") {
            val adminResult = repository.loginUser(email, password)
            if (adminResult.isSuccess) return adminResult

            val admin = com.ladydriver.app.models.User(
                email = email,
                nom = "Admin",
                prenom = "SafeRide",
                role = "admin",
                telephone = "",
                photoUrl = ""
            )
            return repository.registerUser(email, password, admin)
        }

        return repository.loginUser(email, password)
    }

    private suspend fun handleLoginSuccess(firebaseUser: com.google.firebase.auth.FirebaseUser) {
        val userResult = withTimeoutOrNull(20_000L) {
            repository.getUserData(firebaseUser.uid)
        }

        if (userResult == null) {
            binding.btnLogin.isEnabled = true
            binding.progressBar.visibility = android.view.View.GONE
            Toast.makeText(
                this@LoginActivity,
                "Chargement du profil trop long. Vérifiez votre connexion Internet et réessayez.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        if (userResult.isSuccess) {
            val user = userResult.getOrNull()!!
            val role = user.role

            val prefs = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE)
            prefs.edit().apply {
                putBoolean(Constants.PREF_IS_LOGGED_IN, true)
                putString(Constants.PREF_USER_ID, firebaseUser.uid)
                putString(Constants.PREF_USER_ROLE, role)
                putString(Constants.PREF_USER_EMAIL, firebaseUser.email ?: "")
                apply()
            }

            binding.btnLogin.isEnabled = true
            binding.progressBar.visibility = android.view.View.GONE

            Toast.makeText(this@LoginActivity, "Bienvenue ${user.prenom} !", Toast.LENGTH_SHORT).show()

            val intent = when {
                firebaseUser.email == "admin@safefride.com" || role == "admin" -> Intent(this@LoginActivity, AdminDashboardActivity::class.java)
                role == "driver" -> Intent(this@LoginActivity, DriverMainActivity::class.java)
                else -> Intent(this@LoginActivity, PassengerMainActivity::class.java)
            }
            startActivity(intent)
            finish()
        } else {
            binding.btnLogin.isEnabled = true
            binding.progressBar.visibility = android.view.View.GONE
            Toast.makeText(this@LoginActivity, "Erreur chargement profil: ${userResult.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
        }
    }
}
