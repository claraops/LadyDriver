package com.ladydriver.app.activities.passenger

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.ladydriver.app.activities.tracking.TrackingActivity
import com.ladydriver.app.databinding.ActivityPassengerHistoryBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class PassengerHistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPassengerHistoryBinding
    private val repository = FirebaseRepository()
    private lateinit var adapter: RideHistoryAdapter
    private var ridesJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPassengerHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        setupRecyclerView()
        observeHistory()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupRecyclerView() {
        adapter = RideHistoryAdapter(onRideClick = { ride -> openRide(ride) })
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter
    }

    private fun observeHistory() {
        val uid = repository.getCurrentUser()?.uid ?: return
        ridesJob = lifecycleScope.launch {
            repository.observeUserRides(uid).collect { adapter.submitList(it) }
        }
    }

    private fun openRide(ride: Ride) {
        val target = if (Constants.isActiveRide(ride.statut)) {
            TrackingActivity::class.java
        } else {
            PassengerRideActivity::class.java
        }
        startActivity(Intent(this, target).apply { putExtra("ride_id", ride.id) })
    }

    override fun onDestroy() {
        ridesJob?.cancel()
        super.onDestroy()
    }
}
