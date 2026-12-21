package com.ahorroruta.model

import kotlinx.serialization.Serializable

@Serializable
enum class AutonomyStatus(val displayName: String) {
    REACHABLE("Al alcance"),
    RESERVE_LIMIT("Límite reserva"),
    OUT_OF_RANGE("Fuera de autonomía")
}
