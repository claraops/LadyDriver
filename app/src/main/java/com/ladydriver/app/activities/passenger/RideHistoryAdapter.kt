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
    private val onRideClick: (Ride) -> Unit,
    private val passengerNames: () -> Map<String, String> = { emptyMap() },
    private val driverMode: Boolean = false
) : RecyclerView.Adapter<RideHistoryAdapter.ViewHolder>() {

    // Palette sobre : bleu de marque + gris ardoise, pas de vert/orange/rouge.
    private val neutralText = Color.parseColor("#334155")
    private val neutralSoft = Color.parseColor("#64748B")
    private val neutralBg = Color.parseColor("#E2E8F0")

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
            binding.tvDriver.text = if (driverMode) {
                passengerNames()[ride.passagerId]?.takeIf { it.isNotBlank() }
                    ?.let { "Passagère : $it" } ?: "Passagère"
            } else {
                ride.chauffeuseId?.let { driverNames()[it] }
                    ?.takeIf { it.isNotBlank() }
                    ?.let { "Chauffeuse : $it" } ?: "Chauffeuse non assignée"
            }

            binding.tvPrice.text = Constants.formatAmount(
                (ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0)
            )
            binding.tvDistance.text = String.format(Locale.FRANCE, "%.1f km", ride.distanceKm)

            val statusText = when (ride.statut) {
                Constants.RIDE_STATUS_COMPLETED -> "Terminée"
                Constants.RIDE_STATUS_CANCELLED -> "Annulée"
                Constants.RIDE_STATUS_STARTED -> "En cours"
                Constants.RIDE_STATUS_DRIVER_ARRIVING, Constants.RIDE_STATUS_ARRIVED -> "Chauffeur en route"
                Constants.RIDE_STATUS_ACCEPTED -> "Acceptée"
                else -> ride.statut.replace('_', ' ')
            }
            binding.tvStatus.text = statusText
            binding.tvStatus.setTextColor(neutralText)
            binding.tvStatus.backgroundTintList = ColorStateList.valueOf(neutralBg)

            val paymentText = when (ride.paiementStatut) {
                Constants.PAYMENT_STATUS_SUCCESS -> "Payé"
                Constants.PAYMENT_STATUS_AUTHORIZED -> "Pré-autorisé"
                Constants.PAYMENT_STATUS_PENDING -> "Espèces à régler"
                Constants.PAYMENT_STATUS_PROCESSING -> "En cours"
                Constants.PAYMENT_STATUS_RELEASED -> "Libéré"
                Constants.PAYMENT_STATUS_FAILED, Constants.PAYMENT_STATUS_EXPIRED -> "Échec"
                else -> ""
            }
            binding.tvPaymentStatus.text = paymentText
            binding.tvPaymentStatus.setTextColor(if (paymentText.isBlank()) Color.TRANSPARENT else neutralSoft)
        }
    }
}
