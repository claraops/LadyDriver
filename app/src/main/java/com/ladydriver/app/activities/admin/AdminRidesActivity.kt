package com.ladydriver.app.activities.admin

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.R
import com.ladydriver.app.databinding.ActivityAdminRidesBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AdminRidesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminRidesBinding
    private val repository = FirebaseRepository()
    private lateinit var adapter: RidesAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAdminRidesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = RidesAdapter()
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter

        loadRides()
    }

    private fun loadRides() {
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            val rides = repository.getAllRides()
            binding.progressBar.visibility = View.GONE
            binding.tvCount.text = "${rides.size} course(s)"
            if (rides.isEmpty()) {
                binding.tvEmpty.visibility = View.VISIBLE
                binding.recyclerView.visibility = View.GONE
            } else {
                binding.tvEmpty.visibility = View.GONE
                binding.recyclerView.visibility = View.VISIBLE
                adapter.submitList(rides)
            }
        }
    }

    class RidesAdapter : RecyclerView.Adapter<RidesAdapter.ViewHolder>() {
        private var rides = listOf<Ride>()
        private val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

        fun submitList(list: List<Ride>) {
            rides = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_admin_ride, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            holder.bind(rides[position])
        }

        override fun getItemCount() = rides.size

        inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val tvStatus: TextView = itemView.findViewById(R.id.tvStatus)
            private val tvDate: TextView = itemView.findViewById(R.id.tvDate)
            private val tvPrice: TextView = itemView.findViewById(R.id.tvPrice)
            private val tvFromTo: TextView = itemView.findViewById(R.id.tvFromTo)
            private val tvTrip: TextView = itemView.findViewById(R.id.tvTrip)
            private val tvPassenger: TextView = itemView.findViewById(R.id.tvPassenger)

            fun bind(ride: Ride) {
                tvStatus.text = when (ride.statut) {
                    "en_attente" -> "En attente"
                    "acceptee" -> "Acceptée"
                    "en_cours" -> "En cours"
                    "terminee" -> "Terminée"
                    "annulee" -> "Annulée"
                    else -> ride.statut
                }
                val statusColor = when (ride.statut) {
                    "terminee" -> android.graphics.Color.parseColor("#10B981")
                    "annulee" -> android.graphics.Color.parseColor("#EF4444")
                    "en_cours" -> android.graphics.Color.parseColor("#F59E0B")
                    "acceptee" -> android.graphics.Color.parseColor("#1E88E5")
                    else -> android.graphics.Color.parseColor("#6B7280")
                }
                tvStatus.setBackgroundColor(statusColor)

                tvDate.text = dateFormat.format(Date(ride.dateDemande.toDate().time))
                tvPrice.text = String.format("%.2f €", (ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0))
                tvTrip.text = ride.numeroCourse.ifBlank { "#${ride.id.take(8)}" }
                tvFromTo.text = "${com.ladydriver.app.utils.ReverseGeocodingUtils.formatDisplayAddress(ride.depart.adresse, ride.depart.lat, ride.depart.lng)} → ${com.ladydriver.app.utils.ReverseGeocodingUtils.formatDisplayAddress(ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng)}"
                tvPassenger.text = "ID: ${ride.passagerId.take(8)}... | Chauffeur: ${ride.chauffeuseId?.take(8) ?: "N/A"}..."
            }
        }
    }
}
