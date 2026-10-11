package com.ladydriver.app.models

import com.google.firebase.Timestamp
import java.io.Serializable

data class FavoriteAddress(
    var id: String = "",
    var label: String = "",
    var adresse: String = "",
    var lat: Double = 0.0,
    var lng: Double = 0.0,
    var createdAt: Timestamp = Timestamp.now()
) : Serializable