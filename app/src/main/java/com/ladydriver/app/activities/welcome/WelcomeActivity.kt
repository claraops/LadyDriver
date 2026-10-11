package com.ladydriver.app.activities.welcome

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.ladydriver.app.activities.auth.LoginActivity
import com.ladydriver.app.databinding.ActivityWelcomeBinding

class WelcomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWelcomeBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWelcomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnClient.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java).apply {
                putExtra("role", "passenger")
            })
        }

        binding.btnChauffeur.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java).apply {
                putExtra("role", "driver")
            })
        }
    }
}
