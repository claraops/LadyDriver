package com.ladydriver.app.models

import com.google.firebase.Timestamp
import java.io.Serializable

data class Payroll(
    var id: String = "",
    var driverId: String = "",
    var periodeDebut: Timestamp = Timestamp.now(),
    var periodeFin: Timestamp = Timestamp.now(),
    var nombreCourses: Int = 0,
    var revenusBruts: Double = 0.0,
    var primes: Double = 0.0,
    var retenues: Double = 0.0,
    var montantNet: Double = 0.0,
    var statut: String = "generee",
    var pdfUrl: String? = null,
    var dateGeneration: Timestamp = Timestamp.now(),
    var dateEnvoi: Timestamp? = null,
    var adminId: String = ""
) : Serializable
