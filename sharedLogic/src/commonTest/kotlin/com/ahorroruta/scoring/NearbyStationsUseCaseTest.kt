package com.ahorroruta.scoring

import com.ahorroruta.model.FuelType
import com.ahorroruta.model.GasStation
import com.ahorroruta.model.StationLeg
import com.ahorroruta.model.Vehicle
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Caso de uso: el usuario abre el Mapa sin ruta. Se muestran las gasolineras cercanas a su ubicación,
 * del combustible de su vehículo y dentro del radio `gasolineras_cercanas` que él ha configurado.
 */
class NearbyStationsUseCaseTest {
    private val originLat = 40.0
    private val originLng = -3.0

    // 1 grado de latitud ~ 111,19 km
    private fun stationAtKm(id: String, km: Double, fuel: FuelType = FuelType.GASOLINE_95) =
        GasStation(id, "S$id", "Repsol", "repsol", "Addr", originLat + km / 111.19, originLng, mapOf(fuel to 1.50))

    private fun idsShown(radiusKm: Double, vararg kms: Double): List<String> {
        val stations = kms.mapIndexed { i, km -> stationAtKm("s$i", km) }
        val candidates = RoutePolylineEvaluator.evaluateNearbyCandidates(originLat, originLng, stations, radiusKm)
        val scores = ScoreEngine().calculateScores(candidates, Vehicle(fuel = FuelType.GASOLINE_95))
        return scores.map { it.station.id }.sorted()
    }

    @Test
    fun testDefaultRadiusOf5kmShowsEverythingWithin5km() {
        // Dentro de 5 km: 1,0 / 2,9 / 3,1 / 4,9. Fuera: 5,1. Antes se perdían las de más de 3 km.
        assertEquals(listOf("s0", "s1", "s2", "s3"), idsShown(5.0, 1.0, 2.9, 3.1, 4.9, 5.1))
    }

    @Test
    fun testLargeRadiusIsRespected() {
        assertEquals(listOf("s0", "s1", "s2"), idsShown(20.0, 4.0, 10.0, 19.0, 21.0))
    }

    @Test
    fun testSmallRadiusExcludesFartherStations() {
        assertEquals(listOf("s0"), idsShown(1.0, 0.5, 1.5, 2.5))
    }

    @Test
    fun testStationsOfAnotherFuelAreNotShown() {
        val diesel = stationAtKm("x", 1.0, FuelType.DIESEL)
        val candidates = RoutePolylineEvaluator.evaluateNearbyCandidates(originLat, originLng, listOf(diesel), 5.0)

        assertEquals(0, ScoreEngine().calculateScores(candidates, Vehicle(fuel = FuelType.GASOLINE_95)).size)
        assertEquals(1, ScoreEngine().calculateScores(candidates, Vehicle(fuel = FuelType.DIESEL)).size)
    }

    @Test
    fun testDetourScoreIsRelativeToTheUserRadius() {
        val candidates = RoutePolylineEvaluator.evaluateNearbyCandidates(
            originLat, originLng, listOf(stationAtKm("a", 5.0)), radiusKm = 10.0
        )
        val score = ScoreEngine().calculateScores(candidates, Vehicle()).single()

        // A 5 km de un radio de 10 km: puntuación de cercanía ~0,5 (no 0, como saldría con el límite de 3 km)
        assertTrue(abs(score.detourScore - 0.5) < 0.02, "detourScore=${score.detourScore}")
    }

    @Test
    fun testDistanceToUserIsReportedInKm() {
        val candidates = RoutePolylineEvaluator.evaluateNearbyCandidates(
            originLat, originLng, listOf(stationAtKm("a", 2.0)), radiusKm = 5.0
        )
        assertTrue(abs(candidates.single().detourKm - 2.0) <= 0.1, "detourKm=${candidates.single().detourKm}")
    }

    @Test
    fun testCandidateRadiusDefaultsToItsLegRadius() {
        val s = stationAtKm("a", 0.5)
        assertEquals(StationLeg.EN_ROUTE.maxRadiusKm, ScoreEngine.Candidate(s, StationLeg.EN_ROUTE, 0.5).maxRadiusKm)
        assertEquals(StationLeg.ORIGIN.maxRadiusKm, ScoreEngine.Candidate(s, StationLeg.ORIGIN, 0.5).maxRadiusKm)
    }
}
