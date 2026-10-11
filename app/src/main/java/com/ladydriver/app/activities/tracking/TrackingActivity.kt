package com.ladydriver.app.activities.tracking

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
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
import com.ladydriver.app.activities.passenger.PaymentActivity
import com.ladydriver.app.databinding.ActivityTrackingBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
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
    private var driverObserverJob: Job? = null
    private var lastDriverPos: LatLng? = null
    private var lastRouteTime = 0L
    private var fullRouteCache: List<LatLng>? = null
    private var lastFullRouteFetch = 0L
    private var addressesResolved = false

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
            Toast.makeText(this, "Appel du chauffeur...", Toast.LENGTH_SHORT).show()
        }
        binding.btnShare.setOnClickListener { shareTrip() }
        binding.btnCancel.setOnClickListener {
            lifecycleScope.launch {
                val userId = repository.getCurrentUser()?.uid ?: ""
                repository.cancelRide(rideId!!, "Annulé par le passager", userId)
                Toast.makeText(this@TrackingActivity, "Course annulée", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun observeRideUpdates() {
        lifecycleScope.launch {
            repository.observeRide(rideId!!).collect { updatedRide ->
                val prevStatut = ride?.statut
                ride = updatedRide
                updateUI(updatedRide, prevStatut)

                when (updatedRide.statut) {
                    "terminee" -> {
                        binding.tripStatus.text = "Course terminée. Merci !"
                        delay(1200)
                        startActivity(Intent(this@TrackingActivity, PaymentActivity::class.java).apply {
                            putExtra("ride_id", rideId)
                            putExtra("estimated_price", (updatedRide.prixFinal ?: updatedRide.prixEstime).coerceAtLeast(0.0))
                        })
                        finish()
                    }
                }
            }
        }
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

        binding.tvPrice.text = String.format("%.2f €", (ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0))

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

        if (ride.statut == "en_cours" && prevStatut != "en_cours") {
            binding.btnCancelRide.apply {
                text = "Terminer la course"
                setOnClickListener {
                    val finalPrice = (ride.prixFinal ?: ride.prixEstime).coerceAtLeast(0.0)
                    lifecycleScope.launch {
                        repository.completeRide(rideId!!, finalPrice)
                    }
                }
                visibility = View.VISIBLE
            }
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
            val driverResult = repository.getDriverData(driverId)
            if (driverResult.isSuccess) {
                val driver = driverResult.getOrNull()
                binding.driverName.text = driver?.nomComplet ?: "Chauffeur"
                binding.carDetails.text = driver?.numeroLicence?.takeIf { it.isNotBlank() } ?: ""
                binding.rating.text = String.format("%.1f", driver?.noteMoyenne ?: 0.0)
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
        val origin = lastDriverPos ?: LatLng(r.depart.lat, r.depart.lng)
        val dest = LatLng(r.arrivee.lat, r.arrivee.lng)
        val url = "https://www.google.com/maps/dir/?api=1&origin=${origin.latitude},${origin.longitude}" +
                "&destination=${dest.latitude},${dest.longitude}&travelmode=driving"
        val text = "LadyDriver - suivez mon trajet en direct.\n$url"
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(share, "Partager mon trajet"))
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
        }
        if (destinationMarker == null) {
            destinationMarker = googleMap.addMarker(
                MarkerOptions().position(destination).title("Destination").anchor(0.5f, 1f)
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED))
            )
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
        driverObserverJob?.cancel()
        routeJob?.cancel()
        super.onDestroy()
    }
}