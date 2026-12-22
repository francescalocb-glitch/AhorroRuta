package com.ahorroruta.api

import com.ahorroruta.model.FuelType
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GasolineRepositoryRouteTest {

    private class FakeSource(
        private val handler: (Double, Double) -> NearbyStationsResponseDto
    ) : NearbyStationsSource {
        val calls = mutableListOf<Pair<Double, Double>>()

        override suspend fun fetchNearbyStations(
            latitude: Double,
            longitude: Double,
            fuelSlug: String,
            radiusKm: Double,
            brandSlug: String?
        ): NearbyStationsResponseDto {
            calls.add(latitude to longitude)
            return handler(latitude, longitude)
        }
    }

    private fun response(vararg ids: Long) = NearbyStationsResponseDto(
        data = NearbyDataDto(
            stations = ids.map { NearbyStationApiDto(id = it, name = "S$it", lat = 40.0, lng = -3.0, price = 1.5) }
        )
    )

    /** Ruta recta de ~111 km, de sur a norte. */
    private val straightRoute = listOf(Pair(40.0, -3.0), Pair(41.0, -3.0))

    @Test
    fun testMergesResultsFromAllQueryPointsWithoutDuplicates() = runTest {
        // Cada consulta devuelve la gasolinera 1 (compartida) y otra propia según su latitud.
        val source = FakeSource { lat, _ -> response(1L, (lat * 100).roundToLong()) }
        val repository = GasolineRepository(source)

        val result = repository.getStationsAlongRoute(straightRoute, FuelType.GASOLINE_95, queryIntervalKm = 30.0)

        // 111 km con separación máxima de 30 km => 5 puntos (origen, 3 intermedios y destino).
        assertEquals(5, source.calls.size)
        assertEquals(6, result.stations.size) // 1 compartida + 5 propias
        assertEquals(0, result.failedQueries)
        assertEquals(false, result.isStale)

        val lats = source.calls.map { it.first }.sorted()
        assertTrue(abs(lats.first() - 40.0) < 1e-9)
        assertTrue(abs(lats.last() - 41.0) < 1e-9)
    }

    @Test
    fun testNeverExceedsMaxQueries() = runTest {
        val source = FakeSource { _, _ -> response(1L) }
        val repository = GasolineRepository(source)
        val longRoute = listOf(Pair(36.0, -3.0), Pair(46.0, -3.0)) // ~1.100 km

        repository.getStationsAlongRoute(longRoute, queryIntervalKm = 30.0, maxQueries = 6)

        assertEquals(6, source.calls.size)
    }

    @Test
    fun testPartialFailureKeepsWhatWasObtainedAndReportsIt() = runTest {
        val source = FakeSource { lat, _ ->
            if (lat > 40.6) throw IllegalStateException("boom") else response(1L, (lat * 100).roundToLong())
        }
        val repository = GasolineRepository(source)

        val result = repository.getStationsAlongRoute(straightRoute, queryIntervalKm = 30.0)

        // Fallan las consultas en lat 40,75 y 41,00.
        assertEquals(2, result.failedQueries)
        assertEquals(4, result.stations.size) // 1 compartida + 3 propias
    }

    @Test
    fun testAllQueriesFailWithoutCacheThrows() = runTest {
        val repository = GasolineRepository(FakeSource { _, _ -> throw IllegalStateException("sin red") })

        assertFailsWith<IllegalStateException> {
            repository.getStationsAlongRoute(straightRoute)
        }
    }

    @Test
    fun testAllQueriesFailFallsBackToStaleCache() = runTest {
        var failing = false
        val repository = GasolineRepository(FakeSource { lat, _ ->
            if (failing) throw IllegalStateException("sin red") else response(1L, (lat * 100).roundToLong())
        })

        val fresh = repository.getStationsAlongRoute(straightRoute)
        failing = true
        val fallback = repository.getStationsAlongRoute(straightRoute)

        assertEquals(true, fallback.isStale)
        assertEquals(fresh.stations, fallback.stations)
    }
}
