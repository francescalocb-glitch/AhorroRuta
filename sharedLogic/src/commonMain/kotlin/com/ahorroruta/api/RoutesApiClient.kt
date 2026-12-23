package com.ahorroruta.api

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlin.coroutines.cancellation.CancellationException

@Serializable
data class RouteLatLngDto(
    val latitude: Double,
    val longitude: Double
)

@Serializable
data class RouteLocationWrapperDto(
    val latLng: RouteLatLngDto
)

@Serializable
data class RouteWaypointDto(
    val location: RouteLocationWrapperDto
)

@Serializable
data class ComputeRoutesRequestDto(
    val origin: RouteWaypointDto,
    val destination: RouteWaypointDto,
    val travelMode: String = "DRIVE"
)

@Serializable
data class RoutePolylineDto(
    val encodedPolyline: String? = null
)

@Serializable
data class RouteItemDto(
    val distanceMeters: Int? = null,
    val duration: String? = null,
    val polyline: RoutePolylineDto? = null
)

@Serializable
data class ComputeRoutesResponseDto(
    val routes: List<RouteItemDto> = emptyList()
)

class RoutesApiClient(
    private val httpClient: HttpClient = GasolineApiClient.createDefaultHttpClient(),
    private val baseUrl: String = "https://routes.googleapis.com/directions/v2:computeRoutes"
) {
    suspend fun computeRoutePolyline(
        originLat: Double,
        originLng: Double,
        destLat: Double,
        destLng: Double,
        apiKey: String
    ): String? {
        if (apiKey.isBlank()) return null

        val requestBody = ComputeRoutesRequestDto(
            origin = RouteWaypointDto(RouteLocationWrapperDto(RouteLatLngDto(originLat, originLng))),
            destination = RouteWaypointDto(RouteLocationWrapperDto(RouteLatLngDto(destLat, destLng))),
            travelMode = "DRIVE"
        )

        return try {
            val response: HttpResponse = httpClient.post(baseUrl) {
                header("Content-Type", "application/json")
                header("X-Goog-Api-Key", apiKey)
                header("X-Goog-FieldMask", "routes.polyline.encodedPolyline,routes.distanceMeters,routes.duration")
                setBody(requestBody)
            }

            if (response.status.isSuccess()) {
                val dto: ComputeRoutesResponseDto = response.body()
                dto.routes.firstOrNull()?.polyline?.encodedPolyline
            } else null
        } catch (e: CancellationException) {
            // Cancelar la corrutina (p. ej. al cambiar de destino) no es un fallo de red: debe propagarse.
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
