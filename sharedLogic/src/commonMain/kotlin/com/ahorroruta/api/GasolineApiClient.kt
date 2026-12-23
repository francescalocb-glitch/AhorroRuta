package com.ahorroruta.api

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/** Fuente de gasolineras cercanas a un punto. Es una interfaz para poder simularla en tests. */
interface NearbyStationsSource {
    suspend fun fetchNearbyStations(
        latitude: Double,
        longitude: Double,
        fuelSlug: String = "gasoline_95",
        radiusKm: Double = 5.0,
        brandSlug: String? = null
    ): NearbyStationsResponseDto
}

class GasolineApiClient(
    private val httpClient: HttpClient = createDefaultHttpClient(),
    private val baseUrl: String = "https://api.preciosgasolina.es/v1"
) : NearbyStationsSource {
    companion object {
        fun createDefaultHttpClient(): HttpClient {
            return HttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                        coerceInputValues = true
                    })
                }
            }
        }
    }

    override suspend fun fetchNearbyStations(
        latitude: Double,
        longitude: Double,
        fuelSlug: String,
        radiusKm: Double,
        brandSlug: String?
    ): NearbyStationsResponseDto {
        val response: HttpResponse = httpClient.get("$baseUrl/stations/cheapest") {
            parameter("lat", latitude)
            parameter("lng", longitude)
            parameter("radius_km", radiusKm.coerceIn(1.0, 50.0))
            parameter("limit", 50)
            if (brandSlug != null) {
                parameter("brand", brandSlug)
            }
            if (fuelSlug.isNotBlank()) {
                parameter("fuel", fuelSlug)
            }
        }

        if (response.status.isSuccess()) {
            return response.body()
        } else {
            val errorText = response.bodyAsText()
            val problem = try {
                Json { ignoreUnknownKeys = true }.decodeFromString<ProblemDetailsDto>(errorText)
            } catch (_: Exception) {
                ProblemDetailsDto(
                    title = "Error ${response.status.value}",
                    detail = errorText,
                    status = response.status.value
                )
            }
            throw ProblemDetailsException(problem, response.status.value)
        }
    }
}
