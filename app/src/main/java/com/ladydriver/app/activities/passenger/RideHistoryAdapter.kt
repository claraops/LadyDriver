package com.ladydriver.app.activities.passenger

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.databinding.ItemRideHistoryBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.utils.Constants
import java.text.SimpleDateFormat
import java.util.Locale

class RideHistoryAdapter(
    private val driverNames: () -> Map<String, String> = { emptyMap() },
    private val onRideClick: (Ride) -> Unit
) : RecyclerView.Adapter<RideHistoryAdapter.ViewHolder>() {

    private var rides = listOf<Ride>()
    private val dateFmt = SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.FRANCE)

    fun submitList(list: List<Ride>) {
        rides = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemRideHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(rides[position])

    override fun getItemCount(): Int = rides.size

    inner class ViewHolder(private val binding: ItemRideHistoryBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(ride: Ride) {
            binding.root.setOnClickListener { onRideClick(ride) }
            binding.tvDate.text = try {
                dateFmt.format(ride.dateDemande.toDate())
            } catch (e: Exception) {
                ""
            }
            binding.tvTripNumber.text = ride.numeroCourse.ifBlank { "#${ride.id.take(8)}" }

            val depart = com.ladydriver.app.utils.ReverseGeocodingUtils.formatDisplayAddress(
                ride.depart.adresse, ride.depart.lat, ride.depart.lng
            )
            val arrivee = com.ladydriver.app.utils.ReverseGeocodingUtils.formatDisplayAddress(
                ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng
            )
            binding.tvFromTo.text = "$depart → $arrivee"
            binding.tvDriver.text = ride.chauffeuseId?.let { driverNames()[it] }
                ?.takeIf { it.isNotBlank() }
                ?.let { "Chauffeuse : $it" } ?: "Chauffeuse non assignée"

            binding.tvPrice.text = Constants.formatAmount(
                (ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0)
            )
            binding.tvDistance.text = String.format(Locale.FRANCE, "%.1f km", ride.distanceKm)

            val (statusText, statusColor, statusBg) = when (ride.statut) {
                Constants.RIDE_STATUS_COMPLETED -> Triple("Terminée", "#047857", "#D1FAE5")
                Constants.RIDE_STATUS_CANCELLED -> Triple("Annulée", "#DC2626", "#FEE2E2")
                Constants.RIDE_STATUS_STARTED -> Triple("En cours", "#B45309", "#FEF3C7")
                Constants.RIDE_STATUS_DRIVER_ARRIVING, Constants.RIDE_STATUS_ARRIVED -> Triple("Chauffeur en route", "#1D4ED8", "#E0F2FE")
                Constants.RIDE_STATUS_ACCEPTED -> Triple("Acceptée", "#1D4ED8", "#E0F2FE")
                else -> Triple(ride.statut.replace('_', ' '), "#475569", "#F1F5F9")
            }
            binding.tvStatus.text = statusText
            binding.tvStatus.setTextColor(Color.parseColor(statusColor))
            binding.tvStatus.backgroundTintList = ColorStateList.valueOf(Color.parseColor(statusBg))

            val (paymentText, paymentColor) = when (ride.paiementStatut) {
                Constants.PAYMENT_STATUS_SUCCESS -> "Payé" to Color.parseColor("#10B981")
                Constants.PAYMENT_STATUS_AUTHORIZED -> "Pré-autorisé" to Color.parseColor("#2563EB")
                Constants.PAYMENT_STATUS_PENDING -> "Espèces à régler" to Color.parseColor("#F59E0B")
                Constants.PAYMENT_STATUS_PROCESSING -> "En cours" to Color.parseColor("#F59E0B")
                Constants.PAYMENT_STATUS_RELEASED -> "Libéré" to Color.parseColor("#64748B")
                Constants.PAYMENT_STATUS_FAILED, Constants.PAYMENT_STATUS_EXPIRED -> "Échec" to Color.parseColor("#DC2626")
                else -> "" to Color.TRANSPARENT
            }
            binding.tvPaymentStatus.text = paymentText
            binding.tvPaymentStatus.setTextColor(paymentColor)
        }
    }
}
