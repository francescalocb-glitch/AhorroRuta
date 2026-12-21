package com.ahorroruta.autonomy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TripAlertStateMachineTest {

    @Test
    fun testAlertEmittedWhenThresholdReached() {
        val sm = TripAlertStateMachine()
        // Route 400km, range 300km -> initialRange < routeDistance
        val initial = sm.startTrip(routeDistanceKm = 400.0, initialRangeKm = 300.0, alertThresholdKm = 150.0)

        assertFalse(initial.isAlertRequired)

        // Driven 100km -> no alert yet
        val p1 = sm.updateProgress(100.0)!!
        assertFalse(p1.isAlertRequired)
        assertEquals(200.0, p1.effectiveRemainingKm)

        // Driven 150km -> alert required!
        val p2 = sm.updateProgress(150.0)!!
        assertTrue(p2.isAlertRequired)
    }

    @Test
    fun testAlertSuppressedWhenUserDismisses() {
        val sm = TripAlertStateMachine()
        sm.startTrip(routeDistanceKm = 400.0, initialRangeKm = 300.0, alertThresholdKm = 150.0)
        sm.updateProgress(160.0)

        // Suppress alert
        val suppressed = sm.suppressAlert()!!
        assertTrue(suppressed.rangeAlertSuppressed)
        assertFalse(suppressed.isAlertRequired)

        // Further progress -> alert stays suppressed
        val p3 = sm.updateProgress(200.0)!!
        assertFalse(p3.isAlertRequired)

        // New trip -> suppression reset
        val newTrip = sm.startTrip(routeDistanceKm = 400.0, initialRangeKm = 300.0)
        assertFalse(newTrip.rangeAlertSuppressed)
    }
}
