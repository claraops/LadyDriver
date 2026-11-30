package com.ladydriver.app.services

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.ladydriver.app.repository.FirebaseRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext

/**
 * Service de position du chauffeur, en premier plan.
 *
 * Tant que le chauffeur est en ligne (ou en course), le service maintient une
 * notification permanente et continue de publier sa position dans
 * drivers/{uid}.position, même si l'application passe en arrière-plan.
 */
class LocationService : Service(), CoroutineScope {

    companion object {
        const val ACTION_START = "com.ladydriver.app.location.START"
        const val ACTION_STOP = "com.ladydriver.app.location.STOP"
        const val EXTRA_RIDE_ID = "ride_id"

        fun start(context: Context, rideId: String? = null) {
            val intent = Intent(context, LocationService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RIDE_ID, rideId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LocationService::class.java))
        }
    }

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback
    private val repository = FirebaseRepository()
    private var rideId: String? = null

    private val job = SupervisorJob()
    override val coroutineContext: CoroutineContext = job + kotlinx.coroutines.Dispatchers.IO

    override fun onCreate() {
        super.onCreate()
        TrackingNotifications.createChannels(this)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        setupLocationCallback()
    }

    private fun setupLocationCallback() {
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                locationResult.lastLocation?.let(::publishLocation)
            }
        }
    }

    private fun publishLocation(location: Location) {
        val uid = repository.getCurrentUser()?.uid ?: return
        if (!hasLocationPermission()) return
        launch {
            repository.updateDriverLocation(uid, location.latitude, location.longitude)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        rideId = intent?.getStringExtra(EXTRA_RIDE_ID)?.takeIf { it.isNotBlank() }
        // startForeground doit être appelé immédiatement, avant tout travail.
        startForeground(TrackingNotifications.DRIVER_NOTIFICATION_ID, TrackingNotifications.buildDriverNotification(this, rideId))
        startLocationUpdates()
        return START_STICKY
    }

    private fun hasLocationPermission(): Boolean =
        ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun startLocationUpdates() {
        if (!hasLocationPermission()) return
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000L)
            .setMinUpdateIntervalMillis(2000L)
            .setWaitForAccurateLocation(false)
            .build()
        fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
    }

    override fun onDestroy() {
        if (::fusedLocationClient.isInitialized) {
            fusedLocationClient.removeLocationUpdates(locationCallback)
        }
        job.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
