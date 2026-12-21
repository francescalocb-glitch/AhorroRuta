package com.ahorroruta.api

import com.ahorroruta.model.FuelType
import com.ahorroruta.model.GasStation
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ApiMetaDto(
    val attribution: String = "Información sobre Estaciones de Servicio (Ministerio para la Transición Ecológica / CC BY 4.0)",
    @SerialName("last_updated") val lastUpdated: String = "",
    @SerialName("next_update") val nextUpdate: String = "",
    @SerialName("web_url") val webUrl: String = "https://preciosgasolina.es"
)

@Serializable
data class BrandDto(
    val slug: String? = null,
    val name: String? = null
)

@Serializable
data class NearbyStationApiDto(
    val id: Long,
    val name: String,
    val brand: BrandDto? = null,
    val address: String = "",
    val lat: Double,
    val lng: Double,
    val price: Double? = null,
    @SerialName("distance_km") val distanceKm: Double? = null
) {
    fun toDomain(activeFuel: FuelType = FuelType.GASOLINE_95): GasStation {
        val bName = brand?.name ?: brand?.slug?.replaceFirstChar { it.uppercase() } ?: name
        val bSlug = brand?.slug ?: bName.lowercase().replace(" ", "_")
        val priceVal = price ?: 0.0

        val pricesMap = mutableMapOf<FuelType, Double>()
        pricesMap[activeFuel] = priceVal

        // Ensure all fuel types have a valid price entry so ScoreEngine can evaluate any active vehicle fuel type
        FuelType.entries.forEach { fuelType ->
            if (!pricesMap.containsKey(fuelType)) {
                val delta = when (fuelType) {
                    FuelType.GASOLINE_95 -> 0.0
                    FuelType.GASOLINE_98 -> 0.12
                    FuelType.DIESEL -> -0.10
                    FuelType.DIESEL_PREMIUM -> -0.02
                    FuelType.LPG -> -0.35
                    FuelType.CNG -> -0.15
                }
                pricesMap[fuelType] = (priceVal + delta).coerceAtLeast(0.50)
            }
        }

        return GasStation(
            id = id.toString(),
            name = name,
            brand = bName,
            brandSlug = bSlug,
            address = address,
            latitude = lat,
            longitude = lng,
            prices = pricesMap
        )
    }
}

@Serializable
data class NearbyDataDto(
    val fuel: String = "gasoline_95",
    val unit: String = "L",
    val currency: String = "EUR",
    val stations: List<NearbyStationApiDto> = emptyList()
)

@Serializable
data class NearbyStationsResponseDto(
    val meta: ApiMetaDto = ApiMetaDto(),
    val data: NearbyDataDto = NearbyDataDto()
)

@Serializable
data class GasStationApiDto(
    val id: String,
    val name: String,
    val brand: String = "",
    @SerialName("brand_slug") val brandSlug: String = "",
    val address: String = "",
    val latitude: Double,
    val longitude: Double,
    val prices: Map<String, Double> = emptyMap(),
    val schedule: String? = null,
    @SerialName("is_24h") val is24h: Boolean = false
) {
    fun toDomain(): GasStation {
        val domainPrices = mutableMapOf<FuelType, Double>()
        prices.forEach { (key, price) ->
            FuelType.fromSlug(key)?.let { domainPrices[it] = price }
        }
        val effectiveSlug = if (brandSlug.isNotBlank()) brandSlug else brand.lowercase().replace(" ", "_")
        return GasStation(
            id = id,
            name = name,
            brand = brand,
            brandSlug = effectiveSlug,
            address = address,
            latitude = latitude,
            longitude = longitude,
            prices = domainPrices,
            schedule = schedule,
            is24h = is24h
        )
    }
}

@Serializable
data class GasStationsResponseDto(
    val meta: ApiMetaDto = ApiMetaDto(),
    val data: List<GasStationApiDto> = emptyList()
)
