package com.ladydriver.app.activities.auth

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.ladydriver.app.databinding.ActivityForgotPasswordBinding
import com.ladydriver.app.repository.FirebaseRepository
import kotlinx.coroutines.launch

class ForgotPasswordActivity : AppCompatActivity() {

    private lateinit var binding: ActivityForgotPasswordBinding
    private val repository = FirebaseRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityForgotPasswordBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnReset.setOnClickListener { resetPassword() }
        binding.btnBackToLogin.setOnClickListener { finish() }
    }

    private fun resetPassword() {
        val email = binding.etEmail.text.toString().trim()
        if (email.isEmpty()) {
            Toast.makeText(this, "Veuillez entrer votre email", Toast.LENGTH_SHORT).show()
            return
        }

        binding.btnReset.isEnabled = false
        binding.progressBar.visibility = android.view.View.VISIBLE

        lifecycleScope.launch {
            val result = repository.resetPassword(email)
            binding.btnReset.isEnabled = true
            binding.progressBar.visibility = android.view.View.GONE

            if (result.isSuccess) {
                Toast.makeText(this@ForgotPasswordActivity, "Email de réinitialisation envoyé", Toast.LENGTH_LONG).show()
                finish()
            } else {
                Toast.makeText(this@ForgotPasswordActivity, "Erreur : ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
}
