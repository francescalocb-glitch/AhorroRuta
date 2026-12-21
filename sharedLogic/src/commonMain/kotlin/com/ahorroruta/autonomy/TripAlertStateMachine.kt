package com.ahorroruta.autonomy

class TripAlertStateMachine {

    var state: TripAlertState? = null
        private set

    fun startTrip(routeDistanceKm: Double, initialRangeKm: Double, alertThresholdKm: Double = 150.0): TripAlertState {
        val newState = TripAlertState(
            routeDistanceKm = routeDistanceKm,
            initialRangeKm = initialRangeKm,
            distanceDrivenKm = 0.0,
            alertThresholdKm = alertThresholdKm,
            rangeAlertSuppressed = false
        )
        state = newState
        return newState
    }

    fun updateProgress(drivenKm: Double): TripAlertState? {
        val current = state ?: return null
        val newState = current.copy(distanceDrivenKm = drivenKm)
        state = newState
        return newState
    }

    fun updateAutonomy(newRangeKm: Double): TripAlertState? {
        val current = state ?: return null
        val newState = current.copy(
            initialRangeKm = newRangeKm + current.distanceDrivenKm,
            rangeAlertSuppressed = false
        )
        state = newState
        return newState
    }

    fun suppressAlert(): TripAlertState? {
        val current = state ?: return null
        val newState = current.copy(rangeAlertSuppressed = true)
        state = newState
        return newState
    }

    fun resetTrip() {
        state = null
    }
}
