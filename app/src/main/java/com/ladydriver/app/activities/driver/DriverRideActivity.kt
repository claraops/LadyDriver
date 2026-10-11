package com.ladydriver.app.activities.driver

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.view.View
import android.widget.Toast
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
import com.ladydriver.app.databinding.ActivityDriverRideBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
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
    private var lastRouteStart: LatLng? = null
    private var ratingLaunched = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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

        setupMap()
        enableLocation()
        startLocationPolling()
        setupButtons()
        observeRideUpdates()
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
                binding.tvPrice.text = String.format("%.2f €", r.prixEstime.coerceAtLeast(0.0))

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
                ride = updatedRide
                updateUIForStatus(updatedRide.statut)
            }
        }
    }

    private fun updateUIForStatus(status: String) {
        when (status) {
            "en_attente" -> {
                binding.tvStatus.text = "Nouvelle course disponible"
                binding.btnAccept.visibility = View.VISIBLE
                binding.btnArrived.visibility = View.GONE
                binding.btnStart.visibility = View.GONE
                binding.btnComplete.visibility = View.GONE
                binding.layoutPassenger.visibility = View.GONE
                binding.divider.visibility = View.GONE
            }
            "acceptee", "chauffeur_en_route" -> {
                binding.tvStatus.text = "En route vers le client"
                binding.btnAccept.visibility = View.GONE
                binding.btnArrived.visibility = View.VISIBLE
                binding.btnArrived.isEnabled = true
                binding.btnStart.visibility = View.GONE
                binding.btnComplete.visibility = View.GONE
                binding.layoutPassenger.visibility = View.VISIBLE
                binding.divider.visibility = View.VISIBLE
                loadPassengerInfo()
                updateMapRouteToPickup()
            }
            "arrivee" -> {
                binding.tvStatus.text = "Arrivé chez le client"
                binding.btnAccept.visibility = View.GONE
                binding.btnArrived.visibility = View.GONE
                binding.btnStart.visibility = View.VISIBLE
                binding.btnStart.isEnabled = true
                binding.btnComplete.visibility = View.GONE
            }
            "en_cours" -> {
                binding.tvStatus.text = "Course en cours"
                binding.btnAccept.visibility = View.GONE
                binding.btnArrived.visibility = View.GONE
                binding.btnStart.visibility = View.GONE
                binding.btnComplete.visibility = View.VISIBLE
                binding.btnComplete.isEnabled = true
                updateMapRouteToDestination()
            }
            "terminee" -> {
                binding.tvStatus.text = "Course terminée"
                lifecycleScope.launch {
                    delay(1000)
                    if (!ratingLaunched) {
                        ratingLaunched = true
                        val passengerId = ride?.passagerId
                        if (passengerId != null) {
                            startActivity(Intent(this@DriverRideActivity, DriverRatingActivity::class.java).apply {
                                putExtra("ride_id", rideId)
                                putExtra("passenger_id", passengerId)
                            })
                        }
                    }
                    finish()
                }
            }
        }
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
            val start = currentPosition() ?: end
            lastRouteStart = start
            drawRoute(start, end)
        }
    }

    private fun updateMapRouteToDestination() {
        ride?.let { r ->
            if (!::googleMap.isInitialized) return
            val end = LatLng(r.arrivee.lat, r.arrivee.lng)
            val start = currentPosition() ?: end
            lastRouteStart = start
            drawRoute(start, end)
        }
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
            lifecycleScope.launch {
                repository.arriveAtPickup(rideId!!)
                Toast.makeText(this@DriverRideActivity, "Arrivé au point de rendez-vous", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnStart.setOnClickListener {
            lifecycleScope.launch {
                repository.startRide(rideId!!)
                Toast.makeText(this@DriverRideActivity, "Course démarrée", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnComplete.setOnClickListener {
            lifecycleScope.launch {
                val finalPrice = (ride?.prixFinal ?: ride?.prixEstime ?: 0.0).coerceAtLeast(0.0)
                repository.completeRide(rideId!!, finalPrice)
                Toast.makeText(this@DriverRideActivity, "Course terminée", Toast.LENGTH_SHORT).show()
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
        val origin = LatLng(r.depart.lat, r.depart.lng)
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
            binding.tvRouteEta.visibility = android.view.View.VISIBLE
            binding.tvRouteEta.text = "~${info.durationMinutes} min d'arrivée"
        }
    }

    override fun onDestroy() {
        locationJob?.cancel()
        routeJob?.cancel()
        super.onDestroy()
    }
}
