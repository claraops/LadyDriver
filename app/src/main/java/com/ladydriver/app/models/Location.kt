package com.ladydriver.app.models

import com.google.firebase.Timestamp
import com.google.firebase.firestore.GeoPoint
import java.io.Serializable

data class Location(
    var lat: Double = 0.0,
    var lng: Double = 0.0,
    var adresse: String = ""
) : Serializable
