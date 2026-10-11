package com.ladydriver.app.models

import com.google.firebase.Timestamp
import java.io.Serializable

data class DriverDocument(
    var id: String = "",
    var driverId: String = "",
    var type: String = "",
    var url: String = "",
    var statut: String = "en_attente",
    var commentaireAdmin: String = "",
    var dateUpload: Timestamp = Timestamp.now(),
    var dateTraitement: Timestamp? = null,
    var adminId: String? = null
) : Serializable
