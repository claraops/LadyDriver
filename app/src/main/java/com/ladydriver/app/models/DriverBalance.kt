package com.ladydriver.app.models

import com.google.firebase.Timestamp
import java.io.Serializable

/**
 * Vue de synthèse des mouvements financiers d'une chauffeuse.
 * La source de vérité reste le grand livre (`ledgerEntries`).
 */
data class DriverBalance(
    var driverId: String = "",
    var availableBalance: Double = 0.0,
    var pendingBalance: Double = 0.0,
    var totalEarned: Double = 0.0,
    var currency: String = "XAF",
    var updatedAt: Timestamp = Timestamp.now()
) : Serializable
