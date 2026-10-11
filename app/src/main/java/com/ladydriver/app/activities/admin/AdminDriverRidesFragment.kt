package com.ladydriver.app.activities.admin

import android.graphics.Color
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
import com.ladydriver.app.databinding.FragmentAdminDriverRidesBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.models.User
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

class AdminDriverRidesFragment : Fragment() {

    private var _binding: FragmentAdminDriverRidesBinding? = null
    private val binding get() = _binding!!
    private val repository = FirebaseRepository()
    private var driverId = ""

    companion object {
        fun newInstance(driverId: String) = AdminDriverRidesFragment().apply {
            arguments = Bundle().apply { putString("driver_id", driverId) }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAdminDriverRidesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        driverId = arguments?.getString("driver_id") ?: ""
        loadRides()
    }

    private fun loadRides() {
        lifecycleScope.launch {
            val rides = repository.getDriverRides(driverId)
            binding.tvCount.text = "${rides.size} course(s)"
            binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
            binding.recyclerView.adapter = RideAdapter(rides)
        }
    }

    inner class RideAdapter(private val rides: List<Ride>) : RecyclerView.Adapter<RideAdapter.ViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_admin_driver_ride, parent, false))
        }
        override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(rides[position])
        override fun getItemCount() = rides.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            private val tvDate: TextView = v.findViewById(R.id.tvDate)
            private val tvStatus: TextView = v.findViewById(R.id.tvStatus)
            private val tvClientName: TextView = v.findViewById(R.id.tvClientName)
            private val tvFrom: TextView = v.findViewById(R.id.tvFrom)
            private val tvTo: TextView = v.findViewById(R.id.tvTo)
            private val tvAmount: TextView = v.findViewById(R.id.tvAmount)

            fun bind(ride: Ride) {
                val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                tvDate.text = sdf.format(ride.dateDemande.toDate())
                tvStatus.text = getRideStatusLabel(ride.statut)
                tvStatus.setTextColor(getRideStatusColor(ride.statut))
                tvFrom.text = com.ladydriver.app.utils.ReverseGeocodingUtils.formatDisplayAddress(ride.depart.adresse, ride.depart.lat, ride.depart.lng)
                tvTo.text = com.ladydriver.app.utils.ReverseGeocodingUtils.formatDisplayAddress(ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng)
                tvAmount.text = String.format("%.2f €", (ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0))

                lifecycleScope.launch {
                    val user = repository.getUserForDriver(ride.passagerId)
                    tvClientName.text = user?.let { "${it.prenom} ${it.nom}" } ?: ride.passagerId
                }
            }

            private fun getRideStatusLabel(s: String): String = when (s) {
                Constants.RIDE_STATUS_WAITING -> "En attente"
                Constants.RIDE_STATUS_ACCEPTED -> "Acceptee"
                Constants.RIDE_STATUS_DRIVER_ARRIVING -> "Chauffeur en route"
                Constants.RIDE_STATUS_ARRIVED -> "Arrivee"
                Constants.RIDE_STATUS_STARTED -> "En cours"
                Constants.RIDE_STATUS_COMPLETED -> "Terminee"
                Constants.RIDE_STATUS_CANCELLED -> "Annulee"
                else -> s
            }

            private fun getRideStatusColor(s: String): Int = when (s) {
                Constants.RIDE_STATUS_COMPLETED -> Color.parseColor("#10B981")
                Constants.RIDE_STATUS_CANCELLED -> Color.parseColor("#EF4444")
                Constants.RIDE_STATUS_STARTED -> Color.parseColor("#3B82F6")
                else -> Color.parseColor("#F59E0B")
            }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
