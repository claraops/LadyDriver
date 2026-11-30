package com.ladydriver.app.activities.passenger

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.location.Geocoder
import android.location.Location
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.gms.location.LocationServices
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
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.ladydriver.app.activities.tracking.TrackingActivity
import com.ladydriver.app.databinding.FragmentHomeBinding
import com.ladydriver.app.models.Driver
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.services.GeocodingService
import com.ladydriver.app.models.Location as RideLocation
import com.ladydriver.app.utils.Constants
import com.ladydriver.app.utils.RouteInfo
import com.ladydriver.app.utils.RouteUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private lateinit var googleMap: GoogleMap
    private lateinit var bottomSheetBehavior: BottomSheetBehavior<*>

    private val repository = FirebaseRepository()
    private var currentLocation: Location? = null
    private var pickupLocation: RideLocation? = null
    private var destinationLocation: RideLocation? = null
    private var routeInfo: RouteInfo? = null
    private var selectedDriver: Driver? = null
    private var availableDrivers: List<Driver> = emptyList()
    private var markerPickup: Marker? = null
    private var markerDestination: Marker? = null
    private var etaBadgeMarker: Marker? = null
    private var routeLine: Polyline? = null
    private var routeCasing: Polyline? = null
    private var routeJob: Job? = null
    private var searchJob: Job? = null
    private var scheduledDateTime: Long? = null
    private var isUpdatingText = false
    private var networkCallback: android.net.ConnectivityManager.NetworkCallback? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupMap()
        setupBottomSheet()
        setupClickListeners()
        setupDestinationAutocomplete()
        setupConnectivity()
        checkPermissions()
        observeAvailableDrivers()
        loadProfileAvatar()
        showIdleState()
    }

    private fun setupConnectivity() {
        val cm = requireContext().getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        networkCallback = com.ladydriver.app.utils.NetworkUtils.registerCallback(requireContext()) { online ->
            binding.tvOffline.visibility = if (online) View.GONE else View.VISIBLE
        }
        binding.tvOffline.visibility =
            if (com.ladydriver.app.utils.NetworkUtils.isOnline(requireContext())) View.GONE else View.VISIBLE
    }

    // ========== CARTE ==========

    private fun setupMap() {
        val mapFragment = childFragmentManager.findFragmentById(binding.mapView.id) as SupportMapFragment
        mapFragment.getMapAsync { gmap ->
            googleMap = gmap
            googleMap.uiSettings.isMyLocationButtonEnabled = false
            googleMap.uiSettings.isZoomControlsEnabled = false
            googleMap.uiSettings.isCompassEnabled = true
            googleMap.setOnMapClickListener { latLng ->
                lifecycleScope.launch {
                    val address = com.ladydriver.app.utils.ReverseGeocodingUtils.resolveSmartAddress(requireContext(), latLng.latitude, latLng.longitude)
                    val loc = RideLocation(latLng.latitude, latLng.longitude, address)
                    anchorDestination(loc)
                }
            }
            if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                googleMap.isMyLocationEnabled = true
            }
            if (destinationLocation != null) {
                showRouteState()
            }
        }
    }

    // ========== ETATS DE LA PAGE ==========

    private fun showIdleState() {
        binding.recyclerSuggestions.visibility = View.GONE
        binding.mapView.visibility = View.INVISIBLE
        binding.fabCurrentLocation.visibility = View.GONE
        binding.llIdle.visibility = View.VISIBLE
        bottomSheetBehavior.state = BottomSheetBehavior.STATE_HIDDEN
        binding.etDestination.clearFocus()
        if (!binding.etDestination.hasFocus() && !isUpdatingText) {
            isUpdatingText = true
            binding.etDestination.setText("")
            isUpdatingText = false
        }
        loadRecentDestinations()
        loadFavorites()
    }

    private fun showSuggestionsState(suggestions: List<RideLocation>) {
        if (suggestions.isEmpty()) {
            binding.recyclerSuggestions.visibility = View.GONE
            binding.llIdle.visibility = View.VISIBLE
            binding.mapView.visibility = View.INVISIBLE
            bottomSheetBehavior.state = BottomSheetBehavior.STATE_HIDDEN
            return
        }
        binding.llIdle.visibility = View.GONE
        binding.mapView.visibility = View.INVISIBLE
        binding.fabCurrentLocation.visibility = View.GONE
        binding.recyclerSuggestions.visibility = View.VISIBLE
        binding.recyclerSuggestions.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerSuggestions.adapter = DestinationAdapter(
            suggestions,
            { "Destination" },
            { anchorDestination(it) }
        )
        bottomSheetBehavior.state = BottomSheetBehavior.STATE_HIDDEN
    }

    private fun showRouteState() {
        binding.recyclerSuggestions.visibility = View.GONE
        binding.llIdle.visibility = View.GONE
        binding.mapView.visibility = View.VISIBLE
        binding.fabCurrentLocation.visibility = View.VISIBLE
        ensurePickup()
        if (destinationLocation != null) {
            binding.tvDestinationSel.text = destinationLocation!!.adresse
            addMarker(destinationLocation!!, "Destination")
        }
        if (pickupLocation != null && pickupLocation!!.lat != 0.0 && pickupLocation!!.lng != 0.0) {
            addMarker(pickupLocation!!, "Pickup")
        }
        drawRoute()
        updateDriverList()
        bottomSheetBehavior.state = BottomSheetBehavior.STATE_EXPANDED
    }

    private fun ensurePickup() {
        if (pickupLocation != null) return
        val loc = currentLocation ?: if (::googleMap.isInitialized) googleMap.myLocation else null
        if (loc != null) {
            val lat = loc.latitude
            val lng = loc.longitude
            pickupLocation = RideLocation(lat, lng, "Ma position")
            binding.tvPickup.text = "Ma position"
            lifecycleScope.launch {
                val address = com.ladydriver.app.utils.ReverseGeocodingUtils.resolveSmartAddress(requireContext(), lat, lng)
                if (pickupLocation != null && pickupLocation!!.lat == lat && pickupLocation!!.lng == lng) {
                    pickupLocation = RideLocation(lat, lng, address)
                    binding.tvPickup.text = address
                }
            }
        } else {
            binding.tvPickup.text = "Sélectionnez votre position de départ"
        }
    }

    // ========== ITINERAIRE ==========

    private fun drawRoute() {
        val pickup = pickupLocation ?: return
        val destination = destinationLocation ?: return
        routeJob?.cancel()
        routeLine?.remove()
        routeCasing?.remove()
        routeLine = null
        routeCasing = null

        val start = LatLng(pickup.lat, pickup.lng)
        val end = LatLng(destination.lat, destination.lng)
        routeJob = lifecycleScope.launch {
            val info = RouteUtils.fetchRouteInfo(start, end)
            if (!::googleMap.isInitialized) return@launch
            val points = info?.points
            if (points.isNullOrEmpty()) {
                routeInfo = null
                updateRouteInfoUI()
                Log.w("HomeFragment", "Itinéraire indisponible: ${RouteUtils.lastError ?: "réseau"}")
                binding.tvEta.text = "Itinéraire indisponible"
                fitCameraToTravel(start, end)
                return@launch
            }
            routeCasing = googleMap.addPolyline(
                PolylineOptions().addAll(points).width(22f).color(0x661E88E5.toInt()).zIndex(1f)
            )
            routeLine = googleMap.addPolyline(
                PolylineOptions().addAll(points).width(10f).color(0xFF1E88E5.toInt()).zIndex(2f)
            )
            routeInfo = info
            updateRouteInfoUI()
            fitCameraToTravel(start, end)
        }
    }

    private fun fitCameraToTravel(start: LatLng, end: LatLng) {
        if (!::googleMap.isInitialized) return
        if (com.ladydriver.app.utils.RouteUtils.distanceKm(start, end) < 0.05) {
            googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(start, 16f))
            return
        }
        val bounds = LatLngBounds.Builder().include(start).include(end).build()
        googleMap.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 120))
    }

    private fun updateRouteInfoUI() {
        val info = routeInfo
        binding.tvEta.text = if (info != null) "${info.durationMinutes} min" else ""
        binding.tvDistance.text = if (info != null) String.format("%.1f km", info.distanceKm) else "--"
        updateEtaBadge()
        updatePrice()
    }

    private fun updateEtaBadge() {
        etaBadgeMarker?.remove()
        etaBadgeMarker = null
        val info = routeInfo ?: return
        if (info.points.isEmpty() || !::googleMap.isInitialized) return
        val mid = info.points[info.points.size / 2]
        val bitmap = createEtaBitmap("${info.durationMinutes} min")
        etaBadgeMarker = googleMap.addMarker(
            MarkerOptions()
                .position(mid)
                .icon(BitmapDescriptorFactory.fromBitmap(bitmap))
                .anchor(0.5f, 0.5f)
                .title("Temps estimé")
        )
    }

    private fun createEtaBitmap(text: String): Bitmap {
        val density = resources.displayMetrics.density
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 12f * density
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val width = (28 + paint.measureText(text)).toInt().coerceAtLeast(56)
        val height = (32 * density).toInt()
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val rect = RectF(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(rect, 16f * density, 16f * density, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        canvas.drawText(text, width / 2f, height / 2f + paint.textSize / 2f - 2f * density, paint)
        return bmp
    }

    private fun updatePrice() {
        val distance = routeInfo?.distanceKm ?: calculateDistance()
        val duration = routeInfo?.durationMinutes ?: (distance * 2).toInt().coerceAtLeast(2)
        val price = repository.calculatePrice(distance, duration)
        val base = if (selectedDriver != null) "Demander à ${selectedDriver!!.nomComplet.ifBlank { "ce chauffeur" }}" else "Demander SafeRide"
        binding.btnConfirmRide.text = "$base - ${Constants.formatAmount(price)}"
    }

    // ========== DERNIERES DESTINATIONS ==========

    private fun saveRecentDestination(loc: RideLocation) {
        val prefs = requireContext().getSharedPreferences(Constants.PREF_NAME, android.content.Context.MODE_PRIVATE)
        val stored = prefs.getString("recent_destinations", "") ?: ""
        val list = stored.split("|||").filter { it.isNotBlank() }.toMutableList()
        val entry = "${loc.lat},${loc.lng}|||${loc.adresse}"
        list.remove(entry)
        list.add(0, entry)
        while (list.size > 3) list.removeAt(list.size - 1)
        prefs.edit().putString("recent_destinations", list.joinToString("|||")).apply()
        loadRecentDestinations()
    }

    private fun loadRecentDestinations() {
        val prefs = requireContext().getSharedPreferences(Constants.PREF_NAME, android.content.Context.MODE_PRIVATE)
        val stored = prefs.getString("recent_destinations", "") ?: ""
        val recents = stored.split("|||").filter { it.isNotBlank() }.mapNotNull { raw ->
            val parts = raw.split("|||")
            if (parts.size != 2) return@mapNotNull null
            val coords = parts[0].split(",")
            if (coords.size != 2) return@mapNotNull null
            val lat = coords[0].toDoubleOrNull() ?: return@mapNotNull null
            val lng = coords[1].toDoubleOrNull() ?: return@mapNotNull null
            RideLocation(lat, lng, parts[1])
        }
        if (recents.isEmpty()) {
            binding.tvRecentTitle.visibility = View.GONE
            binding.recyclerRecentDestinations.visibility = View.GONE
        } else {
            binding.tvRecentTitle.visibility = View.VISIBLE
            binding.recyclerRecentDestinations.visibility = View.VISIBLE
            binding.recyclerRecentDestinations.layoutManager = LinearLayoutManager(requireContext())
            binding.recyclerRecentDestinations.adapter = DestinationAdapter(
                recents,
                { "Destination" },
                { anchorDestination(it) }
            )
        }
    }

    private fun loadFavorites() {
        val uid = repository.getCurrentUser()?.uid ?: return
        lifecycleScope.launch {
            val favorites = repository.getFavoriteAddresses(uid)
            if (favorites.isEmpty()) {
                binding.llFavoritesHeader.visibility = View.GONE
                binding.recyclerFavorites.visibility = View.GONE
                return@launch
            }
            binding.llFavoritesHeader.visibility = View.VISIBLE
            binding.recyclerFavorites.visibility = View.VISIBLE
            binding.recyclerFavorites.layoutManager = LinearLayoutManager(requireContext())
            binding.recyclerFavorites.adapter = DestinationAdapter(
                favorites.map { RideLocation(it.lat, it.lng, it.adresse) },
                { "Favori" },
                { anchorDestination(it) }
            )
        }
    }

    // ========== RECHERCHE / SUGGESTIONS ==========

    private fun setupDestinationAutocomplete() {
        binding.etDestination.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun afterTextChanged(s: Editable?) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (isUpdatingText) return
                searchJob?.cancel()
                val text = s?.toString()?.trim()
                if (text.isNullOrBlank()) {
                    showIdleState()
                    return
                }
                if (text.length < 3) {
                    showSuggestionsState(emptyList())
                    return
                }
                searchJob = lifecycleScope.launch(Dispatchers.IO) {
                    delay(400)
                    val suggestions = getSuggestions(text)
                    withContext(Dispatchers.Main) {
                        if (s?.toString()?.trim() == text) {
                            showSuggestionsState(suggestions)
                        }
                    }
                }
            }
        })
    }

    private suspend fun getSuggestions(query: String): List<RideLocation> {
        return try {
            val geocoder = Geocoder(requireContext())
            val local = geocoder.getFromLocationName(query, 6)?.map { addr ->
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

    private fun anchorDestination(loc: RideLocation) {
        destinationLocation = loc
        isUpdatingText = true
        binding.etDestination.setText(loc.adresse)
        binding.etDestination.setSelection(loc.adresse.length)
        isUpdatingText = false
        showRouteState()
    }

    // ========== CLICS ==========

    private fun loadProfileAvatar() {
        val currentUser = repository.getCurrentUser() ?: return
        lifecycleScope.launch {
            val userResult = repository.getUserData(currentUser.uid)
            if (userResult.isSuccess) {
                val user = userResult.getOrNull()!!
                val fullName = "${user.prenom} ${user.nom}"
                val initials = if (user.prenom.isNotBlank() && user.nom.isNotBlank()) {
                    "${user.prenom.first()}${user.nom.first()}".uppercase()
                } else { fullName.take(2).uppercase() }
                binding.ivProfileAvatar.setImageDrawable(initialAvatar(initials))
                if (user.photoUrl.isNotBlank()) {
                    try {
                        com.bumptech.glide.Glide.with(requireContext())
                            .load(user.photoUrl)
                            .circleCrop()
                            .placeholder(initialAvatar(initials))
                            .into(binding.ivProfileAvatar)
                    } catch (_: Exception) {
                        binding.ivProfileAvatar.setImageDrawable(initialAvatar(initials))
                    }
                }
            }
        }
    }

    private fun initialAvatar(initials: String): android.graphics.drawable.Drawable {
        val size = 128
        val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val bg = android.graphics.Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#1E88E5")
        }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, bg)
        val textPaint = android.graphics.Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            textSize = 44f
            textAlign = android.graphics.Paint.Align.CENTER
            isFakeBoldText = true
        }
        val y = (size / 2f) - ((textPaint.descent() + textPaint.ascent()) / 2f)
        canvas.drawText(initials, size / 2f, y, textPaint)
        return android.graphics.drawable.BitmapDrawable(requireContext().resources, bitmap)
    }

    private fun setupClickListeners() {
        binding.llUseLocation.setOnClickListener { useMyLocation() }
        binding.btnConfirmRide.setOnClickListener { requestRide() }
        binding.fabCurrentLocation.setOnClickListener { moveToCurrentLocation() }
        binding.layoutSchedule.setOnClickListener { showSchedulePicker() }
        binding.ivFavoritesAdd.setOnClickListener {
            startActivity(Intent(requireContext(), FavoriteAddressesActivity::class.java))
        }
    }

    private fun useMyLocation() {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            checkPermissions()
            return
        }
        LocationServices.getFusedLocationProviderClient(requireContext()).lastLocation
            .addOnSuccessListener { location ->
                if (location != null) {
                    currentLocation = location
                    pickupLocation = RideLocation(location.latitude, location.longitude, "Ma position")
                    binding.tvPickup.text = "Ma position"
                    lifecycleScope.launch {
                        val address = com.ladydriver.app.utils.ReverseGeocodingUtils.resolveSmartAddress(requireContext(), location.latitude, location.longitude)
                        if (pickupLocation != null && pickupLocation!!.lat == location.latitude && pickupLocation!!.lng == location.longitude) {
                            pickupLocation = RideLocation(location.latitude, location.longitude, address)
                            binding.tvPickup.text = address
                        }
                    }
                    addMarker(pickupLocation!!, "Pickup")
                    Toast.makeText(requireContext(), "Position actuelle définie comme point de départ", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(requireContext(), "Position introuvable. Réessayez.", Toast.LENGTH_SHORT).show()
                }
            }
            .addOnFailureListener {
                Toast.makeText(requireContext(), "Impossible d'obtenir votre position", Toast.LENGTH_SHORT).show()
            }
    }

    private fun moveToCurrentLocation() {
        if (!::googleMap.isInitialized) return
        val loc = googleMap.myLocation ?: currentLocation ?: return
        pickupLocation = RideLocation(loc.latitude, loc.longitude, "Ma position")
        binding.tvPickup.text = "Ma position"
        lifecycleScope.launch {
            val address = com.ladydriver.app.utils.ReverseGeocodingUtils.resolveSmartAddress(requireContext(), loc.latitude, loc.longitude)
            if (pickupLocation != null && pickupLocation!!.lat == loc.latitude && pickupLocation!!.lng == loc.longitude) {
                pickupLocation = RideLocation(loc.latitude, loc.longitude, address)
                binding.tvPickup.text = address
            }
        }
        addMarker(pickupLocation!!, "Pickup")
        googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(loc.latitude, loc.longitude), 15f))
    }

    private fun showSchedulePicker() {
        val calendar = java.util.Calendar.getInstance()
        android.app.DatePickerDialog(requireContext(), { _, year, month, day ->
            android.app.TimePickerDialog(requireContext(), { _, hour, minute ->
                calendar.set(year, month, day, hour, minute, 0)
                scheduledDateTime = calendar.timeInMillis
                val df = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault())
                binding.tvScheduleTime.text = df.format(calendar.time)
                binding.tvScheduleTime.setTextColor(android.graphics.Color.parseColor("#1E88E5"))
            }, calendar.get(java.util.Calendar.HOUR_OF_DAY), calendar.get(java.util.Calendar.MINUTE), true).show()
        }, calendar.get(java.util.Calendar.YEAR), calendar.get(java.util.Calendar.MONTH), calendar.get(java.util.Calendar.DAY_OF_MONTH)).show()
    }

    private fun addMarker(location: RideLocation, title: String) {
        if (!::googleMap.isInitialized) return
        val isPickup = title == "Pickup"
        val marker = googleMap.addMarker(
            MarkerOptions()
                .position(LatLng(location.lat, location.lng))
                .title(if (isPickup) "Départ" else "Destination")
                .icon(
                    BitmapDescriptorFactory.defaultMarker(
                        if (isPickup) BitmapDescriptorFactory.HUE_BLUE
                        else BitmapDescriptorFactory.HUE_RED
                    )
                )
                .anchor(0.5f, 1f)
        ) ?: return

        if (isPickup) {
            markerPickup?.remove()
            markerPickup = marker
        } else {
            markerDestination?.remove()
            markerDestination = marker
        }
    }

    // ========== CHAUFFEURS ==========

    private fun observeAvailableDrivers() {
        lifecycleScope.launch {
            repository.observeAvailableDrivers().collect { drivers ->
                availableDrivers = drivers
                if (destinationLocation != null) {
                    updateDriverList()
                }
            }
        }
    }

    private fun updateDriverList() {
        if (availableDrivers.isEmpty()) {
            binding.recyclerDrivers.visibility = View.GONE
            binding.tvNoDrivers.visibility = View.VISIBLE
        } else {
            binding.tvNoDrivers.visibility = View.GONE
            binding.recyclerDrivers.visibility = View.VISIBLE
            binding.recyclerDrivers.layoutManager = LinearLayoutManager(requireContext())
            // Téléphones et notes lus dans Firestore (users + drivers), jamais codés en dur.
            lifecycleScope.launch {
                val phones = availableDrivers.associate { driver ->
                    driver.userId to (repository.getUserData(driver.userId).getOrNull()?.telephone.orEmpty())
                }
                binding.recyclerDrivers.adapter = DriverProposalAdapter(
                    availableDrivers,
                    pickupLocation?.lat,
                    pickupLocation?.lng,
                    phones
                ) { driver ->
                    selectedDriver = driver
                    updatePrice()
                }
            }
        }
    }

    // ========== DEMANDE DE COURSE ==========

    private fun requestRide() {
        if (destinationLocation == null) {
            Toast.makeText(requireContext(), "Veuillez sélectionner votre destination", Toast.LENGTH_SHORT).show()
            return
        }
        if (pickupLocation == null) {
            Toast.makeText(requireContext(), "Veuillez sélectionner votre position de départ", Toast.LENGTH_SHORT).show()
            return
        }

        val currentUser = repository.getCurrentUser()
        if (currentUser == null) {
            Toast.makeText(requireContext(), "Veuillez vous connecter", Toast.LENGTH_SHORT).show()
            return
        }

        binding.btnConfirmRide.isEnabled = false
        binding.progressBar.visibility = View.VISIBLE

        val distance = routeInfo?.distanceKm ?: calculateDistance()
        val duration = routeInfo?.durationMinutes ?: (distance * 2).toInt().coerceAtLeast(2)
        val estimatedPrice = repository.calculatePrice(distance, duration)

        val ride = Ride(
            passagerId = currentUser.uid,
            prixEstime = estimatedPrice,
            distanceKm = distance,
            dureeEstimeeMinutes = duration,
            depart = pickupLocation!!,
            arrivee = destinationLocation!!,
            heureDepart = scheduledDateTime
        )

        lifecycleScope.launch {
            val result = repository.createRide(ride)
            binding.btnConfirmRide.isEnabled = true
            binding.progressBar.visibility = View.GONE

            if (result.isSuccess) {
                saveRecentDestination(destinationLocation!!)
                val rideId = result.getOrNull()!!
                startActivity(Intent(requireContext(), TrackingActivity::class.java).apply {
                    putExtra("ride_id", rideId)
                    putExtra("estimated_price", estimatedPrice)
                })
            } else {
                Toast.makeText(requireContext(), "Erreur: ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun calculateDistance(): Double {
        if (pickupLocation == null || destinationLocation == null) return 0.0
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

    // ========== PERMISSIONS / LOCALISATION ==========

    private fun checkPermissions() {
        requestPermissions(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            100
        )
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        if (requestCode == 100 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            enableLocationUpdates()
        }
    }

    private fun enableLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        if (::googleMap.isInitialized) {
            googleMap.isMyLocationEnabled = true
        }
        LocationServices.getFusedLocationProviderClient(requireContext()).lastLocation
            .addOnSuccessListener { location ->
                if (location != null) {
                    currentLocation = location
                    if (pickupLocation == null || pickupLocation!!.lat == 0.0) {
                        pickupLocation = RideLocation(location.latitude, location.longitude, "Ma position")
                        binding.tvPickup.text = "Ma position"
                        lifecycleScope.launch {
                            val address = com.ladydriver.app.utils.ReverseGeocodingUtils.resolveSmartAddress(requireContext(), location.latitude, location.longitude)
                            if (pickupLocation != null && pickupLocation!!.lat == location.latitude && pickupLocation!!.lng == location.longitude) {
                                pickupLocation = RideLocation(location.latitude, location.longitude, address)
                                binding.tvPickup.text = address
                            }
                        }
                    }
                }
            }
    }

    // ========== BOTTOM SHEET ==========

    private fun setupBottomSheet() {
        bottomSheetBehavior = BottomSheetBehavior.from(binding.bottomSheetVehicle)
        bottomSheetBehavior.peekHeight = 120
        bottomSheetBehavior.state = BottomSheetBehavior.STATE_COLLAPSED
    }

    override fun onDestroyView() {
        super.onDestroyView()
        val cm = requireContext().getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        com.ladydriver.app.utils.NetworkUtils.unregisterCallback(cm, networkCallback)
        networkCallback = null
        _binding = null
    }
}
