package com.ladydriver.app.activities.passenger

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.R
import com.ladydriver.app.models.Driver

class DriverProposalAdapter(
    private val drivers: List<Driver>,
    private val pickupLat: Double?,
    private val pickupLng: Double?,
    private val phones: Map<String, String> = emptyMap(),
    private val onSelected: (Driver) -> Unit
) : RecyclerView.Adapter<DriverProposalAdapter.DriverViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DriverViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_driver_proposal, parent, false)
        return DriverViewHolder(view)
    }

    override fun onBindViewHolder(holder: DriverViewHolder, position: Int) {
        holder.bind(drivers[position])
    }

    override fun getItemCount() = drivers.size

    inner class DriverViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val avatar: ImageView = itemView.findViewById(R.id.ivAvatar)
        private val name: TextView = itemView.findViewById(R.id.tvDriverName)
        private val meta: TextView = itemView.findViewById(R.id.tvDriverMeta)
        private val eta: TextView = itemView.findViewById(R.id.tvDriverEta)

        fun bind(driver: Driver) {
            val fullName = driver.nomComplet.ifBlank { "Chauffeur" }
            name.text = fullName
            avatar.setImageDrawable(initialAvatar(fullName))
            val rating = if (driver.nombreAvis > 0) {
                String.format("%.1f ★ · %d avis", driver.noteMoyenne, driver.nombreAvis)
            } else {
                "Nouveau chauffeur"
            }
            val distance = distanceToPickup(driver)
            val phone = phones[driver.userId].orEmpty()
            val base = if (distance != null) {
                "$rating · à ${String.format("%.1f", distance)} km"
            } else {
                rating
            }
            meta.text = if (phone.isNotBlank()) "$base\n☎ $phone" else base
            val distanceKm = distanceToPickup(driver)
            eta.text = if (distanceKm != null) {
                val etaMin = (distanceKm * 2).toInt().coerceIn(1, 60)
                "~$etaMin min"
            } else {
                "--"
            }
            itemView.setOnClickListener { onSelected(driver) }
        }

        private fun distanceToPickup(driver: Driver): Double? {
            val pos = driver.position ?: return null
            val pLat = pickupLat ?: return null
            val pLng = pickupLng ?: return null
            val R = 6371.0
            val dLat = Math.toRadians(pos.latitude - pLat)
            val dLng = Math.toRadians(pos.longitude - pLng)
            val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                    Math.cos(Math.toRadians(pLat)) * Math.cos(Math.toRadians(pos.latitude)) *
                    Math.sin(dLng / 2) * Math.sin(dLng / 2)
            return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
        }

        private fun initialAvatar(fullName: String): android.graphics.drawable.Drawable {
            val words = fullName.trim().split(" ").filter { it.isNotBlank() }
            val initials = if (words.size >= 2) {
                "${words[0].first()}${words[1].first()}".uppercase()
            } else {
                fullName.take(2).uppercase()
            }
            val size = 96
            val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            val bg = android.graphics.Paint().apply {
                isAntiAlias = true
                color = android.graphics.Color.parseColor("#1E88E5")
            }
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, bg)
            val textPaint = android.graphics.Paint().apply {
                isAntiAlias = true
                color = android.graphics.Color.WHITE
                textSize = 34f
                textAlign = android.graphics.Paint.Align.CENTER
                isFakeBoldText = true
            }
            val y = (size / 2f) - ((textPaint.descent() + textPaint.ascent()) / 2f)
            canvas.drawText(initials, size / 2f, y, textPaint)
            return android.graphics.drawable.BitmapDrawable(itemView.context.resources, bitmap)
        }
    }
}
