package com.ladydriver.app.activities.admin

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.ladydriver.app.activities.auth.LoginActivity
import com.ladydriver.app.activities.support.AdminSupportActivity
import com.ladydriver.app.databinding.ActivityAdminDashboardBinding
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

class AdminDashboardActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminDashboardBinding
    private val repository = FirebaseRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAdminDashboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Contrôle de sécurité côté UI : le vrai verrou reste les règles Firestore.
        val role = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE)
            .getString(Constants.PREF_USER_ROLE, "")
        if (repository.getCurrentUser() == null || role != "admin") {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        loadStats()
        setupButtons()
    }

    private fun loadStats() {
        lifecycleScope.launch {
            val users = repository.getUsersCount()
            val drivers = repository.getDriversCount()
            val rides = repository.getRidesCount()
            val revenue = repository.getTotalRevenue()

            binding.tvUsers.text = "$users"
            binding.tvDrivers.text = "$drivers"
            binding.tvRides.text = "$rides"
            binding.tvTotalRevenue.text = Constants.formatAmount(revenue)

            val scheduled = repository.getAllScheduledRides()
            binding.tvScheduledPlanned.text = scheduled.count { it.statut == Constants.RIDE_STATUS_SCHEDULED }.toString()
            binding.tvScheduledActive.text = scheduled.count {
                it.statut == Constants.RIDE_STATUS_ACCEPTED ||
                    it.statut == Constants.RIDE_STATUS_DRIVER_ARRIVING ||
                    it.statut == Constants.RIDE_STATUS_ARRIVED ||
                    it.statut == Constants.RIDE_STATUS_STARTED
            }.toString()
            binding.tvOnlineDrivers.text = "${repository.getOnlineDriversCount()}"
        }
    }

    private fun setupButtons() {
        binding.btnManageUsers.setOnClickListener {
            startActivity(Intent(this, AdminUsersActivity::class.java))
        }

        binding.btnManageDriversList.setOnClickListener {
            startActivity(Intent(this, AdminDriversActivity::class.java))
        }

        // Documents = liste des chauffeurs à vérifier, puis documents du chauffeur
        // sélectionné (hiérarchie chauffeur -> documents, pas liste plate).
        binding.btnManageDrivers.setOnClickListener {
            val intent = Intent(this, AdminDriversActivity::class.java)
            intent.putExtra("profile_filter", Constants.DRIVER_PROFILE_PENDING)
            startActivity(intent)
        }

        binding.btnManageRides.setOnClickListener {
            startActivity(Intent(this, AdminRidesActivity::class.java))
        }

        binding.btnManageScheduled.setOnClickListener {
            startActivity(Intent(this, AdminScheduledRidesActivity::class.java))
        }

        binding.btnManagePayments.setOnClickListener {
            startActivity(Intent(this, AdminPaymentsActivity::class.java))
        }

        binding.btnSearch.setOnClickListener {
            startActivity(Intent(this, AdminSearchActivity::class.java))
        }

        binding.btnManageSupport.setOnClickListener {
            startActivity(Intent(this, AdminSupportActivity::class.java))
        }

        binding.btnLogout.setOnClickListener {
            lifecycleScope.launch {
                repository.logout()
                val prefs = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE)
                prefs.edit().clear().apply()
                startActivity(Intent(this@AdminDashboardActivity, LoginActivity::class.java))
                finishAffinity()
            }
        }
    }
}
