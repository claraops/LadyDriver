package com.ladydriver.app.activities.passenger

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.R
import com.ladydriver.app.models.VehicleType
import com.ladydriver.app.utils.Constants

class VehicleAdapter(
    private val vehicles: List<VehicleType>,
    private val distanceKm: Double = 0.0,
    private val onSelected: (VehicleType) -> Unit
) : RecyclerView.Adapter<VehicleAdapter.VehicleViewHolder>() {

    private var selectedPosition = 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VehicleViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_vehicle, parent, false)
        return VehicleViewHolder(view)
    }

    override fun onBindViewHolder(holder: VehicleViewHolder, position: Int) {
        holder.bind(vehicles[position], position == selectedPosition, distanceKm)
        holder.itemView.setOnClickListener {
            val prev = selectedPosition
            selectedPosition = position
            notifyItemChanged(prev)
            notifyItemChanged(position)
            onSelected(vehicles[position])
        }
    }

    override fun getItemCount() = vehicles.size

    class VehicleViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val icon: ImageView = itemView.findViewById(R.id.vehicleIcon)
        private val name: TextView = itemView.findViewById(R.id.vehicleName)
        private val price: TextView = itemView.findViewById(R.id.vehiclePrice)
        private val time: TextView = itemView.findViewById(R.id.vehicleTime)

        fun bind(vehicle: VehicleType, isSelected: Boolean, distanceKm: Double) {
            name.text = vehicle.name
            val totalPrice = vehicle.basePrice + (distanceKm * vehicle.pricePerKm)
            price.text = Constants.formatAmount(totalPrice.coerceAtLeast(0.0))
            time.text = "${vehicle.etaMinutes} min"
            icon.setImageResource(vehicle.iconRes)
            itemView.isSelected = isSelected
        }
    }
}
