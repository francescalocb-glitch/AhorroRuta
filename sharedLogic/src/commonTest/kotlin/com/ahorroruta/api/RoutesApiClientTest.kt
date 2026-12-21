package com.ahorroruta.api

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class RoutesApiClientTest {

    @Test
    fun testComputeRoutesResponseParsing() {
        val responseJson = """
            {
              "routes": [
                {
                  "distanceMeters": 35200,
                  "duration": "2100s",
                  "polyline": {
                    "encodedPolyline": "m|a_F`uhsU_@m@??sA"
                  }
                }
              ]
            }
        """.trimIndent()

        val json = Json { ignoreUnknownKeys = true }
        val dto = json.decodeFromString<ComputeRoutesResponseDto>(responseJson)

        assertEquals(1, dto.routes.size)
        assertEquals(35200, dto.routes[0].distanceMeters)
        assertEquals("m|a_F`uhsU_@m@??sA", dto.routes[0].polyline?.encodedPolyline)
    }
}
