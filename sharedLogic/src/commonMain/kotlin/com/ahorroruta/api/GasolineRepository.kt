package com.ahorroruta.api

import com.ahorroruta.model.FuelType
import com.ahorroruta.model.GasStation
import com.ahorroruta.scoring.RoutePolylineEvaluator
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.datetime.Clock
import kotlinx.serialization.Serializable
import kotlin.coroutines.cancellation.CancellationException

@Serializable
data class CachedStationsResult(
    val meta: ApiMetaDto,
    val stations: List<GasStation>,
    val isStale: Boolean,
    val fetchedAtEpochSeconds: Long,
    /** Consultas de la ruta que fallaron: si es > 0 puede haber tramos sin gasolineras. */
    val failedQueries: Int = 0,
    val fuelSlug: String = FuelType.GASOLINE_95.slug
)

class GasolineRepository(
    private val apiClient: NearbyStationsSource = GasolineApiClient(),
    initialCache: CachedStationsResult? = null
) {
    companion object {
        /** Separación máxima entre consultas a lo largo de la ruta (km). Ajustar al radio real de la API. */
        const val DEFAULT_ROUTE_QUERY_INTERVAL_KM = 30.0
        const val DEFAULT_MAX_ROUTE_QUERIES = 12
        private const val MAX_CONCURRENT_QUERIES = 4
    }

    private val cacheMutex = Mutex()
    private var cachedResult: CachedStationsResult? = initialCache

    fun getCachedData(): CachedStationsResult? = cachedResult

    @Suppress("unused")
    fun setInitialCache(cache: CachedStationsResult) {
        if (cachedResult == null) {
            cachedResult = cache
        }
    }

    suspend fun getNearbyStations(
        latitude: Double,
        longitude: Double,
        fuel: FuelType = FuelType.GASOLINE_95,
        forceRefresh: Boolean = false
    ): CachedStationsResult {
        val now = Clock.System.now().epochSeconds
        val currentCache = cacheMutex.withLock { cachedResult }

        if (!forceRefresh && currentCache != null && currentCache.fuelSlug == fuel.slug) {
            val cacheAge = now - currentCache.fetchedAtEpochSeconds
            if (cacheAge < 3600 && !currentCache.isStale && currentCache.stations.isNotEmpty()) {
                return currentCache
            }
        }

        return try {
            val response = apiClient.fetchNearbyStations(latitude, longitude, fuel.slug)
            val domainStations = response.data.stations.map { it.toDomain(fuel) }
            val newResult = CachedStationsResult(
                meta = response.meta,
                stations = domainStations,
                isStale = false,
                fetchedAtEpochSeconds = now,
                fuelSlug = fuel.slug
            )
            cacheMutex.withLock { cachedResult = newResult }
            newResult
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            cacheMutex.withLock {
                if (currentCache != null && currentCache.stations.isNotEmpty()) {
                    val staleResult = currentCache.copy(isStale = true)
                    cachedResult = staleResult
                    staleResult
                } else {
                    throw e
                }
            }
        }
    }

    /**
     * Gasolineras a lo largo de toda la ruta: consulta la API en varios puntos repartidos sobre la
     * polilínea (no solo alrededor del origen) y une los resultados sin duplicados.
     *
     * - Hace como mucho [maxQueries] consultas, [MAX_CONCURRENT_QUERIES] a la vez.
     * - Si fallan algunas, devuelve lo conseguido y lo indica en [CachedStationsResult.failedQueries].
     * - Si fallan todas, devuelve la caché marcada como obsoleta o, sin caché, lanza el primer error.
     */
    suspend fun getStationsAlongRoute(
        routePoints: List<Pair<Double, Double>>,
        fuel: FuelType = FuelType.GASOLINE_95,
        queryIntervalKm: Double = DEFAULT_ROUTE_QUERY_INTERVAL_KM,
        maxQueries: Int = DEFAULT_MAX_ROUTE_QUERIES
    ): CachedStationsResult {
        require(routePoints.isNotEmpty()) { "La ruta no puede estar vacía" }

        val now = Clock.System.now().epochSeconds
        val currentCache = cacheMutex.withLock { cachedResult }
        val queryPoints = RoutePolylineEvaluator.samplePointsEvery(routePoints, queryIntervalKm, maxQueries)

        val semaphore = Semaphore(MAX_CONCURRENT_QUERIES)
        val outcomes: List<Result<NearbyStationsResponseDto>> = coroutineScope {
            queryPoints.map { point ->
                val lat = point.first
                val lng = point.second
                async {
                    semaphore.withPermit {
                        try {
                            Result.success(apiClient.fetchNearbyStations(lat, lng, fuel.slug))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Result.failure(e)
                        }
                    }
                }
            }.awaitAll()
        }

        val responses = outcomes.mapNotNull { it.getOrNull() }
        val failed = outcomes.size - responses.size

        if (responses.isEmpty()) {
            return cacheMutex.withLock {
                if (currentCache != null && currentCache.stations.isNotEmpty()) {
                    val staleResult = currentCache.copy(isStale = true)
                    cachedResult = staleResult
                    staleResult
                } else {
                    throw outcomes.first().exceptionOrNull() ?: IllegalStateException("Sin respuesta de la API")
                }
            }
        }

        val stations = responses
            .flatMap { response -> response.data.stations.map { it.toDomain(fuel) } }
            .distinctBy { it.id }

        val result = CachedStationsResult(
            meta = responses.first().meta,
            stations = stations,
            isStale = false,
            fetchedAtEpochSeconds = now,
            failedQueries = failed,
            fuelSlug = fuel.slug
        )
        cacheMutex.withLock { cachedResult = result }
        return result
    }
}
