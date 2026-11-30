package com.ladydriver.app.activities.driver

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.ladydriver.app.activities.passenger.RideHistoryAdapter
import com.ladydriver.app.activities.welcome.WelcomeActivity
import com.ladydriver.app.databinding.ActivityDriverHistoryBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Historique des courses réellement effectuées par la chauffeuse connectée. */
class DriverHistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDriverHistoryBinding
    private val repository = FirebaseRepository()
    private lateinit var adapter: RideHistoryAdapter
    private var passengerNames = mapOf<String, String>()
    private var ridesJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val role = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE)
            .getString(Constants.PREF_USER_ROLE, null)
        if (role != "driver") {
            startActivity(Intent(this, WelcomeActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
            finish()
            return
        }

        binding = ActivityDriverHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = RideHistoryAdapter(
            onRideClick = { ride -> openRide(ride) },
            passengerNames = { passengerNames },
            driverMode = true
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter

        loadPassengerNames()
        observeHistory()
    }

    private fun loadPassengerNames() {
        lifecycleScope.launch {
            val uid = repository.getCurrentUser()?.uid ?: return@launch
            val rides = repository.getDriverRides(uid)
            val ids = rides.map { it.passagerId }.filter { it.isNotBlank() }.distinct()
            val names = mutableMapOf<String, String>()
            ids.forEach { id ->
                val user = repository.getUserData(id).getOrNull()
                if (user != null) {
                    names[id] = listOf(user.prenom, user.nom).filter { it.isNotBlank() }.joinToString(" ")
                }
            }
            passengerNames = names
            adapter.notifyDataSetChanged()
        }
    }

    private fun observeHistory() {
        val uid = repository.getCurrentUser()?.uid ?: run {
            Toast.makeText(this, "Veuillez vous reconnecter", Toast.LENGTH_SHORT).show()
            return
        }
        ridesJob = lifecycleScope.launch {
            repository.observeDriverRides(uid).collect { rides ->
                adapter.submitList(rides)
                binding.tvEmpty.visibility = if (rides.isEmpty()) View.VISIBLE else View.GONE
                binding.recyclerView.visibility = if (rides.isEmpty()) View.GONE else View.VISIBLE
            }
        }
    }

    private fun openRide(ride: Ride) {
        val isHistory = ride.statut == Constants.RIDE_STATUS_COMPLETED ||
                ride.statut == Constants.RIDE_STATUS_CANCELLED
        startActivity(Intent(this, DriverRideActivity::class.java).apply {
            putExtra("ride_id", ride.id)
            putExtra("history_mode", isHistory)
        })
    }

    override fun onDestroy() {
        ridesJob?.cancel()
        super.onDestroy()
    }
}
