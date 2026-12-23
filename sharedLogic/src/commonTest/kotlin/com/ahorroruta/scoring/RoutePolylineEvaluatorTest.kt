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
    fun testSamplePointsEveryIncludesEndpointsAndRespectsInterval() {
        val route = listOf(Pair(40.0, -3.0), Pair(41.0, -3.0)) // ~111,2 km

        val samples = RoutePolylineEvaluator.samplePointsEvery(route, intervalKm = 30.0, maxPoints = 12)

        assertEquals(5, samples.size)
        assertEquals(route.first(), samples.first())
        assertEquals(route.last().first, samples.last().first, 1e-9)
        for (i in 1 until samples.size) {
            val d = RoutePolylineEvaluator.haversineDistanceKm(
                samples[i - 1].first, samples[i - 1].second, samples[i].first, samples[i].second
            )
            assertTrue(d <= 30.0, "d=$d")
        }
    }

    @Test
    fun testSamplePointsEveryRespectsMaxPoints() {
        val route = listOf(Pair(36.0, -3.0), Pair(46.0, -3.0)) // ~1.100 km

        val samples = RoutePolylineEvaluator.samplePointsEvery(route, intervalKm = 30.0, maxPoints = 6)

        assertEquals(6, samples.size)
    }

    @Test
    fun testSamplePointsEveryStaysOnRouteAcrossSeveralSegments() {
        val route = listOf(Pair(40.0, -3.0), Pair(41.0, -3.0), Pair(41.0, -2.0))

        val samples = RoutePolylineEvaluator.samplePointsEvery(route, intervalKm = 25.0, maxPoints = 50)

        samples.forEach { p ->
            val onRoute = (0 until route.size - 1).minOf { i ->
                RoutePolylineEvaluator.distanceToSegmentKm(p.first, p.second, route[i], route[i + 1]).first
            }
            assertTrue(onRoute < 0.05, "punto fuera de ruta: $p a $onRoute km")
        }
        assertEquals(route.last().first, samples.last().first, 1e-9)
        assertEquals(route.last().second, samples.last().second, 1e-9)
    }

    @Test
    fun testSamplePointsEveryHandlesDegenerateRoutes() {
        assertEquals(emptyList(), RoutePolylineEvaluator.samplePointsEvery(emptyList(), 30.0, 12))
        val same = listOf(Pair(40.0, -3.0), Pair(40.0, -3.0))
        assertEquals(1, RoutePolylineEvaluator.samplePointsEvery(same, 30.0, 12).size)
    }

    private fun station(id: String, lat: Double, lng: Double) =
        GasStation(id, "S$id", "Repsol", "repsol", "Addr", lat, lng, mapOf(FuelType.GASOLINE_95 to 1.50))

    @Test
    fun testStationBesideLongSegmentIsFound() {
        // Un único tramo de ~111 km sin vértices intermedios.
        val route = listOf(Pair(40.0, -3.0), Pair(41.0, -3.0))
        // A mitad de tramo y ~0,3 km al este de la carretera.
        val beside = station("1", 40.5, -2.996)

        val candidates = RoutePolylineEvaluator.evaluateCandidatesAlongRoute(route, listOf(beside))

        assertEquals(1, candidates.size)
        assertEquals(StationLeg.EN_ROUTE, candidates[0].leg)
        assertTrue(candidates[0].detourKm <= 0.5, "detour=${candidates[0].detourKm}")
        assertTrue(candidates[0].distanceAlongRouteKm in 55.0..56.2, "along=${candidates[0].distanceAlongRouteKm}")
    }

    @Test
    fun testStationTooFarFromSegmentIsDiscarded() {
        val route = listOf(Pair(40.0, -3.0), Pair(41.0, -3.0))
        // ~2 km al este: fuera del radio de 1 km de EN_ROUTE.
        val tooFar = station("1", 40.5, -2.976)

        assertTrue(RoutePolylineEvaluator.evaluateCandidatesAlongRoute(route, listOf(tooFar)).isEmpty())
    }

    @Test
    fun testStationPastRouteEndIsClampedToDestination() {
        val route = listOf(Pair(40.0, -3.0), Pair(41.0, -3.0))
        // ~0,5 km más allá del destino.
        val beyond = station("1", 41.0045, -3.0)

        val candidates = RoutePolylineEvaluator.evaluateCandidatesAlongRoute(route, listOf(beyond))

        assertEquals(1, candidates.size)
        assertEquals(StationLeg.DESTINATION, candidates[0].leg)
        assertTrue(candidates[0].distanceAlongRouteKm in 110.5..111.5)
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

    @Test
    fun testThinRouteKeepsEndpointsAndRemovesDensePoints() {
        // 1001 puntos separados ~11 m (0.0001° de latitud) = ~11 km de ruta
        val dense = (0..1000).map { (40.0 + it * 0.0001) to -3.0 }
        val thin = RoutePolylineEvaluator.thinRoute(dense, minSpacingKm = 0.5)

        assertEquals(dense.first(), thin.first())
        assertEquals(dense.last(), thin.last())
        assertTrue(thin.size < 40, "debería quedar un punto cada ~0.5 km, quedan ${thin.size}")
        assertEquals(
            RoutePolylineEvaluator.routeLengthKm(dense),
            RoutePolylineEvaluator.routeLengthKm(thin),
            absoluteTolerance = 0.01
        )
    }

    @Test
    fun testThinRouteLeavesShortRoutesUntouched() {
        val two = listOf(40.0 to -3.0, 40.001 to -3.0)
        assertEquals(two, RoutePolylineEvaluator.thinRoute(two))
        assertEquals(emptyList(), RoutePolylineEvaluator.thinRoute(emptyList()))
    }
}
