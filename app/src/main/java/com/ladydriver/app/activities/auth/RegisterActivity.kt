package com.ladydriver.app.activities.auth

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuthException
import com.ladydriver.app.databinding.ActivityRegisterBinding
import com.ladydriver.app.models.Driver
import com.ladydriver.app.models.User
import com.ladydriver.app.repository.FirebaseRepository
import kotlinx.coroutines.launch

class RegisterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRegisterBinding
    private val repository = FirebaseRepository()
    private var forcedRole: String = "passenger"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRegisterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // L'espace d'entrée (client ou chauffeur) décide du rôle : on ne permet
        // pas de changer de case pour créer un profil dans l'autre espace.
        forcedRole = intent.getStringExtra("role") ?: "passenger"
        binding.switchRole.isChecked = forcedRole == "driver"
        binding.switchRole.isEnabled = false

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
        val isDriver = forcedRole == "driver"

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

            if (result.isSuccess) {
                val firebaseUser = result.getOrNull()
                var profileError: Throwable? = null

                if (isDriver && firebaseUser != null) {
                    val driver = Driver(
                        userId = firebaseUser.uid,
                        nomComplet = nomComplet,
                        numeroLicence = "",
                        documentsValides = false
                    )
                    val driverResult = repository.registerDriver(driver)
                    if (driverResult.isFailure) {
                        profileError = driverResult.exceptionOrNull()
                        // On ne garde pas un compte chauffeur sans son profil Firestore.
                        repository.deleteCurrentAccount()
                    }
                }

                if (profileError == null) {
                    Toast.makeText(
                        this@RegisterActivity,
                        "Inscription réussie ! Vous pouvez maintenant vous connecter.",
                        Toast.LENGTH_LONG
                    ).show()
                    finish()
                } else {
                    Toast.makeText(
                        this@RegisterActivity,
                        "Profil chauffeur non enregistré : ${profileError.message}. Compte supprimé, réessayez.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } else {
                Toast.makeText(
                    this@RegisterActivity,
                    friendlyRegistrationError(result.exceptionOrNull()),
                    Toast.LENGTH_LONG
                ).show()
            }

            binding.btnRegister.isEnabled = true
            binding.progressBar.visibility = android.view.View.GONE
        }
    }

    private fun friendlyRegistrationError(error: Throwable?): String = when {
        error is FirebaseNetworkException ->
            "Pas de connexion Internet. Vérifiez le réseau puis réessayez."
        error is FirebaseAuthException -> when (error.errorCode) {
            "ERROR_EMAIL_ALREADY_IN_USE" ->
                "Cette adresse est déjà inscrite. Connectez-vous ou réinitialisez le mot de passe."
            "ERROR_WEAK_PASSWORD" -> "Mot de passe trop faible (minimum 6 caractères)."
            "ERROR_INVALID_EMAIL" -> "Email invalide."
            else -> "Erreur inscription : ${error.message ?: "erreur inconnue"}"
        }
        else -> "Erreur inscription : ${error?.message ?: "erreur inconnue"}"
    }
}
