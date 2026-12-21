package com.ahorroruta.model

import kotlinx.serialization.Serializable

@Serializable
data class Vehicle(
    val id: String = "veh_default",
    val name: String = "Mi Vehículo",
    val licensePlate: String = "",
    val fuel: FuelType = FuelType.GASOLINE_95,
    val maxRangeKm: Double = 600.0,
    val reserveKm: Double = 50.0,
    val preferredBrands: List<String> = emptyList(),
    val excludedBrands: List<String> = emptyList(),
    val loyaltyDiscounts: List<LoyaltyDiscount> = emptyList()
) {
    fun getApplicableDiscount(brandSlug: String, fuelType: FuelType): Double {
        val slug = brandSlug.lowercase().trim()
        val match = loyaltyDiscounts.find { rule ->
            rule.brandSlug.lowercase().trim() == slug && (rule.fuels.isEmpty() || rule.fuels.contains(fuelType))
        }
        return match?.discountEurL ?: 0.0
    }
}
