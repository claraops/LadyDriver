package com.ladydriver.app.models

import com.google.firebase.Timestamp
import java.io.Serializable

data class Review(
    var id: String = "",
    var rideId: String = "",
    var auteurId: String = "",
    var destinataireId: String = "",
    var note: Int = 5,
    var tags: String = "",
    var commentaire: String = "",
    var dateCreation: Timestamp = Timestamp.now()
) : Serializable

// Les constantes de statut ne sont pas définies ici ; elles se trouvent dans Constants.kt