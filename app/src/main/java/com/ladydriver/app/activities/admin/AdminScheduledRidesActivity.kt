package com.ladydriver.app.activities.admin

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import com.ladydriver.app.R
import com.ladydriver.app.databinding.ActivityAdminScheduledBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import com.ladydriver.app.utils.ReverseGeocodingUtils
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

class AdminScheduledRidesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminScheduledBinding
    private val repository = FirebaseRepository()

    private var allRides: List<Ride> = emptyList()
    private var currentFilter = "tous"
    private val dateTimeFormat = SimpleDateFormat("E d MMM yyyy · HH:mm", Locale.getDefault())
    private val activeColor = ContextCompat.getColor(this, R.color.blue_primary)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAdminScheduledBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        setupFilters()
        load()
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupFilters() {
        val buttons = listOf(
            binding.chipAll, binding.chipProgrammed, binding.chipActive,
            binding.chipDone, binding.chipCancelled
        )
        val filters = listOf("tous", "programmees", "actifs", "termines", "annules")
        buttons.forEachIndexed { index, button ->
            button.setOnClickListener {
                currentFilter = filters[index]
                styleChips(buttons, index)
                render()
            }
        }
        styleChips(buttons, 0)
    }

    private fun styleChips(buttons: List<MaterialButton>, selected: Int) {
        buttons.forEachIndexed { index, button ->
            if (index == selected) {
                button.setBackgroundColor(activeColor)
                button.setTextColor(android.graphics.Color.WHITE)
            } else {
                button.setBackgroundColor(android.graphics.Color.parseColor("#E5E7EB"))
                button.setTextColor(android.graphics.Color.parseColor("#374151"))
            }
        }
    }

    private fun load() {
        lifecycleScope.launch {
            allRides = repository.getAllScheduledRides()
            updateStats()
            render()
        }
    }

    private fun updateStats() {
        binding.tvScheduledCount.text = allRides.count { it.statut == Constants.RIDE_STATUS_SCHEDULED }.toString()
        binding.tvAssignedCount.text = allRides.count {
            it.statut == Constants.RIDE_STATUS_ACCEPTED ||
                it.statut == Constants.RIDE_STATUS_DRIVER_ARRIVING ||
                it.statut == Constants.RIDE_STATUS_ARRIVED
        }.toString()
        binding.tvInProgressCount.text = allRides.count { it.statut == Constants.RIDE_STATUS_STARTED }.toString()
        binding.tvCompletedCount.text = allRides.count { it.statut == Constants.RIDE_STATUS_COMPLETED }.toString()
        binding.tvCancelledCount.text = allRides.count { it.statut == Constants.RIDE_STATUS_CANCELLED }.toString()
    }

    private fun filteredList(): List<Ride> = when (currentFilter) {
        "programmees" -> allRides.filter { it.statut == Constants.RIDE_STATUS_SCHEDULED }
        "actifs" -> allRides.filter {
            it.statut == Constants.RIDE_STATUS_ACCEPTED ||
                it.statut == Constants.RIDE_STATUS_DRIVER_ARRIVING ||
                it.statut == Constants.RIDE_STATUS_ARRIVED ||
                it.statut == Constants.RIDE_STATUS_STARTED
        }
        "termines" -> allRides.filter { it.statut == Constants.RIDE_STATUS_COMPLETED }
        "annules" -> allRides.filter { it.statut == Constants.RIDE_STATUS_CANCELLED }
        else -> allRides
    }

    private fun render() {
        val filtered = filteredList()
        binding.tvListTitle.text = when (currentFilter) {
            "programmees" -> "${filtered.size} mission(s) programmee(s)"
            "actifs" -> "${filtered.size} mission(s) active(s)"
            "termines" -> "${filtered.size} mission(s) terminee(s)"
            "annules" -> "${filtered.size} annulation(s)"
            else -> "${filtered.size} planification(s)"
        }
        if (filtered.isEmpty()) {
            binding.tvEmpty.visibility = View.VISIBLE
            binding.recyclerView.visibility = View.GONE
            return
        }
        binding.tvEmpty.visibility = View.GONE
        binding.recyclerView.visibility = View.VISIBLE
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = ScheduledAdapter(filtered, onModify = { modifyRide(it) }, onReassign = { reassignRide(it) }, onCancel = { cancelRide(it) })
    }

    private fun modifyRide(ride: Ride) {
        val current = ride.heureDepart ?: System.currentTimeMillis()
        val constraints = CalendarConstraints.Builder()
            .setValidator(DateValidatorPointForward.from(System.currentTimeMillis() - 24 * 60 * 60 * 1000L))
            .build()
        val datePicker = MaterialDatePicker.Builder.datePicker()
            .setTitleText("Nouvel horaire - date")
            .setSelection(Date(current).utcMidnight())
            .setCalendarConstraints(constraints)
            .build()
        datePicker.addOnPositiveButtonClickListener { utcMillis ->
            val uc = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
            val base = Calendar.getInstance().apply {
                timeInMillis = current
                set(Calendar.YEAR, uc.get(Calendar.YEAR))
                set(Calendar.MONTH, uc.get(Calendar.MONTH))
                set(Calendar.DAY_OF_MONTH, uc.get(Calendar.DAY_OF_MONTH))
            }
            val timePicker = MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour(base.get(Calendar.HOUR_OF_DAY))
                .setMinute(base.get(Calendar.MINUTE))
                .setTitleText("Nouvel horaire - heure")
                .build()
            timePicker.addOnPositiveButtonClickListener {
                base.set(Calendar.HOUR_OF_DAY, timePicker.hour)
                base.set(Calendar.MINUTE, timePicker.minute)
                base.set(Calendar.SECOND, 0)
                base.set(Calendar.MILLISECOND, 0)
                lifecycleScope.launch {
                    val result = repository.updateRide(ride.id, mapOf("heureDepart" to base.timeInMillis))
                    if (result.isSuccess) {
                        Toast.makeText(this@AdminScheduledRidesActivity, "Horaire mis à jour", Toast.LENGTH_SHORT).show()
                        load()
                    } else {
                        Toast.makeText(this@AdminScheduledRidesActivity, "Erreur : ${result.exceptionOrNull()?.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            timePicker.show(supportFragmentManager, "TIME")
        }
        datePicker.show(supportFragmentManager, "DATE")
    }

    private fun reassignRide(ride: Ride) {
        AlertDialog.Builder(this)
            .setTitle("Réattribuer cette mission ?")
            .setMessage("La mission repassera disponible pour tous les chauffeurs éligibles.")
            .setPositiveButton("Réattribuer") { _, _ ->
                lifecycleScope.launch {
                    val result = repository.reassignScheduledRide(ride.id)
                    Toast.makeText(this@AdminScheduledRidesActivity,
                        if (result.isSuccess) "Mission remise dans le vivier" else "Erreur : ${result.exceptionOrNull()?.message}",
                        Toast.LENGTH_SHORT).show()
                    load()
                }
            }
            .setNegativeButton("Retour", null)
            .show()
    }

    private fun cancelRide(ride: Ride) {
        AlertDialog.Builder(this)
            .setTitle("Annuler cette planification ?")
            .setMessage("La mission sera annulée. Le chauffeur, s'il est assigné, sera libéré.")
            .setPositiveButton("Annuler") { _, _ ->
                lifecycleScope.launch {
                    val result = repository.cancelRide(ride.id, "Annulée par l'administrateur", "admin")
                    Toast.makeText(this@AdminScheduledRidesActivity,
                        if (result.isSuccess) "Planification annulée" else "Erreur : ${result.exceptionOrNull()?.message}",
                        Toast.LENGTH_SHORT).show()
                    load()
                }
            }
            .setNegativeButton("Retour", null)
            .show()
    }

    private class ScheduledAdapter(
        private val rides: List<Ride>,
        private val onModify: (Ride) -> Unit,
        private val onReassign: (Ride) -> Unit,
        private val onCancel: (Ride) -> Unit
    ) : RecyclerView.Adapter<ScheduledAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvPassenger: TextView = view.findViewById(R.id.tvPassenger)
            val tvStatus: TextView = view.findViewById(R.id.tvStatus)
            val tvDateTime: TextView = view.findViewById(R.id.tvDateTime)
            val tvPickup: TextView = view.findViewById(R.id.tvPickup)
            val tvDestination: TextView = view.findViewById(R.id.tvDestination)
            val tvDriver: TextView = view.findViewById(R.id.tvDriver)
            val tvPrice: TextView = view.findViewById(R.id.tvPrice)
            val btnModify: View = view.findViewById(R.id.btnModify)
            val btnReassign: View = view.findViewById(R.id.btnReassign)
            val btnCancel: View = view.findViewById(R.id.btnCancel)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_admin_scheduled, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val ride = rides[position]
            val millis = ride.heureDepart ?: ride.dateDemande.toDate().time
            holder.tvDateTime.text = SimpleDateFormat("E d MMM yyyy · HH:mm", Locale.getDefault())
                .format(Date(millis))
                .replaceFirstChar { it.uppercase() }
            val (label, bg) = statusOf(ride.statut)
            holder.tvStatus.text = label
            holder.tvStatus.setBackgroundResource(bg)
            holder.tvPickup.text = ReverseGeocodingUtils.formatDisplayAddress(ride.depart.adresse, ride.depart.lat, ride.depart.lng)
            holder.tvDestination.text = ReverseGeocodingUtils.formatDisplayAddress(ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng)
            holder.tvPrice.text = String.format(Locale.getDefault(), "%.2f €", (ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0))
            holder.tvDriver.text = "Chargement..."

            holder.itemView.post {
                loadNames(holder, ride)
            }

            val canModify = ride.statut == Constants.RIDE_STATUS_SCHEDULED ||
                ride.statut == Constants.RIDE_STATUS_ACCEPTED ||
                ride.statut == Constants.RIDE_STATUS_DRIVER_ARRIVING ||
                ride.statut == Constants.RIDE_STATUS_ARRIVED
            val canReassign = ride.statut == Constants.RIDE_STATUS_ACCEPTED ||
                ride.statut == Constants.RIDE_STATUS_DRIVER_ARRIVING ||
                ride.statut == Constants.RIDE_STATUS_ARRIVED
            val canCancel = ride.statut != Constants.RIDE_STATUS_COMPLETED && ride.statut != Constants.RIDE_STATUS_CANCELLED

            holder.btnModify.visibility = if (canModify) View.VISIBLE else View.GONE
            holder.btnReassign.visibility = if (canReassign) View.VISIBLE else View.GONE
            holder.btnCancel.visibility = if (canCancel) View.VISIBLE else View.GONE

            holder.btnModify.setOnClickListener { onModify(ride) }
            holder.btnReassign.setOnClickListener { onReassign(ride) }
            holder.btnCancel.setOnClickListener { onCancel(ride) }
        }

        override fun getItemCount(): Int = rides.size

        private fun statusOf(statut: String): Pair<String, Int> = when (statut) {
            Constants.RIDE_STATUS_SCHEDULED -> "Disponible" to R.drawable.bg_badge_green
            Constants.RIDE_STATUS_ACCEPTED -> "Acceptée" to R.drawable.bg_badge_blue
            Constants.RIDE_STATUS_DRIVER_ARRIVING, Constants.RIDE_STATUS_ARRIVED -> "En route" to R.drawable.bg_badge_amber
            Constants.RIDE_STATUS_STARTED -> "En cours" to R.drawable.bg_badge_blue
            Constants.RIDE_STATUS_COMPLETED -> "Terminée" to R.drawable.bg_badge_gray
            Constants.RIDE_STATUS_CANCELLED -> "Annulée" to R.drawable.bg_badge_red
            else -> statut to R.drawable.bg_badge_gray
        }

        private fun loadNames(holder: ViewHolder, ride: Ride) {
            val repo = FirebaseRepository()
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                val passenger = repo.getUserForDriver(ride.passagerId)
                holder.tvPassenger.text = passenger?.let { "${it.prenom} ${it.nom}" } ?: "Client ${ride.passagerId.take(8)}"
                if (ride.chauffeuseId != null) {
                    val driver = repo.getDriverData(ride.chauffeuseId!!)
                    holder.tvDriver.text = if (driver.isSuccess) "Chauffeur : ${driver.getOrNull()?.nomComplet}" else "Chauffeur assigné"
                } else {
                    holder.tvDriver.text = "Chauffeur : non assigné"
                }
            }
        }
    }
}

private fun Date.utcMidnight(): Long {
    val cal = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply { timeInMillis = this@utcMidnight.time }
    val local = Calendar.getInstance().apply {
        set(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
    }
    return local.timeInMillis
}