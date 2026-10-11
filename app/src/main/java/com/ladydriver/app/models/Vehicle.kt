package com.ladydriver.app.models

import com.google.firebase.Timestamp
import com.google.firebase.firestore.GeoPoint
import java.io.Serializable

data class Vehicle(
    var id: String = "",
    var driverId: String = "",
    var marque: String = "",
    var modele: String = "",
    var couleur: String = "",
    var plaqueImmatriculation: String = "",
    var annee: Int = 2024,
    var nombrePlaces: Int = 4,
    var estClimatisee: Boolean = true,
    var photoUrl: String = "",
    var estValide: Boolean = false,
    var statut: String = "actif"
) : Serializable
