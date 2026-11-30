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
        val isHistory = ride.statut == Constants.RIDE_STATUS_COMPLETED ||
                ride.statut == Constants.RIDE_STATUS_CANCELLED
        startActivity(Intent(requireContext(), DriverRideActivity::class.java).apply {
            putExtra("ride_id", ride.id)
            putExtra("history_mode", isHistory)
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
            holder.tvStatus.text = statusLabel(ride.statut)
            holder.tvTrip.text = ride.numeroCourse.ifBlank { "#${ride.id.take(8)}" }
            holder.tvPickup.text = ReverseGeocodingUtils.formatDisplayAddress(ride.depart.adresse, ride.depart.lat, ride.depart.lng)
            holder.tvDestination.text = ReverseGeocodingUtils.formatDisplayAddress(ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng)
            holder.tvPrice.text = Constants.formatAmount((ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0))
            holder.btnOpen.setOnClickListener { onOpen(ride) }
        }

        override fun getItemCount(): Int = missions.size

        /** Badges neutres (bleu/gris) : l'historique reste lisible sans palette signalétique. */
        private fun statusLabel(statut: String): String = when (statut) {
            Constants.RIDE_STATUS_SCHEDULED -> "Programmée"
            Constants.RIDE_STATUS_ACCEPTED -> "Acceptée"
            Constants.RIDE_STATUS_DRIVER_ARRIVING -> "En route vers le client"
            Constants.RIDE_STATUS_ARRIVED -> "Arrivée chez le client"
            Constants.RIDE_STATUS_STARTED -> "En cours"
            Constants.RIDE_STATUS_COMPLETED -> "Terminée"
            Constants.RIDE_STATUS_CANCELLED -> "Annulée"
            else -> statut.replace('_', ' ')
        }
    }
}