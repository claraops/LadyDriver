package com.ladydriver.app.repository

import android.util.Log
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.GeoPoint
import com.google.firebase.firestore.Query
import com.google.firebase.messaging.FirebaseMessaging
import com.ladydriver.app.models.Driver
import com.ladydriver.app.models.DriverDocument
import com.ladydriver.app.models.Location
import com.ladydriver.app.models.Payroll
import com.ladydriver.app.models.Payment
import com.ladydriver.app.models.Review
import com.ladydriver.app.models.Ride
import com.ladydriver.app.models.User
import com.ladydriver.app.models.Vehicle
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class FirebaseRepository {

    private val auth = FirebaseAuth.getInstance()
    private val firestore = FirebaseFirestore.getInstance("default")

    companion object {
        private const val TAG = "FirebaseRepository"

        fun useEmulators() {
            FirebaseAuth.getInstance().useEmulator("10.0.2.2", 6000)
            FirebaseFirestore.getInstance().useEmulator("10.0.2.2", 6001)
            com.google.firebase.storage.FirebaseStorage.getInstance().useEmulator("10.0.2.2", 6002)
            Log.d(TAG, "Firebase emulators configured (auth:6000, firestore:6001, storage:6002)")
        }
    }

    // ========== AUTHENTIFICATION ==========

    suspend fun registerUser(email: String, password: String, user: User): Result<FirebaseUser> {
        return try {
            val result = auth.createUserWithEmailAndPassword(email, password).await()
            val firebaseUser = result.user ?: throw Exception("Échec de création utilisateur")
            user.uid = firebaseUser.uid
            firebaseUser.sendEmailVerification().await()
            firestore.collection(Constants.USERS_COLLECTION).document(firebaseUser.uid).set(user).await()
            Result.success(firebaseUser)
        } catch (e: Exception) {
            Log.e(TAG, "Erreur inscription: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun loginUser(email: String, password: String): Result<FirebaseUser> {
        return try {
            val result = auth.signInWithEmailAndPassword(email, password).await()
            val user = result.user ?: throw Exception("Échec connexion")
            val userRef = firestore.collection(Constants.USERS_COLLECTION).document(user.uid)
            if (!userRef.get().await().exists()) {
                val profil = com.ladydriver.app.models.User(
                    email = user.email ?: "",
                    nom = "",
                    prenom = user.email?.substringBefore("@") ?: "Utilisateur",
                    role = "passenger",
                    telephone = "",
                    photoUrl = ""
                )
                profil.uid = user.uid
                userRef.set(profil).await()
            } else {
                userRef.update("derniere_connexion", Timestamp.now()).await()
            }
            Result.success(user)
        } catch (e: Exception) {
            Log.e(TAG, "Erreur connexion: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun getUserData(uid: String): Result<User> {
        return try {
            val doc = firestore.collection(Constants.USERS_COLLECTION).document(uid).get().await()
            val user = doc.toObject(User::class.java)
            if (user != null) Result.success(user)
            else throw Exception("Utilisateur non trouvé")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateUser(uid: String, updates: Map<String, Any>): Result<Unit> {
        return try {
            firestore.collection(Constants.USERS_COLLECTION).document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun registerDriver(driver: Driver): Result<Unit> {
        return try {
            firestore.collection(Constants.DRIVERS_COLLECTION).document(driver.userId).set(driver).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getDriverData(uid: String): Result<Driver> {
        return try {
            val doc = firestore.collection(Constants.DRIVERS_COLLECTION).document(uid).get().await()
            val driver = doc.toObject(Driver::class.java)
            if (driver != null) Result.success(driver)
            else throw Exception("Chauffeur non trouvé")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateDriver(uid: String, updates: Map<String, Any>): Result<Unit> {
        return try {
            firestore.collection(Constants.DRIVERS_COLLECTION).document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getCurrentUser(): FirebaseUser? = auth.currentUser

    suspend fun logout() {
        auth.signOut()
    }

    suspend fun resetPassword(email: String): Result<Unit> {
        return try {
            auth.sendPasswordResetEmail(email).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ========== CHAUFFEUR (Driver) ==========

    suspend fun updateDriverStatus(uid: String, status: String, isAvailable: Boolean) {
        try {
            firestore.collection(Constants.DRIVERS_COLLECTION).document(uid)
                .update(
                    mapOf(
                        "statutConduite" to status,
                        "estDisponible" to isAvailable,
                        "dernierChangementStatut" to Timestamp.now()
                    )
                ).await()
        } catch (e: Exception) {
            Log.e(TAG, "updateDriverStatus error: ${e.message}")
        }
    }

    suspend fun updateDriverLocation(uid: String, latitude: Double, longitude: Double) {
        try {
            firestore.collection(Constants.DRIVERS_COLLECTION).document(uid)
                .update(
                    mapOf(
                        "position" to GeoPoint(latitude, longitude),
                        "derniereMiseAJourPosition" to Timestamp.now()
                    )
                ).await()
        } catch (e: Exception) {
            Log.e(TAG, "updateDriverLocation error: ${e.message}")
        }
    }

    fun observeAvailableDrivers(): Flow<List<Driver>> = callbackFlow {
        val listener = firestore.collection(Constants.DRIVERS_COLLECTION)
            .whereEqualTo("estDisponible", true)
            .whereEqualTo("statutConduite", Constants.DRIVER_STATUS_ONLINE)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val drivers = snapshot?.documents?.mapNotNull { it.toObject(Driver::class.java) } ?: emptyList()
                trySend(drivers)
            }
        awaitClose { listener.remove() }
    }

    // ========== VEHICULE ==========

    suspend fun addVehicle(vehicle: Vehicle): Result<String> {
        return try {
            val ref = firestore.collection(Constants.VEHICLES_COLLECTION).add(vehicle).await()
            vehicle.id = ref.id
            firestore.collection(Constants.VEHICLES_COLLECTION).document(ref.id).set(vehicle).await()
            Result.success(ref.id)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getDriverVehicles(driverId: String): Result<List<Vehicle>> {
        return try {
            val snapshot = firestore.collection(Constants.VEHICLES_COLLECTION)
                .whereEqualTo("driverId", driverId).get().await()
            val vehicles = snapshot.documents.mapNotNull { it.toObject(Vehicle::class.java) }
            Result.success(vehicles)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ========== COURSE (Ride) ==========

    suspend fun createRide(ride: Ride): Result<String> {
        return try {
            ride.numeroCourse = nextRideNumber()
            ride.etatsHistorique = mapOf(
                ride.statut.ifBlank { Constants.RIDE_STATUS_WAITING } to Timestamp.now()
            )
            val ref = firestore.collection(Constants.RIDES_COLLECTION).add(ride).await()
            ride.id = ref.id
            firestore.collection(Constants.RIDES_COLLECTION).document(ref.id).set(ride).await()
            Result.success(ref.id)
        } catch (e: Exception) {
            Log.e(TAG, "createRide error: ${e.message}")
            Result.failure(e)
        }
    }

    private suspend fun nextRideNumber(): String {
        return try {
            val counterRef = firestore.collection("counters").document("rides")
            val next = firestore.runTransaction<Long> { tx ->
                val snap = tx.get(counterRef)
                val sequence = (snap.getLong("sequence") ?: 0L) + 1L
                tx.set(counterRef, mapOf("sequence" to sequence))
                sequence
            }.await()
            val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
            String.format(java.util.Locale.FRANCE, "TRIP-%d-%04d", year, next % 10000)
        } catch (e: Exception) {
            Log.e(TAG, "nextRideNumber error: ${e.message}")
            "TRIP-${System.currentTimeMillis().toString().takeLast(6)}"
        }
    }

    suspend fun getRideById(rideId: String): Result<Ride> {
        return try {
            val doc = firestore.collection(Constants.RIDES_COLLECTION).document(rideId).get().await()
            val ride = doc.toObject(Ride::class.java)
            if (ride != null) Result.success(ride)
            else throw Exception("Course non trouvée")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateRide(rideId: String, updates: Map<String, Any>): Result<Unit> {
        return try {
            firestore.collection(Constants.RIDES_COLLECTION).document(rideId).update(updates).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateRidePrice(rideId: String, finalPrice: Double): Result<Unit> {
        return try {
            firestore.collection(Constants.RIDES_COLLECTION).document(rideId)
                .update("prixFinal", finalPrice).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun acceptRide(rideId: String, driverId: String): Result<Unit> {
        return try {
            val driverDoc = firestore.collection(Constants.DRIVERS_COLLECTION).document(driverId).get().await()
            val profileStatus = driverDoc.getString("statutProfil") ?: Constants.DRIVER_PROFILE_PENDING
            if (profileStatus != Constants.DRIVER_PROFILE_VALIDATED) {
                return Result.failure(Exception("Profil non valide: commandez la validation de vos documents."))
            }
            firestore.collection(Constants.RIDES_COLLECTION).document(rideId)
                .update(
                    mapOf(
                        "chauffeuseId" to driverId,
                        "statut" to Constants.RIDE_STATUS_ACCEPTED,
                        "dateAcceptation" to Timestamp.now(),
                        "etatsHistorique.${Constants.RIDE_STATUS_ACCEPTED}" to Timestamp.now()
                    )
                ).await()
            firestore.collection(Constants.DRIVERS_COLLECTION).document(driverId)
                .update("statutConduite", Constants.DRIVER_STATUS_DRIVING, "estDisponible", false).await()

            val ride = getRideById(rideId).getOrNull()
            val driverName = getDriverData(driverId).getOrNull()?.nomComplet
            ride?.passagerId?.let { passengerId ->
                sendNotificationToUser(
                    passengerId,
                    "Chauffeur trouvé",
                    if (driverName.isNullOrBlank()) "Un chauffeur a accepté votre course."
                    else "$driverName a accepté votre course.",
                    "ride_accepted",
                    rideId
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun arriveAtPickup(rideId: String): Result<Unit> {
        return try {
            firestore.collection(Constants.RIDES_COLLECTION).document(rideId)
                .update(
                    mapOf(
                        "statut" to Constants.RIDE_STATUS_ARRIVED,
                        "etatsHistorique.${Constants.RIDE_STATUS_ARRIVED}" to Timestamp.now()
                    )
                ).await()
            val ride = getRideById(rideId).getOrNull()
            ride?.passagerId?.let { passengerId ->
                sendNotificationToUser(
                    passengerId,
                    "Votre chauffeur est arrivé",
                    "Il vous attend au point de prise en charge.",
                    "ride_arrived",
                    rideId
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun startRide(rideId: String): Result<Unit> {
        return try {
            firestore.collection(Constants.RIDES_COLLECTION).document(rideId)
                .update(
                    mapOf(
                        "statut" to Constants.RIDE_STATUS_STARTED,
                        "dateDebut" to Timestamp.now(),
                        "etatsHistorique.${Constants.RIDE_STATUS_STARTED}" to Timestamp.now()
                    )
                ).await()
            val ride = getRideById(rideId).getOrNull()
            ride?.passagerId?.let { passengerId ->
                sendNotificationToUser(
                    passengerId,
                    "Course démarrée",
                    "Bonne route ! Nous vous suivons en temps réel.",
                    "ride_started",
                    rideId
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "startRide error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun completeRide(rideId: String, finalPrice: Double): Result<Unit> {
        return try {
            val rideResult = getRideById(rideId)
            if (rideResult.isFailure) throw rideResult.exceptionOrNull()!!
            val ride = rideResult.getOrNull()!!

            firestore.collection(Constants.RIDES_COLLECTION).document(rideId)
                .update(
                    mapOf(
                        "statut" to Constants.RIDE_STATUS_COMPLETED,
                        "prixFinal" to finalPrice,
                        "dateFin" to Timestamp.now(),
                        "etatsHistorique.${Constants.RIDE_STATUS_COMPLETED}" to Timestamp.now()
                    )
                ).await()

            // Mettre à jour les stats du chauffeur
            ride.chauffeuseId?.let { driverId ->
                val driverResult = getDriverData(driverId)
                if (driverResult.isSuccess) {
                    val driver = driverResult.getOrNull()!!
                    val commission = finalPrice * Constants.PLATFORM_COMMISSION
                    firestore.collection(Constants.DRIVERS_COLLECTION).document(driverId)
                        .update(
                            mapOf(
                                "statutConduite" to Constants.DRIVER_STATUS_ONLINE,
                                "estDisponible" to true,
                                "argentGagne" to (driver.argentGagne + finalPrice - commission),
                                "argentDisponible" to (driver.argentDisponible + finalPrice - commission),
                                "nombreCourses" to (driver.nombreCourses + 1)
                            )
                        ).await()
                }
            }

            ride.passagerId?.let { passengerId ->
                sendNotificationToUser(
                    passengerId,
                    "Course terminée",
                    "Votre course est arrivée à destination. Montant : ${String.format("%.2f €", finalPrice)}",
                    "ride_completed",
                    rideId
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "completeRide error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun cancelRide(rideId: String, reason: String, cancelledBy: String): Result<Unit> {
        return try {
            val rideResult = getRideById(rideId)
            if (rideResult.isFailure) throw rideResult.exceptionOrNull()!!
            val ride = rideResult.getOrNull()!!

            val updates = mutableMapOf<String, Any>(
                "statut" to Constants.RIDE_STATUS_CANCELLED,
                "motifAnnulation" to (reason ?: ""),
                "annuleePar" to (cancelledBy ?: ""),
                "etatsHistorique.${Constants.RIDE_STATUS_CANCELLED}" to Timestamp.now()
            )

            // Remettre le chauffeur disponible si déjà assigné
            ride.chauffeuseId?.let { driverId ->
                firestore.collection(Constants.DRIVERS_COLLECTION).document(driverId)
                    .update(
                        mapOf(
                            "statutConduite" to Constants.DRIVER_STATUS_ONLINE,
                            "estDisponible" to true
                        )
                    ).await()
            }

            firestore.collection(Constants.RIDES_COLLECTION).document(rideId).update(updates).await()

            when {
                cancelledBy == ride.passagerId -> ride.chauffeuseId?.let {
                    sendNotificationToUser(it, "Course annulée", "Votre course a été annulée par le client.", "ride_cancelled", rideId)
                }
                cancelledBy == "admin" -> {
                    ride.passagerId?.let {
                        sendNotificationToUser(it, "Course annulée", "Votre course a été annulée par l'administrateur.", "ride_cancelled", rideId)
                    }
                    ride.chauffeuseId?.let {
                        sendNotificationToUser(it, "Course annulée", "La course vous a été retirée par l'administrateur.", "ride_cancelled", rideId)
                    }
                }
                else -> ride.passagerId?.let {
                    sendNotificationToUser(it, "Course annulée", "Votre course a été annulée.", "ride_cancelled", rideId)
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getUserRides(userId: String): List<Ride> {
        return try {
            val snapshot = firestore.collection(Constants.RIDES_COLLECTION)
                .whereEqualTo("passagerId", userId)
                .orderBy("dateDemande", Query.Direction.DESCENDING)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(Ride::class.java) }
        } catch (e: Exception) {
            Log.e(TAG, "getUserRides error: ${e.message}")
            emptyList()
        }
    }

    suspend fun getDriverRides(driverId: String): List<Ride> {
        return try {
            val snapshot = firestore.collection(Constants.RIDES_COLLECTION)
                .whereEqualTo("chauffeuseId", driverId)
                .orderBy("dateDemande", Query.Direction.DESCENDING)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(Ride::class.java) }
        } catch (e: Exception) {
            Log.e(TAG, "getDriverRides error: ${e.message}")
            emptyList()
        }
    }

    fun observeAvailableRides(): Flow<List<Ride>> = callbackFlow {
        val listener = firestore.collection(Constants.RIDES_COLLECTION)
            .whereEqualTo("statut", Constants.RIDE_STATUS_WAITING)
            .orderBy("dateDemande", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val rides = snapshot?.documents?.mapNotNull { it.toObject(Ride::class.java) } ?: emptyList()
                trySend(rides)
            }
        awaitClose { listener.remove() }
    }

    // ========== PLANIFICATION DE TRAJET ==========

    /**
     * Missions planifiées disponibles pour les chauffeurs : courses au statut
     * "programmee" dont l'heure de départ est dans la fenêtre [now, now + lookahead].
     * Interrogé par polling (pas de snapshot pour éviter les index composites).
     */
    suspend fun getScheduledMissions(now: Long): List<Ride> {
        return try {
            val windowEnd = now + Constants.SCHEDULE_LOOKAHEAD_MS
            val snapshot = firestore.collection(Constants.RIDES_COLLECTION)
                .whereEqualTo("statut", Constants.RIDE_STATUS_SCHEDULED)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(Ride::class.java) }
                .filter { it.heureDepart != null && it.heureDepart!! >= now && it.heureDepart!! <= windowEnd }
                .sortedBy { it.heureDepart }
        } catch (e: Exception) {
            Log.e(TAG, "getScheduledMissions error: ${e.message}")
            emptyList()
        }
    }

    /** Missions/planifications du client (en cours + passées), triées par heure de départ. */
    suspend fun getPlannedRides(passengerId: String): List<Ride> {
        return try {
            firestore.collection(Constants.RIDES_COLLECTION)
                .whereEqualTo("passagerId", passengerId)
                .get().await()
                .documents.mapNotNull { it.toObject(Ride::class.java) }
                .filter { it.estPlanifiee || it.statut == Constants.RIDE_STATUS_SCHEDULED }
                .sortedWith(compareByDescending<Ride> { it.heureDepart ?: it.dateDemande.toDate().time })
        } catch (e: Exception) {
            Log.e(TAG, "getPlannedRides error: ${e.message}")
            emptyList()
        }
    }

    /** Toutes les missions/réservations du chauffeur (acceptées ou terminées), triées récente d'abord. */
    suspend fun getDriverMissions(driverId: String): List<Ride> {
        return try {
            firestore.collection(Constants.RIDES_COLLECTION)
                .whereEqualTo("chauffeuseId", driverId)
                .get().await()
                .documents.mapNotNull { it.toObject(Ride::class.java) }
                .filter { it.estPlanifiee || it.statut == Constants.RIDE_STATUS_SCHEDULED || it.heureDepart != null }
                .sortedWith(compareByDescending<Ride> { it.heureDepart ?: it.dateDemande.toDate().time })
        } catch (e: Exception) {
            Log.e(TAG, "getDriverMissions error: ${e.message}")
            emptyList()
        }
    }

    /** Toutes les planifications pour l'admin (validation + historique), fusion de 2 requêtes simples. */
    suspend fun getAllScheduledRides(): List<Ride> {
        return try {
            val a = firestore.collection(Constants.RIDES_COLLECTION)
                .whereEqualTo("estPlanifiee", true).get().await()
            val b = firestore.collection(Constants.RIDES_COLLECTION)
                .whereEqualTo("statut", Constants.RIDE_STATUS_SCHEDULED).get().await()
            val merged = LinkedHashMap<String, Ride>()
            (a.documents + b.documents).forEach { doc ->
                doc.toObject(Ride::class.java)?.let { r -> merged[r.id] = r }
            }
            merged.values.sortedWith(compareByDescending<Ride> { it.heureDepart ?: it.dateDemande.toDate().time })
        } catch (e: Exception) {
            Log.e(TAG, "getAllScheduledRides error: ${e.message}")
            emptyList()
        }
    }

    /** Met à jour le trajet planifié (dates, adresses, estimation). */
    suspend fun updateScheduledRide(
        rideId: String,
        depart: Location,
        arrivee: Location,
        heureDepart: Long,
        prixEstime: Double,
        distanceKm: Double,
        dureeEstimeeMinutes: Int
    ): Result<Unit> {
        return try {
            firestore.collection(Constants.RIDES_COLLECTION).document(rideId)
                .update(
                    mapOf(
                        "depart" to depart,
                        "arrivee" to arrivee,
                        "heureDepart" to heureDepart,
                        "prixEstime" to prixEstime.coerceAtLeast(0.0),
                        "distanceKm" to distanceKm,
                        "dureeEstimeeMinutes" to dureeEstimeeMinutes
                    )
                ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Remet une mission acceptée dans le vivier (réattribution admin). */
    suspend fun reassignScheduledRide(rideId: String): Result<Unit> {
        return try {
            val rideResult = getRideById(rideId)
            if (rideResult.isFailure) throw rideResult.exceptionOrNull()!!
            val ride = rideResult.getOrNull()!!
            ride.chauffeuseId?.let { driverId ->
                firestore.collection(Constants.DRIVERS_COLLECTION).document(driverId)
                    .update(
                        mapOf(
                            "statutConduite" to Constants.DRIVER_STATUS_ONLINE,
                            "estDisponible" to true
                        )
                    ).await()
            }
            firestore.collection(Constants.RIDES_COLLECTION).document(rideId)
                .update(
                    mapOf(
                        "chauffeuseId" to null,
                        "statut" to Constants.RIDE_STATUS_SCHEDULED,
                        "dateAcceptation" to null
                    )
                ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Nombre de chauffeurs actuellement en ligne. */
    suspend fun getOnlineDriversCount(): Int {
        return try {
            firestore.collection(Constants.DRIVERS_COLLECTION)
                .whereEqualTo("statutConduite", Constants.DRIVER_STATUS_ONLINE)
                .get().await().size()
        } catch (e: Exception) {
            0
        }
    }

    fun observeRide(rideId: String): Flow<Ride> = callbackFlow {
        val listener = firestore.collection(Constants.RIDES_COLLECTION).document(rideId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val ride = snapshot?.toObject(Ride::class.java)
                if (ride != null) {
                    trySend(ride)
                }
            }
        awaitClose { listener.remove() }
    }

    fun observeDriver(driverId: String): Flow<Driver> = callbackFlow {
        val listener = firestore.collection(Constants.DRIVERS_COLLECTION).document(driverId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val driver = snapshot?.toObject(Driver::class.java)
                if (driver != null) {
                    trySend(driver)
                }
            }
        awaitClose { listener.remove() }
    }

    // ========== PAIEMENT ==========

    suspend fun createPayment(payment: Payment): Result<String> {
        return try {
            val docId = payment.rideId
            payment.id = docId
            val ref = firestore.collection(Constants.PAYMENTS_COLLECTION).document(docId)
            ref.set(payment).await()
            firestore.collection(Constants.RIDES_COLLECTION).document(payment.rideId)
                .update("paiementId", docId, "paiementStatut", payment.statut).await()
            Result.success(docId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getPaymentByRideId(rideId: String): Result<Payment> {
        return try {
            val snapshot = firestore.collection(Constants.PAYMENTS_COLLECTION)
                .whereEqualTo("rideId", rideId).limit(1).get().await()
            val payment = snapshot.documents.firstOrNull()?.toObject(Payment::class.java)
            if (payment != null) Result.success(payment)
            else throw Exception("Paiement non trouvé")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ========== AVIS (Review) ==========

    suspend fun addReview(review: Review): Result<String> {
        return try {
            val ref = firestore.collection(Constants.REVIEWS_COLLECTION).add(review).await()
            Result.success(ref.id)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getRideReviews(rideId: String): List<Review> {
        return try {
            val snapshot = firestore.collection(Constants.REVIEWS_COLLECTION)
                .whereEqualTo("rideId", rideId).get().await()
            snapshot.documents.mapNotNull { it.toObject(Review::class.java) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun getUserReviews(userId: String): List<Review> {
        return try {
            val snapshot = firestore.collection(Constants.REVIEWS_COLLECTION)
                .whereEqualTo("destinataireId", userId)
                .orderBy("dateCreation", Query.Direction.DESCENDING)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(Review::class.java) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun updateDriverRating(driverId: String) {
        try {
            val reviews = firestore.collection(Constants.REVIEWS_COLLECTION)
                .whereEqualTo("destinataireId", driverId)
                .get().await()
            val avgNote = reviews.documents
                .mapNotNull { it.toObject(Review::class.java) }
                .map { it.note }
                .average()
                .toFloat()
            firestore.collection(Constants.DRIVERS_COLLECTION).document(driverId)
                .update(
                    mapOf(
                        "noteMoyenne" to avgNote,
                        "nombreAvis" to reviews.size()
                    )
                ).await()
        } catch (e: Exception) {
            Log.e(TAG, "updateDriverRating error: ${e.message}")
        }
    }

    suspend fun updatePassengerRating(passengerId: String) {
        try {
            val reviews = firestore.collection(Constants.REVIEWS_COLLECTION)
                .whereEqualTo("destinataireId", passengerId)
                .get().await()
            val avgNote = reviews.documents
                .mapNotNull { it.toObject(Review::class.java) }
                .map { it.note }
                .average()
                .toFloat()
            firestore.collection(Constants.USERS_COLLECTION).document(passengerId)
                .update(
                    mapOf(
                        "noteMoyenne" to avgNote,
                        "nombreAvis" to reviews.size()
                    )
                ).await()
        } catch (e: Exception) {
            Log.e(TAG, "updatePassengerRating error: ${e.message}")
        }
    }

    suspend fun hasReviewForRideAndAuthor(rideId: String, authorId: String): Boolean {
        return try {
            val snapshot = firestore.collection(Constants.REVIEWS_COLLECTION)
                .whereEqualTo("rideId", rideId)
                .whereEqualTo("auteurId", authorId)
                .limit(1).get().await()
            !snapshot.isEmpty
        } catch (e: Exception) {
            false
        }
    }

    // ========== DOCUMENTS CHAUFFEUR ==========

    suspend fun uploadDocument(driverId: String, documentType: String, fileUrl: String): Result<String> {
        return try {
            val docRef = firestore.collection(Constants.DOCUMENTS_COLLECTION).add(
                mapOf(
                    "driverId" to driverId,
                    "type" to documentType,
                    "url" to fileUrl,
                    "statut" to "en_attente",
                    "dateUpload" to Timestamp.now()
                )
            ).await()
            resetProfileToPending(driverId)
            Result.success(docRef.id)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Quand le chauffeur renvoie un document apres un refus (ou une demande de
     * complement), son profil repasse automatiquement en « en_attente » de
     * validation, en attendant le nouvel examen de l'admin.
     */
    private suspend fun resetProfileToPending(driverId: String) {
        try {
            val doc = firestore.collection(Constants.DRIVERS_COLLECTION).document(driverId).get().await()
            val statut = doc.getString("statutProfil")
            if (statut == Constants.DRIVER_PROFILE_REJECTED || statut == Constants.DRIVER_PROFILE_DOCS_REQUESTED) {
                firestore.collection(Constants.DRIVERS_COLLECTION).document(driverId)
                    .update(
                        "statutProfil", Constants.DRIVER_PROFILE_PENDING,
                        "documentsValides", false
                    ).await()
            }
        } catch (e: Exception) {
            Log.e(TAG, "resetProfileToPending error: ${e.message}")
        }
    }

    suspend fun getDriverDocuments(driverId: String): List<Map<String, Any>> {
        return try {
            val snapshot = firestore.collection(Constants.DOCUMENTS_COLLECTION)
                .whereEqualTo("driverId", driverId)
                .orderBy("dateUpload", Query.Direction.DESCENDING)
                .get().await()
            snapshot.documents.mapNotNull { it.data }
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun areAllDocumentsValidated(driverId: String): Boolean {
        return try {
            val snapshot = firestore.collection(Constants.DOCUMENTS_COLLECTION)
                .whereEqualTo("driverId", driverId).get().await()
            val docs = snapshot.documents
            val requiredTypes = setOf("permis", "assurance", "carte_grise")
            val uploadedTypes = docs.mapNotNull { it.getString("type") }.toSet()
            val allValid = uploadedTypes.containsAll(requiredTypes) &&
                    docs.all { it.getString("statut") == "valide" }
            firestore.collection(Constants.DRIVERS_COLLECTION).document(driverId)
                .update("documentsValides", allValid).await()
            allValid
        } catch (e: Exception) {
            false
        }
    }

    suspend fun approveDocument(docId: String, approved: Boolean) {
        try {
            firestore.collection(Constants.DOCUMENTS_COLLECTION).document(docId)
                .update("statut", if (approved) "valide" else "refuse").await()
        } catch (e: Exception) {
            Log.e(TAG, "approveDocument error: ${e.message}")
        }
    }

    suspend fun getPendingDocuments(): List<Map<String, Any>> {
        return try {
            val snapshot = firestore.collection(Constants.DOCUMENTS_COLLECTION)
                .whereEqualTo("statut", "en_attente")
                .get().await()
            snapshot.documents.mapNotNull {
                val data = it.data?.toMutableMap()
                data?.put("docId", it.id)
                data
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun getDriverEarnings(driverId: String): List<Payment> {
        return try {
            val snapshot = firestore.collection(Constants.PAYMENTS_COLLECTION)
                .whereEqualTo("chauffeuseId", driverId)
                .orderBy("dateCreation", Query.Direction.DESCENDING)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(Payment::class.java) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    // ========== CALCULS ==========

    fun calculatePrice(distanceKm: Double, durationMin: Int): Double {
        val base = Constants.BASE_PRICE_EUR
        val distancePrice = distanceKm.coerceAtLeast(0.0) * Constants.PRICE_PER_KM_EUR
        val durationPrice = durationMin.coerceAtLeast(0) * Constants.PRICE_PER_MINUTE_EUR
        val price = base + distancePrice + durationPrice
        return Math.round(price.coerceAtLeast(0.0) * 100.0) / 100.0
    }

    fun calculateCommission(price: Double): Double {
        return price * Constants.PLATFORM_COMMISSION
    }

    fun calculateDriverEarning(price: Double): Double {
        return price * (1 - Constants.PLATFORM_COMMISSION)
    }

    // ========== STATISTIQUES ADMIN ==========

    suspend fun getUsersCount(): Int {
        return try {
            firestore.collection(Constants.USERS_COLLECTION).get().await().size()
        } catch (e: Exception) {
            0
        }
    }

    suspend fun getDriversCount(): Int {
        return try {
            firestore.collection(Constants.DRIVERS_COLLECTION).get().await().size()
        } catch (e: Exception) {
            0
        }
    }

    suspend fun getRidesCount(): Int {
        return try {
            firestore.collection(Constants.RIDES_COLLECTION).get().await().size()
        } catch (e: Exception) {
            0
        }
    }

    suspend fun getTotalRevenue(): Double {
        return try {
            val snapshot = firestore.collection(Constants.PAYMENTS_COLLECTION)
                .whereEqualTo("statut", "reussi").get().await()
            snapshot.documents.sumOf { it.toObject(Payment::class.java)?.commissionPlateforme ?: 0.0 }
        } catch (e: Exception) {
            0.0
        }
    }

    suspend fun updateUserProfilePhoto(userId: String, photoUrl: String): Result<Unit> {
        return try {
            firestore.collection(Constants.USERS_COLLECTION).document(userId)
                .update("photoUrl", photoUrl).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getAvailableRides(): List<Map<String, Any>> {
        return try {
            val snapshot = firestore.collection(Constants.RIDES_COLLECTION)
                .whereEqualTo("statut", "en_attente")
                .get().await()
            snapshot.documents.mapNotNull { it.data }
        } catch (e: Exception) {
            emptyList()
        }
    }

    // ========== ADMIN - GESTION UTILISATEURS ==========

    suspend fun getAllUsers(): List<User> {
        return try {
            val snapshot = firestore.collection(Constants.USERS_COLLECTION).get().await()
            snapshot.documents.mapNotNull { it.toObject(User::class.java) }
        } catch (e: Exception) {
            Log.e(TAG, "getAllUsers error: ${e.message}")
            emptyList()
        }
    }

    suspend fun getAllRides(): List<Ride> {
        return try {
            val snapshot = firestore.collection(Constants.RIDES_COLLECTION)
                .orderBy("dateDemande", Query.Direction.DESCENDING)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(Ride::class.java) }
        } catch (e: Exception) {
            Log.e(TAG, "getAllRides error: ${e.message}")
            emptyList()
        }
    }

    suspend fun deleteUser(userId: String): Result<Unit> {
        return try {
            firestore.collection(Constants.USERS_COLLECTION).document(userId).delete().await()
            firestore.collection(Constants.DRIVERS_COLLECTION).document(userId).delete().await()
            auth.currentUser?.delete()?.await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "deleteUser error: ${e.message}")
            Result.success(Unit)
        }
    }

    suspend fun toggleUserVerification(userId: String, verified: Boolean): Result<Unit> {
        return try {
            firestore.collection(Constants.USERS_COLLECTION).document(userId)
                .update("estVerifiee", verified).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ========== PAIEMENTS ==========

    suspend fun getAllPayments(): List<Payment> {
        return try {
            val snapshot = firestore.collection(Constants.PAYMENTS_COLLECTION)
                .orderBy("dateCreation", Query.Direction.DESCENDING)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(Payment::class.java) }
        } catch (e: Exception) {
            Log.e(TAG, "getAllPayments error: ${e.message}")
            emptyList()
        }
    }

    suspend fun submitRating(rideId: String, rating: Int, tags: String): Result<Unit> {
        return try {
            firestore.collection(Constants.REVIEWS_COLLECTION).add(
                mapOf(
                    "rideId" to rideId,
                    "note" to rating,
                    "commentaire" to tags,
                    "dateCreation" to Timestamp.now()
                )
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ========== GESTION DOCUMENTS CHAUFFEUR (Phase 2) ==========

    suspend fun getDriverDocumentById(docId: String): DriverDocument? {
        return try {
            val doc = firestore.collection(Constants.DOCUMENTS_COLLECTION).document(docId).get().await()
            doc.toObject(DriverDocument::class.java)
        } catch (e: Exception) {
            Log.e(TAG, "getDriverDocumentById error: ${e.message}")
            null
        }
    }

    suspend fun getAllDriverDocuments(driverId: String): List<DriverDocument> {
        return try {
            val snapshot = firestore.collection(Constants.DOCUMENTS_COLLECTION)
                .whereEqualTo("driverId", driverId)
                .orderBy("dateUpload", Query.Direction.DESCENDING)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(DriverDocument::class.java) }
        } catch (e: Exception) {
            Log.e(TAG, "getAllDriverDocuments error: ${e.message}")
            emptyList()
        }
    }

    suspend fun updateDocumentStatus(docId: String, statut: String, commentaire: String, adminId: String): Result<Unit> {
        return try {
            val driverId = firestore.collection(Constants.DOCUMENTS_COLLECTION).document(docId)
                .get().await().getString("driverId")

            firestore.collection(Constants.DOCUMENTS_COLLECTION).document(docId)
                .update(
                    mapOf(
                        "statut" to statut,
                        "commentaireAdmin" to commentaire,
                        "dateTraitement" to Timestamp.now(),
                        "adminId" to adminId
                    )
                ).await()

            if (!driverId.isNullOrBlank()) {
                when (statut) {
                    Constants.DOC_STATUS_VALIDATED -> sendNotificationToUser(
                        driverId, "Document validé", "Votre document a été accepté.", "doc_validated", ""
                    )
                    Constants.DOC_STATUS_REJECTED -> sendNotificationToUser(
                        driverId, "Document refusé",
                        if (commentaire.isBlank()) "Votre document a été refusé." else "Votre document a été refusé : $commentaire",
                        "doc_rejected", ""
                    )
                    Constants.DOC_STATUS_ADDITIONAL_REQUESTED -> sendNotificationToUser(
                        driverId, "Document complémentaire demandé",
                        if (commentaire.isBlank()) "Veuillez fournir un document complémentaire."
                        else "Veuillez fournir un document complémentaire : $commentaire",
                        "doc_requested", ""
                    )
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "updateDocumentStatus error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun requestAdditionalDocument(docId: String, commentaire: String, adminId: String): Result<Unit> {
        return updateDocumentStatus(docId, Constants.DOC_STATUS_ADDITIONAL_REQUESTED, commentaire, adminId)
    }

    suspend fun getDocumentsByStatus(statut: String): List<DriverDocument> {
        return try {
            val snapshot = firestore.collection(Constants.DOCUMENTS_COLLECTION)
                .whereEqualTo("statut", statut)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(DriverDocument::class.java) }
        } catch (e: Exception) {
            Log.e(TAG, "getDocumentsByStatus error: ${e.message}")
            emptyList()
        }
    }

    suspend fun getDocumentsByDriverAndStatus(driverId: String, statut: String): List<DriverDocument> {
        return try {
            val snapshot = firestore.collection(Constants.DOCUMENTS_COLLECTION)
                .whereEqualTo("driverId", driverId)
                .whereEqualTo("statut", statut)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(DriverDocument::class.java) }
        } catch (e: Exception) {
            Log.e(TAG, "getDocumentsByDriverAndStatus error: ${e.message}")
            emptyList()
        }
    }

    // ========== VALIDATION PROFIL CHAUFFEUR ==========

    suspend fun validateDriverProfile(driverId: String, adminId: String): Result<Unit> {
        return try {
            val allValid = areAllDocumentsValidatedNew(driverId)
            val updates = mutableMapOf<String, Any>(
                "adminCommentaireProfil" to ""
            )
            if (allValid) {
                updates["statutProfil"] = Constants.DRIVER_PROFILE_VALIDATED
                updates["dateValidationProfil"] = Timestamp.now()
                updates["documentsValides"] = true
                updates["lastAdminId"] = adminId
                updates["dateModerationProfil"] = Timestamp.now()
            } else {
                val pendingDocs = getDocumentsByDriverAndStatus(driverId, Constants.DOC_STATUS_PENDING)
                val requestedDocs = getDocumentsByDriverAndStatus(driverId, Constants.DOC_STATUS_ADDITIONAL_REQUESTED)
                updates["statutProfil"] = when {
                    pendingDocs.isNotEmpty() -> Constants.DRIVER_PROFILE_PENDING
                    requestedDocs.isNotEmpty() -> Constants.DRIVER_PROFILE_DOCS_REQUESTED
                    else -> Constants.DRIVER_PROFILE_REJECTED
                }
                updates["documentsValides"] = false
            }
            firestore.collection(Constants.DRIVERS_COLLECTION).document(driverId)
                .update(updates).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "validateDriverProfile error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun rejectDriverProfile(driverId: String, motif: String, adminId: String): Result<Unit> {
        return try {
            firestore.collection(Constants.DRIVERS_COLLECTION).document(driverId)
                .update(
                    mapOf(
                        "statutProfil" to Constants.DRIVER_PROFILE_REJECTED,
                        "adminCommentaireProfil" to motif,
                        "documentsValides" to false,
                        "lastAdminId" to adminId,
                        "dateModerationProfil" to Timestamp.now()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "rejectDriverProfile error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun suspendDriverProfile(driverId: String, motif: String, adminId: String): Result<Unit> {
        return try {
            firestore.collection(Constants.DRIVERS_COLLECTION).document(driverId)
                .update(
                    mapOf(
                        "statutProfil" to Constants.DRIVER_PROFILE_SUSPENDED,
                        "adminCommentaireProfil" to motif,
                        "statutConduite" to Constants.DRIVER_STATUS_OFFLINE,
                        "estDisponible" to false,
                        "documentsValides" to false,
                        "lastAdminId" to adminId,
                        "dateModerationProfil" to Timestamp.now()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "suspendDriverProfile error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun requestAdditionalDocumentsForProfile(driverId: String, motif: String, adminId: String): Result<Unit> {
        return try {
            firestore.collection(Constants.DRIVERS_COLLECTION).document(driverId)
                .update(
                    mapOf(
                        "statutProfil" to Constants.DRIVER_PROFILE_DOCS_REQUESTED,
                        "adminCommentaireProfil" to motif,
                        "documentsValides" to false,
                        "lastAdminId" to adminId,
                        "dateModerationProfil" to Timestamp.now()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "requestAdditionalDocumentsForProfile error: ${e.message}")
            Result.failure(e)
        }
    }

    private suspend fun areAllDocumentsValidatedNew(driverId: String): Boolean {
        return try {
            val requiredTypes = Constants.ALL_DOCUMENT_TYPES.toSet()
            val snapshot = firestore.collection(Constants.DOCUMENTS_COLLECTION)
                .whereEqualTo("driverId", driverId).get().await()
            val docs = snapshot.documents.mapNotNull { it.toObject(DriverDocument::class.java) }
            val uploadedTypes = docs.map { it.type }.toSet()
            val allRequiredUploaded = requiredTypes.all { req -> req in uploadedTypes }
            val allValid = docs.all { it.statut == Constants.DOC_STATUS_VALIDATED }
            allRequiredUploaded && allValid
        } catch (e: Exception) {
            false
        }
    }

    // ========== GESTION CHAUFFEURS (Admin) ==========

    suspend fun getAllDrivers(): List<Driver> {
        return try {
            val snapshot = firestore.collection(Constants.DRIVERS_COLLECTION).get().await()
            snapshot.documents.mapNotNull { it.toObject(Driver::class.java) }
        } catch (e: Exception) {
            Log.e(TAG, "getAllDrivers error: ${e.message}")
            emptyList()
        }
    }

    suspend fun getDriversByProfileStatus(status: String): List<Driver> {
        return try {
            val snapshot = firestore.collection(Constants.DRIVERS_COLLECTION)
                .whereEqualTo("statutProfil", status)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(Driver::class.java) }
        } catch (e: Exception) {
            Log.e(TAG, "getDriversByProfileStatus error: ${e.message}")
            emptyList()
        }
    }

    suspend fun getUserForDriver(driverId: String): User? {
        return try {
            val doc = firestore.collection(Constants.USERS_COLLECTION).document(driverId).get().await()
            doc.toObject(User::class.java)
        } catch (e: Exception) {
            Log.e(TAG, "getUserForDriver error: ${e.message}")
            null
        }
    }

    suspend fun getDriverStats(driverId: String): DriverStats {
        return try {
            val rides = getDriverRides(driverId)
            val completedRides = rides.filter { it.statut == Constants.RIDE_STATUS_COMPLETED }
            val earnings = getDriverEarnings(driverId)
            val successfulPayments = earnings.filter { it.statut == Constants.PAYMENT_STATUS_SUCCESS }
            val totalRevenue = successfulPayments.sumOf { it.montantChauffeur }
            val reviews = getUserReviews(driverId)
            val avgRating = if (reviews.isNotEmpty()) reviews.map { it.note }.average().toFloat() else 0f

            DriverStats(
                nombreCourses = completedRides.size,
                revenusTotaux = totalRevenue,
                noteMoyenne = avgRating,
                nombreAvis = reviews.size,
                solde = totalRevenue
            )
        } catch (e: Exception) {
            Log.e(TAG, "getDriverStats error: ${e.message}")
            DriverStats()
        }
    }

    data class DriverStats(
        val nombreCourses: Int = 0,
        val revenusTotaux: Double = 0.0,
        val noteMoyenne: Float = 0f,
        val nombreAvis: Int = 0,
        val solde: Double = 0.0
    )

    // ========== SOLDE BASE SUR COURSES REELLES ==========

    suspend fun calculateDriverBalance(driverId: String): Double {
        return try {
            val snapshot = firestore.collection(Constants.PAYMENTS_COLLECTION)
                .whereEqualTo("chauffeuseId", driverId)
                .whereEqualTo("statut", Constants.PAYMENT_STATUS_SUCCESS)
                .get().await()
            val balance = snapshot.documents.sumOf {
                it.toObject(Payment::class.java)?.montantChauffeur ?: 0.0
            }
            firestore.collection(Constants.DRIVERS_COLLECTION).document(driverId)
                .update("argentDisponible", balance).await()
            balance
        } catch (e: Exception) {
            Log.e(TAG, "calculateDriverBalance error: ${e.message}")
            0.0
        }
    }

    suspend fun recalculateAllDriverBalances() {
        try {
            val drivers = getAllDrivers()
            for (driver in drivers) {
                calculateDriverBalance(driver.userId)
            }
        } catch (e: Exception) {
            Log.e(TAG, "recalculateAllDriverBalances error: ${e.message}")
        }
    }

    // ========== GESTION PAIE ==========

    suspend fun generatePayroll(driverId: String, dateDebut: Timestamp, dateFin: Timestamp, adminId: String): Result<Payroll> {
        return try {
            val rides = getDriverRides(driverId)
            val completedInPeriod = rides.filter { ride ->
                ride.statut == Constants.RIDE_STATUS_COMPLETED &&
                        ride.dateFin != null &&
                        ride.dateFin!! >= dateDebut &&
                        ride.dateFin!! <= dateFin
            }

            val payments = getDriverEarnings(driverId)
            val paymentsInPeriod = payments.filter { payment ->
                payment.statut == Constants.PAYMENT_STATUS_SUCCESS &&
                        payment.dateCreation >= dateDebut &&
                        payment.dateCreation <= dateFin
            }

            val revenusBruts = paymentsInPeriod.sumOf { it.montantChauffeur }
            val montantNet = revenusBruts

            val payroll = Payroll(
                driverId = driverId,
                periodeDebut = dateDebut,
                periodeFin = dateFin,
                nombreCourses = completedInPeriod.size,
                revenusBruts = revenusBruts,
                primes = 0.0,
                retenues = 0.0,
                montantNet = montantNet,
                statut = Constants.PAYROLL_STATUS_GENERATED,
                dateGeneration = Timestamp.now(),
                adminId = adminId
            )

            val ref = firestore.collection(Constants.PAYROLL_COLLECTION).add(payroll).await()
            payroll.id = ref.id
            firestore.collection(Constants.PAYROLL_COLLECTION).document(ref.id).set(payroll).await()
            Result.success(payroll)
        } catch (e: Exception) {
            Log.e(TAG, "generatePayroll error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun getPayrollsByDriver(driverId: String): List<Payroll> {
        return try {
            val snapshot = firestore.collection(Constants.PAYROLL_COLLECTION)
                .whereEqualTo("driverId", driverId)
                .orderBy("dateGeneration", Query.Direction.DESCENDING)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(Payroll::class.java) }
        } catch (e: Exception) {
            Log.e(TAG, "getPayrollsByDriver error: ${e.message}")
            emptyList()
        }
    }

    suspend fun getPayrollsByPeriod(dateDebut: Timestamp, dateFin: Timestamp): List<Payroll> {
        return try {
            val snapshot = firestore.collection(Constants.PAYROLL_COLLECTION)
                .whereGreaterThanOrEqualTo("periodeDebut", dateDebut)
                .whereLessThanOrEqualTo("periodeFin", dateFin)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(Payroll::class.java) }
        } catch (e: Exception) {
            Log.e(TAG, "getPayrollsByPeriod error: ${e.message}")
            emptyList()
        }
    }

    suspend fun getPayrollById(payrollId: String): Payroll? {
        return try {
            val doc = firestore.collection(Constants.PAYROLL_COLLECTION).document(payrollId).get().await()
            doc.toObject(Payroll::class.java)
        } catch (e: Exception) {
            Log.e(TAG, "getPayrollById error: ${e.message}")
            null
        }
    }

    suspend fun updatePayrollStatus(payrollId: String, statut: String): Result<Unit> {
        return try {
            val updates = mutableMapOf<String, Any>("statut" to statut)
            if (statut == Constants.PAYROLL_STATUS_SENT) {
                updates["dateEnvoi"] = Timestamp.now()
            }
            firestore.collection(Constants.PAYROLL_COLLECTION).document(payrollId)
                .update(updates).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "updatePayrollStatus error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun updatePayrollPdfUrl(payrollId: String, pdfUrl: String): Result<Unit> {
        return try {
            firestore.collection(Constants.PAYROLL_COLLECTION).document(payrollId)
                .update("pdfUrl", pdfUrl).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "updatePayrollPdfUrl error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun uploadPayrollPdf(payrollId: String, driverId: String, pdfBytes: ByteArray): Result<String> {
        return try {
            val ref = com.google.firebase.storage.FirebaseStorage.getInstance()
                .reference.child("payrolls/$driverId/${payrollId}.pdf")
            ref.putBytes(pdfBytes).await()
            val downloadUrl = ref.downloadUrl.await().toString()
            updatePayrollPdfUrl(payrollId, downloadUrl)
            Result.success(downloadUrl)
        } catch (e: Exception) {
            Log.e(TAG, "uploadPayrollPdf error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun sendPayrollToDriver(payrollId: String): Result<Unit> {
        return try {
            updatePayrollStatus(payrollId, Constants.PAYROLL_STATUS_SENT)
            val payroll = getPayrollById(payrollId)
            if (payroll != null) {
                val user = getUserForDriver(payroll.driverId)
                if (user != null && user.fcmToken.isNotBlank()) {
                    sendPushNotification(
                        user.fcmToken,
                        "Fiche de paie disponible",
                        "Votre fiche de paie du ${payroll.periodeDebut.toDate()} est disponible."
                    )
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "sendPayrollToDriver error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun updateFcmToken(token: String) {
        val uid = auth.currentUser?.uid ?: return
        try {
            firestore.collection(Constants.USERS_COLLECTION).document(uid)
                .update("fcmToken", token).await()
        } catch (e: Exception) {
            Log.e(TAG, "updateFcmToken error: ${e.message}")
        }
    }

    suspend fun registerFcmToken() {
        val uid = auth.currentUser?.uid ?: return
        try {
            val token = FirebaseMessaging.getInstance().token.await()
            if (token.isNotBlank()) {
                firestore.collection(Constants.USERS_COLLECTION).document(uid)
                    .update("fcmToken", token).await()
            }
        } catch (e: Exception) {
            Log.e(TAG, "registerFcmToken error: ${e.message}")
        }
    }

    private suspend fun sendNotificationToUser(
        recipientUid: String,
        title: String,
        body: String,
        type: String = "",
        rideId: String = ""
    ) {
        if (recipientUid.isBlank()) return
        try {
            val user = getUserData(recipientUid).getOrNull() ?: return
            if (!user.notificationsActivees) return
            if (user.fcmToken.isBlank()) return
            sendPushNotification(user.fcmToken, title, body, type, rideId, recipientUid)
        } catch (e: Exception) {
            Log.e(TAG, "sendNotificationToUser error: ${e.message}")
        }
    }

    private suspend fun sendPushNotification(
        token: String,
        title: String,
        body: String,
        type: String = "",
        rideId: String = "",
        userId: String = ""
    ) {
        try {
            firestore.collection("notifications").add(
                mapOf(
                    "token" to token,
                    "userId" to userId,
                    "title" to title,
                    "body" to body,
                    "type" to type,
                    "rideId" to rideId,
                    "timestamp" to Timestamp.now()
                )
            ).await()
        } catch (e: Exception) {
            Log.e(TAG, "sendPushNotification error: ${e.message}")
        }
    }

    // ========== SUPPORT / RÉCLAMATIONS ==========

    suspend fun createSupportTicket(categorie: String, sujet: String, message: String, authorRole: String): Result<String> {
        return try {
            val currentUser = auth.currentUser ?: throw Exception("Non connecté")
            val ticket = com.ladydriver.app.models.SupportTicket(
                userId = currentUser.uid,
                userName = currentUser.email ?: "",
                userRole = authorRole,
                categorie = categorie,
                sujet = sujet,
                message = message,
                statut = Constants.SUPPORT_STATUS_NEW,
                messages = listOf(
                    com.ladydriver.app.models.SupportTicketMessage(
                        authorId = currentUser.uid,
                        authorRole = authorRole,
                        message = message,
                        date = Timestamp.now()
                    )
                ),
                createdAt = Timestamp.now(),
                updatedAt = Timestamp.now()
            )
            val ref = firestore.collection(Constants.SUPPORT_TICKETS_COLLECTION).add(ticket).await()
            firestore.collection(Constants.SUPPORT_TICKETS_COLLECTION).document(ref.id)
                .update("id", ref.id).await()
            notifyAdminsOfNewTicket(ref.id, sujet)
            Result.success(ref.id)
        } catch (e: Exception) {
            Log.e(TAG, "createSupportTicket error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun getUserSupportTickets(uid: String): List<com.ladydriver.app.models.SupportTicket> {
        return try {
            val snapshot = firestore.collection(Constants.SUPPORT_TICKETS_COLLECTION)
                .whereEqualTo("userId", uid)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(com.ladydriver.app.models.SupportTicket::class.java) }
                .sortedByDescending { it.createdAt }
        } catch (e: Exception) {
            Log.e(TAG, "getUserSupportTickets error: ${e.message}")
            emptyList()
        }
    }

    suspend fun getAllSupportTickets(): List<com.ladydriver.app.models.SupportTicket> {
        return try {
            val snapshot = firestore.collection(Constants.SUPPORT_TICKETS_COLLECTION)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(com.ladydriver.app.models.SupportTicket::class.java) }
                .sortedByDescending { it.createdAt }
        } catch (e: Exception) {
            Log.e(TAG, "getAllSupportTickets error: ${e.message}")
            emptyList()
        }
    }

    suspend fun replySupportTicket(ticketId: String, message: String, authorRole: String): Result<Unit> {
        return try {
            val currentUser = auth.currentUser ?: throw Exception("Non connecté")
            val newMessage = mapOf(
                "authorId" to currentUser.uid,
                "authorRole" to authorRole,
                "message" to message,
                "date" to Timestamp.now()
            )
            firestore.collection(Constants.SUPPORT_TICKETS_COLLECTION).document(ticketId)
                .update(
                    mapOf(
                        "messages" to FieldValue.arrayUnion(newMessage),
                        "statut" to Constants.SUPPORT_STATUS_IN_PROGRESS,
                        "updatedAt" to Timestamp.now()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "replySupportTicket error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun resolveSupportTicket(ticketId: String): Result<Unit> {
        return try {
            firestore.collection(Constants.SUPPORT_TICKETS_COLLECTION).document(ticketId)
                .update("statut", Constants.SUPPORT_STATUS_RESOLVED, "updatedAt", Timestamp.now()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "resolveSupportTicket error: ${e.message}")
            Result.failure(e)
        }
    }

    private suspend fun notifyAdminsOfNewTicket(ticketId: String, sujet: String) {
        try {
            val admins = firestore.collection(Constants.USERS_COLLECTION)
                .whereEqualTo("role", "admin").get().await()
            admins.documents.forEach { doc ->
                val token = doc.getString("fcmToken")
                val notificationsActivees = doc.getBoolean("notificationsActivees") ?: true
                if (!token.isNullOrBlank() && notificationsActivees) {
                    sendPushNotification(token, "Nouvelle demande de support", "Réclamation : $sujet", "support", "", doc.id)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "notifyAdminsOfNewTicket error: ${e.message}")
        }
    }

    // ========== RECHERCHE (ADMIN) ==========

    suspend fun searchUsers(query: String): List<User> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return getAllUsers().filter { u ->
            u.prenom.lowercase().contains(q) ||
                u.nom.lowercase().contains(q) ||
                "${u.prenom} ${u.nom}".lowercase().contains(q) ||
                u.email.lowercase().contains(q) ||
                u.telephone.contains(q)
        }
    }

    suspend fun searchDrivers(query: String): List<Driver> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return getAllDrivers().filter { d ->
            d.nomComplet.lowercase().contains(q) ||
                d.numeroLicence.lowercase().contains(q) ||
                d.userId.contains(q)
        }
    }

    suspend fun searchRides(query: String): List<Ride> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return getAllRides().filter { r ->
            r.numeroCourse.lowercase().contains(q) ||
                r.passagerId.lowercase().contains(q) ||
                (r.chauffeuseId?.lowercase()?.contains(q) ?: false) ||
                r.depart.adresse.lowercase().contains(q) ||
                r.arrivee.adresse.lowercase().contains(q)
        }
    }

    // ========== ADRESSES FAVORITES ==========

    suspend fun getFavoriteAddresses(uid: String): List<com.ladydriver.app.models.FavoriteAddress> {
        return try {
            val snapshot = firestore.collection(Constants.USERS_COLLECTION).document(uid)
                .collection("favorite_addresses").get().await()
            snapshot.documents.mapNotNull { it.toObject(com.ladydriver.app.models.FavoriteAddress::class.java) }
                .sortedByDescending { it.createdAt }
        } catch (e: Exception) {
            Log.e(TAG, "getFavoriteAddresses error: ${e.message}")
            emptyList()
        }
    }

    suspend fun addFavoriteAddress(uid: String, favorite: com.ladydriver.app.models.FavoriteAddress): Result<String> {
        return try {
            val ref = firestore.collection(Constants.USERS_COLLECTION).document(uid)
                .collection("favorite_addresses").add(favorite).await()
            firestore.collection(Constants.USERS_COLLECTION).document(uid)
                .collection("favorite_addresses").document(ref.id)
                .update("id", ref.id).await()
            Result.success(ref.id)
        } catch (e: Exception) {
            Log.e(TAG, "addFavoriteAddress error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun deleteFavoriteAddress(uid: String, favoriteId: String): Result<Unit> {
        return try {
            firestore.collection(Constants.USERS_COLLECTION).document(uid)
                .collection("favorite_addresses").document(favoriteId).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "deleteFavoriteAddress error: ${e.message}")
            Result.failure(e)
        }
    }
}
