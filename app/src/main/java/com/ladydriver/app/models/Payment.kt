package com.ladydriver.app.models

import com.google.firebase.Timestamp
import com.google.firebase.firestore.GeoPoint
import java.io.Serializable

data class Payment(
    var id: String = "",
    var rideId: String = "",
    var passagerId: String = "",
    var chauffeuseId: String = "",
    var montant: Double = 0.0,
    var montantChauffeur: Double = 0.0,
    var commissionPlateforme: Double = 0.0,
    var statut: String = "en_attente",
    var methode: String = "carte",
    var transactionId: String = "",
    var dateCreation: Timestamp = Timestamp.now(),
    var datePaiement: Timestamp? = null
) : Serializable