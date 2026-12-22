package com.ahorroruta.model

import kotlinx.serialization.Serializable

@Serializable
data class StationScore(
    val station: GasStation,
    val pumpPrice: Double,
    val applicableDiscount: Double,
    val effectivePrice: Double,
    val leg: StationLeg,
    val detourKm: Double,
    val priceScore: Double,
    val brandScore: Double,
    val detourScore: Double,
    val totalScore: Double,
    val autonomyStatus: AutonomyStatus,
    val distanceAlongRouteKm: Double = 0.0
)
