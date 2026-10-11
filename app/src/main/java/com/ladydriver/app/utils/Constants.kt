package com.ladydriver.app.utils

object Constants {
    const val TAG = "SafeRide"

    const val MAPS_API_KEY = "AIzaSyCDu3UsiegDKI9KrBjfCp6O4AAprHLnYFg"

    const val USERS_COLLECTION = "users"
    const val DRIVERS_COLLECTION = "drivers"
    const val RIDES_COLLECTION = "rides"
    const val VEHICLES_COLLECTION = "vehicles"
    const val PAYMENTS_COLLECTION = "payments"
    const val REVIEWS_COLLECTION = "reviews"
    const val DOCUMENTS_COLLECTION = "documents"

    const val PREF_NAME = "SafeRidePrefs"
    const val PREF_USER_ROLE = "userRole"
    const val PREF_USER_ID = "userId"
    const val PREF_USER_EMAIL = "userEmail"
    const val PREF_IS_LOGGED_IN = "isLoggedIn"

    const val RIDE_STATUS_WAITING = "en_attente"
    const val RIDE_STATUS_SCHEDULED = "programmee"
    const val RIDE_STATUS_ACCEPTED = "acceptee"
    const val RIDE_STATUS_DRIVER_ARRIVING = "chauffeur_en_route"
    const val RIDE_STATUS_ARRIVED = "arrivee"
    const val RIDE_STATUS_STARTED = "en_cours"
    const val RIDE_STATUS_COMPLETED = "terminee"
    const val RIDE_STATUS_CANCELLED = "annulee"

    // Planification de trajet : fenêtre avant laquelle une mission
    // planifiée devient visible/disponible pour les chauffeurs.
    const val SCHEDULE_LOOKAHEAD_MS = 2L * 60 * 60 * 1000
    const val SCHEDULE_MIN_LEAD_MS = 5L * 60 * 1000

    const val DRIVER_STATUS_ONLINE = "en_ligne"
    const val DRIVER_STATUS_DRIVING = "en_course"
    const val DRIVER_STATUS_OFFLINE = "hors_ligne"

    const val PAYMENT_METHOD_CARD = "carte"
    const val PAYMENT_METHOD_CASH = "especes"
    const val PAYMENT_METHOD_WALLET = "portefeuille"

    const val PAYMENT_STATUS_PENDING = "en_attente"
    const val PAYMENT_STATUS_SUCCESS = "reussi"
    const val PAYMENT_STATUS_FAILED = "echec"

    // Stripe (mode test). Vides par defaut -> paiement "carte" simule (mode demo).
    // STRIPE_PUBLISHABLE_KEY : cle publishable Stripe (pk_test_...)
    // STRIPE_BACKEND_URL : URL Cloud Function qui cree le PaymentIntent (https://.../createPaymentIntent)
    const val STRIPE_PUBLISHABLE_KEY = ""
    const val STRIPE_BACKEND_URL = ""

    // Types de documents
    const val DOC_TYPE_PIECE_IDENTITE = "piece_identite"
    const val DOC_TYPE_PERMIS = "permis"
    const val DOC_TYPE_PHOTO_IDENTITE = "photo_identite"
    const val DOC_TYPE_CARTE_GRISE = "carte_grise"
    const val DOC_TYPE_CARTE_PRO_VTC = "carte_pro_vtc"
    const val DOC_TYPE_KBIS_SIRET = "kbis_siret"
    const val DOC_TYPE_ASSURANCE = "assurance"
    const val DOC_TYPE_RIB = "rib"

    val ALL_DOCUMENT_TYPES = listOf(
        DOC_TYPE_PIECE_IDENTITE,
        DOC_TYPE_PERMIS,
        DOC_TYPE_PHOTO_IDENTITE,
        DOC_TYPE_CARTE_GRISE,
        DOC_TYPE_CARTE_PRO_VTC,
        DOC_TYPE_KBIS_SIRET,
        DOC_TYPE_ASSURANCE,
        DOC_TYPE_RIB
    )

    val DOCUMENT_TYPE_NAMES = mapOf(
        DOC_TYPE_PIECE_IDENTITE to "Piece d'identite",
        DOC_TYPE_PERMIS to "Permis de conduire",
        DOC_TYPE_PHOTO_IDENTITE to "Photo d'identite",
        DOC_TYPE_CARTE_GRISE to "Carte grise",
        DOC_TYPE_CARTE_PRO_VTC to "Carte professionnelle VTC",
        DOC_TYPE_KBIS_SIRET to "Extrait Kbis / Avis de situation SIRET",
        DOC_TYPE_ASSURANCE to "Attestation d'assurance",
        DOC_TYPE_RIB to "RIB bancaire"
    )

    // Statuts de document
    const val DOC_STATUS_PENDING = "en_attente"
    const val DOC_STATUS_VALIDATED = "valide"
    const val DOC_STATUS_REJECTED = "refuse"
    const val DOC_STATUS_ADDITIONAL_REQUESTED = "document_complementaire_demande"

    // Statuts de profil chauffeur
    const val DRIVER_PROFILE_PENDING = "en_attente"
    const val DRIVER_PROFILE_VALIDATED = "valide"
    const val DRIVER_PROFILE_REJECTED = "rejete"
    const val DRIVER_PROFILE_SUSPENDED = "suspendu"
    const val DRIVER_PROFILE_DOCS_REQUESTED = "documents_complementaires_demandes"

    // Statuts de paie
    const val PAYROLL_STATUS_GENERATED = "generee"
    const val PAYROLL_STATUS_SENT = "envoyee"
    const val PAYROLL_STATUS_PAID = "payee"

    // Collections
    const val PAYROLL_COLLECTION = "payrolls"

    // Support / réclamations
    const val SUPPORT_TICKETS_COLLECTION = "support_tickets"
    const val SUPPORT_STATUS_NEW = "nouveau"
    const val SUPPORT_STATUS_IN_PROGRESS = "en_cours"
    const val SUPPORT_STATUS_RESOLVED = "resolu"
    const val SUPPORT_CATEGORY_RIDE = "course"
    const val SUPPORT_CATEGORY_PAYMENT = "paiement"
    const val SUPPORT_CATEGORY_ACCOUNT = "compte"
    const val SUPPORT_CATEGORY_OTHER = "autre"

    val SUPPORT_CATEGORIES = listOf(
        SUPPORT_CATEGORY_RIDE,
        SUPPORT_CATEGORY_PAYMENT,
        SUPPORT_CATEGORY_ACCOUNT,
        SUPPORT_CATEGORY_OTHER
    )

    val SUPPORT_CATEGORY_NAMES = mapOf(
        SUPPORT_CATEGORY_RIDE to "Problème de course",
        SUPPORT_CATEGORY_PAYMENT to "Paiement / facturation",
        SUPPORT_CATEGORY_ACCOUNT to "Compte / profil",
        SUPPORT_CATEGORY_OTHER to "Autre"
    )

    // Prix en Euros
    const val BASE_PRICE_EUR = 2.0
    const val PRICE_PER_KM_EUR = 1.2
    const val PRICE_PER_MINUTE_EUR = 0.25
    const val PLATFORM_COMMISSION = 0.20
}
