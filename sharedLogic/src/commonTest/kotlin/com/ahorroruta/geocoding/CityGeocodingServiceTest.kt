package com.ahorroruta.geocoding

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CityGeocodingServiceTest {

    private val service = CityGeocodingService()

    @Test
    fun testSearchCitiesMatch() {
        val matches = service.searchCities("Madrid")
        assertTrue(matches.isNotEmpty())
        val best = service.findBestMatch("Madrid")
        assertNotNull(best)
        assertEquals("Madrid", best.name)
        assertEquals(40.416, best.latitude, 0.01)
    }

    @Test
    fun testSearchPartialMatch() {
        val matches = service.searchCities("Alcala")
        assertEquals(1, matches.size)
        assertEquals("Alcalá de Henares", matches[0].name)
    }
}
