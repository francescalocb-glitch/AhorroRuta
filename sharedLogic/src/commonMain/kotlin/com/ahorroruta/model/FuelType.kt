package com.ahorroruta.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class FuelType(val slug: String, val displayName: String) {
    @SerialName("gasoline_95")
    GASOLINE_95("gasoline_95", "Gasolina 95 E5"),

    @SerialName("gasoline_98")
    GASOLINE_98("gasoline_98", "Gasolina 98 E5"),

    @SerialName("diesel")
    DIESEL("diesel", "Diésel / Gasóleo A"),

    @SerialName("diesel_premium")
    DIESEL_PREMIUM("diesel_premium", "Diésel Premium"),

    @SerialName("lpg")
    LPG("lpg", "GLP Autogás"),

    @SerialName("cng")
    CNG("cng", "GNC Gas Natural");

    companion object {
        fun fromSlug(slug: String): FuelType? {
            return entries.find { it.slug.lowercase() == slug.lowercase() }
        }
    }
}
