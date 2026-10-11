package com.ladydriver.app.utils

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.util.Log
import com.google.android.gms.maps.model.LatLng
import com.ladydriver.app.models.Location as RideLocation
import com.ladydriver.app.services.GeocodingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

object ReverseGeocodingUtils {

    private const val TAG = "ReverseGeocoding"

    /**
     * Résolution d'adresse robuste en 2 étapes :
     * 1. Geocoder Android (rapide, local)
     * 2. API Google Geocoding (fiable, mondial) si le Geocoder échoue ou renvoie des coordonnées brutes.
     * Ne retourne JAMAIS de "lat, lng" bruts tant qu'une adresse peut être trouvée.
     */
    suspend fun resolveSmartAddress(context: Context, lat: Double, lng: Double): String {
        val androidAddress = withContext(Dispatchers.IO) {
            getAddressFromLocation(context, LatLng(lat, lng))
        }
        if (androidAddress.isNotBlank() && !isRawCoordinates(androidAddress)) {
            return androidAddress
        }
        return try {
            val res = GeocodingService.api.reverseGeocode("$lat,$lng")
            val address = res.results?.firstOrNull()?.formatted_address
            if (!address.isNullOrBlank()) address else formatCoordinates(lat, lng)
        } catch (e: Exception) {
            Log.w(TAG, "Google geocoding fallback error: ${e.message}")
            formatCoordinates(lat, lng)
        }
    }

    fun getAddressFromLocation(context: Context, latLng: LatLng): String {
        return try {
            val geocoder = Geocoder(context, Locale.getDefault())
            @Suppress("DEPRECATION")
            val addresses: List<Address>? = geocoder.getFromLocation(latLng.latitude, latLng.longitude, 1)
            if (!addresses.isNullOrEmpty()) {
                val addr = addresses[0]
                val parts = mutableListOf<String>()
                val streetNumber = addr.subThoroughfare
                val street = addr.thoroughfare
                if (!street.isNullOrBlank()) {
                    parts.add(if (!streetNumber.isNullOrBlank()) "$streetNumber $street" else street)
                } else {
                    addr.featureName?.let { parts.add(it) }
                }
                addr.locality?.let { parts.add(it) }
                addr.adminArea?.let { parts.add(it) }
                if (parts.isEmpty()) {
                    addr.getAddressLine(0) ?: formatCoordinates(latLng.latitude, latLng.longitude)
                } else {
                    parts.joinToString(", ")
                }
            } else {
                formatCoordinates(latLng.latitude, latLng.longitude)
            }
        } catch (e: Exception) {
            formatCoordinates(latLng.latitude, latLng.longitude)
        }
    }

    fun resolveAddress(context: Context, location: RideLocation): RideLocation {
        if (location.adresse.isNotBlank() && !isRawCoordinates(location.adresse)) {
            return location
        }
        val resolved = getAddressFromLocation(context, LatLng(location.lat, location.lng))
        return RideLocation(location.lat, location.lng, resolved)
    }

    /**
     * Pour l'affichage d'une course (y compris anciennes courses sans adresse)
     * : renvoie l'adresse si elle est correcte, sinon tente une resolution
     * Google Geocoding pour ne jamais afficher de "lat, lng".
     */
    suspend fun resolveDisplayAddress(context: Context, adresse: String, lat: Double, lng: Double): String {
        if (adresse.isNotBlank() && !isRawCoordinates(adresse)) return adresse
        return resolveSmartAddress(context, lat, lng)
    }

    fun formatDisplayAddress(adresse: String, lat: Double, lng: Double): String {
        if (adresse.isBlank() || isRawCoordinates(adresse)) {
            return formatCoordinates(lat, lng)
        }
        return adresse
    }

    fun needsResolution(adresse: String): Boolean = adresse.isBlank() || isRawCoordinates(adresse)

    fun formatCoordinates(lat: Double, lng: Double): String {
        return String.format(Locale.getDefault(), "%.4f, %.4f", lat, lng)
    }

    private fun isRawCoordinates(text: String): Boolean {
        val trimmed = text.trim()
        val regex = Regex("^-?\\d+\\.\\d+\\s*,\\s*-?\\d+\\.\\d+$")
        return regex.matches(trimmed)
    }
}