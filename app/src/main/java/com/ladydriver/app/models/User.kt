package com.ladydriver.app.models

import com.google.firebase.Timestamp
import com.google.firebase.firestore.GeoPoint
import java.io.Serializable

data class User(
    var uid: String = "",
    var email: String = "",
    var telephone: String = "",
    var telephoneVerifie: Boolean = false,
    var emailVerifie: Boolean = false,
    var nom: String = "",
    var prenom: String = "",
    var photoUrl: String = "",
    var genre: String = "",
    var role: String = "passenger",
    var statut: String = "actif",
    var estVerifiee: Boolean = false,
    var estPrioritaire: Boolean = false,
    var noteMoyenne: Float = 0f,
    var nombreAvis: Int = 0,
    var fcmToken: String = "",
    var notificationsActivees: Boolean = true,
    var dateInscription: Timestamp = Timestamp.now(),
    var derniereConnexion: Timestamp = Timestamp.now(),
    var portefeuille: Double = 0.0,
    var moyensPaiementIds: List<String> = emptyList()
) : Serializable