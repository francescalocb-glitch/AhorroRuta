package com.ahorroruta.scoring

import com.ahorroruta.model.FuelType
import com.ahorroruta.model.GasStation
import com.ahorroruta.model.StationLeg
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RoutePolylineEvaluatorTest {

    @Test
    fun testHaversineDistance() {
        val dist = RoutePolylineEvaluator.haversineDistanceKm(40.485, -3.362, 40.416, -3.703)
        assertTrue(dist in 28.0..35.0)
    }

    @Test
    fun testSamplePointsAlongRoute() {
        val route = listOf(
            Pair(40.485, -3.362), // Alcalá
            Pair(40.632, -3.167), // Guadalajara (~23km)
            Pair(42.343, -3.696)  // Burgos (~200km)
        )
        val samples = RoutePolylineEvaluator.samplePointsAlongRoute(route, sampleIntervalKm = 10.0)
        assertTrue(samples.size >= 3)
        assertEquals(route.first().first, samples.first().first)
        assertEquals(route.last().first, samples.last().first)
    }

    @Test
    fun testEvaluateCandidatesAlongRoute() {
        val route = listOf(
            Pair(40.485, -3.362), // Alcalá (km 0)
            Pair(41.652, -4.724), // Valladolid (km 150)
            Pair(42.343, -3.696)  // Burgos (km 230)
        )

        val s1 = GasStation("1", "Repsol Alcala", "Repsol", "repsol", "Alcala", 40.485, -3.362, mapOf(FuelType.GASOLINE_95 to 1.60))
        val s2 = GasStation("2", "Shell Burgos", "Shell", "shell", "Burgos", 42.343, -3.696, mapOf(FuelType.GASOLINE_95 to 1.55))
        val sFar = GasStation("3", "Far Off", "Far", "far", "Far", 36.000, -5.000, mapOf(FuelType.GASOLINE_95 to 1.40)) // > 500km off

        val candidates = RoutePolylineEvaluator.evaluateCandidatesAlongRoute(route, listOf(s1, s2, sFar))

        assertEquals(2, candidates.size)
        assertEquals("1", candidates[0].station.id)
        assertEquals(StationLeg.ORIGIN, candidates[0].leg)
        assertEquals("2", candidates[1].station.id)
        assertEquals(StationLeg.DESTINATION, candidates[1].leg)
        assertTrue(candidates[0].distanceAlongRouteKm < candidates[1].distanceAlongRouteKm)
    }
}
