package com.ahorroruta.api

import com.ahorroruta.model.FuelType
import com.ahorroruta.model.GasStation
import com.ahorroruta.scoring.RoutePolylineEvaluator
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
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
        /** Separación entre consultas a lo largo de la ruta (km); el radio se calcula para cubrirla. */
        const val DEFAULT_ROUTE_QUERY_INTERVAL_KM = 20.0
        const val DEFAULT_MAX_ROUTE_QUERIES = 16
        private const val MAX_CONCURRENT_QUERIES = 4
        // La API admite 20 peticiones cada 10 segundos: se envían en tandas
        private const val QUERIES_PER_BATCH = 18
        private const val BATCH_PAUSE_MS = 10_000L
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
        forceRefresh: Boolean = false,
        radiusKm: Double = 5.0,
        offerBrands: List<String> = emptyList()
    ): CachedStationsResult {
        val now = Clock.System.now().epochSeconds
        val currentCache = cacheMutex.withLock { cachedResult }

        if (!forceRefresh && currentCache != null && currentCache.fuelSlug == fuel.slug) {
            val cacheAge = now - currentCache.fetchedAtEpochSeconds
            if (cacheAge < 100 && !currentCache.isStale && currentCache.stations.isNotEmpty()) {
                return currentCache
            }
        }

        return try {
            val response = apiClient.fetchNearbyStations(latitude, longitude, fuel.slug, radiusKm, null)
            // Las marcas con oferta se piden aparte: pueden no estar entre las 50 más baratas en surtidor
            val offers = fetchAll(offerBrands.map { Query(latitude, longitude, radiusKm, it) }, fuel)
            val domainStations = (listOf(response) + offers.mapNotNull { it.getOrNull() })
                .flatMap { r -> r.data.stations.map { it.toDomain(fuel) } }
                .distinctBy { it.id }
            val newResult = CachedStationsResult(
                meta = response.meta,
                stations = domainStations,
                isStale = false,
                fetchedAtEpochSeconds = now,
                failedQueries = offers.count { it.isRealFailure() },
                fuelSlug = fuel.slug
            )
            cacheMutex.withLock { cachedResult = newResult }
            newResult
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            cacheMutex.withLock {
                if (currentCache != null && currentCache.fuelSlug == fuel.slug && currentCache.stations.isNotEmpty()) {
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
        maxQueries: Int = DEFAULT_MAX_ROUTE_QUERIES,
        offerBrands: List<String> = emptyList()
    ): CachedStationsResult {
        require(routePoints.isNotEmpty()) { "La ruta no puede estar vacía" }

        val now = Clock.System.now().epochSeconds
        val currentCache = cacheMutex.withLock { cachedResult }
        val queryPoints = RoutePolylineEvaluator.samplePointsEvery(routePoints, queryIntervalKm, maxQueries)

        // Radio suficiente para que las consultas consecutivas se solapen
        val spacingKm = if (queryPoints.size > 1) {
            RoutePolylineEvaluator.routeLengthKm(routePoints) / (queryPoints.size - 1)
        } else {
            0.0
        }
        val radiusKm = (spacingKm / 2 + 1.0).coerceIn(5.0, 50.0)

        val general = queryPoints.map { Query(it.first, it.second, radiusKm, null) }
        val byBrand = offerBrands.flatMap { brand -> general.map { it.copy(brand = brand) } }
        val all = fetchAll(general + byBrand, fuel)
        val outcomes = all.take(general.size)
        val offers = all.drop(general.size)

        val responses = outcomes.mapNotNull { it.getOrNull() }
        val failed = outcomes.size - responses.size + offers.count { it.isRealFailure() }

        if (responses.isEmpty()) {
            return cacheMutex.withLock {
                if (currentCache != null && currentCache.fuelSlug == fuel.slug && currentCache.stations.isNotEmpty()) {
                    val staleResult = currentCache.copy(isStale = true)
                    cachedResult = staleResult
                    staleResult
                } else {
                    throw outcomes.first().exceptionOrNull() ?: IllegalStateException("Sin respuesta de la API")
                }
            }
        }

        val stations = (responses + offers.mapNotNull { it.getOrNull() })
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

    private data class Query(val latitude: Double, val longitude: Double, val radiusKm: Double, val brand: String?)

    private suspend fun fetchAll(queries: List<Query>, fuel: FuelType): List<Result<NearbyStationsResponseDto>> {
        val semaphore = Semaphore(MAX_CONCURRENT_QUERIES)
        return queries.chunked(QUERIES_PER_BATCH).flatMapIndexed { index, batch ->
            if (index > 0) delay(BATCH_PAUSE_MS)
            coroutineScope {
                batch.map { q ->
                    async {
                        semaphore.withPermit {
                            try {
                                Result.success(
                                    apiClient.fetchNearbyStations(q.latitude, q.longitude, fuel.slug, q.radiusKm, q.brand)
                                )
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Result.failure(e)
                            }
                        }
                    }
                }.awaitAll()
            }
        }
    }

    /** Una marca que la API no conoce (400/404) no cuenta como fallo de conexión. */
    private fun Result<NearbyStationsResponseDto>.isRealFailure(): Boolean {
        val error = exceptionOrNull() ?: return false
        return !(error is ProblemDetailsException && error.httpStatusCode in listOf(400, 404))
    }
}
