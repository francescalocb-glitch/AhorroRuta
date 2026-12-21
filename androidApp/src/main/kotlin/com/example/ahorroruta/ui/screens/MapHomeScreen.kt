package com.example.ahorroruta.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ahorroruta.api.ApiMetaDto
import com.ahorroruta.api.RoutesApiClient
import com.ahorroruta.autonomy.TripAlertState
import com.ahorroruta.geocoding.CityGeocodingService
import com.ahorroruta.model.CityLocation
import com.ahorroruta.model.StationScore
import com.ahorroruta.model.Vehicle
import com.ahorroruta.scoring.RoutePolylineEvaluator
import com.ahorroruta.scoring.ScoreEngine
import com.ahorroruta.util.formatPrice
import com.example.ahorroruta.places.PlacePredictionItem
import com.example.ahorroruta.places.PlacesAutocompleteManager
import com.example.ahorroruta.storage.LocalFileStorage
import com.example.ahorroruta.ui.map.GoogleMapViewComponent
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.PolyUtil
import kotlinx.coroutines.delay

@SuppressLint("MissingPermission")
@Composable
fun MapHomeScreen(
    vehicle: Vehicle,
    scores: List<StationScore>,
    tripAlertState: TripAlertState?,
    meta: ApiMetaDto = ApiMetaDto(),
    mapsApiKey: String = "",
    activeDestinationName: String? = null,
    activeDestinationLatLng: LatLng? = null,
    onConfirmAutonomy: (Double) -> Unit,
    onSelectDestinationRoute: (String, LatLng?) -> Unit
) {
    val context = LocalContext.current
    val fileStorage = remember { LocalFileStorage(context) }
    val userPrefs = remember { fileStorage.loadUserPreferences() }
    val nearbyRadiusKm = userPrefs.gasolineras_cercanas.coerceIn(1.0, 50.0)

    val placesManager = remember(mapsApiKey) { PlacesAutocompleteManager(context, mapsApiKey) }
    val routesApiClient = remember { RoutesApiClient() }
    val geocodingService = remember { CityGeocodingService() }
    val scoreEngine = remember { ScoreEngine() }

    var hasLocationPermission by remember { mutableStateOf(false) }
    var destinationInput by remember(activeDestinationName) { mutableStateOf(activeDestinationName ?: "") }
    var destinationName by remember(activeDestinationName) { mutableStateOf(activeDestinationName) }
    var destinationLatLng by remember(activeDestinationLatLng) { mutableStateOf(activeDestinationLatLng) }

    var predictions by remember { mutableStateOf<List<PlacePredictionItem>>(emptyList()) }
    var isSearchFocused by remember { mutableStateOf(false) }

    // Cards minimized by default as required
    var isSearchCardMinimized by remember { mutableStateOf(true) }
    var isStationsCardMinimized by remember { mutableStateOf(true) }

    var userCurrentLat by remember { mutableDoubleStateOf(40.485) }
    var userCurrentLng by remember { mutableDoubleStateOf(-3.362) }

    var selectedStopStation by remember { mutableStateOf<StationScore?>(null) }

    var decodedRoutePoints by remember { mutableStateOf<List<LatLng>>(emptyList()) }
    var notFoundSuggestions by remember { mutableStateOf<List<CityLocation>>(emptyList()) }

    var showAutonomyDialog by remember { mutableStateOf(false) }
    var inputAutonomyText by remember(tripAlertState?.effectiveRemainingKm) {
        mutableStateOf((tripAlertState?.effectiveRemainingKm ?: vehicle.maxRangeKm).toString())
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = granted
        if (granted) {
            try {
                val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                val lastLoc = locationManager?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: locationManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                if (lastLoc != null) {
                    userCurrentLat = lastLoc.latitude
                    userCurrentLng = lastLoc.longitude
                }
            } catch (_: Exception) {}
        }
    }

    LaunchedEffect(Unit) {
        permissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    // Real-time Autocomplete Predictions Search (300 ms debounce)
    LaunchedEffect(destinationInput) {
        if (destinationInput.isBlank()) {
            predictions = emptyList()
            notFoundSuggestions = emptyList()
        } else {
            delay(300)
            placesManager.findPredictions(destinationInput) { results ->
                predictions = results
            }
        }
    }

    // Compute driving route with Routes API when destination or selected stop changes
    LaunchedEffect(userCurrentLat, userCurrentLng, destinationLatLng, selectedStopStation, mapsApiKey) {
        val dest = destinationLatLng
        val stop = selectedStopStation
        if (dest != null) {
            val targetLat = stop?.station?.latitude ?: dest.latitude
            val targetLng = stop?.station?.longitude ?: dest.longitude

            val encodedPolyline = routesApiClient.computeRoutePolyline(
                originLat = userCurrentLat,
                originLng = userCurrentLng,
                destLat = targetLat,
                destLng = targetLng,
                apiKey = mapsApiKey
            )

            if (!encodedPolyline.isNullOrBlank()) {
                try {
                    val firstSegment = PolyUtil.decode(encodedPolyline)
                    if (stop != null) {
                        // Replan route passing through stop station to final destination
                        val secondPolyline = routesApiClient.computeRoutePolyline(
                            originLat = stop.station.latitude,
                            originLng = stop.station.longitude,
                            destLat = dest.latitude,
                            destLng = dest.longitude,
                            apiKey = mapsApiKey
                        )
                        val secondSegment = if (!secondPolyline.isNullOrBlank()) PolyUtil.decode(secondPolyline) else listOf(LatLng(stop.station.latitude, stop.station.longitude), dest)
                        decodedRoutePoints = firstSegment + secondSegment
                    } else {
                        decodedRoutePoints = firstSegment
                    }
                } catch (_: Exception) {
                    decodedRoutePoints = listOf(LatLng(userCurrentLat, userCurrentLng), LatLng(targetLat, targetLng), dest)
                }
            } else {
                decodedRoutePoints = listOf(LatLng(userCurrentLat, userCurrentLng), LatLng(targetLat, targetLng), dest)
            }
        } else {
            decodedRoutePoints = emptyList()
        }
    }

    // Select cheapest gas stations per 20 km segment + cheapest for each preferred brand
    val sampleCandidates = remember(scores) {
        scores.mapIndexed { idx, s ->
            ScoreEngine.Candidate(
                station = s.station,
                leg = s.leg,
                detourKm = s.detourKm,
                distanceAlongRouteKm = idx * 12.0
            )
        }
    }

    // Dynamic Station Evaluation for Map (Route vs Nearby gasolineras_cercanas)
    val displayStations = remember(scores, sampleCandidates, vehicle, destinationLatLng, userCurrentLat, userCurrentLng, nearbyRadiusKm) {
        if (destinationLatLng != null) {
            scoreEngine.selectCheapestPerSegmentWithPreferredBrands(scores, sampleCandidates, vehicle, segmentSizeKm = 20.0)
        } else {
            // When NO destination is set: Filter all stations whose TRUE Haversine distance from current position is <= nearbyRadiusKm
            // and sort strictly by effective price ASC
            scores.mapNotNull { scoreItem ->
                val realDist = RoutePolylineEvaluator.haversineDistanceKm(
                    userCurrentLat, userCurrentLng,
                    scoreItem.station.latitude, scoreItem.station.longitude
                )
                val roundedDist = (realDist * 10.0).toInt() / 10.0
                if (roundedDist <= nearbyRadiusKm) {
                    scoreItem.copy(detourKm = roundedDist)
                } else {
                    null
                }
            }.sortedBy { it.effectivePrice }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Main Google Maps Component
        GoogleMapViewComponent(
            stations = displayStations,
            centerLat = userCurrentLat,
            centerLng = userCurrentLng,
            zoomLevel = 11.0f,
            hasLocationPermission = hasLocationPermission,
            routePoints = decodedRoutePoints,
            onStationClick = { tappedScore ->
                selectedStopStation = tappedScore
            }
        )

        // Minimized Magnifier Icon Button (🔍 [Destino] ❌)
        AnimatedVisibility(
            visible = isSearchCardMinimized,
            enter = fadeIn() + slideInVertically(),
            exit = fadeOut() + slideOutVertically(),
            modifier = Modifier
                .padding(top = 16.dp, start = 16.dp)
                .align(Alignment.TopStart)
        ) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.clickable { isSearchCardMinimized = false },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("🔍", style = MaterialTheme.typography.titleMedium)
                        Text(
                            destinationName ?: "Buscar Destino",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (!destinationName.isNullOrBlank()) {
                        IconButton(
                            onClick = {
                                destinationInput = ""
                                destinationName = null
                                destinationLatLng = null
                                selectedStopStation = null
                                onSelectDestinationRoute("", null)
                            },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Text("❌", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Expanded Search Bar Card & Predictions Dropdown
        AnimatedVisibility(
            visible = !isSearchCardMinimized,
            enter = fadeIn() + slideInVertically(),
            exit = fadeOut() + slideOutVertically(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp, start = 16.dp, end = 16.dp)
                .align(Alignment.TopCenter)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = destinationInput,
                            onValueChange = { destinationInput = it },
                            placeholder = { Text("¿A dónde vas? (Destino en España)") },
                            singleLine = true,
                            trailingIcon = {
                                if (destinationInput.isNotEmpty()) {
                                    IconButton(onClick = {
                                        destinationInput = ""
                                        destinationName = null
                                        destinationLatLng = null
                                        selectedStopStation = null
                                        onSelectDestinationRoute("", null)
                                    }) {
                                        Text("❌")
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .onFocusChanged { focusState ->
                                    isSearchFocused = focusState.isFocused
                                    if (focusState.isFocused) {
                                        placesManager.startSession()
                                    }
                                }
                        )

                        Button(
                            onClick = {
                                if (destinationInput.isNotBlank()) {
                                    val bestMatch = geocodingService.findBestMatch(destinationInput)
                                    if (bestMatch != null) {
                                        val latLng = LatLng(bestMatch.latitude, bestMatch.longitude)
                                        destinationName = bestMatch.name
                                        destinationLatLng = latLng
                                        selectedStopStation = null
                                        notFoundSuggestions = emptyList()
                                        isSearchFocused = false
                                        isSearchCardMinimized = true
                                        onSelectDestinationRoute(bestMatch.name, latLng)
                                    } else {
                                        notFoundSuggestions = geocodingService.searchCities("Madrid").ifEmpty {
                                            listOf(CityLocation("Madrid", "Madrid", 40.416, -3.703))
                                        }
                                    }
                                }
                            }
                        ) {
                            Text("🔍 Buscar")
                        }

                        IconButton(onClick = { isSearchCardMinimized = true }) {
                            Text("➖")
                        }
                    }
                }

                // Real-time Autocomplete Suggestions Dropdown
                if (isSearchFocused && predictions.isNotEmpty()) {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LazyColumn(
                            modifier = Modifier.padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(predictions) { predictionItem: PlacePredictionItem ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            destinationInput = predictionItem.primaryText
                                            placesManager.fetchPlaceCoordinates(predictionItem.placeId) { latLng, placeName ->
                                                val name = placeName ?: predictionItem.primaryText
                                                if (latLng != null) {
                                                    destinationLatLng = latLng
                                                    destinationName = name
                                                    selectedStopStation = null
                                                    notFoundSuggestions = emptyList()
                                                    onSelectDestinationRoute(name, latLng)
                                                }
                                                predictions = emptyList()
                                                isSearchFocused = false
                                                isSearchCardMinimized = true
                                            }
                                        }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("📍", style = MaterialTheme.typography.titleMedium)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            predictionItem.primaryText,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (predictionItem.secondaryText.isNotBlank()) {
                                            Text(
                                                predictionItem.secondaryText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            item {
                                Text(
                                    "Powered by Google",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier
                                        .align(Alignment.End)
                                        .padding(end = 8.dp, bottom = 4.dp)
                                )
                            }
                        }
                    }
                }

                // Alternatives Card if Destination Not Found
                if (notFoundSuggestions.isNotEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "⚠️ No se encontró el destino exacto. Selecciona un municipio sugerido para trazar la ruta:",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                            notFoundSuggestions.forEach { city ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val latLng = LatLng(city.latitude, city.longitude)
                                            destinationInput = city.name
                                            destinationName = city.name
                                            destinationLatLng = latLng
                                            selectedStopStation = null
                                            notFoundSuggestions = emptyList()
                                            isSearchCardMinimized = true
                                            onSelectDestinationRoute(city.name, latLng)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("🏙️ ${city.displayName}", style = MaterialTheme.typography.bodyMedium)
                                        Text("Trazar Ruta ➔", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Minimized Fuel Pump Button (⛽) for Gas Station List Card
        AnimatedVisibility(
            visible = isStationsCardMinimized,
            enter = fadeIn() + slideInVertically(),
            exit = fadeOut() + slideOutVertically(),
            modifier = Modifier
                .padding(bottom = 24.dp, start = 16.dp)
                .align(Alignment.BottomStart)
        ) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                modifier = Modifier.clickable {
                    isStationsCardMinimized = false
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("⛽", style = MaterialTheme.typography.titleMedium)
                    Text("Gasolineras (${displayStations.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Expanded Bottom Gas Station Summary Card on Map (Route mode OR Nearby gasolineras_cercanas mode)
        AnimatedVisibility(
            visible = !isStationsCardMinimized,
            enter = fadeIn() + slideInVertically(),
            exit = fadeOut() + slideOutVertically(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 88.dp)
                .align(Alignment.BottomCenter)
        ) {
            val cheapestStation = displayStations.minByOrNull { it.effectivePrice }
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isStationsCardMinimized = true },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (destinationName != null) {
                            Text("🗺️ Ruta a $destinationName", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        } else {
                            Text("⛽ Gasolineras Cercanas (${nearbyRadiusKm.toInt()} km)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                if (destinationName != null) "🟢 Ruta Activa" else "📍 Sin Destino",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            // Prominent Minimize Button (➖)
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                modifier = Modifier.clickable { isStationsCardMinimized = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text("➖", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    if (selectedStopStation != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp))
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "📍 Parada en: ${selectedStopStation!!.station.name} (${selectedStopStation!!.effectivePrice.formatPrice()})",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            TextButton(onClick = { selectedStopStation = null }) {
                                Text("❌ Quitar Parada")
                            }
                        }
                    }

                    Text(
                        if (destinationName != null)
                            "Gasolineras más baratas por tramos de 20 km & Marcas Preferidas (${displayStations.size} seleccionadas):"
                        else
                            "Ordenadas por precio efectivo (Carburante: ${vehicle.fuel.displayName} - ${displayStations.size} encontradas):",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )

                    // Scrollable Container displaying ALL stations inside gasolineras_cercanas radius (no hardcoded limit!)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 250.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        displayStations.forEach { item ->
                            val isSelectedStop = selectedStopStation?.station?.id == item.station.id
                            val isPreferred = vehicle.preferredBrands.any { it.equals(item.station.brandSlug, ignoreCase = true) } ||
                                    vehicle.loyaltyDiscounts.any { it.brandSlug.equals(item.station.brandSlug, ignoreCase = true) }

                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelectedStop) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    // Line 1: Station Info (Name, Brand, Preferred Badge, Prices & Leg)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(
                                                    item.station.name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                if (isPreferred) {
                                                    Text("🏷️ Preferida", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                                }
                                            }
                                            Text(
                                                "Precio: ${item.effectivePrice.formatPrice()} (Surtidor: ${item.pumpPrice.formatPrice()}) | Desvío: ${item.detourKm} km",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                    }

                                    // Line 2 (Row BELOW station info): Add or Remove Stop Button Option
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (isSelectedStop) {
                                            TextButton(
                                                onClick = { selectedStopStation = null },
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                Text("❌ Quitar Parada de la Ruta", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                                            }
                                        } else {
                                            TextButton(
                                                onClick = { selectedStopStation = item },
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                Text("➕ Añadir Parada a la Ruta", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (cheapestStation != null) {
                        Text(
                            "Mejor oferta en zona: ${cheapestStation.station.name} (${cheapestStation.effectivePrice.formatPrice()})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Atribución:", style = MaterialTheme.typography.bodySmall)
                        Text(meta.attribution, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }

        // Floating Action Button for Car Autonomy (🚗)
        FloatingActionButton(
            onClick = { showAutonomyDialog = true },
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier
                .padding(bottom = 24.dp, end = 16.dp)
                .align(Alignment.BottomEnd)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("🚗", style = MaterialTheme.typography.titleLarge)
                Text(
                    "${tripAlertState?.effectiveRemainingKm?.toInt() ?: vehicle.maxRangeKm.toInt()} km",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    // Dialog for Quick Autonomy Selector
    if (showAutonomyDialog) {
        AlertDialog(
            onDismissRequest = { showAutonomyDialog = false },
            title = {
                Text("🚗 Control de Autonomía Restante")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Combustible: ${vehicle.fuel.displayName}", style = MaterialTheme.typography.bodyMedium)
                    Text("Reserva de seguridad: ${vehicle.reserveKm} km", style = MaterialTheme.typography.bodyMedium)

                    OutlinedTextField(
                        value = inputAutonomyText,
                        onValueChange = { inputAutonomyText = it },
                        label = { Text("Autonomía Restante (km)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        inputAutonomyText.toDoubleOrNull()?.let { km ->
                            onConfirmAutonomy(km)
                        }
                        showAutonomyDialog = false
                    }
                ) {
                    Text("Actualizar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAutonomyDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}
