package com.ladydriver.app.models

data class VehicleType(
    val id: String,
    val name: String,
    val iconRes: Int,
    val basePrice: Double,
    val pricePerKm: Double,
    val seats: Int,
    val etaMinutes: Int = 5
) {
    companion object {
        fun getDefaults(): List<VehicleType> = listOf(
            VehicleType("berline", "Berline", com.ladydriver.app.R.drawable.bmw, 3.0, 1.2, 4, 5)
        )
    }
}
