package com.ahorroruta.scoring

import com.ahorroruta.model.AutonomyStatus
import com.ahorroruta.model.FuelType
import com.ahorroruta.model.GasStation
import com.ahorroruta.model.LoyaltyDiscount
import com.ahorroruta.model.StationLeg
import com.ahorroruta.model.Vehicle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScoreEngineTest {

    private val scoreEngine = ScoreEngine(wPrice = 0.60, wBrand = 0.20, wDetour = 0.20)

    @Test
    fun testEffectivePriceAndDiscount() {
        val vehicle = Vehicle(
            fuel = FuelType.GASOLINE_95,
            loyaltyDiscounts = listOf(
                LoyaltyDiscount("repsol", listOf(FuelType.GASOLINE_95), discountEurL = 0.36)
            )
        )

        val stationRepsol = GasStation(
            id = "1",
            name = "Repsol Alcala",
            brand = "Repsol",
            brandSlug = "repsol",
            address = "Calle Mayor",
            latitude = 40.48,
            longitude = -3.36,
            prices = mapOf(FuelType.GASOLINE_95 to 1.60)
        )

        val candidates = listOf(
            ScoreEngine.Candidate(stationRepsol, StationLeg.ORIGIN, detourKm = 0.5)
        )

        val results = scoreEngine.calculateScores(candidates, vehicle)
        assertEquals(1, results.size)
        assertEquals(1.60, results[0].pumpPrice)
        assertEquals(0.36, results[0].applicableDiscount)
        assertEquals(1.24, results[0].effectivePrice, 0.001)
    }

    @Test
    fun testHardFilterLegRadiusAndExcludedBrand() {
        val vehicle = Vehicle(
            fuel = FuelType.DIESEL,
            excludedBrands = listOf("no_name_brand")
        )

        val stationTooFarOrigin = GasStation("1", "S1", "Brand A", "brand_a", "Addr", 0.0, 0.0, mapOf(FuelType.DIESEL to 1.50))
        val stationExcluded = GasStation("2", "S2", "No Name", "no_name_brand", "Addr", 0.0, 0.0, mapOf(FuelType.DIESEL to 1.30))
        val stationValid = GasStation("3", "S3", "Brand B", "brand_b", "Addr", 0.0, 0.0, mapOf(FuelType.DIESEL to 1.45))

        val candidates = listOf(
            ScoreEngine.Candidate(stationTooFarOrigin, StationLeg.ORIGIN, detourKm = 3.5),
            ScoreEngine.Candidate(stationExcluded, StationLeg.EN_ROUTE, detourKm = 0.2),
            ScoreEngine.Candidate(stationValid, StationLeg.EN_ROUTE, detourKm = 0.5)
        )

        val results = scoreEngine.calculateScores(candidates, vehicle)
        assertEquals(1, results.size)
        assertEquals("3", results[0].station.id)
    }

    @Test
    fun testAutonomyStatusCalculation() {
        val vehicle = Vehicle(fuel = FuelType.GASOLINE_95, maxRangeKm = 500.0, reserveKm = 50.0)

        val station1 = GasStation("1", "S1", "Repsol", "repsol", "Addr", 0.0, 0.0, mapOf(FuelType.GASOLINE_95 to 1.50))
        val station2 = GasStation("2", "S2", "Bp", "bp", "Addr", 0.0, 0.0, mapOf(FuelType.GASOLINE_95 to 1.50))
        val station3 = GasStation("3", "S3", "Galp", "galp", "Addr", 0.0, 0.0, mapOf(FuelType.GASOLINE_95 to 1.50))

        val candidates = listOf(
            ScoreEngine.Candidate(station1, StationLeg.EN_ROUTE, detourKm = 0.1, distanceAlongRouteKm = 100.0),
            ScoreEngine.Candidate(station2, StationLeg.EN_ROUTE, detourKm = 0.1, distanceAlongRouteKm = 470.0),
            ScoreEngine.Candidate(station3, StationLeg.DESTINATION, detourKm = 0.1, distanceAlongRouteKm = 520.0)
        )

        val results = scoreEngine.calculateScores(candidates, vehicle, initialRangeKm = 500.0, distanceDrivenKm = 0.0)

        val map = results.associate { it.station.id to it.autonomyStatus }
        assertEquals(AutonomyStatus.REACHABLE, map["1"])
        assertEquals(AutonomyStatus.RESERVE_LIMIT, map["2"])
        assertEquals(AutonomyStatus.OUT_OF_RANGE, map["3"])
    }

    @Test
    fun testAutonomyStatusDoesNotDoubleCountDistanceDriven() {
        val vehicle = Vehicle(fuel = FuelType.GASOLINE_95, maxRangeKm = 500.0, reserveKm = 50.0)

        fun station(id: String) =
            GasStation(id, "S$id", "Repsol", "repsol", "Addr", 0.0, 0.0, mapOf(FuelType.GASOLINE_95 to 1.50))

        // Ya se han recorrido 100 km: quedan 400 km de autonomía y la reserva son 50 km.
        // distanceAlongRouteKm se mide desde la posición actual.
        val candidates = listOf(
            ScoreEngine.Candidate(station("1"), StationLeg.EN_ROUTE, detourKm = 0.1, distanceAlongRouteKm = 300.0), // 300,1 <= 350
            ScoreEngine.Candidate(station("2"), StationLeg.EN_ROUTE, detourKm = 0.1, distanceAlongRouteKm = 360.0), // 360,1: entre 350 y 400
            ScoreEngine.Candidate(station("3"), StationLeg.EN_ROUTE, detourKm = 0.1, distanceAlongRouteKm = 401.0)  // 401,1 > 400
        )

        val results = scoreEngine.calculateScores(candidates, vehicle, initialRangeKm = 500.0, distanceDrivenKm = 100.0)

        val map = results.associate { it.station.id to it.autonomyStatus }
        assertEquals(AutonomyStatus.REACHABLE, map["1"])
        assertEquals(AutonomyStatus.RESERVE_LIMIT, map["2"])
        assertEquals(AutonomyStatus.OUT_OF_RANGE, map["3"])
    }

    @Test
    fun testAutonomyStatusWhenRangeAlreadyExhausted() {
        val vehicle = Vehicle(fuel = FuelType.GASOLINE_95, maxRangeKm = 500.0, reserveKm = 50.0)
        val s = GasStation("1", "S1", "Repsol", "repsol", "Addr", 0.0, 0.0, mapOf(FuelType.GASOLINE_95 to 1.50))
        val candidates = listOf(ScoreEngine.Candidate(s, StationLeg.EN_ROUTE, detourKm = 0.5, distanceAlongRouteKm = 5.0))

        val results = scoreEngine.calculateScores(candidates, vehicle, initialRangeKm = 500.0, distanceDrivenKm = 600.0)

        assertEquals(AutonomyStatus.OUT_OF_RANGE, results.single().autonomyStatus)
    }

    @Test
    fun testSelectTop2CheapestPerSegment() {
        val vehicle = Vehicle(
            fuel = FuelType.GASOLINE_95,
            loyaltyDiscounts = listOf(
                LoyaltyDiscount("repsol", listOf(FuelType.GASOLINE_95), discountEurL = 0.30)
            )
        )

        val s1 = GasStation("1", "Repsol", "Repsol", "repsol", "Addr", 0.0, 0.0, mapOf(FuelType.GASOLINE_95 to 1.60)) // Effective: 1.30
        val s2 = GasStation("2", "Plenoil", "Plenoil", "plenoil", "Addr", 0.0, 0.0, mapOf(FuelType.GASOLINE_95 to 1.35)) // Effective: 1.35
        val s3 = GasStation("3", "Shell", "Shell", "shell", "Addr", 0.0, 0.0, mapOf(FuelType.GASOLINE_95 to 1.50)) // Effective: 1.50

        val candidates = listOf(
            ScoreEngine.Candidate(s1, StationLeg.ORIGIN, detourKm = 0.5, distanceAlongRouteKm = 5.0),
            ScoreEngine.Candidate(s2, StationLeg.ORIGIN, detourKm = 0.5, distanceAlongRouteKm = 8.0),
            ScoreEngine.Candidate(s3, StationLeg.ORIGIN, detourKm = 0.5, distanceAlongRouteKm = 12.0)
        )

        val scores = scoreEngine.calculateScores(candidates, vehicle)
        val selectedTop2 = scoreEngine.selectTop2CheapestPerSegment(scores, candidates, segmentSizeKm = 20.0, topCountPerSegment = 2)

        assertEquals(2, selectedTop2.size)
        assertEquals("1", selectedTop2[0].station.id) // 1.30 €/L
        assertEquals("2", selectedTop2[1].station.id) // 1.35 €/L
    }

    @Test
    fun testOfertaSeIncluyeAunqueNoSeaDeLasMasBaratas() {
        val vehicle = Vehicle(
            fuel = FuelType.GASOLINE_95,
            loyaltyDiscounts = listOf(LoyaltyDiscount("shell", emptyList(), discountEurL = 0.02))
        )
        val candidates = listOf("a" to 1.30, "b" to 1.35, "shell" to 1.60).map { pair ->
            val brand = pair.first
            val price = pair.second
            ScoreEngine.Candidate(
                station = GasStation(brand, brand, brand, brand, "Addr", 0.0, 0.0, mapOf(FuelType.GASOLINE_95 to price)),
                leg = StationLeg.EN_ROUTE,
                detourKm = 0.5,
                distanceAlongRouteKm = 10.0
            )
        }
        val engine = ScoreEngine()
        val selected = engine.selectTop2CheapestPerSegment(engine.calculateScores(candidates, vehicle), candidates)

        assertEquals(3, selected.size)
    }
}
