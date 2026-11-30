package com.ladydriver.app.activities.driver

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.Circle
import com.google.android.gms.maps.model.CircleOptions
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.ladydriver.app.R
import com.ladydriver.app.databinding.FragmentDriverHomeBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.services.LocationService
import com.ladydriver.app.services.TrackingNotifications
import com.ladydriver.app.utils.Constants
import com.ladydriver.app.utils.NetworkUtils
import com.ladydriver.app.utils.ReverseGeocodingUtils
import com.ladydriver.app.utils.RouteUtils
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
    private var missionRefreshJob: Job? = null
    private var networkCallback: android.net.ConnectivityManager.NetworkCallback? = null
    private var pendingAfterPermissions: (() -> Unit)? = null

    // --- Carte des courses à proximité ---
    private var googleMap: GoogleMap? = null
    private var driverLocation: LatLng? = null
    private var locationAccuracy = 0f
    private var currentRides: List<Ride> = emptyList()
    private val rideMarkers = mutableMapOf<String, Marker>()
    private var driverMarker: Marker? = null
    private var accuracyCircle: Circle? = null
    private var lastPublishedPosition: LatLng? = null
    private var lastPublishedAt = 0L
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var mapLocationCallback: LocationCallback? = null
    private var profileValidated = false

    private val requestMapPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) {
            startMapLocationUpdates()
        } else {
            showMapPlaceholder("Autorisez la localisation pour voir les courses proches de vous.")
        }
    }

    private val requestTrackingPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val locationGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (locationGranted) {
            pendingAfterPermissions?.invoke()
        } else {
            Toast.makeText(requireContext(), "Autorisation de localisation refusée", Toast.LENGTH_LONG).show()
        }
        pendingAfterPermissions = null
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDriverHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnToggleStatus.setOnClickListener { toggleStatus() }
        binding.recyclerAvailableRides.layoutManager = LinearLayoutManager(requireContext())
        setupConnectivity()
        setupNearbyMap()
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
                val driver = result.getOrNull()!!
                when (driver.statutProfil) {
                    Constants.DRIVER_PROFILE_VALIDATED -> {
                        profileValidated = true
                        // L'état en ligne est porté par Firestore : un changement
                        // d'onglet ou un redémarrage ne doit pas masquer la carte.
                        isOnline = driver.statutConduite == Constants.DRIVER_STATUS_ONLINE
                        updateStatusButton()
                        binding.mapCard.visibility = View.VISIBLE
                        startObservingRides()
                        startObservingMissions()
                        updateMapVisibility()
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
        profileValidated = false
        binding.mapCard.visibility = View.GONE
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

    private fun updateStatusButton() {
        binding.btnToggleStatus.text = if (isOnline) "HORS LIGNE" else "EN LIGNE"
        binding.btnToggleStatus.backgroundTintList = ContextCompat.getColorStateList(
            requireContext(),
            if (isOnline) R.color.red else R.color.green
        )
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
                        withTrackingPermissions { setOnline(true) }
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
            updateStatusButton()

            if (online) {
                LocationService.start(requireContext())
            } else {
                LocationService.stop(requireContext())
                TrackingNotifications.cancelRideNotification(requireContext())
            }
            updateMapVisibility()
            renderAvailableRides(currentRides)
        }
    }

    /** Autorisation de localisation + notifications avant toute publication de position. */
    private fun withTrackingPermissions(action: () -> Unit) {
        val needed = mutableListOf<String>()
        val fineGranted = ActivityCompat.checkSelfPermission(
            requireContext(), Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ActivityCompat.checkSelfPermission(
            requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted && !coarseGranted) {
            needed += Manifest.permission.ACCESS_FINE_LOCATION
            needed += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (needed.isEmpty()) {
            action()
            return
        }
        pendingAfterPermissions = action
        requestTrackingPermissions.launch(needed.toTypedArray())
    }

    override fun onResume() {
        super.onResume()
        // La course peut avoir été terminée dans DriverRideActivity : le service
        // a été arrêté, on le relance si le chauffeur est toujours en ligne.
        if (isOnline) {
            LocationService.start(requireContext())
            updateMapVisibility()
        }
    }

    /* ------------------------------------------------------------------ */
    /* Carte et courses à proximité (mises à jour Firestore en temps réel) */
    /* ------------------------------------------------------------------ */

    private fun hasLocationPermission(): Boolean =
        ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun setupNearbyMap() {
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireContext())
        val existing = childFragmentManager.findFragmentById(R.id.mapContainer) as? SupportMapFragment
        val mapFragment = existing ?: SupportMapFragment().also {
            childFragmentManager.beginTransaction().replace(R.id.mapContainer, it).commit()
        }
        mapFragment.getMapAsync { map ->
            googleMap = map
            map.uiSettings.isMyLocationButtonEnabled = true
            map.uiSettings.isZoomControlsEnabled = false
            map.uiSettings.isCompassEnabled = true
            if (hasLocationPermission()) {
                try { map.isMyLocationEnabled = true } catch (_: SecurityException) { }
            }
            map.setOnMarkerClickListener { marker ->
                val id = marker.tag as? String
                if (id != null) {
                    currentRides.firstOrNull { it.id == id }?.let { openRidePreview(it) }
                    true
                } else {
                    false
                }
            }
            updateMapVisibility()
            if (isOnline) startMapLocationUpdates()
        }
    }

    private fun showMapPlaceholder(message: String?) {
        if (_binding == null) return
        binding.tvMapPlaceholder.visibility = if (message.isNullOrBlank()) View.GONE else View.VISIBLE
        binding.tvMapPlaceholder.text = message.orEmpty()
    }

    private fun updateMapVisibility() {
        if (!profileValidated || !isOnline) {
            stopMapLocationUpdates()
            if (profileValidated) {
                showMapPlaceholder("Passez en ligne pour voir les courses à proximité")
                clearMapMarkers()
                renderAvailableRides(currentRides)
            }
            return
        }
        if (!hasLocationPermission()) {
            requestMapPermissions.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
            return
        }
        if (driverLocation == null) showMapPlaceholder("Localisation en cours…")
        startMapLocationUpdates()
    }

    private fun startMapLocationUpdates() {
        if (!profileValidated || !isOnline || !hasLocationPermission()) return
        if (mapLocationCallback != null) return
        try {
            fusedLocationClient.lastLocation.addOnSuccessListener { location: Location? ->
                if (location != null) {
                    onDriverLocationChanged(
                        LatLng(location.latitude, location.longitude),
                        location.accuracy
                    )
                }
            }
            // Priorité à la précision : la carte doit montrer la position GPS
            // réelle de la chauffeuse, pas une approximation réseau.
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000L)
                .setMinUpdateIntervalMillis(2_000L)
                .setWaitForAccurateLocation(true)
                .build()
            val callback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    result.lastLocation?.let {
                        onDriverLocationChanged(
                            LatLng(it.latitude, it.longitude),
                            it.accuracy
                        )
                    }
                }
            }
            mapLocationCallback = callback
            fusedLocationClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (_: SecurityException) {
            showMapPlaceholder("Autorisez la localisation pour voir les courses proches de vous.")
        }
    }

    private fun stopMapLocationUpdates() {
        mapLocationCallback?.let { callback ->
            if (::fusedLocationClient.isInitialized) {
                fusedLocationClient.removeLocationUpdates(callback)
            }
        }
        mapLocationCallback = null
    }

    private fun onDriverLocationChanged(position: LatLng, accuracy: Float = 0f) {
        driverLocation = position
        locationAccuracy = accuracy
        try { googleMap?.isMyLocationEnabled = true } catch (_: SecurityException) { }
        if (isOnline && profileValidated) {
            showMapPlaceholder(null)
            publishDriverPosition(position)
        }
        renderAvailableRides(currentRides)
        renderMap()
    }

    /** Publie la position exacte pour le suivi passager sans écrire à chaque fix GPS. */
    private fun publishDriverPosition(position: LatLng) {
        val uid = repository.getCurrentUser()?.uid ?: return
        val now = System.currentTimeMillis()
        val movedEnough = lastPublishedPosition == null ||
            RouteUtils.distanceKm(lastPublishedPosition!!, position) > 0.05
        if (!movedEnough && now - lastPublishedAt < 30_000L) return
        lastPublishedPosition = position
        lastPublishedAt = now
        lifecycleScope.launch {
            repository.updateDriverLocation(uid, position.latitude, position.longitude)
        }
    }

    private fun clearMapMarkers() {
        rideMarkers.values.forEach { it.remove() }
        rideMarkers.clear()
        driverMarker?.remove()
        driverMarker = null
        accuracyCircle?.remove()
        accuracyCircle = null
    }

    private fun renderMap() {
        val map = googleMap ?: return
        clearMapMarkers()
        val here = driverLocation ?: return
        if (_binding == null || !profileValidated || !isOnline) return

        // Cercle de précision GPS : montre à la chauffeuse la zone réelle
        // dans laquelle se trouve le point retenu par le téléphone.
        val radius = locationAccuracy.takeIf { it > 0f }?.coerceIn(5f, 200f) ?: 20f
        accuracyCircle = map.addCircle(
            CircleOptions().center(here).radius(radius.toDouble())
                .fillColor(0x220E74F5.toInt()).strokeColor(0x880E74F5.toInt()).strokeWidth(2f)
        )
        driverMarker = map.addMarker(
            MarkerOptions().position(here).title("Votre position actuelle")
                .snippet(if (locationAccuracy > 0f) "Précision GPS : ${radius.toInt()} m" else "Position GPS")
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE))
        )

        val nearby = currentRides.take(10)
        if (nearby.isEmpty()) {
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(here, 16f))
            return
        }
        val builder = LatLngBounds.Builder().include(here)
        for (ride in nearby) {
            val position = LatLng(ride.depart.lat, ride.depart.lng)
            val distance = RouteUtils.distanceKm(here, position)
            val marker = map.addMarker(
                MarkerOptions().position(position)
                    .title(ReverseGeocodingUtils.formatDisplayAddress(ride.depart.adresse, ride.depart.lat, ride.depart.lng))
                    .snippet("${Constants.formatAmount(ride.prixEstime.coerceAtLeast(0.0))} · à ${String.format("%.1f", distance)} km")
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN))
            )
            marker?.tag = ride.id
            if (marker != null) rideMarkers[ride.id] = marker
            builder.include(position)
        }
        try {
            map.animateCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 100))
        } catch (_: IllegalStateException) {
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(here, 15f))
        }
    }

    private fun startObservingRides() {
        lifecycleScope.launch {
            repository.observeAvailableRides().collect { rides ->
                renderAvailableRides(rides)
            }
        }
    }

    /** Liste triée par distance au chauffeur, rafraîchie à chaque mouvement. */
    private fun renderAvailableRides(rides: List<Ride>) {
        if (_binding == null) return
        val sorted = if (driverLocation != null) {
            val here = driverLocation!!
            rides.sortedBy { RouteUtils.distanceKm(here, LatLng(it.depart.lat, it.depart.lng)) }
        } else {
            rides
        }
        currentRides = sorted
        binding.tvRideCount.text = "${sorted.size} course(s) à proximité"
        if (sorted.isEmpty()) {
            binding.recyclerAvailableRides.visibility = View.GONE
            binding.tvEmpty.visibility = View.VISIBLE
            binding.tvEmpty.text = if (isOnline) {
                "Aucune course disponible près de vous pour l'instant"
            } else {
                "Passez en ligne pour recevoir les courses à proximité"
            }
        } else {
            binding.recyclerAvailableRides.visibility = View.VISIBLE
            binding.tvEmpty.visibility = View.GONE
            binding.recyclerAvailableRides.adapter =
                AvailableRidesAdapter(sorted, driverLocation) { ride -> openRidePreview(ride) }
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
        stopMapLocationUpdates()
        googleMap = null
        clearMapMarkers()
        val cm = requireContext().getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        NetworkUtils.unregisterCallback(cm, networkCallback)
        networkCallback = null
        super.onDestroyView()
        _binding = null
    }

    class AvailableRidesAdapter(
        private val rides: List<Ride>,
        private val driverLocation: LatLng?,
        private val onOpen: (Ride) -> Unit
    ) : RecyclerView.Adapter<AvailableRidesAdapter.ViewHolder>() {

        class ViewHolder(view: View) : androidx.recyclerview.widget.RecyclerView.ViewHolder(view) {
            val tvPickup: android.widget.TextView = view.findViewById(R.id.tvPickup)
            val tvProximity: android.widget.TextView = view.findViewById(R.id.tvProximity)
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
            holder.tvProximity.text = if (driverLocation != null) {
                val distance = RouteUtils.distanceKm(
                    driverLocation!!, LatLng(ride.depart.lat, ride.depart.lng)
                )
                "à ${String.format("%.1f", distance)} km de vous"
            } else {
                "— de vous"
            }
            holder.tvDestination.text = com.ladydriver.app.utils.ReverseGeocodingUtils.formatDisplayAddress(ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng)
            holder.tvPrice.text = Constants.formatAmount(ride.prixEstime.coerceAtLeast(0.0))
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
            holder.tvPrice.text = Constants.formatAmount(ride.prixEstime.coerceAtLeast(0.0))
            holder.tvDistance.text = if (ride.distanceKm > 0) String.format("%.1f km", ride.distanceKm) else "--"
            holder.tvDuration.text = if (ride.dureeEstimeeMinutes > 0) "${ride.dureeEstimeeMinutes} min" else "--"
            holder.btnAccept.setOnClickListener { onAccept(ride) }
        }

        override fun getItemCount() = rides.size
    }
}
