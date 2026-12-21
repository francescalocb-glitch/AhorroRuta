package com.ahorroruta.model

import kotlinx.serialization.Serializable

@Serializable
data class LoyaltyDiscount(
    val brandSlug: String,
    val fuels: List<FuelType>,
    val discountEurL: Double,
    val maxLitersPerFill: Double? = null
)
