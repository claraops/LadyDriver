package com.ladydriver.app.activities.driver

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.R
import com.ladydriver.app.databinding.FragmentDriverRidesBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import com.ladydriver.app.utils.ReverseGeocodingUtils
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

class DriverRidesFragment : Fragment() {

    private var _binding: FragmentDriverRidesBinding? = null
    private val binding get() = _binding!!
    private val repository = FirebaseRepository()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDriverRidesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        loadMissions()
    }

    override fun onResume() {
        super.onResume()
        loadMissions()
    }

    private fun loadMissions() {
        lifecycleScope.launch {
            val currentUser = repository.getCurrentUser() ?: return@launch
            val missions = repository.getDriverMissions(currentUser.uid)
            val active = missions.count { it.statut != Constants.RIDE_STATUS_COMPLETED && it.statut != Constants.RIDE_STATUS_CANCELLED }
            binding.tvRideCount.text = "$active mission(s) en cours / ${missions.size} au total"

            if (missions.isEmpty()) {
                binding.tvEmpty.visibility = View.VISIBLE
                binding.recyclerView.visibility = View.GONE
            } else {
                binding.tvEmpty.visibility = View.GONE
                binding.recyclerView.visibility = View.VISIBLE
                binding.recyclerView.adapter = MissionsAdapter(missions) { ride ->
                    openMission(ride)
                }
            }
        }
    }

    private fun openMission(ride: Ride) {
        startActivity(Intent(requireContext(), DriverRideActivity::class.java).apply {
            putExtra("ride_id", ride.id)
        })
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }

    private class MissionsAdapter(
        private val missions: List<Ride>,
        private val onOpen: (Ride) -> Unit
    ) : RecyclerView.Adapter<MissionsAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvMissionTime: TextView = view.findViewById(R.id.tvMissionTime)
            val tvTrip: TextView = view.findViewById(R.id.tvTrip)
            val tvStatus: TextView = view.findViewById(R.id.tvStatus)
            val tvPickup: TextView = view.findViewById(R.id.tvPickup)
            val tvDestination: TextView = view.findViewById(R.id.tvDestination)
            val tvPrice: TextView = view.findViewById(R.id.tvPrice)
            val btnOpen: androidx.appcompat.widget.AppCompatButton = view.findViewById(R.id.btnOpen)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_driver_mission, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val ride = missions[position]
            val millis = ride.heureDepart ?: ride.dateDemande.toDate().time
            holder.tvMissionTime.text = SimpleDateFormat("E d MMM · HH:mm", Locale.getDefault())
                .format(java.util.Date(millis))
                .replaceFirstChar { it.uppercase() }
            val (label, bg) = statusOf(ride.statut)
            holder.tvStatus.text = label
            holder.tvStatus.setBackgroundResource(bg)
            holder.tvTrip.text = ride.numeroCourse.ifBlank { "#${ride.id.take(8)}" }
            holder.tvPickup.text = ReverseGeocodingUtils.formatDisplayAddress(ride.depart.adresse, ride.depart.lat, ride.depart.lng)
            holder.tvDestination.text = ReverseGeocodingUtils.formatDisplayAddress(ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng)
            holder.tvPrice.text = String.format(Locale.getDefault(), "%.2f €", (ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0))
            holder.btnOpen.setOnClickListener { onOpen(ride) }
        }

        override fun getItemCount(): Int = missions.size

        private fun statusOf(statut: String): Pair<String, Int> = when (statut) {
            Constants.RIDE_STATUS_SCHEDULED -> "Disponible" to R.drawable.bg_badge_green
            Constants.RIDE_STATUS_ACCEPTED -> "Acceptée" to R.drawable.bg_badge_blue
            Constants.RIDE_STATUS_DRIVER_ARRIVING, Constants.RIDE_STATUS_ARRIVED -> "En route vers le client" to R.drawable.bg_badge_amber
            Constants.RIDE_STATUS_STARTED -> "En cours" to R.drawable.bg_badge_blue
            Constants.RIDE_STATUS_COMPLETED -> "Terminée" to R.drawable.bg_badge_gray
            Constants.RIDE_STATUS_CANCELLED -> "Annulée" to R.drawable.bg_badge_red
            else -> statut to R.drawable.bg_badge_gray
        }
    }
}