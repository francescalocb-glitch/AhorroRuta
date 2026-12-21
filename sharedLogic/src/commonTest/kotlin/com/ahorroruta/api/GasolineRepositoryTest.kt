package com.ahorroruta.api

import com.ahorroruta.model.FuelType
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GasolineRepositoryTest {

    @Test
    fun testGasStationApiDtoToDomainMapping() {
        val dto = GasStationApiDto(
            id = "ES101",
            name = "Repsol Express",
            brand = "Repsol",
            brandSlug = "repsol",
            address = "Av. America 12",
            latitude = 40.45,
            longitude = -3.68,
            prices = mapOf("gasoline_95" to 1.55, "diesel" to 1.45)
        )

        val domain = dto.toDomain()
        assertEquals("ES101", domain.id)
        assertEquals("repsol", domain.brandSlug)
        assertEquals(1.55, domain.prices[FuelType.GASOLINE_95])
        assertEquals(1.45, domain.prices[FuelType.DIESEL])
    }

    @Test
    fun testRfc9457ProblemDetailsParsing() {
        val problemJson = """
            {
              "type": "https://api.preciosgasolina.es/v1/errors/INVALID_PARAMETER",
              "title": "Invalid Parameter",
              "status": 400,
              "detail": "The 'latitude' value must be between -90 and 90.",
              "code": "INVALID_PARAMETER"
            }
        """.trimIndent()

        val json = Json { ignoreUnknownKeys = true }
        val problem = json.decodeFromString<ProblemDetailsDto>(problemJson)

        assertEquals(400, problem.status)
        assertEquals("INVALID_PARAMETER", problem.code)
        assertEquals("The 'latitude' value must be between -90 and 90.", problem.detail)
    }
}
