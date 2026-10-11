package com.ladydriver.app.models

import com.google.firebase.Timestamp
import com.google.firebase.firestore.GeoPoint
import com.ladydriver.app.utils.Constants.RIDE_STATUS_WAITING
import java.io.Serializable

data class Ride(
    var id: String = "",
    var numeroCourse: String = "",
    var passagerId: String = "",
    var chauffeuseId: String? = null,
    var statut: String = RIDE_STATUS_WAITING,
    var prixEstime: Double = 0.0,
    var prixFinal: Double? = null,
    var distanceKm: Double = 0.0,
    var dureeEstimeeMinutes: Int = 0,
    var depart: Location = Location(),
    var arrivee: Location = Location(),
    var dateDemande: Timestamp = Timestamp.now(),
    var dateAcceptation: Timestamp? = null,
    var dateDebut: Timestamp? = null,
    var dateFin: Timestamp? = null,
    var etatsHistorique: Map<String, Timestamp> = emptyMap(),
    var paiementId: String? = null,
    var paiementStatut: String? = null,
    var heureDepart: Long? = null,
    var estPlanifiee: Boolean = false,
    var motifAnnulation: String? = null,
    var annuleePar: String? = null
) : Serializable