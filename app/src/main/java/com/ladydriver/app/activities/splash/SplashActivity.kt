package com.ladydriver.app.activities.splash

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.lifecycle.lifecycleScope
import com.ladydriver.app.activities.admin.AdminDashboardActivity
import com.ladydriver.app.activities.driver.DriverMainActivity
import com.ladydriver.app.activities.passenger.PassengerMainActivity
import com.ladydriver.app.activities.welcome.WelcomeActivity
import com.ladydriver.app.databinding.ActivitySplashBinding
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private val repository = FirebaseRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    1001
                )
            }
        }

        Handler(Looper.getMainLooper()).postDelayed({
            val prefs = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE)
            val isLoggedIn = prefs.getBoolean(Constants.PREF_IS_LOGGED_IN, false)
            val role = prefs.getString(Constants.PREF_USER_ROLE, "")
            val sessionValide = repository.getCurrentUser() != null

            if (isLoggedIn && !role.isNullOrEmpty() && sessionValide) {
                lifecycleScope.launch { repository.registerFcmToken() }
                val intent = when (role) {
                    "admin" -> Intent(this, AdminDashboardActivity::class.java)
                    "driver" -> Intent(this, DriverMainActivity::class.java)
                    else -> Intent(this, PassengerMainActivity::class.java)
                }
                startActivity(intent)
            } else {
                // Session locale périmée : on repart de l'écran d'accueil.
                if (isLoggedIn) prefs.edit().clear().apply()
                startActivity(Intent(this, WelcomeActivity::class.java))
            }
            finish()
        }, 1500)
    }
}
