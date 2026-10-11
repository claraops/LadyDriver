package com.ladydriver.app.activities.admin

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
import com.ladydriver.app.databinding.FragmentAdminDriverVehicleBinding
import com.ladydriver.app.models.Vehicle
import com.ladydriver.app.repository.FirebaseRepository
import kotlinx.coroutines.launch

class AdminDriverVehicleFragment : Fragment() {

    private var _binding: FragmentAdminDriverVehicleBinding? = null
    private val binding get() = _binding!!
    private val repository = FirebaseRepository()
    private var driverId = ""

    companion object {
        fun newInstance(driverId: String) = AdminDriverVehicleFragment().apply {
            arguments = Bundle().apply { putString("driver_id", driverId) }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAdminDriverVehicleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        driverId = arguments?.getString("driver_id") ?: ""
        loadVehicles()
    }

    private fun loadVehicles() {
        lifecycleScope.launch {
            val result = repository.getDriverVehicles(driverId)
            if (result.isSuccess) {
                val vehicles = result.getOrNull() ?: emptyList()
                if (vehicles.isEmpty()) {
                    binding.tvEmpty.visibility = View.VISIBLE
                } else {
                    binding.tvEmpty.visibility = View.GONE
                    binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
                    binding.recyclerView.adapter = VehicleAdapter(vehicles)
                }
            }
        }
    }

    inner class VehicleAdapter(private val vehicles: List<Vehicle>) : RecyclerView.Adapter<VehicleAdapter.ViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_admin_vehicle, parent, false))
        }
        override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(vehicles[position])
        override fun getItemCount() = vehicles.size

        inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            fun bind(vehicle: Vehicle) {
                itemView.findViewById<TextView>(R.id.tvVehicleName).text = "${vehicle.marque} ${vehicle.modele}"
                itemView.findViewById<TextView>(R.id.tvVehiclePlate).text = vehicle.plaqueImmatriculation
                itemView.findViewById<TextView>(R.id.tvVehicleDetails).text = "${vehicle.couleur} | ${vehicle.annee} | ${vehicle.nombrePlaces} places"
                val tvStatus = itemView.findViewById<TextView>(R.id.tvVehicleStatus)
                if (vehicle.estValide) {
                    tvStatus.text = "Valide"
                    tvStatus.setTextColor(android.graphics.Color.parseColor("#10B981"))
                } else {
                    tvStatus.text = "Non valide"
                    tvStatus.setTextColor(android.graphics.Color.parseColor("#F59E0B"))
                }
            }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
