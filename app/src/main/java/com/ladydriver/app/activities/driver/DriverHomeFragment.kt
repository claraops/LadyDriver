package com.ladydriver.app.activities.driver

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.R
import com.ladydriver.app.databinding.FragmentDriverHomeBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import com.ladydriver.app.utils.NetworkUtils
import com.ladydriver.app.utils.ReverseGeocodingUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

class DriverHomeFragment : Fragment() {

    private var _binding: FragmentDriverHomeBinding? = null
    private val binding get() = _binding!!
    private val repository = FirebaseRepository()
    private var isOnline = false
    private var locationUpdateJob: Job? = null
    private var missionRefreshJob: Job? = null
    private var networkCallback: android.net.ConnectivityManager.NetworkCallback? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDriverHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnToggleStatus.setOnClickListener { toggleStatus() }
        binding.recyclerAvailableRides.layoutManager = LinearLayoutManager(requireContext())
        setupConnectivity()
        checkProfile()
    }

    /**
     * Un chauffeur ne voit les courses que si son profil a ete valide par
     * l'administration. Sinon, les listes sont masquees et un message dedie
     * s'affiche (le backend refuse aussi les lectures via firestore.rules).
     */
    private fun checkProfile() {
        val uid = repository.getCurrentUser()?.uid ?: return
        lifecycleScope.launch {
            val result = repository.getDriverData(uid)
            if (result.isSuccess) {
                when (result.getOrNull()!!.statutProfil) {
                    Constants.DRIVER_PROFILE_VALIDATED -> {
                        startObservingRides()
                        startObservingMissions()
                    }
                    Constants.DRIVER_PROFILE_PENDING -> showProfileBlock(
                        "Votre profil est en attente de validation.\n\nLes courses disponibles s'afficheront dès que votre dossier sera validé par l'administration."
                    )
                    Constants.DRIVER_PROFILE_REJECTED -> showProfileBlock(
                        "Votre profil a été refusé.\n\nVérifiez vos documents (onglet Documents), renvoyez-les si besoin, ou contactez le support."
                    )
                    Constants.DRIVER_PROFILE_SUSPENDED -> showProfileBlock(
                        "Votre profil est suspendu.\n\nContactez le support (Profil > Support / Réclamation)."
                    )
                    Constants.DRIVER_PROFILE_DOCS_REQUESTED -> showProfileBlock(
                        "Des documents complémentaires sont demandés.\n\nConsultez l'onglet Documents et renvoyez les documents demandés."
                    )
                    else -> showProfileBlock(
                        "Veuillez compléter votre profil et vos documents."
                    )
                }
            } else {
                showProfileBlock("Impossible de charger votre profil. Veuillez vous reconnecter.")
            }
        }
    }

    private fun showProfileBlock(message: String) {
        binding.recyclerAvailableRides.visibility = View.GONE
        binding.tvRideCount.visibility = View.GONE
        binding.tvScheduledTitle.visibility = View.GONE
        binding.tvScheduledEmpty.visibility = View.GONE
        binding.recyclerScheduledMissions.visibility = View.GONE
        binding.tvEmpty.visibility = View.VISIBLE
        binding.tvEmpty.text = message
        binding.btnToggleStatus.text = "PROFIL NON VALIDE"
    }

    private fun setupConnectivity() {
        val cm = requireContext().getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        networkCallback = NetworkUtils.registerCallback(requireContext()) { online ->
            binding.tvOffline.visibility = if (online) View.GONE else View.VISIBLE
        }
        binding.tvOffline.visibility = if (NetworkUtils.isOnline(requireContext())) View.GONE else View.VISIBLE
    }

    private fun toggleStatus() {
        val currentUser = repository.getCurrentUser()
        if (currentUser == null) {
            Toast.makeText(requireContext(), "Veuillez vous reconnecter", Toast.LENGTH_SHORT).show()
            return
        }

        if (isOnline) {
            setOnline(false)
            return
        }

        lifecycleScope.launch {
            val driverResult = repository.getDriverData(currentUser.uid)
            if (driverResult.isSuccess) {
                val driver = driverResult.getOrNull()!!
                when (driver.statutProfil) {
                    com.ladydriver.app.utils.Constants.DRIVER_PROFILE_VALIDATED -> {
                        setOnline(true)
                    }
                    com.ladydriver.app.utils.Constants.DRIVER_PROFILE_PENDING -> {
                        showBlockedDialog("Votre profil est en attente de validation par l'administration.")
                    }
                    com.ladydriver.app.utils.Constants.DRIVER_PROFILE_REJECTED -> {
                        showBlockedDialog("Votre profil a ete rejete. Veuillez contacter l'administration.")
                    }
                    com.ladydriver.app.utils.Constants.DRIVER_PROFILE_SUSPENDED -> {
                        showBlockedDialog("Votre profil a ete suspendu.")
                    }
                    com.ladydriver.app.utils.Constants.DRIVER_PROFILE_DOCS_REQUESTED -> {
                        showBlockedDocs("Des documents complementaires sont demandes. Consultez l'onglet Documents.")
                    }
                    else -> {
                        showBlockedDialog("Veuillez completer votre profil et vos documents.")
                    }
                }
            } else {
                showBlockedDialog("Impossible de charger votre profil.")
            }
        }
    }

    private fun showBlockedDialog(message: String) {
        AlertDialog.Builder(requireContext())
            .setTitle("Impossible de passer en ligne")
            .setMessage(message)
            .setPositiveButton("Compris", null)
            .show()
    }

    private fun showBlockedDocs(message: String) {
        AlertDialog.Builder(requireContext())
            .setTitle("Action requise")
            .setMessage(message)
            .setPositiveButton("Compris", null)
            .show()
    }

    private fun setOnline(online: Boolean) {
        val currentUser = repository.getCurrentUser() ?: return
        isOnline = online
        lifecycleScope.launch {
            val status = if (online) Constants.DRIVER_STATUS_ONLINE else Constants.DRIVER_STATUS_OFFLINE
            repository.updateDriverStatus(currentUser.uid, status, online)
            binding.btnToggleStatus.text = if (online) "HORS LIGNE" else "EN LIGNE"
            binding.btnToggleStatus.backgroundTintList = if (online)
                ContextCompat.getColorStateList(requireContext(), R.color.red)
            else
                ContextCompat.getColorStateList(requireContext(), R.color.green)

            if (online) {
                startLocationUpdates()
            } else {
                locationUpdateJob?.cancel()
            }
        }
    }

    private fun startLocationUpdates() {
        locationUpdateJob?.cancel()
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return

        locationUpdateJob = lifecycleScope.launch {
            while (isOnline) {
                try {
                    com.google.android.gms.location.LocationServices.getFusedLocationProviderClient(requireContext()).lastLocation
                        .addOnSuccessListener { location ->
                            if (location != null) {
                                val currentUser = repository.getCurrentUser() ?: return@addOnSuccessListener
                                lifecycleScope.launch {
                                    repository.updateDriverLocation(currentUser.uid, location.latitude, location.longitude)
                                }
                            }
                        }
                } catch (_: Exception) {}
                kotlinx.coroutines.delay(5000)
            }
        }
    }

    private fun startObservingRides() {
        lifecycleScope.launch {
            repository.observeAvailableRides().collect { rides ->
                binding.tvRideCount.text = "${rides.size} course(s) disponible(s)"
                if (rides.isEmpty()) {
                    binding.recyclerAvailableRides.visibility = View.GONE
                    binding.tvEmpty.visibility = View.VISIBLE
                } else {
                    binding.recyclerAvailableRides.visibility = View.VISIBLE
                    binding.tvEmpty.visibility = View.GONE
                    binding.recyclerAvailableRides.adapter = AvailableRidesAdapter(rides) { ride ->
                        openRidePreview(ride)
                    }
                }
            }
        }
    }

    private fun openRidePreview(ride: Ride) {
        startActivity(Intent(requireContext(), DriverRidePreviewActivity::class.java).apply {
            putExtra("ride_id", ride.id)
        })
    }

    private fun startObservingMissions() {
        missionRefreshJob?.cancel()
        missionRefreshJob = lifecycleScope.launch {
            while (true) {
                val missions = repository.getScheduledMissions(System.currentTimeMillis())
                renderScheduledMissions(missions)
                delay(30_000)
            }
        }
    }

    private fun renderScheduledMissions(missions: List<Ride>) {
        if (_binding == null) return
        if (missions.isEmpty()) {
            binding.tvScheduledTitle.visibility = View.GONE
            binding.tvScheduledEmpty.visibility = View.GONE
            binding.recyclerScheduledMissions.visibility = View.GONE
            return
        }
        binding.tvScheduledTitle.visibility = View.VISIBLE
        binding.tvScheduledEmpty.visibility = View.GONE
        binding.recyclerScheduledMissions.visibility = View.VISIBLE
        binding.recyclerScheduledMissions.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerScheduledMissions.adapter = ScheduledMissionsAdapter(missions) { mission ->
            acceptMission(mission)
        }
    }

    private fun acceptMission(ride: Ride) {
        val currentUser = repository.getCurrentUser() ?: run {
            Toast.makeText(requireContext(), "Veuillez vous reconnecter", Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            val result = repository.acceptRide(ride.id, currentUser.uid)
            if (result.isSuccess) {
                Toast.makeText(requireContext(), "Mission acceptée !", Toast.LENGTH_SHORT).show()
                startActivity(Intent(requireContext(), DriverRideActivity::class.java).apply {
                    putExtra("ride_id", ride.id)
                })
            } else {
                Toast.makeText(requireContext(), "Erreur : ${result.exceptionOrNull()?.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroyView() {
        missionRefreshJob?.cancel()
        locationUpdateJob?.cancel()
        val cm = requireContext().getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        NetworkUtils.unregisterCallback(cm, networkCallback)
        networkCallback = null
        super.onDestroyView()
        _binding = null
    }

    class AvailableRidesAdapter(
        private val rides: List<Ride>,
        private val onOpen: (Ride) -> Unit
    ) : RecyclerView.Adapter<AvailableRidesAdapter.ViewHolder>() {

        class ViewHolder(view: View) : androidx.recyclerview.widget.RecyclerView.ViewHolder(view) {
            val tvPickup: android.widget.TextView = view.findViewById(R.id.tvPickup)
            val tvDestination: android.widget.TextView = view.findViewById(R.id.tvDestination)
            val tvPrice: android.widget.TextView = view.findViewById(R.id.tvPrice)
            val tvDistance: android.widget.TextView = view.findViewById(R.id.tvDistance)
            val tvDuration: android.widget.TextView = view.findViewById(R.id.tvDuration)
            val btnAccept: View = view.findViewById(R.id.btnAccept)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_available_ride, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val ride = rides[position]
            holder.tvPickup.text = com.ladydriver.app.utils.ReverseGeocodingUtils.formatDisplayAddress(ride.depart.adresse, ride.depart.lat, ride.depart.lng)
            holder.tvDestination.text = com.ladydriver.app.utils.ReverseGeocodingUtils.formatDisplayAddress(ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng)
            holder.tvPrice.text = String.format("%.2f €", ride.prixEstime.coerceAtLeast(0.0))
            holder.tvDistance.text = if (ride.distanceKm > 0) String.format("%.1f km", ride.distanceKm) else "--"
            holder.tvDuration.text = if (ride.dureeEstimeeMinutes > 0) "${ride.dureeEstimeeMinutes} min" else "--"
            holder.btnAccept.setOnClickListener { onOpen(ride) }
        }

        override fun getItemCount() = rides.size
    }

    class ScheduledMissionsAdapter(
        private val rides: List<Ride>,
        private val onAccept: (Ride) -> Unit
    ) : RecyclerView.Adapter<ScheduledMissionsAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvMissionTime: android.widget.TextView = view.findViewById(R.id.tvMissionTime)
            val tvPickup: android.widget.TextView = view.findViewById(R.id.tvPickup)
            val tvDestination: android.widget.TextView = view.findViewById(R.id.tvDestination)
            val tvDistance: android.widget.TextView = view.findViewById(R.id.tvDistance)
            val tvDuration: android.widget.TextView = view.findViewById(R.id.tvDuration)
            val tvPrice: android.widget.TextView = view.findViewById(R.id.tvPrice)
            val btnAccept: android.widget.Button = view.findViewById(R.id.btnAccept)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_scheduled_mission, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val ride = rides[position]
            val millis = ride.heureDepart ?: ride.dateDemande.toDate().time
            holder.tvMissionTime.text = SimpleDateFormat("E d MMM · HH:mm", Locale.getDefault())
                .format(java.util.Date(millis))
                .replaceFirstChar { it.uppercase() }
            holder.tvPickup.text = ReverseGeocodingUtils.formatDisplayAddress(ride.depart.adresse, ride.depart.lat, ride.depart.lng)
            holder.tvDestination.text = ReverseGeocodingUtils.formatDisplayAddress(ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng)
            holder.tvPrice.text = String.format("%.2f €", ride.prixEstime.coerceAtLeast(0.0))
            holder.tvDistance.text = if (ride.distanceKm > 0) String.format("%.1f km", ride.distanceKm) else "--"
            holder.tvDuration.text = if (ride.dureeEstimeeMinutes > 0) "${ride.dureeEstimeeMinutes} min" else "--"
            holder.btnAccept.setOnClickListener { onAccept(ride) }
        }

        override fun getItemCount() = rides.size
    }
}
