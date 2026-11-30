package com.ladydriver.app.activities.admin

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.R
import com.ladydriver.app.databinding.ActivityAdminRidesBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.models.User
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AdminRidesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminRidesBinding
    private val repository = FirebaseRepository()
    private lateinit var adapter: RidesAdapter
    private var allRides = listOf<Ride>()
    private var userNames = mapOf<String, String>()
    private var driverNames = mapOf<String, String>()

    companion object {
        private const val FILTER_ALL = "Toutes"
        private const val FILTER_ACTIVE = "En cours"
        private const val FILTER_COMPLETED = "Terminées"
        private const val FILTER_HISTORY = "Historique"
        private val ACTIVE_STATUSES = setOf(
            Constants.RIDE_STATUS_WAITING,
            Constants.RIDE_STATUS_SCHEDULED,
            Constants.RIDE_STATUS_ACCEPTED,
            Constants.RIDE_STATUS_DRIVER_ARRIVING,
            Constants.RIDE_STATUS_ARRIVED,
            Constants.RIDE_STATUS_STARTED
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAdminRidesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = RidesAdapter(
            passengerNames = { userNames },
            driverNames = { driverNames }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter

        val filters = listOf(FILTER_ALL, FILTER_ACTIVE, FILTER_COMPLETED, FILTER_HISTORY)
        binding.spinnerFilter.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, filters)
        binding.spinnerFilter.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                applyFilter(filters[position])
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        loadRides()
    }

    private fun applyFilter(filter: String) {
        val filtered = when (filter) {
            FILTER_ACTIVE -> allRides.filter { it.statut in ACTIVE_STATUSES }
            FILTER_COMPLETED -> allRides.filter { it.statut == Constants.RIDE_STATUS_COMPLETED }
            FILTER_HISTORY -> allRides.filter {
                it.statut == Constants.RIDE_STATUS_COMPLETED || it.statut == Constants.RIDE_STATUS_CANCELLED
            }
            else -> allRides
        }
        binding.tvCount.text = "${filtered.size} course(s)"
        if (filtered.isEmpty()) {
            binding.tvEmpty.visibility = View.VISIBLE
            binding.recyclerView.visibility = View.GONE
        } else {
            binding.tvEmpty.visibility = View.GONE
            binding.recyclerView.visibility = View.VISIBLE
            adapter.submitList(filtered)
        }
    }

    private fun loadRides() {
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            val rides = repository.getAllRides()
            val users = repository.getAllUsers()
            val drivers = repository.getAllDrivers()
            userNames = users.associate { it.uid to displayName(it) }
            driverNames = drivers.associate { it.userId to it.nomComplet.ifBlank { displayName(users.firstOrNull { u -> u.uid == it.userId }) } }
            allRides = rides
            binding.progressBar.visibility = View.GONE
            applyFilter(binding.spinnerFilter.selectedItem?.toString() ?: FILTER_ALL)
        }
    }

    private fun displayName(user: User?): String = when {
        user == null -> "Utilisateur inconnu"
        user.nom.isBlank() && user.prenom.isBlank() -> user.email.ifBlank { "Utilisateur ${user.uid.take(6)}" }
        else -> listOf(user.prenom, user.nom).filter { it.isNotBlank() }.joinToString(" ")
    }

    class RidesAdapter(
        private val passengerNames: () -> Map<String, String>,
        private val driverNames: () -> Map<String, String>
    ) : RecyclerView.Adapter<RidesAdapter.ViewHolder>() {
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
                tvPrice.text = Constants.formatAmount((ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0))
                tvTrip.text = ride.numeroCourse.ifBlank { "#${ride.id.take(8)}" }
                tvFromTo.text = "${com.ladydriver.app.utils.ReverseGeocodingUtils.formatDisplayAddress(ride.depart.adresse, ride.depart.lat, ride.depart.lng)} → ${com.ladydriver.app.utils.ReverseGeocodingUtils.formatDisplayAddress(ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng)}"
                val passenger = passengerNames()[ride.passagerId] ?: "Client inconnu"
                val driver = ride.chauffeuseId?.let { driverNames()[it] } ?: "Non assignée"
                tvPassenger.text = "Client : $passenger\nChauffeuse : $driver"
            }
        }
    }
}
