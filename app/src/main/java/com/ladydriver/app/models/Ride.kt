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
    var dateArrivee: Timestamp? = null,
    var dateDebut: Timestamp? = null,
    var dateFin: Timestamp? = null,
    // Attente au point de rendez-vous : 3 minutes offertes puis 100 FCFA/min.
    var attenteMinutesFacturees: Int = 0,
    var montantAttente: Double = 0.0,
    var etatsHistorique: Map<String, Timestamp> = emptyMap(),
    var paiementId: String? = null,
    var paiementStatut: String? = null,
    var heureDepart: Long? = null,
    var estPlanifiee: Boolean = false,
    var motifAnnulation: String? = null,
    var annuleePar: String? = null
) : Serializable

/**
 * Prix à payer. Avant la fin, `prixFinal` est absent : on ajoute l'attente.
 * Après la fin, `prixFinal` enregistré par `completeRide` inclut déjà l'attente.
 */
fun Ride.totalAPayer(): Double {
    val base = (prixFinal ?: prixEstime).coerceAtLeast(0.0)
    return if (prixFinal != null) base else base + montantAttente.coerceAtLeast(0.0)
}