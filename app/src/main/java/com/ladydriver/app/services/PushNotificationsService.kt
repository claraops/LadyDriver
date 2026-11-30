package com.ladydriver.app.services

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.ladydriver.app.R
import com.ladydriver.app.activities.admin.AdminDashboardActivity
import com.ladydriver.app.activities.driver.DriverMainActivity
import com.ladydriver.app.activities.driver.DriverRideActivity
import com.ladydriver.app.activities.passenger.PassengerMainActivity
import com.ladydriver.app.activities.rating.RatingActivity
import com.ladydriver.app.activities.tracking.TrackingActivity
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PushNotificationsService : FirebaseMessagingService() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val repository = FirebaseRepository()

    override fun onNewToken(token: String) {
        appScope.launch { repository.registerFcmToken() }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.data["title"] ?: message.notification?.title ?: "LadyDriver"
        val body = message.data["body"] ?: message.notification?.body ?: ""
        val type = message.data["type"].orEmpty()
        val rideId = message.data["rideId"].orEmpty()
        showNotification(title, body, type, rideId)
    }

    private fun showNotification(title: String, body: String, type: String, rideId: String) {
        val tapIntent = Intent(this, resolveTarget(type, rideId)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (rideId.isNotBlank()) putExtra("ride_id", rideId)
        }
        val pending = PendingIntent.getActivity(
            this,
            (type + title).hashCode(),
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = "ladydriver_courses"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Courses",
                NotificationManager.IMPORTANCE_HIGH
            )
            channel.description = "Courses, documents et compte"
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) return
        }
        NotificationManagerCompat.from(this).notify((type + title).hashCode() and 0x7fffffff, notification)
    }

    private fun resolveTarget(type: String, rideId: String): Class<*> {
        val prefs = getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE)
        val role = prefs.getString(Constants.PREF_USER_ROLE, "")
        val isRide = type.startsWith("ride_") && rideId.isNotBlank()
        return when {
            type == "ride_review" && role != "driver" && role != "admin" -> RatingActivity::class.java
            role == "driver" -> if (isRide) DriverRideActivity::class.java else DriverMainActivity::class.java
            role == "admin" -> AdminDashboardActivity::class.java
            else -> if (isRide) TrackingActivity::class.java else PassengerMainActivity::class.java
        }
    }
}