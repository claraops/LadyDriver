package com.ladydriver.app.models

import com.google.firebase.Timestamp
import java.io.Serializable

/**
 * Demande de reversement des gains d'une chauffeuse vers son compte
 * Mobile Money (Orange Money ou MTN MoMo).
 *
 * Le statut est toujours piloté par le serveur (Cloud Functions) : le client
 * ne peut que créer la demande, jamais la marquer comme réussie.
 */
data class Payout(
    var id: String = "",
    var driverId: String = "",
    var amount: Double = 0.0,
    var provider: String = "",
    var destinationNumber: String = "",
    var providerReference: String = "",
    var status: String = "en_attente",
    var currency: String = "XAF",
    var idempotencyKey: String = "",
    var erreur: String = "",
    var dateCreation: Timestamp = Timestamp.now(),
    var dateTraitement: Timestamp? = null
) : Serializable
