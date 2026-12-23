package com.ahorroruta.api

import com.ahorroruta.model.FuelType
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GasolineRepositoryCacheTest {

    private fun source(handler: (brand: String?) -> NearbyStationsResponseDto) = object : NearbyStationsSource {
        override suspend fun fetchNearbyStations(
            latitude: Double,
            longitude: Double,
            fuelSlug: String,
            radiusKm: Double,
            brandSlug: String?
        ): NearbyStationsResponseDto = handler(brandSlug)
    }

    private fun response(id: Long, price: Double) = NearbyStationsResponseDto(
        data = NearbyDataDto(stations = listOf(NearbyStationApiDto(id = id, name = "S$id", lat = 40.0, lng = -3.0, price = price)))
    )

    @Test
    fun sinRedYSinCacheLanzaElError() = runTest {
        val repository = GasolineRepository(source { throw IllegalStateException("sin red") })
        assertFailsWith<IllegalStateException> { repository.getNearbyStations(40.0, -3.0, FuelType.DIESEL) }
    }

    @Test
    fun sinRedConCacheDevuelveLosDatosMarcadosComoAntiguos() = runTest {
        var fail = false
        val repository = GasolineRepository(source { if (fail) throw IllegalStateException("sin red") else response(1, 1.5) })
        repository.getNearbyStations(40.0, -3.0, FuelType.GASOLINE_95, forceRefresh = true)

        fail = true
        val result = repository.getNearbyStations(40.0, -3.0, FuelType.GASOLINE_95, forceRefresh = true)
        assertTrue(result.isStale)
        assertEquals(1, result.stations.size)
    }

    @Test
    fun anadeLasGasolinerasDeMarcasConOferta() = runTest {
        val repository = GasolineRepository(source { brand -> response(if (brand == null) 1L else 2L, 1.5) })
        val result = repository.getNearbyStations(40.0, -3.0, offerBrands = listOf("shell"))
        assertEquals(2, result.stations.size)
    }
}
