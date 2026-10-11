package com.ladydriver.app.activities.passenger

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.R
import com.ladydriver.app.activities.tracking.TrackingActivity
import com.ladydriver.app.databinding.FragmentPlanningBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import com.ladydriver.app.utils.ReverseGeocodingUtils
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

class PlanningFragment : Fragment() {

    private var _binding: FragmentPlanningBinding? = null
    private val binding get() = _binding!!
    private val repository = FirebaseRepository()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPlanningBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupClickListeners()
        loadScheduledRides()
    }

    override fun onResume() {
        super.onResume()
        loadScheduledRides()
    }

    private fun setupClickListeners() {
        binding.btnNewPlanning.setOnClickListener {
            startActivity(Intent(requireContext(), ScheduleRideActivity::class.java))
        }
        binding.layoutHomeAirport.setOnClickListener {
            openWithPreset("Aéroport de Paris-Charles-de-Gaulle (CDG)")
        }
        binding.layoutAirportHome.setOnClickListener {
            openWithPreset("Gare de Lyon, Paris")
        }
    }

    private fun openWithPreset(preset: String) {
        startActivity(Intent(requireContext(), ScheduleRideActivity::class.java).apply {
            putExtra("preset_destination", preset)
        })
    }

    private fun loadScheduledRides() {
        lifecycleScope.launch {
            val user = repository.getCurrentUser() ?: return@launch
            val rides = repository.getPlannedRides(user.uid)
            binding.tvCount.text = "${rides.count { it.statut != Constants.RIDE_STATUS_CANCELLED }} trajet(s) planifié(s)"
            if (rides.isEmpty()) {
                binding.tvEmpty.visibility = View.VISIBLE
                binding.recyclerView.visibility = View.GONE
            } else {
                binding.tvEmpty.visibility = View.GONE
                binding.recyclerView.visibility = View.VISIBLE
                binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
                binding.recyclerView.adapter = ScheduledRidesAdapter(rides, onModify = { openModify(it) }, onCancel = { cancelRide(it) }, onTrack = { trackRide(it) })
            }
        }
    }

    private fun openModify(ride: Ride) {
        startActivity(Intent(requireContext(), ScheduleRideActivity::class.java).apply {
            putExtra("ride_id", ride.id)
        })
    }

    private fun trackRide(ride: Ride) {
        startActivity(Intent(requireContext(), TrackingActivity::class.java).apply {
            putExtra("ride_id", ride.id)
        })
    }

    private fun cancelRide(ride: Ride) {
        AlertDialog.Builder(requireContext())
            .setTitle("Annuler ce trajet ?")
            .setMessage("Ce trajet planifié sera définitivement annulé.")
            .setPositiveButton("Annuler le trajet") { _, _ ->
                lifecycleScope.launch {
                    val uid = repository.getCurrentUser()?.uid ?: ""
                    val result = repository.cancelRide(ride.id, "Annulée par le client", uid)
                    if (result.isSuccess) {
                        Toast.makeText(requireContext(), "Trajet annulé", Toast.LENGTH_SHORT).show()
                        loadScheduledRides()
                    } else {
                        Toast.makeText(requireContext(), "Erreur : ${result.exceptionOrNull()?.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Retour", null)
            .show()
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }

    private class ScheduledRidesAdapter(
        private val rides: List<Ride>,
        private val onModify: (Ride) -> Unit,
        private val onCancel: (Ride) -> Unit,
        private val onTrack: (Ride) -> Unit
    ) : RecyclerView.Adapter<ScheduledRidesAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvDateTime: TextView = view.findViewById(R.id.tvDateTime)
            val tvStatus: TextView = view.findViewById(R.id.tvStatus)
            val tvPickup: TextView = view.findViewById(R.id.tvPickup)
            val tvDestination: TextView = view.findViewById(R.id.tvDestination)
            val tvPrice: TextView = view.findViewById(R.id.tvPrice)
            val btnTrack: android.widget.Button = view.findViewById(R.id.btnTrack)
            val btnModify: android.widget.Button = view.findViewById(R.id.btnModify)
            val btnCancel: android.widget.Button = view.findViewById(R.id.btnCancel)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_scheduled_ride, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val ride = rides[position]
            val millis = ride.heureDepart ?: ride.dateDemande.toDate().time
            holder.tvDateTime.text = dateTimeFormat(millis)
            val (label, bg) = statusOf(ride.statut)
            holder.tvStatus.text = label
            holder.tvStatus.setBackgroundResource(bg)
            holder.tvPickup.text = ReverseGeocodingUtils.formatDisplayAddress(ride.depart.adresse, ride.depart.lat, ride.depart.lng)
            holder.tvDestination.text = ReverseGeocodingUtils.formatDisplayAddress(ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng)
            holder.tvPrice.text = String.format(Locale.getDefault(), "%.2f €", (ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0))

            val canEdit = ride.statut == Constants.RIDE_STATUS_SCHEDULED || ride.statut == Constants.RIDE_STATUS_ACCEPTED
            val canCancel = ride.statut != Constants.RIDE_STATUS_COMPLETED && ride.statut != Constants.RIDE_STATUS_CANCELLED
            val canTrack = ride.statut == Constants.RIDE_STATUS_ACCEPTED ||
                ride.statut == Constants.RIDE_STATUS_DRIVER_ARRIVING ||
                ride.statut == Constants.RIDE_STATUS_ARRIVED ||
                ride.statut == Constants.RIDE_STATUS_STARTED

            holder.btnModify.visibility = if (canEdit) View.VISIBLE else View.GONE
            holder.btnCancel.visibility = if (canCancel) View.VISIBLE else View.GONE
            holder.btnTrack.visibility = if (canTrack) View.VISIBLE else View.GONE

            holder.btnModify.setOnClickListener { onModify(ride) }
            holder.btnCancel.setOnClickListener { onCancel(ride) }
            holder.btnTrack.setOnClickListener { onTrack(ride) }
        }

        override fun getItemCount(): Int = rides.size

        private fun statusOf(statut: String): Pair<String, Int> = when (statut) {
            Constants.RIDE_STATUS_SCHEDULED -> "Programmé" to R.drawable.bg_badge_green
            Constants.RIDE_STATUS_ACCEPTED -> "Chauffeur assigné" to R.drawable.bg_badge_blue
            Constants.RIDE_STATUS_DRIVER_ARRIVING, Constants.RIDE_STATUS_ARRIVED -> "Chauffeur en route" to R.drawable.bg_badge_amber
            Constants.RIDE_STATUS_STARTED -> "En cours" to R.drawable.bg_badge_blue
            Constants.RIDE_STATUS_COMPLETED -> "Terminée" to R.drawable.bg_badge_gray
            Constants.RIDE_STATUS_CANCELLED -> "Annulée" to R.drawable.bg_badge_red
            else -> statut to R.drawable.bg_badge_gray
        }

        private fun dateTimeFormat(long: Long): String =
            SimpleDateFormat("E d MMM · HH:mm", Locale.getDefault()).format(java.util.Date(long)).replaceFirstChar { it.uppercase() }
    }
}