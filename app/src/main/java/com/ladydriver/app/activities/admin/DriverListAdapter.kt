package com.ladydriver.app.activities.admin

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.R
import com.ladydriver.app.models.Driver
import com.ladydriver.app.models.User
import com.ladydriver.app.utils.Constants

class DriverListAdapter(
    private val onClick: (Driver) -> Unit
) : RecyclerView.Adapter<DriverListAdapter.ViewHolder>() {

    private var items = listOf<Triple<Driver, User, Float>>()

    fun submitList(list: List<Triple<Driver, User, Float>>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_admin_driver, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val (driver, user, balance) = items[position]
        holder.bind(driver, user, balance)
        holder.itemView.setOnClickListener { onClick(driver) }
    }

    override fun getItemCount() = items.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvInitials: TextView = itemView.findViewById(R.id.tvInitials)
        private val tvName: TextView = itemView.findViewById(R.id.tvName)
        private val tvEmail: TextView = itemView.findViewById(R.id.tvEmail)
        private val tvPhone: TextView = itemView.findViewById(R.id.tvPhone)
        private val tvProfileStatus: TextView = itemView.findViewById(R.id.tvProfileStatus)
        private val tvConnectionStatus: TextView = itemView.findViewById(R.id.tvConnectionStatus)
        private val tvRating: TextView = itemView.findViewById(R.id.tvRating)
        private val tvRidesCount: TextView = itemView.findViewById(R.id.tvRidesCount)
        private val tvBalance: TextView = itemView.findViewById(R.id.tvBalance)

        fun bind(driver: Driver, user: User, balance: Float) {
            val fullName = "${user.prenom} ${user.nom}"
            val initials = if (fullName.isNotBlank()) {
                "${user.prenom.firstOrNull() ?: ""}${user.nom.firstOrNull() ?: ""}".uppercase()
            } else "U"

            tvInitials.text = initials
            tvName.text = fullName
            tvEmail.text = user.email
            tvPhone.text = user.telephone
            tvRating.text = String.format("%.1f", driver.noteMoyenne)
            tvRidesCount.text = "${driver.nombreCourses}"
            tvBalance.text = Constants.formatAmount(balance.toDouble().coerceAtLeast(0.0))

            tvProfileStatus.text = getProfileStatusLabel(driver.statutProfil)
            tvProfileStatus.setTextColor(getProfileStatusColor(driver.statutProfil))

            tvConnectionStatus.text = getConnectionStatusLabel(driver.statutConduite)
            tvConnectionStatus.setTextColor(getConnectionStatusColor(driver.statutConduite))
        }

        private fun getProfileStatusLabel(status: String): String = when (status) {
            Constants.DRIVER_PROFILE_PENDING -> "En attente"
            Constants.DRIVER_PROFILE_VALIDATED -> "Valide"
            Constants.DRIVER_PROFILE_REJECTED -> "Rejete"
            Constants.DRIVER_PROFILE_SUSPENDED -> "Suspendu"
            Constants.DRIVER_PROFILE_DOCS_REQUESTED -> "Docs demandes"
            else -> "Inconnu"
        }

        private fun getProfileStatusColor(status: String): Int = when (status) {
            Constants.DRIVER_PROFILE_PENDING -> Color.parseColor("#F59E0B")
            Constants.DRIVER_PROFILE_VALIDATED -> Color.parseColor("#10B981")
            Constants.DRIVER_PROFILE_REJECTED -> Color.parseColor("#EF4444")
            Constants.DRIVER_PROFILE_SUSPENDED -> Color.parseColor("#6B7280")
            Constants.DRIVER_PROFILE_DOCS_REQUESTED -> Color.parseColor("#3B82F6")
            else -> Color.GRAY
        }

        private fun getConnectionStatusLabel(status: String): String = when (status) {
            Constants.DRIVER_STATUS_ONLINE -> "En ligne"
            Constants.DRIVER_STATUS_DRIVING -> "En course"
            Constants.DRIVER_STATUS_OFFLINE -> "Hors ligne"
            else -> "Inconnu"
        }

        private fun getConnectionStatusColor(status: String): Int = when (status) {
            Constants.DRIVER_STATUS_ONLINE -> Color.parseColor("#10B981")
            Constants.DRIVER_STATUS_DRIVING -> Color.parseColor("#F59E0B")
            Constants.DRIVER_STATUS_OFFLINE -> Color.parseColor("#9CA3AF")
            else -> Color.GRAY
        }
    }
}
