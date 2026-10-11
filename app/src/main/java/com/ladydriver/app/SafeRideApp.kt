package com.ladydriver.app

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings

class SafeRideApp : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            FirebaseApp.initializeApp(this)
            FirebaseFirestore.getInstance("default").firestoreSettings =
                FirebaseFirestoreSettings.Builder()
                    .setPersistenceEnabled(true)
                    .build()
            Log.d("SafeRideApp", "Firebase initialisé (cloud) + persistance locale activée")
        } catch (e: Throwable) {
            Log.w("SafeRideApp", "Firebase init error: ${e.message}")
        }
    }
}
