package com.ladydriver.app.activities.driver

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.Polyline
import com.google.android.gms.maps.model.PolylineOptions
import com.ladydriver.app.R
import com.ladydriver.app.data.MobileMoneyClient
import com.ladydriver.app.data.TripShareClient
import com.ladydriver.app.data.TripShareUi
import com.ladydriver.app.databinding.ActivityDriverRideBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.models.totalAPayer
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.services.LocationService
import com.ladydriver.app.services.TrackingNotifications
import com.ladydriver.app.utils.Constants
import com.ladydriver.app.utils.RouteUtils
import com.ladydriver.app.utils.ReverseGeocodingUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class DriverRideActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDriverRideBinding
    private lateinit var googleMap: GoogleMap
    private val repository = FirebaseRepository()
    private var rideId: String? = null
    private var ride: Ride? = null
    private var lastKnownLocation: Location? = null
    private var pickupMarker: Marker? = null
    private var destinationMarker: Marker? = null
    private var routeLine: Polyline? = null
    private var routeCasing: Polyline? = null
    private var routeJob: Job? = null
    private var locationJob: Job? = null
    private var paymentObserverJob: Job? = null
    private var lastRouteStart: LatLng? = null
    private var ratingLaunched = false
    private var previousStatus: String? = null
    private var historyMode = false
    private var captureEnCours = false

    private val requestTrackingPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.all { it }) {
            enableLocation()
            ride?.statut?.let { updateUIForStatus(it) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val role = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE)
            .getString(Constants.PREF_USER_ROLE, null)
        if (role != "driver") {
            startActivity(Intent(this, com.ladydriver.app.activities.welcome.WelcomeActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
            finish()
            return
        }

        historyMode = intent.getBooleanExtra("history_mode", false)
        binding = ActivityDriverRideBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        rideId = intent.getStringExtra("ride_id")
        if (rideId == null) {
            Toast.makeText(this, "Course introuvable", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        requestPermissionsIfNeeded()
        setupMap()
        enableLocation()
        startLocationPolling()
        setupButtons()
        observeRideUpdates()
        observePayment()

        // Le suivi reste actif même quand l'écran est quitté : publication de
        // position via le foreground service, pas seulement via cette Activity.
        LocationService.start(this, rideId)
    }

    private fun requestPermissionsIfNeeded() {
        val needed = mutableListOf<String>()
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.ACCESS_FINE_LOCATION
            needed += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (needed.isNotEmpty()) requestTrackingPermissions.launch(needed.toTypedArray())
    }

    private fun setupMap() {
        val mapFragment = supportFragmentManager.findFragmentById(R.id.mapView) as SupportMapFragment
        mapFragment.getMapAsync { gmap ->
            googleMap = gmap
            googleMap.uiSettings.isMyLocationButtonEnabled = false
            googleMap.uiSettings.isZoomControlsEnabled = false
            googleMap.uiSettings.isCompassEnabled = true
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                googleMap.isMyLocationEnabled = true
            }
            loadRide()
        }
    }

    private fun enableLocation() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            LocationServices.getFusedLocationProviderClient(this).lastLocation
                .addOnSuccessListener { location ->
                    if (location != null) {
                        lastKnownLocation = location
                    }
                }
        }
    }

    private fun startLocationPolling() {
        locationJob?.cancel()
        locationJob = lifecycleScope.launch {
            while (true) {
                try {
                    if (ActivityCompat.checkSelfPermission(this@DriverRideActivity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                        LocationServices.getFusedLocationProviderClient(this@DriverRideActivity).lastLocation
                            .addOnSuccessListener { location ->
                                if (location != null) {
                                    lastKnownLocation = location
                                    val r = ride ?: return@addOnSuccessListener
                                    val st = r.statut
                                    if (st == "acceptee" || st == "chauffeur_en_route" || st == "en_cours") {
                                        repository.getCurrentUser()?.uid?.let { driverUid ->
                                            lifecycleScope.launch {
                                                repository.updateDriverLocation(driverUid, location.latitude, location.longitude)
                                            }
                                        }
                                        val curr = LatLng(location.latitude, location.longitude)
                                        val moved = lastRouteStart == null || RouteUtils.distanceKm(lastRouteStart!!, curr) > 0.3
                                        if (moved) {
                                            lastRouteStart = curr
                                            val target = if (st == "en_cours")
                                                LatLng(r.arrivee.lat, r.arrivee.lng)
                                            else
                                                LatLng(r.depart.lat, r.depart.lng)
                                            drawRoute(curr, target)
                                        }
                                    }
                                }
                            }
                    }
                } catch (_: Exception) {}
                kotlinx.coroutines.delay(5000)
            }
        }
    }

    private fun loadRide() {
        lifecycleScope.launch {
            val rideResult = repository.getRideById(rideId!!)
            if (rideResult.isSuccess) {
                val r = rideResult.getOrNull()!!
                ride = r
                displayAddresses(r)
                binding.tvPrice.text = Constants.formatAmount(r.totalAPayer())
                if (r.montantAttente > 0) {
                    Toast.makeText(
                        this@DriverRideActivity,
                        "Attente facturée : ${r.attenteMinutesFacturees} min · ${Constants.formatAmount(r.montantAttente)}",
                        Toast.LENGTH_LONG
                    ).show()
                }

                updateMapMarkers(r)
                val pickup = LatLng(r.depart.lat, r.depart.lng)
                val destination = LatLng(r.arrivee.lat, r.arrivee.lng)
                if (::googleMap.isInitialized) {
                    fitCameraToApart(pickup, destination)
                }
                updateUIForStatus(r.statut)
            }
        }
    }

    private fun displayAddresses(r: Ride) {
        binding.tvPickup.text = ReverseGeocodingUtils.formatDisplayAddress(r.depart.adresse, r.depart.lat, r.depart.lng)
        binding.tvDestination.text = ReverseGeocodingUtils.formatDisplayAddress(r.arrivee.adresse, r.arrivee.lat, r.arrivee.lng)
        if (ReverseGeocodingUtils.needsResolution(r.depart.adresse) || ReverseGeocodingUtils.needsResolution(r.arrivee.adresse)) {
            lifecycleScope.launch {
                binding.tvPickup.text = ReverseGeocodingUtils.resolveDisplayAddress(this@DriverRideActivity, r.depart.adresse, r.depart.lat, r.depart.lng)
                binding.tvDestination.text = ReverseGeocodingUtils.resolveDisplayAddress(this@DriverRideActivity, r.arrivee.adresse, r.arrivee.lat, r.arrivee.lng)
            }
        }
    }

    private fun fitCameraToApart(start: LatLng, end: LatLng) {
        if (!::googleMap.isInitialized) return
        if (RouteUtils.distanceKm(start, end) < 0.05) {
            googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(start, 16f))
            return
        }
        val bounds = com.google.android.gms.maps.model.LatLngBounds.Builder().include(start).include(end).build()
        googleMap.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 120))
    }

    private fun updateMapMarkers(r: Ride) {
        if (!::googleMap.isInitialized) return
        pickupMarker?.remove()
        pickupMarker = googleMap.addMarker(
            MarkerOptions().position(LatLng(r.depart.lat, r.depart.lng)).title("Client").anchor(0.5f, 1f)
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_BLUE))
        )
        destinationMarker?.remove()
        destinationMarker = googleMap.addMarker(
            MarkerOptions().position(LatLng(r.arrivee.lat, r.arrivee.lng)).title("Destination").anchor(0.5f, 1f)
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED))
        )
    }

    private fun observeRideUpdates() {
        lifecycleScope.launch {
            repository.observeRide(rideId!!).collect { updatedRide ->
                val statusChanged = updatedRide.statut != previousStatus
                previousStatus = updatedRide.statut
                ride = updatedRide
                updateUIForStatus(updatedRide.statut)
                if (statusChanged) applyStatusToTracking(updatedRide)
            }
        }
    }

    /** Départ/arrivée figés et cartographie recadrée à chaque changement de statut. */
    private fun applyStatusToTracking(r: Ride) {
        updateMapMarkers(r)
        if (::googleMap.isInitialized) {
            val departure = LatLng(r.depart.lat, r.depart.lng)
            val destination = LatLng(r.arrivee.lat, r.arrivee.lng)
            val target = if (r.statut == Constants.RIDE_STATUS_STARTED) destination else departure
            fitCameraToApart(currentPosition() ?: departure, target)
        }
        when (r.statut) {
            Constants.RIDE_STATUS_ACCEPTED,
            Constants.RIDE_STATUS_DRIVER_ARRIVING,
            Constants.RIDE_STATUS_ARRIVED,
            Constants.RIDE_STATUS_STARTED -> LocationService.start(this, r.id)
            Constants.RIDE_STATUS_COMPLETED, Constants.RIDE_STATUS_CANCELLED -> {
                LocationService.stop(this)
                TrackingNotifications.cancelRideNotification(this)
                TripShareClient.clearLink(this, r.id)
            }
        }
    }

    private fun hideActions() {
        binding.btnAccept.visibility = View.GONE
        binding.btnArrived.visibility = View.GONE
        binding.btnStart.visibility = View.GONE
        binding.btnComplete.visibility = View.GONE
    }

    private fun updateUIForStatus(status: String) {
        when (status) {
            "en_attente" -> {
                binding.tvStatus.text = "Nouvelle course disponible"
                hideActions()
                binding.btnAccept.visibility = View.VISIBLE
                binding.layoutPassenger.visibility = View.GONE
                binding.divider.visibility = View.GONE
            }
            "acceptee", "chauffeur_en_route" -> {
                binding.tvStatus.text = "En route vers le client"
                hideActions()
                binding.btnArrived.visibility = View.VISIBLE
                binding.btnArrived.isEnabled = true
                binding.layoutPassenger.visibility = View.VISIBLE
                binding.divider.visibility = View.VISIBLE
                loadPassengerInfo()
                // Itinéraire GPS immédiat, avant même le premier fix GPS.
                updateMapRouteToPickup()
            }
            "arrivee" -> {
                binding.tvStatus.text = "Arrivé chez le client"
                hideActions()
                binding.btnStart.visibility = View.VISIBLE
                binding.btnStart.isEnabled = true
                binding.layoutPassenger.visibility = View.VISIBLE
                binding.divider.visibility = View.VISIBLE
                loadPassengerInfo()
                // Aperçu de l'itinéraire vers la destination avant le départ.
                updateMapRouteToDestination()
            }
            "en_cours" -> {
                binding.tvStatus.text = "Course en cours"
                hideActions()
                binding.btnComplete.visibility = View.VISIBLE
                binding.btnComplete.isEnabled = true
                updateMapRouteToDestination()
            }
            "terminee" -> {
                binding.tvStatus.text = "Course terminée"
                hideActions()
                // En mode historique ou pendant la capture, on ne relance ni
                // notation ni fermeture : le flux de paiement garde la main.
                if (!historyMode && !captureEnCours) finishRideFlow()
            }
            "annulee" -> {
                binding.tvStatus.text = "Course annulée"
                hideActions()
                binding.layoutPassenger.visibility = View.GONE
                binding.divider.visibility = View.GONE
            }
        }
    }

    /** Note du passager puis retour à l'accueil, une seule fois par course. */
    private fun finishRideFlow() {
        if (historyMode || ratingLaunched) return
        ratingLaunched = true
        lifecycleScope.launch {
            delay(1000)
            val passengerId = ride?.passagerId
            if (passengerId != null) {
                startActivity(Intent(this@DriverRideActivity, DriverRatingActivity::class.java).apply {
                    putExtra("ride_id", rideId)
                    putExtra("passenger_id", passengerId)
                })
            }
            finish()
        }
    }

    /** Statut du moyen de paiement choisi par la passagère. */
    private fun observePayment() {
        paymentObserverJob?.cancel()
        paymentObserverJob = lifecycleScope.launch {
            repository.observePayment(rideId!!).collect { payment ->
                binding.tvPaymentStatus.text = when (payment?.statut) {
                    Constants.PAYMENT_STATUS_AUTHORIZED ->
                        "Paiement ${payment?.methode?.methodLabel().orEmpty()} pré-autorisé · capture après la course"
                    Constants.PAYMENT_STATUS_PENDING ->
                        "Paiement en espèces à confirmer à la fin"
                    Constants.PAYMENT_STATUS_SUCCESS ->
                        "Paiement capturé · gains crédités"
                    Constants.PAYMENT_STATUS_RELEASED ->
                        "Autorisation levée (course annulée)"
                    else -> "En attente du choix de paiement de la passagère"
                }
            }
        }
    }

    private fun String.methodLabel(): String = when (this) {
        Constants.PAYMENT_METHOD_ORANGE -> "Orange Money"
        Constants.PAYMENT_METHOD_MTN -> "MTN MoMo"
        Constants.PAYMENT_METHOD_CASH -> "en espèces"
        else -> this
    }

    private fun loadPassengerInfo() {
        lifecycleScope.launch {
            if (ride?.passagerId != null) {
                val userResult = repository.getUserData(ride!!.passagerId)
                if (userResult.isSuccess) {
                    val user = userResult.getOrNull()!!
                    binding.tvPassengerName.text = "${user.prenom} ${user.nom}"
                    binding.tvPassengerPhone.text = user.telephone.ifBlank { "Pas de numéro" }
                    if (user.photoUrl.isNotBlank()) {
                        Glide.with(this@DriverRideActivity).load(user.photoUrl).into(binding.passengerPhoto)
                    }
                }
            }
        }
    }

    private fun updateMapRouteToPickup() {
        ride?.let { r ->
            if (!::googleMap.isInitialized) return
            val end = LatLng(r.depart.lat, r.depart.lng)
            val start = currentPosition()
            if (start == null) {
                showGpsFallback()
                drawRoute(LatLng(r.depart.lat, r.depart.lng), LatLng(r.arrivee.lat, r.arrivee.lng))
                return
            }
            lastRouteStart = start
            drawRoute(start, end)
        }
    }

    private fun updateMapRouteToDestination() {
        ride?.let { r ->
            if (!::googleMap.isInitialized) return
            val end = LatLng(r.arrivee.lat, r.arrivee.lng)
            val start = currentPosition()
            if (start == null) {
                showGpsFallback()
                drawRoute(LatLng(r.depart.lat, r.depart.lng), end)
                return
            }
            lastRouteStart = start
            drawRoute(start, end)
        }
    }

    private fun showGpsFallback() {
        binding.tvRouteEta.visibility = View.VISIBLE
        binding.tvRouteEta.text = "Position GPS en cours · itinéraire de référence affiché"
    }

    private fun currentPosition(): LatLng? {
        val loc = lastKnownLocation ?: if (::googleMap.isInitialized) googleMap.myLocation else null
        return loc?.let { LatLng(it.latitude, it.longitude) }
    }

    private fun setupButtons() {
        binding.btnAccept.setOnClickListener {
            val currentDriver = repository.getCurrentUser()?.uid ?: return@setOnClickListener
            lifecycleScope.launch {
                val result = repository.acceptRide(rideId!!, currentDriver)
                if (result.isSuccess) {
                    Toast.makeText(this@DriverRideActivity, "Course acceptée", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this@DriverRideActivity, "Erreur: ${result.exceptionOrNull()?.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnArrived.setOnClickListener {
            binding.btnArrived.isEnabled = false
            lifecycleScope.launch {
                val result = repository.arriveAtPickup(rideId!!)
                binding.btnArrived.isEnabled = true
                if (result.isSuccess) {
                    Toast.makeText(this@DriverRideActivity, "Arrivé au point de rendez-vous", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        this@DriverRideActivity,
                        "Impossible d'enregistrer l'arrivée : ${result.exceptionOrNull()?.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        binding.btnStart.setOnClickListener {
            binding.btnStart.isEnabled = false
            lifecycleScope.launch {
                val result = repository.startRide(rideId!!)
                binding.btnStart.isEnabled = true
                if (result.isSuccess) {
                    Toast.makeText(this@DriverRideActivity, "Course démarrée", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        this@DriverRideActivity,
                        "Impossible de démarrer : ${result.exceptionOrNull()?.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        binding.btnComplete.setOnClickListener {
            binding.btnComplete.isEnabled = false
            captureEnCours = true
            lifecycleScope.launch {
                val currentRideId = rideId ?: run {
                    captureEnCours = false
                    binding.btnComplete.isEnabled = true
                    return@launch
                }
                val finalPrice = ride?.totalAPayer() ?: 0.0
                val completed = repository.completeRide(currentRideId, finalPrice)
                if (completed.isFailure) {
                    captureEnCours = false
                    binding.btnComplete.isEnabled = true
                    Toast.makeText(
                        this@DriverRideActivity,
                        "Impossible de terminer : ${completed.exceptionOrNull()?.message}",
                        Toast.LENGTH_LONG
                    ).show()
                    return@launch
                }
                // La chauffeuse capture le montant : le serveur debite le client
                // et credite les gains. Aucun montant n'est ecrit par l'application.
                val capture = MobileMoneyClient.capturePayment(currentRideId)
                binding.btnComplete.isEnabled = true
                if (capture.isSuccess) {
                    binding.tvPaymentStatus.text = "Paiement capturé · gains crédités"
                    Toast.makeText(this@DriverRideActivity, "Course terminée et paiement confirmé", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        this@DriverRideActivity,
                        "Course terminée. Paiement à confirmer : ${capture.exceptionOrNull()?.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
                captureEnCours = false
                // On ne quitte la course qu'après la tentative de capture.
                finishRideFlow()
            }
        }

        binding.fabCallPassenger.setOnClickListener {
            val phone = binding.tvPassengerPhone.text.toString()
            if (phone.isNotBlank() && phone != "Pas de numéro") {
                val intent = Intent(Intent.ACTION_DIAL).apply { data = android.net.Uri.parse("tel:$phone") }
                startActivity(intent)
            } else {
                Toast.makeText(this, "Numéro non disponible", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnShare.setOnClickListener { shareTrip() }
    }

    private fun shareTrip() {
        val r = ride ?: return
        TripShareUi.open(this, r.id)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val id = rideId ?: return
        TripShareUi.handleContactResult(this, id, requestCode, data)
    }

    private fun drawRoute(start: LatLng, end: LatLng) {
        routeJob?.cancel()
        routeLine?.remove()
        routeCasing?.remove()
        routeLine = null
        routeCasing = null
        binding.tvRouteEta.visibility = android.view.View.GONE

        routeJob = lifecycleScope.launch {
            val info = RouteUtils.fetchRouteInfo(start, end)
            if (!::googleMap.isInitialized) return@launch
            val points = info?.points
            if (points.isNullOrEmpty()) {
                binding.tvRouteEta.visibility = View.VISIBLE
                binding.tvRouteEta.text = "Itinéraire indisponible · vérifiez la connexion"
                RouteUtils.lastError?.let { android.util.Log.w("DriverRide", "route: $it") }
                fitCameraToApart(start, end)
                return@launch
            }

            routeCasing = googleMap.addPolyline(
                PolylineOptions().addAll(points).width(22f).color(0x661E88E5.toInt()).zIndex(1f)
            )
            routeLine = googleMap.addPolyline(
                PolylineOptions().addAll(points).width(10f).color(0xFF1E88E5.toInt()).zIndex(2f)
            )
            fitCameraToApart(start, end)
            binding.tvRouteEta.visibility = android.view.View.VISIBLE
            binding.tvRouteEta.text = "~${info.durationMinutes} min d'arrivée"
        }
    }

    override fun onDestroy() {
        locationJob?.cancel()
        routeJob?.cancel()
        paymentObserverJob?.cancel()
        super.onDestroy()
    }
}
