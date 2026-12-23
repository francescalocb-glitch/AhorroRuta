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
        // La API solo devuelve el precio del combustible pedido (activeFuel): no se inventan los demás.
        // Sin precio válido el mapa queda vacío y ScoreEngine descarta la gasolinera.
        val pricesMap: Map<FuelType, Double> = price
            ?.takeIf { it > 0.0 }
            ?.let { mapOf(activeFuel to it) }
            ?: emptyMap()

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
@Suppress("unused")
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
        prices.forEach { entry ->
            val key = entry.key
            val price = entry.value
            FuelType.fromSlug(key)?.let { domainPrices[it] = price }
        }
        val effectiveSlug = brandSlug.ifBlank { brand.lowercase().replace(" ", "_") }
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
@Suppress("unused")
data class GasStationsResponseDto(
    val meta: ApiMetaDto = ApiMetaDto(),
    val data: List<GasStationApiDto> = emptyList()
)
