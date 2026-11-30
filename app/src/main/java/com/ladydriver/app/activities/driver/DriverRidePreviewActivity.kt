package com.ladydriver.app.activities.driver

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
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
import com.ladydriver.app.databinding.ActivityDriverRidePreviewBinding
import com.ladydriver.app.models.Ride
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import com.ladydriver.app.utils.ReverseGeocodingUtils
import com.ladydriver.app.utils.RouteUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class DriverRidePreviewActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDriverRidePreviewBinding
    private lateinit var googleMap: GoogleMap
    private val repository = FirebaseRepository()
    private var rideId: String? = null
    private var ride: Ride? = null
    private var pickupMarker: Marker? = null
    private var destinationMarker: Marker? = null
    private var routeLine: Polyline? = null
    private var routeCasing: Polyline? = null
    private var routeJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityDriverRidePreviewBinding.inflate(layoutInflater)
        setContentView(binding.root)

        rideId = intent.getStringExtra("ride_id")
        if (rideId == null) {
            Toast.makeText(this, "Course introuvable", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setupMap()
        setupButtons()
    }

    private fun setupMap() {
        val mapFragment = supportFragmentManager.findFragmentById(binding.mapView.id) as SupportMapFragment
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

    private fun loadRide() {
        lifecycleScope.launch {
            val rideResult = repository.getRideById(rideId!!)
            if (rideResult.isSuccess) {
                val r = rideResult.getOrNull()!!
                val me = repository.getCurrentUser()?.uid
                // Une course déjà acceptée (par soi-même ou par une autre
                // chauffeuse) ne doit pas rester "acceptable" depuis la fiche
                // d'aperçu : on ouvre directement le suivi si elle est à nous.
                if (r.statut != Constants.RIDE_STATUS_WAITING &&
                    r.statut != Constants.RIDE_STATUS_SCHEDULED
                ) {
                    if (r.chauffeuseId == me && Constants.isActiveRide(r.statut)) {
                        startActivity(Intent(this@DriverRidePreviewActivity, DriverRideActivity::class.java).apply {
                            putExtra("ride_id", r.id)
                        })
                    } else {
                        Toast.makeText(
                            this@DriverRidePreviewActivity,
                            "Cette course n'est plus disponible.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    finish()
                    return@launch
                }
                ride = r
                binding.tvPickup.text = ReverseGeocodingUtils.formatDisplayAddress(r.depart.adresse, r.depart.lat, r.depart.lng)
                binding.tvDestination.text = ReverseGeocodingUtils.formatDisplayAddress(r.arrivee.adresse, r.arrivee.lat, r.arrivee.lng)
                binding.tvPrice.text = Constants.formatAmount(r.prixEstime.coerceAtLeast(0.0))
                if (ReverseGeocodingUtils.needsResolution(r.depart.adresse) || ReverseGeocodingUtils.needsResolution(r.arrivee.adresse)) {
                    lifecycleScope.launch {
                        binding.tvPickup.text = ReverseGeocodingUtils.resolveDisplayAddress(this@DriverRidePreviewActivity, r.depart.adresse, r.depart.lat, r.depart.lng)
                        binding.tvDestination.text = ReverseGeocodingUtils.resolveDisplayAddress(this@DriverRidePreviewActivity, r.arrivee.adresse, r.arrivee.lat, r.arrivee.lng)
                    }
                }
                drawRoute(r)
            }
        }
    }

    private fun drawRoute(r: Ride) {
        if (!::googleMap.isInitialized) return
        routeJob?.cancel()
        routeLine?.remove()
        routeCasing?.remove()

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

        val start = LatLng(r.depart.lat, r.depart.lng)
        val end = LatLng(r.arrivee.lat, r.arrivee.lng)
        routeJob = lifecycleScope.launch {
            val points = RouteUtils.fetchRoute(start, end)
            if (!::googleMap.isInitialized) return@launch
            if (points.isNotEmpty()) {
                routeCasing = googleMap.addPolyline(
                    PolylineOptions().addAll(points).width(22f).color(0x661E88E5.toInt()).zIndex(1f)
                )
                routeLine = googleMap.addPolyline(
                    PolylineOptions().addAll(points).width(10f).color(0xFF1E88E5.toInt()).zIndex(2f)
                )
            }
            if (RouteUtils.distanceKm(start, end) < 0.05) {
                googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(start, 16f))
            } else {
                val bounds = LatLngBounds.Builder().include(start).include(end).build()
                googleMap.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 100))
            }
        }
    }

    private fun setupButtons() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnDecline.setOnClickListener {
            Toast.makeText(this, "Course refusée", Toast.LENGTH_SHORT).show()
            finish()
        }

        binding.btnAccept.setOnClickListener {
            val currentDriver = repository.getCurrentUser()?.uid ?: run {
                Toast.makeText(this, "Veuillez vous reconnecter", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            binding.btnAccept.isEnabled = false
            lifecycleScope.launch {
                val result = repository.acceptRide(rideId!!, currentDriver)
                if (result.isSuccess) {
                    // On garde la pile de navigation du chauffeur : CLEAR_TASK
                    // relançait l'activité dans une tâche séparée et donnait
                    // l'impression que l'application se fermait après acceptation.
                    startActivity(Intent(this@DriverRidePreviewActivity, DriverRideActivity::class.java).apply {
                        putExtra("ride_id", rideId)
                    })
                    finish()
                } else {
                    binding.btnAccept.isEnabled = true
                    Toast.makeText(this@DriverRidePreviewActivity, "Erreur: ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
