package com.ladydriver.app.models

import com.google.firebase.Timestamp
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
    var datePaiement: Timestamp? = null,
    // --- Mobile Money (Orange Money / MTN MoMo) ---
    var provider: String = "",
    var phoneNumber: String = "",
    var providerReference: String = "",
    var idempotencyKey: String = "",
    var currency: String = "XAF",
    var confirmedAt: Timestamp? = null,
    var dateExpiration: Timestamp? = null,
    // --- Pre-autorisation / capture / liberation ---
    var captureStatut: String = "",
    var authorizationReference: String = "",
    var captureReference: String = "",
    var dateAutorisation: Timestamp? = null,
    var dateCapture: Timestamp? = null,
    var releasedAt: Timestamp? = null,
    var moyenPaiement: String = "",
    var messageErreur: String = ""
) : Serializable
