package com.ladydriver.app.services

import android.Manifest
import android.app.Notification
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
import com.ladydriver.app.R
import com.ladydriver.app.activities.driver.DriverMainActivity
import com.ladydriver.app.activities.driver.DriverRideActivity
import com.ladydriver.app.activities.tracking.TrackingActivity

/**
 * Notifications de suivi de course.
 *
 * - une notification "ongoing" pour le service de position du chauffeur ;
 * - une notification "ongoing" pour le passager, qui reste présente tant que
 *   la course n'est pas terminée et permet de revenir à la carte d'un seul tap.
 */
object TrackingNotifications {

    const val CHANNEL_LIVE = "ladydriver_live_tracking"
    const val DRIVER_NOTIFICATION_ID = 4101
    const val RIDE_NOTIFICATION_ID = 4102

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val existing = manager.getNotificationChannel(CHANNEL_LIVE)
        if (existing != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_LIVE,
                "Suivi de course en direct",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Position du chauffeur et accès permanent à la carte de la course"
                setShowBadge(false)
            }
        )
    }

    fun canPost(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    /** Notification obligatoire du foreground service de position chauffeur. */
    fun buildDriverNotification(context: Context, rideId: String?): Notification {
        createChannels(context)
        val hasRide = !rideId.isNullOrBlank()
        val target = if (hasRide) DriverRideActivity::class.java else DriverMainActivity::class.java
        val tap = Intent(context, target).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (hasRide) putExtra("ride_id", rideId)
        }
        val pending = PendingIntent.getActivity(
            context,
            DRIVER_NOTIFICATION_ID,
            tap,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_LIVE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("LadyDriver - position active")
            .setContentText(
                if (hasRide) "Course en cours : suivi de votre position activé."
                else "Vous êtes en ligne : les clientes peuvent vous trouver."
            )
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    if (hasRide) "Votre position est partagée en temps réel avec la passagère."
                    else "Votre position est mise à jour tant que vous êtes en ligne."
                )
            )
            .setContentIntent(pending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    /**
     * Notification passager : mise à jour à chaque changement de statut,
     * supprimée seulement quand la course est réellement terminée/annulée.
     */
    fun showRideNotification(
        context: Context,
        rideId: String,
        title: String,
        body: String,
        active: Boolean
    ) {
        if (!active) {
            NotificationManagerCompat.from(context).cancel(RIDE_NOTIFICATION_ID)
            return
        }
        createChannels(context)
        if (!canPost(context)) return

        val tap = Intent(context, TrackingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("ride_id", rideId)
        }
        val pending = PendingIntent.getActivity(
            context,
            RIDE_NOTIFICATION_ID,
            tap,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_LIVE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        NotificationManagerCompat.from(context).notify(RIDE_NOTIFICATION_ID, notification)
    }

    fun cancelRideNotification(context: Context) {
        NotificationManagerCompat.from(context).cancel(RIDE_NOTIFICATION_ID)
    }
}
