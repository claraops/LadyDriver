package com.ladydriver.app.activities.passenger

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.ladydriver.app.activities.tracking.TrackingActivity
import com.ladydriver.app.databinding.ActivityPassengerHomeBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.models.VehicleType
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.services.GeocodingService
import com.ladydriver.app.models.Location as RideLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PassengerHomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPassengerHomeBinding
    private lateinit var googleMap: GoogleMap
    private lateinit var bottomSheetBehavior: BottomSheetBehavior<*>

    private val repository = FirebaseRepository()
    private var currentLocation: Location? = null
    private var pickupLocation: RideLocation? = null
    private var destinationLocation: RideLocation? = null
    private var markerPickup: Marker? = null
    private var markerDestination: Marker? = null
    private var searchJob: Job? = null
    private var selectedVehicle: VehicleType? = null
    private var vehicleTypes: List<VehicleType> = VehicleType.getDefaults()

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
            if (permissions.entries.all { it.value }) {
                enableLocationUpdates()
            } else {
                Toast.makeText(this, "Permissions de localisation nécessaires", Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityPassengerHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupMap()
        setupBottomSheet()
        loadCatalog()
        setupClickListeners()
        setupDestinationAutocomplete()
        setupBottomNavigation()
        checkPermissions()
    }

    private fun setupMap() {
        val mapFragment = supportFragmentManager.findFragmentById(binding.mapView.id) as SupportMapFragment
        mapFragment.getMapAsync { gmap ->
            googleMap = gmap
            googleMap.uiSettings.isMyLocationButtonEnabled = false
            googleMap.uiSettings.isZoomControlsEnabled = false
            googleMap.uiSettings.isCompassEnabled = true
            googleMap.setOnMapClickListener { latLng ->
                lifecycleScope.launch(Dispatchers.IO) {
                    val address = com.ladydriver.app.utils.ReverseGeocodingUtils.getAddressFromLocation(this@PassengerHomeActivity, latLng)
                    withContext(Dispatchers.Main) {
                        destinationLocation = RideLocation(latLng.latitude, latLng.longitude, address)
                        binding.etDestination.setText(destinationLocation?.adresse)
                        addMarker(destinationLocation!!, "Destination")
                        bottomSheetBehavior.state = BottomSheetBehavior.STATE_EXPANDED
                    }
                }
            }
            if (pickupLocation == null) {
                pickupLocation = RideLocation(48.8566, 2.3522, "Ma position")
            }
            googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(48.8566, 2.3522), 13f))
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                googleMap.isMyLocationEnabled = true
                centerOnCurrentLocation()
            }
        }
    }

    private fun setupBottomSheet() {
        bottomSheetBehavior = BottomSheetBehavior.from(binding.bottomSheetVehicle)
        bottomSheetBehavior.peekHeight = 180
        bottomSheetBehavior.state = BottomSheetBehavior.STATE_COLLAPSED

        binding.vehicleRecycler.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.vehicleRecycler.adapter = VehicleAdapter(vehicleTypes) { vehicle ->
            selectedVehicle = vehicle
        }
    }

    /** Types de véhicules et tarifs lus depuis le backend, avec repli local. */
    private fun loadCatalog() {
        lifecycleScope.launch {
            val remote = com.ladydriver.app.data.CatalogClient.getVehicleTypes()
            if (remote.isNotEmpty()) {
                vehicleTypes = remote
                selectedVehicle = remote.firstOrNull()
                binding.vehicleRecycler.adapter = VehicleAdapter(vehicleTypes) { vehicle ->
                    selectedVehicle = vehicle
                }
            }
        }
    }

    private fun setupClickListeners() {
        binding.btnConfirmRide.setOnClickListener { requestRide() }
        binding.fabCurrentLocation.setOnClickListener { moveToCurrentLocation() }
    }

    private fun setupDestinationAutocomplete() {
        binding.etDestination.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun afterTextChanged(s: Editable?) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchJob?.cancel()
                val text = s?.toString()?.trim()
                if (text.isNullOrBlank() || text.length < 3) return
                searchJob = lifecycleScope.launch(Dispatchers.IO) {
                    delay(500)
                    val suggestions = getSuggestions(text)
                    withContext(Dispatchers.Main) {
                        if (suggestions.isNotEmpty()) {
                            showSuggestionsDialog(suggestions)
                        }
                    }
                }
            }
        })
    }

    private suspend fun getSuggestions(query: String): List<RideLocation> {
        return try {
            val geocoder = Geocoder(this)
            val local = geocoder.getFromLocationName(query, 5)?.map { addr ->
                RideLocation(
                    lat = addr.latitude,
                    lng = addr.longitude,
                    adresse = addr.getAddressLine(0) ?: addr.featureName ?: query
                )
            }.orEmpty()
            if (local.isNotEmpty()) return local
            runCatching {
                val response = GeocodingService.api.forwardGeocode(query)
                response.results.orEmpty().mapNotNull { r ->
                    val lat = r.geometry?.location?.lat
                    val lng = r.geometry?.location?.lng
                    if (lat != null && lng != null)
                        RideLocation(lat, lng, r.formatted_address ?: query)
                    else null
                }
            }.getOrDefault(emptyList())
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun showSuggestionsDialog(suggestions: List<RideLocation>) {
        val items = suggestions.map { it.adresse }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Suggestions")
            .setItems(items) { _, which ->
                val selected = suggestions[which]
                destinationLocation = selected
                binding.etDestination.setText(selected.adresse)
                binding.etDestination.setSelection(selected.adresse.length)
                addMarker(selected, "Destination")
                bottomSheetBehavior.state = BottomSheetBehavior.STATE_EXPANDED
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun setupBottomNavigation() {
        val menu = binding.bottomNavigation.menu
        menu.add(0, 1, 0, "Accueil").setIcon(android.R.drawable.ic_menu_myplaces)
        menu.add(0, 2, 0, "Historique").setIcon(android.R.drawable.ic_menu_agenda)
        menu.add(0, 3, 0, "Mon compte").setIcon(android.R.drawable.ic_menu_myplaces)

        binding.bottomNavigation.setOnItemSelectedListener { item ->
            when (item.itemId) {
                1 -> true
                2 -> {
                    startActivity(Intent(this, PassengerHistoryActivity::class.java))
                    true
                }
                3 -> {
                    startActivity(Intent(this, ProfileActivity::class.java))
                    true
                }
                else -> false
            }
        }
    }

    private fun checkPermissions() {
        locationPermissionLauncher.launch(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        )
    }

    private fun enableLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        if (::googleMap.isInitialized) {
            googleMap.isMyLocationEnabled = true
            centerOnCurrentLocation()
        }
    }

    private fun centerOnCurrentLocation() {
        LocationServices.getFusedLocationProviderClient(this).lastLocation
            .addOnSuccessListener { location ->
                if (location != null) {
                    currentLocation = location
                    if (::googleMap.isInitialized) {
                        googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(location.latitude, location.longitude), 14f))
                    }
                    pickupLocation = RideLocation(location.latitude, location.longitude, "Ma position")
                    binding.tvPickup.text = "Ma position"
                }
            }
    }

    private fun moveToCurrentLocation() {
        if (!::googleMap.isInitialized) return
        val loc = googleMap.myLocation ?: currentLocation ?: return
        googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(loc.latitude, loc.longitude), 15f))
        pickupLocation = RideLocation(loc.latitude, loc.longitude, "Ma position")
        binding.tvPickup.text = "Ma position"
        addMarker(RideLocation(loc.latitude, loc.longitude, "Pickup"), "Pickup")
    }

    private fun addMarker(location: RideLocation, title: String) {
        if (!::googleMap.isInitialized) return
        val marker = googleMap.addMarker(
            MarkerOptions()
                .position(LatLng(location.lat, location.lng))
                .title(title)
                .anchor(0.5f, 1f)
        ) ?: return

        if (title == "Pickup") {
            markerPickup?.remove()
            markerPickup = marker
        } else {
            markerDestination?.remove()
            markerDestination = marker
        }
    }

    private fun requestRide() {
        if (pickupLocation == null || destinationLocation == null) {
            Toast.makeText(this, "Veuillez sélectionner départ et destination", Toast.LENGTH_SHORT).show()
            return
        }

        val currentUser = repository.getCurrentUser()
        if (currentUser == null) {
            Toast.makeText(this, "Veuillez vous connecter", Toast.LENGTH_SHORT).show()
            return
        }

        binding.btnConfirmRide.isEnabled = false
        binding.progressBar.visibility = View.VISIBLE

        val distance = calculateDistance()
        val estimatedPrice = repository.calculatePrice(distance, (distance * 2).toInt())

        val ride = Ride(
            passagerId = currentUser.uid,
            prixEstime = estimatedPrice,
            distanceKm = distance,
            dureeEstimeeMinutes = (distance * 2).toInt(),
            depart = pickupLocation!!,
            arrivee = destinationLocation!!
        )

        lifecycleScope.launch {
            val result = repository.createRide(ride)
            binding.btnConfirmRide.isEnabled = true
            binding.progressBar.visibility = View.GONE

            if (result.isSuccess) {
                val rideId = result.getOrNull()!!
                startActivity(Intent(this@PassengerHomeActivity, TrackingActivity::class.java).apply {
                    putExtra("ride_id", rideId)
                    putExtra("estimated_price", estimatedPrice)
                })
            } else {
                Toast.makeText(this@PassengerHomeActivity, "Erreur: ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun calculateDistance(): Double {
        val lat1 = pickupLocation!!.lat
        val lon1 = pickupLocation!!.lng
        val lat2 = destinationLocation!!.lat
        val lon2 = destinationLocation!!.lng

        val R = 6371
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                Math.sin(dLon / 2) * Math.sin(dLon / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
        return Math.round(R * c * 100.0) / 100.0
    }
}
