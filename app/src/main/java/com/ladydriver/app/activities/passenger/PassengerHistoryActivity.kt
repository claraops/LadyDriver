package com.ladydriver.app.activities.passenger

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.ladydriver.app.databinding.ActivityPassengerHistoryBinding
import com.ladydriver.app.repository.FirebaseRepository
import kotlinx.coroutines.launch

class PassengerHistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPassengerHistoryBinding
    private val repository = FirebaseRepository()
    private lateinit var adapter: RideHistoryAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPassengerHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        setupRecyclerView()
        loadHistory()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupRecyclerView() {
        adapter = RideHistoryAdapter()
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter
    }

    private fun loadHistory() {
        lifecycleScope.launch {
            val currentUser = repository.getCurrentUser()
            if (currentUser != null) {
                val rides = repository.getUserRides(currentUser.uid)
                adapter.submitList(rides)
            }
        }
    }
}
