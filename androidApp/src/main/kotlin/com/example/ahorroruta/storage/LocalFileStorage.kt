package com.example.ahorroruta.storage

import android.content.Context
import android.util.Log
import com.ahorroruta.api.CachedStationsResult
import com.ahorroruta.model.LoyaltyDiscount
import com.ahorroruta.model.Vehicle
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class VehiclesStorageDto(
    val vehicles: List<Vehicle>,
    val activeVehicleName: String
)

@Serializable
data class UserPreferencesDto(
    @SerialName("gasolineras_cercanas")
    val gasolinerasCercanas: Double = 5.0
) {
    @Suppress("PropertyName")
    val gasolineras_cercanas: Double
        get() = gasolinerasCercanas
}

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

    private fun writeTextAtomic(targetFile: File, content: String) {
        val parentDir = targetFile.parentFile ?: context.filesDir
        val tempFile = File(parentDir, "${targetFile.name}.tmp")
        tempFile.writeText(content)
        if (!tempFile.renameTo(targetFile)) {
            if (targetFile.exists()) {
                targetFile.delete()
            }
            tempFile.renameTo(targetFile)
        }
    }

    fun saveVehicles(vehicles: List<Vehicle>, activeVehicleName: String) {
        try {
            val dto = VehiclesStorageDto(vehicles = vehicles, activeVehicleName = activeVehicleName)
            val content = json.encodeToString(VehiclesStorageDto.serializer(), dto)
            writeTextAtomic(vehiclesFile, content)
        } catch (e: Exception) {
            Log.e("LocalFileStorage", "Error al guardar vehículos en disco", e)
        }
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
        } catch (e: Exception) {
            Log.e("LocalFileStorage", "Error al cargar vehículos desde disco", e)
            null
        }
    }

    fun saveDiscounts(discounts: List<LoyaltyDiscount>) {
        try {
            val content = json.encodeToString(kotlinx.serialization.builtins.ListSerializer(LoyaltyDiscount.serializer()), discounts)
            writeTextAtomic(discountsFile, content)
        } catch (e: Exception) {
            Log.e("LocalFileStorage", "Error al guardar descuentos de ofertas", e)
        }
    }

    fun loadDiscounts(): List<LoyaltyDiscount>? {
        if (!discountsFile.exists()) return null
        return try {
            val content = discountsFile.readText()
            if (content.isBlank()) return null
            json.decodeFromString<List<LoyaltyDiscount>>(content)
        } catch (e: Exception) {
            Log.e("LocalFileStorage", "Error al cargar descuentos de ofertas", e)
            null
        }
    }

    fun saveGasStationsCache(cache: CachedStationsResult) {
        try {
            val content = json.encodeToString(CachedStationsResult.serializer(), cache)
            writeTextAtomic(gasStationsCacheFile, content)
        } catch (e: Exception) {
            Log.e("LocalFileStorage", "Error al guardar la caché de gasolineras", e)
        }
    }

    fun loadGasStationsCache(): CachedStationsResult? {
        if (!gasStationsCacheFile.exists()) return null
        return try {
            val content = gasStationsCacheFile.readText()
            if (content.isBlank()) return null
            json.decodeFromString<CachedStationsResult>(content)
        } catch (e: Exception) {
            Log.e("LocalFileStorage", "Error al cargar la caché de gasolineras", e)
            null
        }
    }

    fun saveUserPreferences(prefs: UserPreferencesDto) {
        try {
            val content = json.encodeToString(UserPreferencesDto.serializer(), prefs)
            writeTextAtomic(preferencesFile, content)
        } catch (e: Exception) {
            Log.e("LocalFileStorage", "Error al guardar preferencias de usuario", e)
        }
    }

    fun loadUserPreferences(): UserPreferencesDto {
        if (!preferencesFile.exists()) return UserPreferencesDto()
        return try {
            val content = preferencesFile.readText()
            if (content.isBlank()) UserPreferencesDto()
            else json.decodeFromString<UserPreferencesDto>(content)
        } catch (e: Exception) {
            Log.e("LocalFileStorage", "Error al cargar preferencias de usuario", e)
            UserPreferencesDto()
        }
    }
}
