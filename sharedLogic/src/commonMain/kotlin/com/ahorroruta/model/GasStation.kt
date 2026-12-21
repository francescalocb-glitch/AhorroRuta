package com.ahorroruta.model

import kotlinx.serialization.Serializable

@Serializable
data class GasStation(
    val id: String,
    val name: String,
    val brand: String,
    val brandSlug: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val prices: Map<FuelType, Double>,
    val schedule: String? = null,
    val is24h: Boolean = false
)
