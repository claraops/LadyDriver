package com.ladydriver.app.activities.driver

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.ladydriver.app.R
import com.ladydriver.app.activities.auth.LoginActivity
import com.ladydriver.app.activities.passenger.PassengerHistoryActivity
import com.ladydriver.app.databinding.ActivityDriverHomeBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

class DriverHomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDriverHomeBinding
    private val repository = FirebaseRepository()
    private var isOnline = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDriverHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupBottomNav()
        binding.btnToggleStatus.setOnClickListener { toggleStatus() }
        startObservingRides()
    }

    private fun setupBottomNav() {
        binding.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> true
                R.id.nav_rides -> {
                    Toast.makeText(this, "Courses disponibles ci-dessous", Toast.LENGTH_SHORT).show()
                    true
                }
                R.id.nav_earnings -> {
                    startActivity(Intent(this, DriverEarningsActivity::class.java))
                    true
                }
                R.id.nav_documents -> {
                    startActivity(Intent(this, DriverDocumentsActivity::class.java))
                    true
                }
                R.id.nav_profile -> {
                    startActivity(Intent(this, DriverProfileActivity::class.java))
                    true
                }
                else -> false
            }
        }
    }

    private fun toggleStatus() {
        isOnline = !isOnline
        val currentUser = repository.getCurrentUser()
        if (currentUser == null) {
            Toast.makeText(this, "Veuillez vous reconnecter", Toast.LENGTH_SHORT).show()
            return
        }

        lifecycleScope.launch {
            val status = if (isOnline) Constants.DRIVER_STATUS_ONLINE else Constants.DRIVER_STATUS_OFFLINE
            repository.updateDriverStatus(currentUser.uid, status, isOnline)
            binding.btnToggleStatus.text = if (isOnline) "HORS LIGNE" else "EN LIGNE"
            binding.btnToggleStatus.backgroundTintList = if (isOnline)
                ContextCompat.getColorStateList(this@DriverHomeActivity, R.color.red)
            else
                ContextCompat.getColorStateList(this@DriverHomeActivity, R.color.green)
        }
    }

    private fun startObservingRides() {
        lifecycleScope.launch {
            repository.observeAvailableRides().collect { rides ->
                binding.tvRideCount.text = "${rides.size} course(s) disponible(s)"
            }
        }
    }
}
