package com.ladydriver.app.utils

import com.google.android.gms.maps.model.LatLng

object PolylineDecoder {

    fun decodePolyline(encoded: String): List<LatLng> {
        val poly = mutableListOf<LatLng>()
        var index = 0
        var lat = 0
        var lng = 0

        while (index < encoded.length) {
            var sum = 0
            var shift = 0
            var byte: Int
            do {
                byte = encoded[index++].code - 63
                sum = sum or (byte and 0x1f shl shift)
                shift += 5
            } while (byte >= 0x20)
            val dlat = if (sum and 1 != 0) (sum shr 1).inv() else sum shr 1
            lat += dlat

            sum = 0
            shift = 0
            do {
                byte = encoded[index++].code - 63
                sum = sum or (byte and 0x1f shl shift)
                shift += 5
            } while (byte >= 0x20)
            val dlng = if (sum and 1 != 0) (sum shr 1).inv() else sum shr 1
            lng += dlng

            poly.add(LatLng(lat / 1e5, lng / 1e5))
        }
        return poly
    }
}
