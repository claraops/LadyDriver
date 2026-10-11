package com.ladydriver.app.models

import java.io.Serializable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.GeoPoint


data class Driver(
    var userId: String = "",
    var nomComplet: String = "",
    var numeroLicence: String = "",
    var statutConduite: String = "hors_ligne",
    var estDisponible: Boolean = false,
    var dernierChangementStatut: Timestamp = Timestamp.now(),
    var position: GeoPoint? = null,
    var derniereMiseAJourPosition: Timestamp = Timestamp.now(),
    var noteMoyenne: Float = 0f,
    var nombreAvis: Int = 0,
    var nombreCourses: Int = 0,
    var tauxAcceptation: Float = 100f,
    var argentGagne: Double = 0.0,
    var argentDisponible: Double = 0.0,
    var documentsValides: Boolean = false,
    var estVerifieeFemme: Boolean = false,
    var vehiculeActuelId: String? = null,
    var zoneRayonKm: Int = 5,
    var scoreConfiance: Int = 100,
    var statutProfil: String = "en_attente",
    var dateValidationProfil: Timestamp? = null,
    var adminCommentaireProfil: String = ""
) : Serializable

