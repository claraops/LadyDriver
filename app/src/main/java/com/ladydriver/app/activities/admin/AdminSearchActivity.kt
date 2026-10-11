package com.ladydriver.app.activities.admin

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.setPadding
import androidx.lifecycle.lifecycleScope
import com.google.android.material.card.MaterialCardView
import com.ladydriver.app.databinding.ActivityAdminSearchBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.models.User
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import com.ladydriver.app.utils.ReverseGeocodingUtils
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

class AdminSearchActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminSearchBinding
    private val repository = FirebaseRepository()
    private val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAdminSearchBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.btnSearch.setOnClickListener { performSearch() }
        binding.etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearch()
                true
            } else false
        }
    }

    private fun performSearch() {
        val query = binding.etSearch.text.toString().trim()
        if (query.isEmpty()) return
        binding.etSearch.clearFocus()
        hideKeyboard()
        binding.resultsContainer.removeAllViews()

        lifecycleScope.launch {
            val users = repository.searchUsers(query)
            val drivers = repository.searchDrivers(query)
            val rides = repository.searchRides(query)

            if (users.isEmpty() && drivers.isEmpty() && rides.isEmpty()) {
                binding.tvEmpty.visibility = View.VISIBLE
                return@launch
            }
            binding.tvEmpty.visibility = View.GONE

            addSection("UTILISATEURS (${users.size})") {
                users.forEach { user ->
                    addRow(
                        title = "${user.prenom} ${user.nom}".trim().ifBlank { user.email },
                        subtitle = "${user.email} · ${user.telephone.ifBlank { "tél. non renseigné" }}",
                        onClick = { showUserDialog(user) }
                    )
                }
            }
            addSection("CHAUFFEURES (${drivers.size})") {
                drivers.forEach { driver ->
                    addRow(
                        title = driver.nomComplet.ifBlank { driver.userId },
                        subtitle = "Statut profil : ${driver.statutProfil} · Note : ${driver.noteMoyenne}",
                        onClick = {
                            startActivity(Intent(this@AdminSearchActivity, AdminDriverDetailActivity::class.java)
                                .putExtra("driver_id", driver.userId))
                        }
                    )
                }
            }
            addSection("COURSES (${rides.size})") {
                rides.forEach { ride ->
                    addRow(
                        title = ride.numeroCourse.ifBlank { "#${ride.id.take(8)}" },
                        subtitle = "${statutLabel(ride.statut)} · ${ReverseGeocodingUtils.formatDisplayAddress(ride.depart.adresse, ride.depart.lat, ride.depart.lng)} → ${ReverseGeocodingUtils.formatDisplayAddress(ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng)}",
                        onClick = { showRideDialog(ride) }
                    )
                }
            }
        }
    }

    private fun addSection(header: String, buildRows: () -> Unit) {
        binding.resultsContainer.addView(TextView(this).apply {
            text = header
            textSize = 11f
            setTextColor(Color.parseColor("#9CA3AF"))
            letterSpacing = 0.06f
            setPadding(0, dp(16), 0, dp(8))
        })
        buildRows()
    }

    private fun addRow(title: String, subtitle: String, onClick: () -> Unit) {
        val card = MaterialCardView(this).apply {
            radius = dp(14).toFloat()
            elevation = dp(2).toFloat()
            setCardBackgroundColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16))
        }
        container.addView(TextView(this).apply {
            text = title
            textSize = 15f
            setTextColor(Color.parseColor("#1F2937"))
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        container.addView(TextView(this).apply {
            text = subtitle
            textSize = 12f
            setTextColor(Color.parseColor("#6B7280"))
            setPadding(0, dp(4), 0, 0)
        })
        card.addView(container)
        card.setOnClickListener { onClick() }
        binding.resultsContainer.addView(card)
    }

    private fun showUserDialog(user: User) {
        AlertDialog.Builder(this)
            .setTitle("${user.prenom} ${user.nom}".trim().ifBlank { "Utilisateur" })
            .setMessage(
                "Email : ${user.email}\n" +
                    "Téléphone : ${user.telephone.ifBlank { "-" }}\n" +
                    "Rôle : ${user.role}\n" +
                    "Note : ${user.noteMoyenne} (${user.nombreAvis} avis)\n" +
                    "UID : ${user.uid}"
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showRideDialog(ride: Ride) {
        val price = (ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0)
        AlertDialog.Builder(this)
            .setTitle(ride.numeroCourse.ifBlank { "#${ride.id.take(8)}" })
            .setMessage(
                "Statut : ${statutLabel(ride.statut)}\n" +
                    "Passager : ${ride.passagerId}\n" +
                    "Chauffeuse : ${ride.chauffeuseId ?: "non assignée"}\n" +
                    "Départ : ${ReverseGeocodingUtils.formatDisplayAddress(ride.depart.adresse, ride.depart.lat, ride.depart.lng)}\n" +
                    "Arrivée : ${ReverseGeocodingUtils.formatDisplayAddress(ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng)}\n" +
                    "Prix : ${String.format(Locale.FRANCE, "%.2f €", price)}\n" +
                    "Demandée le : ${dateFmt.format(ride.dateDemande.toDate())}"
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun statutLabel(statut: String): String = when (statut) {
        Constants.RIDE_STATUS_WAITING -> "En attente"
        Constants.RIDE_STATUS_SCHEDULED -> "Programmée"
        Constants.RIDE_STATUS_ACCEPTED -> "Acceptée"
        Constants.RIDE_STATUS_DRIVER_ARRIVING -> "Chauffeuse en route"
        Constants.RIDE_STATUS_ARRIVED -> "Arrivée"
        Constants.RIDE_STATUS_STARTED -> "En cours"
        Constants.RIDE_STATUS_COMPLETED -> "Terminée"
        Constants.RIDE_STATUS_CANCELLED -> "Annulée"
        else -> statut
    }

    private fun hideKeyboard() {
        val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.hideSoftInputFromWindow(binding.etSearch.windowToken, 0)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}