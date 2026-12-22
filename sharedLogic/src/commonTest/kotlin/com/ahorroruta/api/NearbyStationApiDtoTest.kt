package com.ahorroruta.api

import com.ahorroruta.model.FuelType
import com.ahorroruta.model.StationLeg
import com.ahorroruta.model.Vehicle
import com.ahorroruta.scoring.ScoreEngine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NearbyStationApiDtoTest {

    private fun dto(price: Double?, brand: BrandDto? = BrandDto(slug = "repsol", name = "Repsol")) =
        NearbyStationApiDto(id = 7L, name = "Repsol Alcalá", brand = brand, lat = 40.48, lng = -3.36, price = price)

    @Test
    fun testOnlyRequestedFuelHasAPrice() {
        val station = dto(1.55).toDomain(FuelType.DIESEL)

        assertEquals(mapOf(FuelType.DIESEL to 1.55), station.prices)
        assertTrue(FuelType.GASOLINE_95 !in station.prices, "no debe inventarse el precio de la gasolina 95")
    }

    @Test
    fun testMissingPriceLeavesNoPrices() {
        assertTrue(dto(null).toDomain(FuelType.GASOLINE_95).prices.isEmpty())
    }

    @Test
    fun testZeroOrNegativePriceLeavesNoPrices() {
        assertTrue(dto(0.0).toDomain(FuelType.GASOLINE_95).prices.isEmpty())
        assertTrue(dto(-1.0).toDomain(FuelType.GASOLINE_95).prices.isEmpty())
    }

    @Test
    fun testBrandMappingIsUnchanged() {
        val withBrand = dto(1.5).toDomain()
        assertEquals("Repsol", withBrand.brand)
        assertEquals("repsol", withBrand.brandSlug)

        val withoutBrand = dto(1.5, brand = null).toDomain()
        assertEquals("Repsol Alcalá", withoutBrand.brand)
        assertEquals("repsol_alcalá", withoutBrand.brandSlug)
        assertEquals("7", withoutBrand.id)
    }

    @Test
    fun testStationsFetchedForOtherFuelAreNotScoredWithInventedPrices() {
        // Estaciones descargadas para gasolina 95 y un vehículo que ahora usa diésel
        // (p. ej. caché anterior al cambio de combustible): antes salían con un precio inventado.
        val station = dto(1.55).toDomain(FuelType.GASOLINE_95)
        val candidates = listOf(ScoreEngine.Candidate(station, StationLeg.EN_ROUTE, detourKm = 0.2))

        val scores = ScoreEngine().calculateScores(candidates, Vehicle(fuel = FuelType.DIESEL))

        assertTrue(scores.isEmpty(), "sin precio de diésel real la gasolinera no debe puntuar")
    }

    @Test
    fun testStationFetchedForActiveFuelIsScored() {
        val station = dto(1.55).toDomain(FuelType.DIESEL)
        val candidates = listOf(ScoreEngine.Candidate(station, StationLeg.EN_ROUTE, detourKm = 0.2))

        val scores = ScoreEngine().calculateScores(candidates, Vehicle(fuel = FuelType.DIESEL))

        assertEquals(1, scores.size)
        assertEquals(1.55, scores[0].pumpPrice)
    }
}
