package com.ahorroruta.api

import com.ahorroruta.model.FuelType
import com.ahorroruta.model.GasStation
import kotlinx.datetime.Clock
import kotlinx.serialization.Serializable

@Serializable
data class CachedStationsResult(
    val meta: ApiMetaDto,
    val stations: List<GasStation>,
    val isStale: Boolean,
    val fetchedAtEpochSeconds: Long
)

class GasolineRepository(
    private val apiClient: GasolineApiClient = GasolineApiClient()
) {
    private var cachedResult: CachedStationsResult? = null

    fun getCachedData(): CachedStationsResult? = cachedResult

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
        val currentCache = cachedResult

        if (!forceRefresh && currentCache != null) {
            val cacheAge = now - currentCache.fetchedAtEpochSeconds
            if (cacheAge < 86400 && !currentCache.isStale && currentCache.stations.isNotEmpty()) {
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
                fetchedAtEpochSeconds = now
            )
            cachedResult = newResult
            newResult
        } catch (e: Exception) {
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
