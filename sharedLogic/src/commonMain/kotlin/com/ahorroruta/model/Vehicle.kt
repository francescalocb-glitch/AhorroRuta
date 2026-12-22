package com.ahorroruta.model

import kotlinx.serialization.Serializable

/** Id del vehículo que la app crea sola en el primer arranque, hasta que el usuario lo configura en Garaje. */
const val DEFAULT_VEHICLE_ID = "veh_default"

@Serializable
data class Vehicle(
    val id: String = DEFAULT_VEHICLE_ID,
    val name: String = "Mi Vehículo",
    val licensePlate: String = "",
    val fuel: FuelType = FuelType.GASOLINE_95,
    val maxRangeKm: Double = 600.0,
    val reserveKm: Double = 50.0,
    val preferredBrands: List<String> = emptyList(),
    val excludedBrands: List<String> = emptyList(),
    val loyaltyDiscounts: List<LoyaltyDiscount> = emptyList()
) {
    /** true mientras sea el vehículo por defecto, es decir, aún sin configurar por el usuario. */
    val isDefault: Boolean
        get() = id == DEFAULT_VEHICLE_ID

    fun getApplicableDiscount(brandSlug: String, fuelType: FuelType): Double {
        val slug = brandSlug.lowercase().trim()
        val match = loyaltyDiscounts.find { rule ->
            rule.brandSlug.lowercase().trim() == slug && (rule.fuels.isEmpty() || rule.fuels.contains(fuelType))
        }
        return match?.discountEurL ?: 0.0
    }
}
