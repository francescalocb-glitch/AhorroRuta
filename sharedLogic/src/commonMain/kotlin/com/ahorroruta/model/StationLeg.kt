package com.ahorroruta.model

import kotlinx.serialization.Serializable

@Serializable
enum class StationLeg(val displayName: String, val maxRadiusKm: Double) {
    ORIGIN("Salida", 3.0),
    EN_ROUTE("En ruta", 1.0),
    DESTINATION("Llegada", 1.0)
}
