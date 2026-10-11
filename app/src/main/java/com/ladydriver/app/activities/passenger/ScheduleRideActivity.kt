package com.ladydriver.app.activities.passenger

import android.Manifest
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.maps.model.LatLng
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import com.google.firebase.Timestamp
import com.ladydriver.app.R
import com.ladydriver.app.databinding.ActivityScheduleRideBinding
import com.ladydriver.app.models.Location as RideLocation
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.services.GeocodingService
import com.ladydriver.app.utils.Constants
import com.ladydriver.app.utils.ReverseGeocodingUtils
import com.ladydriver.app.utils.RouteUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

class ScheduleRideActivity : AppCompatActivity() {

    private lateinit var binding: ActivityScheduleRideBinding
    private val repository = FirebaseRepository()

    private var editRideId: String? = null
    private var destinationLocation: RideLocation? = null
    private var pickupLatLng: LatLng? = null
    private var pickupAddress: String = "Ma position"
    private var chosenCalendar: Calendar? = null
    private var routeDistance: Double = 0.0
    private var routeDuration: Int = 0
    private var routePrice: Double = 0.0
    private var searchJob: Job? = null
    private var summaryJob: Job? = null

    private val dateFormat = SimpleDateFormat("EEEE d MMMM yyyy", Locale.getDefault())
    private val hourFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityScheduleRideBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        editRideId = intent.getStringExtra("ride_id")
        if (editRideId != null) {
            binding.btnSchedule.text = "Enregistrer les modifications"
            binding.toolbar.title = "Modifier le trajet"
            loadRideToEdit(editRideId!!)
        } else {
            resolvePickup()
            initDefaultSchedule()
        }

        setupDestinationAutocomplete()
        setupDatePicker()
        setupTimePicker()
        setupScheduleButton()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun resolvePickup() {
        binding.tvPickup.text = "Localisation en cours..."
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            binding.tvPickup.text = "Position non disponible"
            return
        }
        val client = LocationServices.getFusedLocationProviderClient(this)
        lifecycleScope.launch {
            val location = withContext(Dispatchers.IO) {
                try {
                    Tasks.await(client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null))
                } catch (e: Exception) {
                    try {
                        Tasks.await(client.lastLocation)
                    } catch (e2: Exception) {
                        null
                    }
                }
            }
            if (location != null) {
                pickupLatLng = LatLng(location.latitude, location.longitude)
                pickupAddress = ReverseGeocodingUtils.resolveSmartAddress(this@ScheduleRideActivity, location.latitude, location.longitude)
                binding.tvPickup.text = pickupAddress
            } else {
                binding.tvPickup.text = "Position non disponible"
            }
        }
    }

    private fun initDefaultSchedule() {
        val cal = Calendar.getInstance().apply {
            add(Calendar.MINUTE, 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        chosenCalendar = cal
        binding.tvDateValue.text = dateFormat.format(cal.time).replaceFirstChar { it.uppercase() }
        binding.tvTimeValue.text = hourFormat.format(cal.time)
    }

    private fun loadRideToEdit(rideId: String) {
        lifecycleScope.launch {
            val result = repository.getRideById(rideId)
            if (result.isSuccess) {
                val r = result.getOrNull()!!
                pickupAddress = ReverseGeocodingUtils.formatDisplayAddress(r.depart.adresse, r.depart.lat, r.depart.lng)
                pickupLatLng = LatLng(r.depart.lat, r.depart.lng)
                binding.tvPickup.text = pickupAddress
                destinationLocation = RideLocation(r.arrivee.lat, r.arrivee.lng, r.arrivee.adresse)
                binding.etDestination.setText(r.arrivee.adresse)
                r.heureDepart?.let { millis ->
                    val cal = Calendar.getInstance().apply { timeInMillis = millis }
                    chosenCalendar = cal
                    binding.tvDateValue.text = dateFormat.format(cal.time).replaceFirstChar { it.uppercase() }
                    binding.tvTimeValue.text = hourFormat.format(cal.time)
                }
                routeDistance = r.distanceKm
                routeDuration = r.dureeEstimeeMinutes
                showSummary()
            } else {
                Toast.makeText(this@ScheduleRideActivity, "Trajet introuvable", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun setupDestinationAutocomplete() {
        binding.etDestination.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun afterTextChanged(s: Editable?) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchJob?.cancel()
                summaryJob?.cancel()
                val text = s?.toString()?.trim().orEmpty()
                if (text.length < 3) {
                    binding.cardSuggestions.visibility = View.GONE
                    return
                }
                searchJob = lifecycleScope.launch {
                    delay(350)
                    val suggestions = getSuggestions(text)
                    if (binding.etDestination.text?.toString()?.trim() == text) {
                        showSuggestions(suggestions)
                    }
                }
            }
        })
    }

    private suspend fun getSuggestions(query: String): List<RideLocation> = withContext(Dispatchers.IO) {
        try {
            val geocoder = Geocoder(this@ScheduleRideActivity)
            val local = geocoder.getFromLocationName(query, 6)?.map { addr ->
                RideLocation(
                    lat = addr.latitude,
                    lng = addr.longitude,
                    adresse = addr.getAddressLine(0) ?: addr.featureName ?: query
                )
            }.orEmpty()
            if (local.isNotEmpty()) return@withContext local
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

    private fun showSuggestions(suggestions: List<RideLocation>) {
        if (suggestions.isEmpty()) {
            binding.cardSuggestions.visibility = View.GONE
            return
        }
        binding.cardSuggestions.visibility = View.VISIBLE
        binding.recyclerSuggestions.layoutManager = LinearLayoutManager(this)
        binding.recyclerSuggestions.adapter = DestinationAdapter(
            suggestions,
            subtitleProvider = { loc -> String.format("%.4f, %.4f", loc.lat, loc.lng) },
            onSelected = { loc -> selectDestination(loc) }
        )
    }

    private fun selectDestination(loc: RideLocation) {
        destinationLocation = loc
        binding.etDestination.setText(loc.adresse)
        binding.etDestination.setSelection(loc.adresse.length)
        binding.etDestination.clearFocus()
        binding.cardSuggestions.visibility = View.GONE
        computeSummary()
    }

    private fun computeSummary() {
        summaryJob?.cancel()
        val dest = destinationLocation ?: return
        val start = pickupLatLng ?: return
        summaryJob = lifecycleScope.launch {
            val info = RouteUtils.fetchRouteInfo(start, LatLng(dest.lat, dest.lng))
            routeDistance = info?.distanceKm ?: RouteUtils.distanceKm(start, LatLng(dest.lat, dest.lng))
            routeDuration = info?.durationMinutes ?: ((routeDistance / 0.5).toInt().coerceAtLeast(2))
            routePrice = repository.calculatePrice(routeDistance, routeDuration)
            showSummary()
        }
    }

    private fun showSummary() {
        binding.cardSummary.visibility = View.VISIBLE
        binding.tvDistanceValue.text = String.format("%.1f km", routeDistance)
        binding.tvDurationValue.text = "~$routeDuration min"
        binding.tvPriceValue.text = String.format("%.2f €", routePrice.coerceAtLeast(0.0))
    }

    private fun setupDatePicker() {
        binding.btnDate.setOnClickListener {
            val nowMillis = System.currentTimeMillis()
            val current = chosenCalendar?.time?.getUtcMidnightMillis() ?: nowMillis
            val constraints = CalendarConstraints.Builder()
                .setValidator(DateValidatorPointForward.from(nowMillis - 24 * 60 * 60 * 1000L))
                .build()
            val picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText("Choisir la date")
                .setSelection(current)
                .setCalendarConstraints(constraints)
                .build()
            picker.addOnPositiveButtonClickListener { utcMillis ->
                val uc = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
                val cal = chosenCalendar ?: Calendar.getInstance()
                cal.set(uc.get(Calendar.YEAR), uc.get(Calendar.MONTH), uc.get(Calendar.DAY_OF_MONTH))
                chosenCalendar = cal
                binding.tvDateValue.text = dateFormat.format(cal.time).replaceFirstChar { it.uppercase() }
                toastIfTooSoon()
            }
            picker.show(supportFragmentManager, "DATE")
        }
    }

    private fun setupTimePicker() {
        binding.btnTime.setOnClickListener {
            val cal = chosenCalendar ?: Calendar.getInstance().apply { add(Calendar.MINUTE, 60) }
            val picker = MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour(cal.get(Calendar.HOUR_OF_DAY))
                .setMinute(cal.get(Calendar.MINUTE))
                .setTitleText("Choisir l'heure")
                .build()
            picker.addOnPositiveButtonClickListener {
                val c = chosenCalendar ?: Calendar.getInstance()
                c.set(Calendar.HOUR_OF_DAY, picker.hour)
                c.set(Calendar.MINUTE, picker.minute)
                c.set(Calendar.SECOND, 0)
                c.set(Calendar.MILLISECOND, 0)
                chosenCalendar = c
                binding.tvTimeValue.text = hourFormat.format(c.time)
                toastIfTooSoon()
            }
            picker.show(supportFragmentManager, "TIME")
        }
    }

    private fun toastIfTooSoon() {
        val scheduled = chosenCalendar?.timeInMillis ?: return
        if (scheduled <= System.currentTimeMillis() + Constants.SCHEDULE_MIN_LEAD_MS) {
            Toast.makeText(this, "Choisissez un horaire dans au moins 5 minutes", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupScheduleButton() {
        binding.btnSchedule.setOnClickListener {
            val scheduled = chosenCalendar?.timeInMillis ?: run {
                Toast.makeText(this, "Choisissez une date et une heure", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (scheduled <= System.currentTimeMillis() + Constants.SCHEDULE_MIN_LEAD_MS) {
                Toast.makeText(this, "Choisissez un horaire dans au moins 5 minutes", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val typed = binding.etDestination.text?.toString()?.trim().orEmpty()
            if (typed.length < 3) {
                Toast.makeText(this, "Choisissez une destination dans la liste", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val start = pickupLatLng ?: run {
                Toast.makeText(this, "Position de départ non disponible", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val currentUser = repository.getCurrentUser() ?: run {
                Toast.makeText(this, "Veuillez vous reconnecter", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val matched = destinationLocation?.takeIf { it.adresse.equals(typed, ignoreCase = true) }

            binding.btnSchedule.isEnabled = false
            lifecycleScope.launch {
                val dest = matched ?: withContext(Dispatchers.IO) { getSuggestions(typed) }.firstOrNull()
                if (dest == null) {
                    binding.btnSchedule.isEnabled = true
                    Toast.makeText(this@ScheduleRideActivity, "Choisissez une destination dans la liste", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val departure = RideLocation(start.latitude, start.longitude, pickupAddress)
                val arrival = RideLocation(dest.lat, dest.lng, dest.adresse)
                val result = if (editRideId != null) {
                    repository.updateScheduledRide(
                        rideId = editRideId!!,
                        depart = departure,
                        arrivee = arrival,
                        heureDepart = scheduled,
                        prixEstime = routePrice,
                        distanceKm = routeDistance,
                        dureeEstimeeMinutes = routeDuration
                    ).map { Unit }
                } else {
                    val ride = Ride(
                        passagerId = currentUser.uid,
                        statut = Constants.RIDE_STATUS_SCHEDULED,
                        prixEstime = routePrice,
                        distanceKm = routeDistance,
                        dureeEstimeeMinutes = routeDuration,
                        depart = departure,
                        arrivee = arrival,
                        dateDemande = Timestamp.now(),
                        heureDepart = scheduled,
                        estPlanifiee = true
                    )
                    repository.createRide(ride).map { }
                }
                binding.btnSchedule.isEnabled = true
                if (result.isSuccess) {
                    Toast.makeText(this@ScheduleRideActivity, "Trajet programmé", Toast.LENGTH_SHORT).show()
                    finish()
                } else {
                    Toast.makeText(this@ScheduleRideActivity, "Erreur : ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun Date.getUtcMidnightMillis(): Long {
        val cal = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply { timeInMillis = this@getUtcMidnightMillis.time }
        val local = Calendar.getInstance().apply {
            set(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
        }
        return local.timeInMillis
    }
}