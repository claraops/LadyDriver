package com.ladydriver.app.activities.passenger

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.databinding.ItemRideHistoryBinding
import com.ladydriver.app.models.Ride

class RideHistoryAdapter : RecyclerView.Adapter<RideHistoryAdapter.ViewHolder>() {

    private var rides = listOf<Ride>()

    fun submitList(list: List<Ride>) {
        rides = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemRideHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(rides[position])
    }

    override fun getItemCount(): Int = rides.size

    inner class ViewHolder(private val binding: ItemRideHistoryBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(ride: Ride) {
            binding.tvDate.text = ride.dateDemande.toDate().toString()
            binding.tvTripNumber.text = ride.numeroCourse.ifBlank { "#${ride.id.take(8)}" }
            binding.tvFromTo.text = "${com.ladydriver.app.utils.ReverseGeocodingUtils.formatDisplayAddress(ride.depart.adresse, ride.depart.lat, ride.depart.lng)} -> ${com.ladydriver.app.utils.ReverseGeocodingUtils.formatDisplayAddress(ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng)}"
            binding.tvPrice.text = String.format("%.2f €", (ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0))
            binding.tvPaymentStatus.text = when (ride.paiementStatut) {
                "reussi" -> "Payé"
                "en_attente" -> "En attente"
                "echec" -> "Échec"
                null -> ""
                else -> ""
            }
            binding.tvPaymentStatus.setTextColor(
                when (ride.paiementStatut) {
                    "reussi" -> android.graphics.Color.parseColor("#10B981")
                    "en_attente" -> android.graphics.Color.parseColor("#F59E0B")
                    "echec" -> android.graphics.Color.parseColor("#EF4444")
                    else -> android.graphics.Color.TRANSPARENT
                }
            )
            binding.tvStatus.text = when (ride.statut) {
                "en_attente" -> "En attente"
                "acceptee" -> "Acceptée"
                "en_cours" -> "En cours"
                "terminee" -> "Terminée"
                "annulee" -> "Annulée"
                else -> ride.statut
            }
        }
    }
}
