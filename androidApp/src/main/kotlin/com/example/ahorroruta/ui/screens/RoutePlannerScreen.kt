package com.example.ahorroruta.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ahorroruta.api.ApiMetaDto
import com.ahorroruta.autonomy.TripAlertState
import com.ahorroruta.geocoding.CityGeocodingService
import com.ahorroruta.model.AutonomyStatus
import com.ahorroruta.model.CityLocation
import com.ahorroruta.model.StationScore
import com.ahorroruta.model.Vehicle
import com.ahorroruta.scoring.agruparPorTramos
import com.ahorroruta.util.formatPrice
import com.example.ahorroruta.places.PlacePredictionItem
import com.example.ahorroruta.places.PlacesAutocompleteManager
import com.example.ahorroruta.storage.LocalFileStorage
import com.example.ahorroruta.storage.UserPreferencesDto
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun RoutePlannerScreen(
    vehicle: Vehicle,
    scores: List<StationScore>,
    routeTotalKm: Double = 0.0,
    meta: ApiMetaDto,
    tripAlertState: TripAlertState?,
    initialSearchQuery: String = "",
    mapsApiKey: String = "",
    onConfirmAutonomy: (Double) -> Unit,
    onDismissAlert: () -> Unit,
    onSelectCityDestination: (CityLocation?) -> Unit = {},
    onUserPrefsChanged: (UserPreferencesDto) -> Unit = {},
) {
    val context = LocalContext.current
    val fileStorage = remember { LocalFileStorage(context) }
    val placesManager = remember(mapsApiKey) { PlacesAutocompleteManager(context, mapsApiKey) }
    val geocodingService = remember { CityGeocodingService() }

    var userPrefs by remember { mutableStateOf(fileStorage.loadUserPreferences()) }
    var gasolinerasCercanasText by remember(userPrefs) {
        mutableStateOf(userPrefs.gasolineras_cercanas.toInt().toString())
    }

    var originText by remember { mutableStateOf("Ubicación Actual (Alcalá de Henares)") }
    var destinationText by remember(initialSearchQuery) { mutableStateOf(initialSearchQuery) }
    var inputAutonomyText by remember { mutableStateOf(vehicle.maxRangeKm.toString()) }

    var predictions by remember { mutableStateOf<List<PlacePredictionItem>>(emptyList()) }
    var isSearchFocused by remember { mutableStateOf(value = false) }

    var matchedCities by remember(destinationText) { mutableStateOf(geocodingService.searchCities(destinationText)) }
    var selectedCity by remember(destinationText) { mutableStateOf(geocodingService.findBestMatch(destinationText)) }

    // Real-time Places Autocomplete search (300ms debounce)
    LaunchedEffect(destinationText) {
        if (destinationText.isBlank()) {
            predictions = emptyList()
        } else {
            delay(300.milliseconds)
            placesManager.findPredictions(destinationText) { results ->
                predictions = results
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text("Planificador de Ruta & Gasolineras", style = MaterialTheme.typography.headlineMedium)
        }

        // Preferencias de Usuario Card (Almacena parámetro gasolineras_cercanas en disco sin desencadenar búsquedas)
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("⚙️ Preferencias de Usuario", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                    OutlinedTextField(
                        value = gasolinerasCercanasText,
                        onValueChange = { newValue: String ->
                            val digitsOnly = newValue.filter { it.isDigit() }
                            val num = digitsOnly.toDoubleOrNull()
                            gasolinerasCercanasText = if ((num != null) && (num > 50.0)) {
                                "50"
                            } else {
                                digitsOnly
                            }
                        },
                        label = { Text("Radio de Búsqueda de Gasolineras (km)") },
                        placeholder = { Text("Máximo 50 km") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            val kmVal = gasolinerasCercanasText.toDoubleOrNull()?.coerceIn(1.0, 50.0) ?: 5.0
                            val updatedPrefs = UserPreferencesDto(gasolinerasCercanas = kmVal)
                            userPrefs = updatedPrefs
                            fileStorage.saveUserPreferences(updatedPrefs)
                            onUserPrefsChanged(updatedPrefs)
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("💾 Guardar Preferencias")
                    }
                }
            }
        }

        // Search & Geocoding Section
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("📍 Selección de Población de Destino", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                    // Campo Origen con Icono ❌ para Borrado Rápido
                    OutlinedTextField(
                        value = originText,
                        onValueChange = { newValue: String -> originText = newValue },
                        label = { Text("Origen (Radio max 3.0 km)") },
                        trailingIcon = {
                            if (originText.isNotEmpty()) {
                                IconButton(
                                    onClick = { originText = "" }
                                ) {
                                    Text("❌")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Campo Destino con Icono ❌ para Borrado Rápido / Sincronizado con Mapa
                    OutlinedTextField(
                        value = destinationText,
                        onValueChange = { newValue: String ->
                            destinationText = newValue
                            matchedCities = geocodingService.searchCities(newValue)
                            selectedCity = geocodingService.findBestMatch(newValue)
                            if (newValue.isBlank()) {
                                onSelectCityDestination(null)
                            }
                        },
                        label = { Text("Buscar Población de Destino (Radio max 1.0 km)") },
                        trailingIcon = {
                            if (destinationText.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        destinationText = ""
                                        predictions = emptyList()
                                        matchedCities = emptyList()
                                        selectedCity = null
                                        onSelectCityDestination(null)
                                    }
                                ) {
                                    Text("❌")
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                isSearchFocused = focusState.isFocused
                                if (focusState.isFocused) {
                                    placesManager.startSession()
                                }
                            }
                    )

                    // Real-time Autocomplete Suggestions Dropdown
                    if (isSearchFocused && predictions.isNotEmpty()) {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Sugerencias Google Places:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                predictions.forEach { predictionItem: PlacePredictionItem ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                destinationText = predictionItem.primaryText
                                                placesManager.fetchPlaceCoordinates(predictionItem.placeId) { latLng, placeName ->
                                                    val name = placeName ?: predictionItem.primaryText
                                                    val cityLoc = if (latLng != null) {
                                                        CityLocation(name, name, latLng.latitude, latLng.longitude)
                                                    } else {
                                                        geocodingService.findBestMatch(name)
                                                    }
                                                    predictions = emptyList()
                                                    isSearchFocused = false
                                                    if (cityLoc != null) {
                                                        selectedCity = cityLoc
                                                        onSelectCityDestination(cityLoc)
                                                    }
                                                }
                                            }
                                            .padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("📍", style = MaterialTheme.typography.titleMedium)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(predictionItem.primaryText, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                                            if (predictionItem.secondaryText.isNotBlank()) {
                                                Text(predictionItem.secondaryText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (matchedCities.isNotEmpty()) {
                        Text("Poblaciones Localizadas (Selecciona una):", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        matchedCities.forEach { city ->
                            val isSelected = selectedCity?.name?.equals(city.name, ignoreCase = true) == true
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedCity = city
                                        onSelectCityDestination(city)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("🏙️ ${city.displayName}", fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                                    if (isSelected) {
                                        Text("✓ Ruta Creada", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                    } else {
                                        Text("Crear Ruta ➔", color = MaterialTheme.colorScheme.secondary)
                                    }
                                }
                            }
                        }
                    } else if (destinationText.isNotBlank() && predictions.isEmpty()) {
                        Text("Buscando '$destinationText'...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
        }

        // Autonomy confirmation banner
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Control de Autonomía en Ruta", style = MaterialTheme.typography.titleMedium)
                    Text("Autonomía actual estimada: ${tripAlertState?.effectiveRemainingKm ?: vehicle.maxRangeKm} km", style = MaterialTheme.typography.bodyMedium)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = inputAutonomyText,
                            onValueChange = { newValue: String -> inputAutonomyText = newValue },
                            label = { Text("Ajustar Autonomía (km)") },
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                inputAutonomyText.replace(',', '.').toDoubleOrNull()?.let { km -> onConfirmAutonomy(km) }
                            }
                        ) {
                            Text("Confirmar")
                        }
                    }

                    if (tripAlertState?.isAlertRequired == true) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.errorContainer)
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "⚠️ Autonomía insuficiente para la ruta. Revisa gasolineras recomendadas.",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = onDismissAlert) {
                                Text("Ignorar")
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("Gasolineras Recomendadas por Tramos de 20 km & Ofertas (${scores.size})", style = MaterialTheme.typography.titleLarge)
        }

        if (scores.isEmpty()) {
            item {
                Text("No se encontraron gasolineras compatibles en el radio configurado.", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            agruparPorTramos(scores, routeTotalKm).forEach { tramo ->
                tramo.titulo?.let { item { Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) } }
                if ((tramo.titulo != null) && tramo.gasolineras.isEmpty()) {
                    item { Text("Sin gasolineras en este tramo", style = MaterialTheme.typography.bodySmall) }
                }
                items(tramo.gasolineras) { scoreItem: StationScore ->
                    StationScoreCard(score = scoreItem, vehicle = vehicle)
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("ℹ️ Información Legal & Atribución (CC BY 4.0)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text(meta.attribution, style = MaterialTheme.typography.labelSmall)
                    Text("Última actualización API: ${meta.lastUpdated}", style = MaterialTheme.typography.labelSmall)
                    Text("Fuente web: ${meta.webUrl}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
fun StationScoreCard(score: StationScore, vehicle: Vehicle) {
    val autonomyColor = when (score.autonomyStatus) {
        AutonomyStatus.REACHABLE -> Color(0xFF2E7D32)
        AutonomyStatus.RESERVE_LIMIT -> Color(0xFFE65100)
        AutonomyStatus.OUT_OF_RANGE -> Color(0xFFC62828)
    }

    val isPreferred = vehicle.preferredBrands.any { it.equals(score.station.brandSlug, ignoreCase = true) } ||
            vehicle.loyaltyDiscounts.any { it.brandSlug.equals(score.station.brandSlug, ignoreCase = true) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(score.station.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (isPreferred) {
                        Text(if (score.applicableDiscount > 0.0) "🏷️ Oferta" else "🏷️ Preferida", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                }
                Text(score.leg.displayName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            }

            Text("Marca: ${score.station.brand} | Desvío: ${score.detourKm} km", style = MaterialTheme.typography.bodyMedium)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(
                        "Precio Efectivo: ${score.effectivePrice.formatPrice()}",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    if (score.applicableDiscount > 0.0) {
                        Text(
                            "Surtidor: ${score.pumpPrice.formatPrice()} (Desc: -${score.applicableDiscount.formatPrice()})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }

                Text(
                    score.autonomyStatus.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    color = autonomyColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
