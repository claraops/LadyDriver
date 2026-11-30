package com.ladydriver.app.activities.auth

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.ladydriver.app.activities.admin.AdminDashboardActivity
import com.ladydriver.app.activities.driver.DriverMainActivity
import com.ladydriver.app.activities.passenger.PassengerMainActivity
import com.ladydriver.app.activities.welcome.WelcomeActivity
import com.ladydriver.app.databinding.ActivityLoginBinding
import com.ladydriver.app.models.User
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
                        friendlyAuthError(error),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    /**
     * La connexion est unique : c'est le rôle stocké dans Firestore qui décide
     * de l'espace à ouvrir. Le client ne doit jamais créer de compte admin
     * automatiquement (cela masquait les vraies erreurs et permettait une
     * élévation de privilèges). Le compte admin est créé côté console Firebase.
     */
    private suspend fun attemptLogin(email: String, password: String): Result<FirebaseUser> =
        repository.loginUser(email, password)

    private fun friendlyAuthError(error: Throwable?): String = when {
        error is FirebaseNetworkException ->
            "Pas de connexion Internet. Vérifiez le réseau puis réessayez."
        error is FirebaseAuthException -> when (error.errorCode) {
            "ERROR_INVALID_EMAIL", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND" ->
                "Email ou mot de passe incorrect."
            "ERROR_USER_DISABLED" -> "Ce compte est désactivé. Contactez l'administrateur."
            "ERROR_TOO_MANY_REQUESTS" -> "Trop de tentatives. Réessayez dans quelques minutes."
            "ERROR_EMAIL_ALREADY_IN_USE" -> "Cette adresse est déjà utilisée. Connectez-vous ou réinitialisez le mot de passe."
            else -> "Échec connexion : ${error.message ?: "erreur inconnue"}"
        }
        else -> "Échec connexion : ${error?.message ?: "erreur inconnue"}"
    }

    private suspend fun handleLoginSuccess(firebaseUser: FirebaseUser) {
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
            val user: User = userResult.getOrNull() ?: return
            val role = user.role

            // Un client ne peut pas se connecter depuis l'espace chauffeur, et
            // inversement. Le rôle affiché sur la page de connexion est donc
            // vérifié avant d'ouvrir la session.
            val expectedRole = when (selectedRole) {
                "driver" -> "driver"
                "passenger" -> "passenger"
                else -> role
            }
            if (role != expectedRole) {
                repository.logout()
                getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE).edit().clear().apply()
                binding.btnLogin.isEnabled = true
                binding.progressBar.visibility = android.view.View.GONE
                val espace = when (role) {
                    "driver" -> "chauffeur"
                    "admin" -> "administrateur"
                    else -> "client"
                }
                Toast.makeText(
                    this@LoginActivity,
                    "Ce compte appartient à l’espace $espace. Connectez-vous depuis l’espace $espace.",
                    Toast.LENGTH_LONG
                ).show()
                startActivity(Intent(this@LoginActivity, WelcomeActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                })
                finish()
                return
            }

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

            // Seul le rôle lu dans Firestore autorise l'accès à l'espace admin.
            val intent = when (role) {
                "admin" -> Intent(this@LoginActivity, AdminDashboardActivity::class.java)
                "driver" -> Intent(this@LoginActivity, DriverMainActivity::class.java)
                else -> Intent(this@LoginActivity, PassengerMainActivity::class.java)
            }
            startActivity(intent)
            finish()
        } else {
            binding.btnLogin.isEnabled = true
            binding.progressBar.visibility = android.view.View.GONE
            Toast.makeText(this@LoginActivity, "Erreur chargement profil : ${userResult.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
        }
    }
}
