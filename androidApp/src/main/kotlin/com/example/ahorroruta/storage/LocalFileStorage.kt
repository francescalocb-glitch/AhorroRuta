package com.example.ahorroruta.storage

import android.content.Context
import com.ahorroruta.api.CachedStationsResult
import com.ahorroruta.model.LoyaltyDiscount
import com.ahorroruta.model.Vehicle
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class VehiclesStorageDto(
    val vehicles: List<Vehicle>,
    val activeVehicleName: String
)

@Serializable
data class UserPreferencesDto(
    val gasolineras_cercanas: Double = 5.0
)

class LocalFileStorage(
    private val context: Context
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        coerceInputValues = true
    }

    private val vehiclesFile: File
        get() = File(context.filesDir, "vehicles_v1.json")

    private val discountsFile: File
        get() = File(context.filesDir, "discounts_v1.json")

    private val gasStationsCacheFile: File
        get() = File(context.filesDir, "gas_stations_cache.json")

    private val preferencesFile: File
        get() = File(context.filesDir, "user_preferences_v1.json")

    fun saveVehicles(vehicles: List<Vehicle>, activeVehicleName: String) {
        try {
            val dto = VehiclesStorageDto(vehicles = vehicles, activeVehicleName = activeVehicleName)
            val content = json.encodeToString(dto)
            vehiclesFile.writeText(content)
        } catch (_: Exception) {}
    }

    fun loadVehicles(): Pair<List<Vehicle>, Vehicle>? {
        if (!vehiclesFile.exists()) return null
        return try {
            val content = vehiclesFile.readText()
            if (content.isBlank()) return null
            val dto = json.decodeFromString<VehiclesStorageDto>(content)
            if (dto.vehicles.isEmpty()) return null
            val active = dto.vehicles.find { it.name == dto.activeVehicleName } ?: dto.vehicles.first()
            Pair(dto.vehicles, active)
        } catch (_: Exception) {
            null
        }
    }

    fun saveDiscounts(discounts: List<LoyaltyDiscount>) {
        try {
            val content = json.encodeToString(discounts)
            discountsFile.writeText(content)
        } catch (_: Exception) {}
    }

    fun loadDiscounts(): List<LoyaltyDiscount>? {
        if (!discountsFile.exists()) return null
        return try {
            val content = discountsFile.readText()
            if (content.isBlank()) return null
            json.decodeFromString<List<LoyaltyDiscount>>(content)
        } catch (_: Exception) {
            null
        }
    }

    fun saveGasStationsCache(cache: CachedStationsResult) {
        try {
            val content = json.encodeToString(cache)
            gasStationsCacheFile.writeText(content)
        } catch (_: Exception) {}
    }

    fun loadGasStationsCache(): CachedStationsResult? {
        if (!gasStationsCacheFile.exists()) return null
        return try {
            val content = gasStationsCacheFile.readText()
            if (content.isBlank()) return null
            json.decodeFromString<CachedStationsResult>(content)
        } catch (_: Exception) {
            null
        }
    }

    fun saveUserPreferences(prefs: UserPreferencesDto) {
        try {
            val content = json.encodeToString(prefs)
            preferencesFile.writeText(content)
        } catch (_: Exception) {}
    }

    fun loadUserPreferences(): UserPreferencesDto {
        if (!preferencesFile.exists()) return UserPreferencesDto()
        return try {
            val content = preferencesFile.readText()
            if (content.isBlank()) UserPreferencesDto()
            else json.decodeFromString<UserPreferencesDto>(content)
        } catch (_: Exception) {
            UserPreferencesDto()
        }
    }
}
