package com.ahorroruta.geocoding

import com.ahorroruta.model.CityLocation

class CityGeocodingService {

    private val cities = listOf(
        CityLocation("Alcalá de Henares", "Madrid", 40.485, -3.362),
        CityLocation("Madrid", "Madrid", 40.416, -3.703),
        CityLocation("San Fernando de Henares", "Madrid", 40.426, -3.535),
        CityLocation("Torrejón de Ardoz", "Madrid", 40.457, -3.479),
        CityLocation("Guadalajara", "Guadalajara", 40.632, -3.167),
        CityLocation("Toledo", "Toledo", 39.862, -4.027),
        CityLocation("Burgos", "Burgos", 42.343, -3.696),
        CityLocation("Valladolid", "Valladolid", 41.652, -4.724),
        CityLocation("Salamanca", "Salamanca", 40.968, -5.663),
        CityLocation("León", "León", 42.598, -5.567),
        CityLocation("Segovia", "Segovia", 40.948, -4.118),
        CityLocation("Ávila", "Ávila", 40.656, -4.681),
        CityLocation("Soria", "Soria", 41.766, -2.468),
        CityLocation("Palencia", "Palencia", 42.009, -4.528),
        CityLocation("Zamora", "Zamora", 41.503, -5.744),
        CityLocation("Barcelona", "Barcelona", 41.387, 2.168),
        CityLocation("Valencia", "Valencia", 39.469, -0.376),
        CityLocation("Zaragoza", "Zaragoza", 41.656, -0.877),
        CityLocation("Sevilla", "Sevilla", 37.389, -5.984),
        CityLocation("Bilbao", "Bizkaia", 43.263, -2.935),
        CityLocation("San Sebastián", "Gipuzkoa", 43.318, -1.981),
        CityLocation("Vitoria-Gasteiz", "Álava", 42.846, -2.672),
        CityLocation("Santander", "Cantabria", 43.462, -3.804),
        CityLocation("Oviedo", "Asturias", 43.361, -5.849),
        CityLocation("Pamplona", "Navarra", 42.812, -1.645),
        CityLocation("Logroño", "La Rioja", 42.465, -2.445)
    )

    private fun String.normalizeAccents(): String {
        return this.lowercase()
            .replace("á", "a")
            .replace("é", "e")
            .replace("í", "i")
            .replace("ó", "o")
            .replace("ú", "u")
            .replace("ü", "u")
            .replace("ñ", "n")
    }

    private fun cleanQuery(rawQuery: String): String {
        return rawQuery.split(",").firstOrNull()
            ?.split("(")?.firstOrNull()
            ?.trim()
            ?.normalizeAccents() ?: rawQuery.normalizeAccents()
    }

    fun searchCities(query: String): List<CityLocation> {
        val q = cleanQuery(query)
        if (q.isBlank()) return emptyList()
        return cities.filter {
            it.name.normalizeAccents().contains(q) ||
                    it.province.normalizeAccents().contains(q) ||
                    q.contains(it.name.normalizeAccents())
        }
    }

    fun findBestMatch(query: String): CityLocation? {
        val matches = searchCities(query)
        val q = cleanQuery(query)
        return matches.firstOrNull { it.name.normalizeAccents() == q }
            ?: matches.firstOrNull()
    }
}
