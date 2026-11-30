package com.ladydriver.app.activities.passenger

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.ladydriver.app.activities.tracking.TrackingActivity
import com.ladydriver.app.databinding.FragmentHistoryBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class HistoryFragment : Fragment() {

    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!
    private val repository = FirebaseRepository()
    private lateinit var adapter: RideHistoryAdapter
    private var driverNames = mapOf<String, String>()
    private var ridesJob: Job? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHistoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.toolbar.setNavigationOnClickListener {
            (activity as? PassengerMainActivity)?.switchToHome()
        }
        setupRecyclerView()
        loadDriverNames()
        observeHistory()
    }

    private fun setupRecyclerView() {
        adapter = RideHistoryAdapter(
            driverNames = { driverNames },
            onRideClick = { ride -> openRide(ride) }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerView.adapter = adapter
    }

    private fun loadDriverNames() {
        lifecycleScope.launch {
            driverNames = repository.getAllDrivers().associate { it.userId to it.nomComplet }
            adapter.notifyDataSetChanged()
        }
    }

    /** Observation (pas un chargement unique) : le statut d'une course active change en direct. */
    private fun observeHistory() {
        ridesJob?.cancel()
        val uid = repository.getCurrentUser()?.uid ?: return
        ridesJob = lifecycleScope.launch {
            repository.observeUserRides(uid).collect { rides ->
                adapter.submitList(rides)
                binding.tvEmpty.visibility = if (rides.isEmpty()) View.VISIBLE else View.GONE
                binding.recyclerView.visibility = if (rides.isEmpty()) View.GONE else View.VISIBLE
            }
        }
    }

    private fun openRide(ride: Ride) {
        val target = if (Constants.isActiveRide(ride.statut)) {
            TrackingActivity::class.java
        } else {
            PassengerRideActivity::class.java
        }
        startActivity(Intent(requireContext(), target).apply {
            putExtra("ride_id", ride.id)
        })
    }

    override fun onDestroyView() {
        ridesJob?.cancel()
        super.onDestroyView()
        _binding = null
    }
}
