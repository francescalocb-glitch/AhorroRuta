package com.ahorroruta.api

import com.ahorroruta.model.FuelType
import com.ahorroruta.model.GasStation
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GasolineRepositoryCacheTest {

    @Test
    fun noDevuelveCacheDeOtroCombustible() = runTest {
        val sinRed = object : NearbyStationsSource {
            override suspend fun fetchNearbyStations(
                latitude: Double,
                longitude: Double,
                fuelSlug: String,
                radiusKm: Double,
                brandSlug: String?
            ): NearbyStationsResponseDto = throw IllegalStateException("sin red")
        }
        val cache = CachedStationsResult(
            meta = ApiMetaDto(),
            stations = listOf(GasStation("1", "A", "A", "a", "Addr", 40.0, -3.0, mapOf(FuelType.GASOLINE_95 to 1.5))),
            isStale = false,
            fetchedAtEpochSeconds = 0,
            fuelSlug = FuelType.GASOLINE_95.slug
        )
        val repository = GasolineRepository(sinRed, cache)

        assertFailsWith<IllegalStateException> {
            repository.getNearbyStations(40.0, -3.0, FuelType.DIESEL)
        }
    }

    @Test
    fun anadeLasGasolinerasDeMarcasConOferta() = runTest {
        val source = object : NearbyStationsSource {
            override suspend fun fetchNearbyStations(
                latitude: Double,
                longitude: Double,
                fuelSlug: String,
                radiusKm: Double,
                brandSlug: String?
            ) = NearbyStationsResponseDto(
                data = NearbyDataDto(
                    stations = listOf(
                        NearbyStationApiDto(
                            id = if (brandSlug == null) 1L else 2L,
                            name = "S", lat = 40.0, lng = -3.0, price = 1.5
                        )
                    )
                )
            )
        }

        val result = GasolineRepository(source)
            .getNearbyStations(40.0, -3.0, offerBrands = listOf("shell"))

        assertEquals(2, result.stations.size)
    }
}
