package com.ahorroruta.autonomy

import kotlinx.serialization.Serializable

@Serializable
data class TripAlertState(
    val routeDistanceKm: Double,
    val initialRangeKm: Double,
    val distanceDrivenKm: Double = 0.0,
    val alertThresholdKm: Double = 150.0,
    val rangeAlertSuppressed: Boolean = false
) {
    val effectiveRemainingKm: Double
        get() = (initialRangeKm - distanceDrivenKm).coerceAtLeast(0.0)

    val isAlertRequired: Boolean
        get() = initialRangeKm < routeDistanceKm &&
                !rangeAlertSuppressed &&
                distanceDrivenKm >= alertThresholdKm
}
