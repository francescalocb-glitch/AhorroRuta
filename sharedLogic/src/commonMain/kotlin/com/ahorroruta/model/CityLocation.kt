package com.ahorroruta.model

import kotlinx.serialization.Serializable

@Serializable
data class CityLocation(
    val name: String,
    val province: String,
    val latitude: Double,
    val longitude: Double
) {
    val displayName: String
        get() = "$name ($province)"
}
