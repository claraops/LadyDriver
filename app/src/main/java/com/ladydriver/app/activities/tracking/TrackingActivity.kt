package com.ladydriver.app.activities.tracking

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.Polyline
import com.google.android.gms.maps.model.PolylineOptions
import com.ladydriver.app.R
import com.ladydriver.app.data.MobileMoneyClient
import com.ladydriver.app.data.TripShareClient
import com.ladydriver.app.data.TripShareUi
import com.ladydriver.app.utils.Constants
import com.ladydriver.app.activities.passenger.PaymentActivity
import com.ladydriver.app.activities.passenger.PaymentSuccessActivity
import com.ladydriver.app.databinding.ActivityTrackingBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.models.totalAPayer
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.services.TrackingNotifications
import com.ladydriver.app.utils.ReverseGeocodingUtils
import com.ladydriver.app.utils.RouteUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class TrackingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTrackingBinding
    private lateinit var googleMap: GoogleMap
    private val repository = FirebaseRepository()
    private var rideId: String? = null
    private var ride: Ride? = null
    private var driverMarker: Marker? = null
    private var pickupMarker: Marker? = null
    private var destinationMarker: Marker? = null
    private var routeLine: Polyline? = null
    private var routeCasing: Polyline? = null
    private var trailLine: Polyline? = null
    private var routeJob: Job? = null
    private var rideObserverJob: Job? = null
    private var driverObserverJob: Job? = null
    private var lastDriverPos: LatLng? = null
    private var lastRouteTime = 0L
    private var fullRouteCache: List<LatLng>? = null
    private var lastFullRouteFetch = 0L
    private var addressesResolved = false
    private var driverPhone: String? = null
    private var paymentObserverJob: Job? = null
    private var paymentSuccessLaunched = false

    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private val paymentLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                lifecycleScope.launch {
                    val refreshed = repository.getRideById(rideId ?: return@launch).getOrNull()
                    if (refreshed != null) {
                        ride = refreshed
                        updateUI(refreshed, null)
                    }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityTrackingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        rideId = intent.getStringExtra("ride_id")
        if (rideId == null) {
            Toast.makeText(this, "Course introuvable", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setupMap()
        setupListeners()
        observeRideUpdates()
    }

    private fun setupMap() {
        val mapFragment = supportFragmentManager.findFragmentById(R.id.mapTracking) as SupportMapFragment
        mapFragment.getMapAsync { gmap ->
            googleMap = gmap
            googleMap.uiSettings.isMyLocationButtonEnabled = false
            googleMap.uiSettings.isZoomControlsEnabled = false
            googleMap.uiSettings.isCompassEnabled = true
        }
    }

    private fun setupListeners() {
        binding.fabCallDriver.setOnClickListener {
            val phone = driverPhone
            if (phone.isNullOrBlank()) {
                Toast.makeText(this, "Numéro du chauffeur indisponible pour le moment", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            startActivity(Intent(Intent.ACTION_DIAL).apply {
                data = android.net.Uri.parse("tel:$phone")
            })
        }
        binding.btnShare.setOnClickListener { shareTrip() }
        binding.btnChoosePayment.setOnClickListener {
            val price = ride?.totalAPayer() ?: 0.0
            paymentLauncher.launch(Intent(this@TrackingActivity, PaymentActivity::class.java).apply {
                putExtra("ride_id", rideId)
                putExtra("estimated_price", price)
                putExtra(PaymentActivity.EXTRA_MODE, PaymentActivity.MODE_AUTHORIZE)
            })
        }
        binding.btnCancel.setOnClickListener {
            lifecycleScope.launch {
                val currentRideId = rideId ?: return@launch
                val userId = repository.getCurrentUser()?.uid ?: ""
                repository.cancelRide(currentRideId, "Annulé par le passager", userId)
                // Si une pré-autorisation digital a été posée, on la lève côté serveur.
                MobileMoneyClient.releasePayment(currentRideId)
                Toast.makeText(this@TrackingActivity, "Course annulée", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val nextRideId = intent.getStringExtra("ride_id")
        if (nextRideId.isNullOrBlank() || nextRideId == rideId) return

        // Réouverture depuis la notification ou l'historique sur une autre course :
        // on repart d'un état propre au lieu de garder les marqueurs précédents.
        rideObserverJob?.cancel()
        driverObserverJob?.cancel()
        routeJob?.cancel()
        rideId = nextRideId
        ride = null
        addressesResolved = false
        lastDriverPos = null
        fullRouteCache = null
        lastFullRouteFetch = 0L
        driverMarker?.remove()
        pickupMarker?.remove()
        destinationMarker?.remove()
        driverMarker = null
        pickupMarker = null
        destinationMarker = null
        removeRoute()
        removeTrail()
        observeRideUpdates()
    }

    private fun observeRideUpdates() {
        rideObserverJob?.cancel()
        rideObserverJob = lifecycleScope.launch {
            repository.observeRide(rideId!!).collect { updatedRide ->
                val prevStatut = ride?.statut
                ride = updatedRide
                updateUI(updatedRide, prevStatut)
                updatePersistentNotification(updatedRide)

                when (updatedRide.statut) {
                    "terminee" -> {
                        binding.tripStatus.text = "Course terminée. Confirmation du paiement en cours…"
                        TripShareClient.clearLink(this@TrackingActivity, updatedRide.id)
                        observePaymentForCompletion()
                    }
                    "annulee" -> {
                        binding.tripStatus.text = "Course annulée"
                        TripShareClient.clearLink(this@TrackingActivity, updatedRide.id)
                    }
                }
            }
        }
    }

    /**
     * Après la fin de course, on attend la capture effectuée par la chauffeuse.
     * Le passager n'a plus rien à payer : l'écran de suivi bascule vers le
     * récapitulatif et la notation dès que le serveur confirme le débit.
     */
    private fun observePaymentForCompletion() {
        if (paymentSuccessLaunched) return
        paymentObserverJob?.cancel()
        paymentObserverJob = lifecycleScope.launch {
            repository.observePayment(rideId!!).collect { payment ->
                when (payment?.statut) {
                    Constants.PAYMENT_STATUS_SUCCESS -> {
                        if (paymentSuccessLaunched) return@collect
                        paymentSuccessLaunched = true
                        paymentObserverJob?.cancel()
                        delay(600)
                        startActivity(
                            Intent(this@TrackingActivity, PaymentSuccessActivity::class.java).apply {
                                putExtra("ride_id", rideId)
                                putExtra("driver_id", ride?.chauffeuseId.orEmpty())
                                putExtra("payment_id", payment.id.ifBlank { rideId })
                                putExtra("amount", ride?.totalAPayer() ?: 0.0)
                                putExtra("method", payment.methode)
                                putExtra("is_cash", payment.methode == Constants.PAYMENT_METHOD_CASH)
                                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP
                            }
                        )
                        finish()
                    }
                    Constants.PAYMENT_STATUS_RELEASED -> {
                        binding.tripStatus.text = "Paiement annulé (course non effectuée)"
                    }
                    Constants.PAYMENT_STATUS_FAILED -> {
                        binding.tripStatus.text = "Paiement refusé — contactez le support"
                    }
                }
            }
        }
    }

    /**
     * La notification reste épinglée tant que la course n'est pas terminée :
     * un tap ramène directement ici, même depuis un autre écran ou l'accueil.
     */
    private fun updatePersistentNotification(r: Ride) {
        val active = r.statut != Constants.RIDE_STATUS_COMPLETED && r.statut != Constants.RIDE_STATUS_CANCELLED
        if (!active) {
            TrackingNotifications.cancelRideNotification(this)
            return
        }
        val (title, body) = when (r.statut) {
            Constants.RIDE_STATUS_WAITING -> "Recherche de votre chauffeur" to "Suivez l'évolution de votre course en temps réel."
            Constants.RIDE_STATUS_ACCEPTED, Constants.RIDE_STATUS_DRIVER_ARRIVING ->
                "Votre chauffeur arrive" to "Position et itinéraire mis à jour en direct."
            Constants.RIDE_STATUS_ARRIVED -> "Votre chauffeur est arrivé" to "Il vous attend au point de prise en charge."
            Constants.RIDE_STATUS_STARTED -> "Course en cours" to "Itinéraire, trajectoire et temps restant mis à jour en direct."
            else -> "Course LadyDriver" to "Touchez pour ouvrir le suivi."
        }
        TrackingNotifications.showRideNotification(this, rideId!!, title, body, active = true)
    }

    private fun updateUI(ride: Ride, prevStatut: String?) {
        displayAddresses(ride)

        val hasActiveDriver = ride.chauffeuseId != null && ride.statut != "terminee" && ride.statut != "annulee"
        if (hasActiveDriver && ride.chauffeuseId != null) {
            if (driverObserverJob == null) {
                loadDriverInfo(ride.chauffeuseId!!)
                startDriverTracking(ride.chauffeuseId!!)
            }
        } else {
            driverObserverJob?.cancel()
            driverObserverJob = null
            lastDriverPos = null
        }

        binding.tvPrice.text = Constants.formatAmount(ride.totalAPayer())

        val paymentStatus = ride.paiementStatut.orEmpty()
        binding.tvPaymentStatus.text = when (paymentStatus) {
            Constants.PAYMENT_STATUS_AUTHORIZED -> "Paiement pré-autorisé · débit à la fin"
            Constants.PAYMENT_STATUS_PENDING -> "Paiement en espèces à l'arrivée"
            Constants.PAYMENT_STATUS_SUCCESS -> "Paiement confirmé"
            Constants.PAYMENT_STATUS_RELEASED -> "Paiement annulé"
            Constants.PAYMENT_STATUS_FAILED -> "Paiement refusé"
            else -> "Paiement à choisir avant l'acceptation"
        }
        if (ride.montantAttente > 0) {
            binding.tvPaymentStatus.text = "${binding.tvPaymentStatus.text} · attente ${Constants.formatAmount(ride.montantAttente)}"
        }
        val waitingForPayment = listOf("en_attente", "programmee").contains(ride.statut) &&
            paymentStatus !in listOf(
                Constants.PAYMENT_STATUS_AUTHORIZED,
                Constants.PAYMENT_STATUS_PENDING,
                Constants.PAYMENT_STATUS_SUCCESS
            )
        binding.btnChoosePayment.visibility = if (waitingForPayment) View.VISIBLE else View.GONE

        val (statusText, etaText) = when (ride.statut) {
            "en_attente" -> Pair("Recherche d'un chauffeur...", "~${ride.dureeEstimeeMinutes} min")
            "acceptee", "chauffeur_en_route" -> Pair("Chauffeur en route", "")
            "arrivee" -> Pair("Le chauffeur est arrivé !", "Arrivé")
            "en_cours" -> Pair("En route vers votre destination", "")
            "terminee" -> Pair("Course terminée", "--")
            "annulee" -> Pair("Course annulée", "--")
            else -> Pair(ride.statut, "--")
        }
        binding.tripStatus.text = statusText
        if (etaText.isNotEmpty()) binding.tvEta.text = etaText

        if (ride.statut == "arrivee" && prevStatut != "arrivee") {
            binding.btnCancel.visibility = View.GONE
            binding.btnCancelRide.apply {
                text = "Embarquer"
                setOnClickListener {
                    lifecycleScope.launch {
                        repository.startRide(rideId!!)
                    }
                }
            }
            fitCameraToApart(LatLng(ride.depart.lat, ride.depart.lng), LatLng(ride.arrivee.lat, ride.arrivee.lng))
        }

        // La fin de course est décidée par la chauffeuse : le passager suit
        // seulement le trajet et attend la confirmation de paiement.
        if (ride.statut == "en_cours") {
            binding.btnCancelRide.visibility = View.GONE
            binding.tripStatus.text = "Course en cours · la chauffeuse terminera le trajet"
        }

        if (ride.statut == "en_attente" || ride.statut == "acceptee") {
            binding.btnCancelRide.apply {
                text = "Terminer la course"
                setOnClickListener { }
                visibility = View.GONE
            }
        }

        updateMapMarkers(ride)

        if (ride.statut == "en_attente") {
            drawRoute(LatLng(ride.depart.lat, ride.depart.lng), LatLng(ride.arrivee.lat, ride.arrivee.lng))
        }
    }

    private fun displayAddresses(ride: Ride) {
        if (addressesResolved) return
        binding.tvPickup.text = ReverseGeocodingUtils.formatDisplayAddress(ride.depart.adresse, ride.depart.lat, ride.depart.lng)
        binding.tvDestination.text = ReverseGeocodingUtils.formatDisplayAddress(ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng)
        if (ReverseGeocodingUtils.needsResolution(ride.depart.adresse) || ReverseGeocodingUtils.needsResolution(ride.arrivee.adresse)) {
            lifecycleScope.launch {
                val dep = ReverseGeocodingUtils.resolveDisplayAddress(this@TrackingActivity, ride.depart.adresse, ride.depart.lat, ride.depart.lng)
                val arr = ReverseGeocodingUtils.resolveDisplayAddress(this@TrackingActivity, ride.arrivee.adresse, ride.arrivee.lat, ride.arrivee.lng)
                binding.tvPickup.text = dep
                binding.tvDestination.text = arr
            }
        }
        addressesResolved = true
    }

    private fun loadDriverInfo(driverId: String) {
        lifecycleScope.launch {
            val driver = repository.getDriverData(driverId).getOrNull()
            val user = repository.getUserData(driverId).getOrNull()

            val fullName = listOfNotNull(user?.prenom?.takeIf { it.isNotBlank() }, user?.nom?.takeIf { it.isNotBlank() })
                .joinToString(" ")
                .ifBlank { driver?.nomComplet }
                ?.ifBlank { "Votre chauffeuse" }
            binding.driverName.text = fullName
            binding.carDetails.text = driver?.numeroLicence?.takeIf { it.isNotBlank() }
                ?.let { "Chauffeuse agréée · $it" } ?: "Chauffeuse agréée"
            driverPhone = user?.telephone?.takeIf { it.isNotBlank() }
            user?.photoUrl?.takeIf { it.isNotBlank() }?.let { photoUrl ->
                Glide.with(this@TrackingActivity).load(photoUrl).into(binding.driverPhoto)
            }

            val reviewCount = driver?.nombreAvis ?: 0
            binding.ratingRow.visibility = if (reviewCount > 0) View.VISIBLE else View.GONE
            if (reviewCount > 0) {
                binding.rating.text = String.format("%.1f", driver?.noteMoyenne ?: 0.0)
            }

            val vehicles = repository.getDriverVehicles(driverId).getOrNull().orEmpty()
            val vehicle = vehicles.firstOrNull { it.id == driver?.vehiculeActuelId }
                ?: vehicles.firstOrNull()
            if (vehicle != null) {
                val label = listOfNotNull(vehicle.marque.takeIf { it.isNotBlank() }, vehicle.modele.takeIf { it.isNotBlank() })
                    .joinToString(" ")
                binding.vehicleDetails.text = label.ifBlank { "Véhicule de la chauffeuse" }
                binding.vehiclePlate.text = vehicle.plaqueImmatriculation.takeIf { it.isNotBlank() }
                    ?.let { "Plaque : $it" } ?: ""
                if (vehicle.photoUrl.isNotBlank()) {
                    Glide.with(this@TrackingActivity).load(vehicle.photoUrl).into(binding.vehiclePhoto)
                }
            } else {
                binding.vehicleDetails.text = "Véhicule de la chauffeuse"
                binding.vehiclePlate.text = ""
            }
        }
    }

    private fun startDriverTracking(driverId: String) {
        driverObserverJob?.cancel()
        driverObserverJob = lifecycleScope.launch {
            repository.observeDriver(driverId).collect { driver ->
                val position = driver.position ?: return@collect
                val driverPos = LatLng(position.latitude, position.longitude)
                updateDriverMarker(driverPos)

                val currentRide = ride ?: return@collect
                val target = when (currentRide.statut) {
                    "acceptee", "chauffeur_en_route" -> LatLng(currentRide.depart.lat, currentRide.depart.lng)
                    "en_cours" -> LatLng(currentRide.arrivee.lat, currentRide.arrivee.lng)
                    else -> return@collect
                }
                drawLiveRoute(driverPos, target)
            }
        }
    }

    private fun drawLiveRoute(start: LatLng, end: LatLng) {
        if (!::googleMap.isInitialized) return
        val now = System.currentTimeMillis()
        val movedEnough = lastDriverPos == null || RouteUtils.distanceKm(lastDriverPos!!, start) > 0.4
        if (now - lastRouteTime < 12000 && !movedEnough) return
        lastRouteTime = now
        lastDriverPos = start

        routeJob?.cancel()
        routeJob = lifecycleScope.launch {
            val currentRide = ride ?: return@launch
            if (currentRide.statut == "en_cours") {
                drawProgressRoute(currentRide, start)
            } else {
                drawRouteToTarget(start, end)
            }
        }
    }

    private suspend fun drawRouteToTarget(start: LatLng, end: LatLng) {
        val info = RouteUtils.fetchRouteInfo(start, end)
        if (!::googleMap.isInitialized) return
        if (info?.points.isNullOrEmpty()) {
            binding.tvEta.text = "Itinéraire indisponible"
            return
        }
        removeTrail()
        removeRoute()
        if (info!!.points.size > 1) {
            routeCasing = googleMap.addPolyline(
                PolylineOptions().addAll(info.points).width(22f).color(0x66EF4444.toInt()).zIndex(1f)
            )
            routeLine = googleMap.addPolyline(
                PolylineOptions().addAll(info.points).width(10f).color(0xFFEF4444.toInt()).zIndex(2f)
            )
        }
        fitCameraToApart(start, end)
        binding.tvEta.text = "~${info.durationMinutes} min"
    }

    /**
     * En cours de course : l'itineraire part entier puis "diminue" a mesure que la
     * voiture avance - partie deja parcourue en gris, partie restante en rouge.
     * Recalcule automatiquement si le chauffeur quitte la route (> 300 m).
     */
    private suspend fun drawProgressRoute(ride: Ride, driverPos: LatLng) {
        var full = ensureFullRoute(ride)
        if (!::googleMap.isInitialized) return
        if (full.isEmpty()) {
            drawRouteToTarget(driverPos, LatLng(ride.arrivee.lat, ride.arrivee.lng))
            return
        }
        var nearest = RouteUtils.nearestPointIndex(full, driverPos)
        if (nearest.second > 0.3) {
            forceRefetchFullRoute()
            full = ensureFullRoute(ride)
            if (full.isEmpty()) return
            nearest = RouteUtils.nearestPointIndex(full, driverPos)
        }
        val idx = nearest.first.coerceIn(0, full.lastIndex)
        removeRoute()
        removeTrail()
        val remaining = full.subList(idx, full.size)
        if (remaining.size > 1) {
            routeCasing = googleMap.addPolyline(
                PolylineOptions().addAll(remaining).width(22f).color(0x66EF4444.toInt()).zIndex(1f)
            )
            routeLine = googleMap.addPolyline(
                PolylineOptions().addAll(remaining).width(10f).color(0xFFEF4444.toInt()).zIndex(2f)
            )
        }
        val trail = full.subList(0, idx + 1)
        if (trail.size > 1) {
            trailLine = googleMap.addPolyline(
                PolylineOptions().addAll(trail).width(8f).color(0xFF9CA3AF.toInt()).zIndex(0f)
            )
        }
        fitCameraToApart(driverPos, LatLng(ride.arrivee.lat, ride.arrivee.lng))
        val remainingFrac = if (full.size > 1) (full.size - idx).toDouble() / full.size else 0.0
        binding.tvEta.text = "~${(ride.dureeEstimeeMinutes * remainingFrac).toInt().coerceAtLeast(1)} min"
    }

    private suspend fun ensureFullRoute(ride: Ride): List<LatLng> {
        val now = System.currentTimeMillis()
        if (!fullRouteCache.isNullOrEmpty() && now - lastFullRouteFetch < 5 * 60_000) return fullRouteCache!!
        lastFullRouteFetch = now
        val info = RouteUtils.fetchRouteInfo(
            LatLng(ride.depart.lat, ride.depart.lng),
            LatLng(ride.arrivee.lat, ride.arrivee.lng)
        )
        fullRouteCache = info?.points ?: emptyList()
        return fullRouteCache!!
    }

    private fun forceRefetchFullRoute() {
        fullRouteCache = null
        lastFullRouteFetch = 0L
    }

    private fun removeRoute() {
        routeCasing?.remove()
        routeLine?.remove()
        routeCasing = null
        routeLine = null
    }

    private fun removeTrail() {
        trailLine?.remove()
        trailLine = null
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

    private fun updateMapMarkers(ride: Ride) {
        if (!::googleMap.isInitialized) return
        val pickup = LatLng(ride.depart.lat, ride.depart.lng)
        val destination = LatLng(ride.arrivee.lat, ride.arrivee.lng)

        if (pickupMarker == null) {
            pickupMarker = googleMap.addMarker(
                MarkerOptions().position(pickup).title("Départ").anchor(0.5f, 1f)
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_BLUE))
            )
        } else {
            pickupMarker?.position = pickup
        }
        if (destinationMarker == null) {
            destinationMarker = googleMap.addMarker(
                MarkerOptions().position(destination).title("Destination").anchor(0.5f, 1f)
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED))
            )
        } else {
            destinationMarker?.position = destination
        }
    }

    private fun updateDriverMarker(position: LatLng) {
        if (!::googleMap.isInitialized) return
        if (driverMarker == null) {
            driverMarker = googleMap.addMarker(
                MarkerOptions().position(position).title("Chauffeur").anchor(0.5f, 0.5f).flat(true)
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN))
            )
        } else {
            driverMarker?.position = position
        }
    }

    private fun drawRoute(start: LatLng, end: LatLng) {
        routeJob?.cancel()
        routeLine?.remove()
        routeCasing?.remove()
        routeLine = null
        routeCasing = null

        routeJob = lifecycleScope.launch {
            val points = RouteUtils.fetchRoute(start, end)
            if (!::googleMap.isInitialized) return@launch
            if (points.isEmpty()) {
                binding.tvEta.text = "Itinéraire indisponible"
                fitCameraToApart(start, end)
                return@launch
            }
            routeCasing = googleMap.addPolyline(
                PolylineOptions().addAll(points).width(22f).color(0x66EF4444.toInt()).zIndex(1f)
            )
            routeLine = googleMap.addPolyline(
                PolylineOptions().addAll(points).width(10f).color(0xFFEF4444.toInt()).zIndex(2f)
            )
            fitCameraToApart(start, end)
        }
    }

    private fun fitCameraToApart(start: LatLng, end: LatLng) {
        if (!::googleMap.isInitialized) return
        if (RouteUtils.distanceKm(start, end) < 0.05) {
            googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(start, 16f))
            return
        }
        val bounds = LatLngBounds.Builder().include(start).include(end).build()
        googleMap.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 120))
    }

    override fun onDestroy() {
        rideObserverJob?.cancel()
        driverObserverJob?.cancel()
        routeJob?.cancel()
        paymentObserverJob?.cancel()
        super.onDestroy()
    }
}