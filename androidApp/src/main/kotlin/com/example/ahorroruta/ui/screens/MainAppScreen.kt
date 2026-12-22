package com.example.ahorroruta.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ahorroruta.api.ApiMetaDto
import com.ahorroruta.api.GasolineRepository
import com.ahorroruta.api.RoutesApiClient
import com.ahorroruta.autonomy.TripAlertStateMachine
import com.ahorroruta.model.CityLocation
import com.ahorroruta.model.DEFAULT_VEHICLE_ID
import com.ahorroruta.model.FuelType
import com.ahorroruta.model.Vehicle
import com.ahorroruta.scoring.RoutePolylineEvaluator
import com.ahorroruta.scoring.ScoreEngine
import com.example.ahorroruta.storage.LocalFileStorage
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.maps.android.PolyUtil
import kotlin.coroutines.cancellation.CancellationException

private enum class LocationState { PENDING, AVAILABLE, UNAVAILABLE }

@SuppressLint("MissingPermission")
@Composable
fun MainAppScreen(
    mapsApiKey: String = ""
) {
    val context = LocalContext.current
    val fileStorage = remember { LocalFileStorage(context) }
    val gasolineRepository = remember { GasolineRepository(initialCache = fileStorage.loadGasStationsCache()) }

    var currentDeviceLocation by remember { mutableStateOf<LatLng?>(null) }
    var locationState by remember { mutableStateOf(LocationState.PENDING) }
    var hasLocationPermission by remember { mutableStateOf(false) }

    val fusedLocationClient = remember {
        LocationServices.getFusedLocationProviderClient(context)
    }

    // Única fuente de ubicación de la app: la comparten el mapa y las consultas de gasolineras.
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[android.Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[android.Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = granted
        if (!granted) {
            locationState = if (currentDeviceLocation != null) LocationState.AVAILABLE else LocationState.UNAVAILABLE
        } else {
            if (currentDeviceLocation == null) locationState = LocationState.PENDING
            requestDeviceLocation(context, fusedLocationClient) { location ->
                if (location != null) currentDeviceLocation = location
                locationState = if (currentDeviceLocation != null) LocationState.AVAILABLE else LocationState.UNAVAILABLE
            }
        }
    }

    val requestLocationPermission: () -> Unit = {
        permissionLauncher.launch(
            arrayOf(
                android.Manifest.permission.ACCESS_FINE_LOCATION,
                android.Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    LaunchedEffect(Unit) {
        requestLocationPermission()
    }

    // Default tab = 0 (MapHomeScreen - Mapa Principal 100%)
    var selectedTab by remember { mutableIntStateOf(0) }
    var activeSearchQuery by remember { mutableStateOf("") }
    var selectedDestinationCity by remember { mutableStateOf<CityLocation?>(null) }

    // Hoisted Destination State so route and destination persist across tabs
    var activeDestinationName by remember { mutableStateOf<String?>(null) }
    var activeDestinationLatLng by remember { mutableStateOf<LatLng?>(null) }

    val defaultInitialVehicle = remember {
        Vehicle(
            id = DEFAULT_VEHICLE_ID,
            name = "Mi Vehículo",
            licensePlate = "",
            fuel = FuelType.GASOLINE_95,
            maxRangeKm = 600.0,
            reserveKm = 50.0
        )
    }

    // Synchronously load from physical device disk storage during initial composition
    val initialStoredVehicles = remember { fileStorage.loadVehicles() }
    var savedVehicles by remember {
        mutableStateOf(initialStoredVehicles?.first ?: listOf(defaultInitialVehicle))
    }
    var vehicle by remember {
        mutableStateOf(initialStoredVehicles?.second ?: savedVehicles.first())
    }

    var userPrefs by remember { mutableStateOf(fileStorage.loadUserPreferences()) }
    val nearbyRadiusKm = userPrefs.gasolineras_cercanas.coerceIn(1.0, 50.0)

    var fetchedRealStations by remember {
        mutableStateOf(gasolineRepository.getCachedData()?.stations ?: emptyList())
    }
    var meta by remember {
        mutableStateOf(gasolineRepository.getCachedData()?.meta ?: ApiMetaDto(lastUpdated = "preciosgasolina.es API"))
    }

    LaunchedEffect(Unit) {
        if (initialStoredVehicles == null) {
            fileStorage.saveVehicles(savedVehicles, vehicle.name)
        }

        val storedDiscounts = fileStorage.loadDiscounts()
        if (storedDiscounts != null) {
            vehicle = vehicle.copy(loyaltyDiscounts = storedDiscounts)
        } else {
            fileStorage.saveDiscounts(vehicle.loyaltyDiscounts)
        }
    }

    val alertStateMachine = remember { TripAlertStateMachine().apply { startTrip(400.0, vehicle.maxRangeKm) } }
    var tripState by remember { mutableStateOf(alertStateMachine.state) }

    // Ruta real de conducción (Google Routes). Se pide una sola vez por origen/destino y se
    // comparte con el mapa para no pagar dos veces la misma consulta. Vacía = sin ruta real.
    val routesApiClient = remember { RoutesApiClient() }
    var realRoutePoints by remember { mutableStateOf<List<LatLng>>(emptyList()) }
    // (origen, destino) para los que ya se intentó obtener la ruta real, con éxito o no. Permite a la
    // descarga de gasolineras esperar a la ruta definitiva en vez de consultar dos veces.
    var resolvedRouteFor by remember { mutableStateOf<Pair<LatLng?, LatLng>?>(null) }

    LaunchedEffect(activeDestinationLatLng, currentDeviceLocation, locationState, mapsApiKey) {
        val dest = activeDestinationLatLng
        val deviceLocation = currentDeviceLocation
        // Se vacía primero para no evaluar gasolineras contra la ruta de un destino anterior.
        realRoutePoints = emptyList()
        if (dest == null) return@LaunchedEffect
        // Se espera a saber si hay ubicación para no pedir la ruta primero desde la posición por defecto y luego otra vez.
        if (locationState == LocationState.PENDING) return@LaunchedEffect

        val origin = deviceLocation ?: LatLng(40.485, -3.362)
        val encoded = routesApiClient.computeRoutePolyline(
            originLat = origin.latitude,
            originLng = origin.longitude,
            destLat = dest.latitude,
            destLng = dest.longitude,
            apiKey = mapsApiKey
        )
        realRoutePoints = if (encoded.isNullOrBlank()) {
            emptyList()
        } else {
            try {
                PolyUtil.decode(encoded)
            } catch (_: IllegalArgumentException) {
                emptyList()
            }
        }
        resolvedRouteFor = deviceLocation to dest
    }

    // Polilínea usada para evaluar gasolineras: la ruta real si está disponible; si no
    // (sin clave, sin red o error de la API), línea recta origen-destino como respaldo.
    val routePolylinePoints = remember(activeDestinationLatLng, currentDeviceLocation, realRoutePoints) {
        val dest = activeDestinationLatLng
        val origin = currentDeviceLocation ?: LatLng(40.485, -3.362)
        when {
            dest == null -> emptyList()
            realRoutePoints.size >= 2 -> RoutePolylineEvaluator.thinRoute(
                realRoutePoints.map { it.latitude to it.longitude }
            )
            else -> RoutePolylineEvaluator.generateRoutePolyline(
                originLat = origin.latitude,
                originLng = origin.longitude,
                destLat = dest.latitude,
                destLng = dest.longitude,
                stepKm = 20.0
            )
        }
    }

    var dataWarning by remember { mutableStateOf<String?>(null) }

    // Descarga de gasolineras: con destino, a lo largo de toda la ruta (varias consultas repartidas
    // sobre la polilínea); sin destino, alrededor de la posición actual.
    LaunchedEffect(currentDeviceLocation, locationState, activeDestinationLatLng, resolvedRouteFor, routePolylinePoints, vehicle.fuel) {
        val dest = activeDestinationLatLng

        // Sin ubicación conocida no se consultan "gasolineras cercanas": antes se usaba Alcalá de Henares
        // por defecto sin avisar. La app muestra un aviso con opción de reintentar.
        if (locationState == LocationState.PENDING) return@LaunchedEffect
        if (dest == null && currentDeviceLocation == null) return@LaunchedEffect
        val origin = currentDeviceLocation ?: LatLng(40.485, -3.362)

        // Con destino, se espera a que la ruta de este origen/destino esté resuelta: así no se
        // consulta primero contra la línea recta provisional y luego otra vez contra la real.
        if (dest != null && resolvedRouteFor != (currentDeviceLocation to dest)) return@LaunchedEffect

        try {
            val result = if (dest != null && routePolylinePoints.size >= 2) {
                gasolineRepository.getStationsAlongRoute(routePolylinePoints, vehicle.fuel)
            } else {
                gasolineRepository.getNearbyStations(
                    latitude = origin.latitude,
                    longitude = origin.longitude,
                    fuel = vehicle.fuel,
                    forceRefresh = true
                )
            }

            fetchedRealStations = result.stations
            meta = result.meta
            fileStorage.saveGasStationsCache(result)
            dataWarning = when {
                result.isStale -> "⚠️ Sin respuesta de la API: los precios pueden estar desactualizados"
                result.failedQueries > 0 -> "⚠️ Fallaron algunas consultas: puede haber tramos sin gasolineras"
                else -> null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Fallback to disk cache if network fails
            dataWarning = "⚠️ No se pudieron actualizar las gasolineras: los datos pueden estar desactualizados"
            val diskCache = fileStorage.loadGasStationsCache()?.takeIf { it.fuelSlug == vehicle.fuel.slug }
            fetchedRealStations = diskCache?.stations ?: emptyList()
            diskCache?.let { meta = it.meta }
        }
    }

    // Evaluate candidate gas stations strictly along the active route polyline or surrounding area using REAL API data
    val dynamicCandidates = remember(
        routePolylinePoints,
        fetchedRealStations,
        activeDestinationLatLng,
        currentDeviceLocation,
        nearbyRadiusKm
    ) {
        if (activeDestinationLatLng != null) {
            RoutePolylineEvaluator.evaluateCandidatesAlongRoute(routePolylinePoints, fetchedRealStations)
        } else {
            val origin = currentDeviceLocation
            if (origin == null) {
                emptyList()
            } else {
                RoutePolylineEvaluator.evaluateNearbyCandidates(
                    latitude = origin.latitude,
                    longitude = origin.longitude,
                    fetchedStations = fetchedRealStations,
                    radiusKm = nearbyRadiusKm
                )
            }
        }
    }

    val scoreEngine = remember { ScoreEngine() }
    val scores = remember(dynamicCandidates, vehicle, tripState) {
        scoreEngine.calculateScores(
            candidates = dynamicCandidates,
            vehicle = vehicle,
            initialRangeKm = tripState?.initialRangeKm ?: vehicle.maxRangeKm,
            distanceDrivenKm = tripState?.distanceDrivenKm ?: 0.0
        )
    }

    // Select the TOP 2 cheapest gas stations per 20 km route segment
    val cheapestSegmentStations = remember(scores, dynamicCandidates, vehicle, activeDestinationLatLng) {
        if (activeDestinationLatLng != null) {
            scoreEngine.selectTop2CheapestPerSegment(scores, dynamicCandidates, segmentSizeKm = 20.0, topCountPerSegment = 2)
        } else {
            scores.sortedBy { it.effectivePrice }
        }
    }

    val routeTotalKm = remember(routePolylinePoints) {
        RoutePolylineEvaluator.routeLengthKm(routePolylinePoints)
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Text("📍") },
                    label = { Text("Mapa") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Text("🗺️") },
                    label = { Text("Planificador") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Text("🚗") },
                    label = { Text("Garaje") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Text("🏷️") },
                    label = { Text("Ofertas") }
                )
            }
        }
    ) { paddingValues: PaddingValues ->
        Column(modifier = Modifier.padding(paddingValues)) {
            // Avisos fijos: no se pueden cerrar y desaparecen cuando el problema se resuelve.
            if (vehicle.isDefault && selectedTab != 2) {
                NoticeBanner(
                    text = "⚙️ Configura el vehículo en Garaje",
                    actionLabel = "Ir al Garaje",
                    onAction = { selectedTab = 2 }
                )
            }
            if (selectedTab == 0 && activeDestinationLatLng == null) {
                when (locationState) {
                    LocationState.PENDING -> NoticeBanner(text = "📍 Obteniendo tu ubicación…")
                    LocationState.UNAVAILABLE -> NoticeBanner(
                        text = "📍 No se pudo obtener tu ubicación. Activa la ubicación y concede el permiso para ver las gasolineras cercanas.",
                        actionLabel = "Reintentar",
                        onAction = requestLocationPermission
                    )
                    LocationState.AVAILABLE -> Unit
                }
            }

            if (selectedTab <= 1) {
                dataWarning?.let { NoticeBanner(text = it) }
                val dest = activeDestinationLatLng
                if (dest != null && resolvedRouteFor == (currentDeviceLocation to dest) && realRoutePoints.size < 2) {
                    NoticeBanner(text = "⚠️ No se pudo calcular la ruta por carretera: se usa una línea recta y los resultados no son fiables")
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                when (selectedTab) {
                    0 -> MapHomeScreen(
                        vehicle = vehicle,
                        scores = cheapestSegmentStations,
                        routeTotalKm = routeTotalKm,
                        tripAlertState = tripState,
                        meta = meta,
                        mapsApiKey = mapsApiKey,
                        activeDestinationName = activeDestinationName,
                        activeDestinationLatLng = activeDestinationLatLng,
                        baseRoutePoints = realRoutePoints,
                        userLocation = currentDeviceLocation,
                        hasLocationPermission = hasLocationPermission,
                        nearbyRadiusKm = nearbyRadiusKm,
                        onConfirmAutonomy = { km ->
                            tripState = alertStateMachine.updateAutonomy(km)
                        },
                        onSelectDestinationRoute = { destinationName, latLng ->
                            if (destinationName.isBlank() || latLng == null) {
                                activeDestinationName = null
                                activeDestinationLatLng = null
                                activeSearchQuery = ""
                            } else {
                                activeDestinationName = destinationName
                                activeDestinationLatLng = latLng
                                activeSearchQuery = destinationName
                                tripState = alertStateMachine.startTrip(35.0, vehicle.maxRangeKm)
                            }
                            selectedTab = 0
                        }
                    )
                    1 -> RoutePlannerScreen(
                        vehicle = vehicle,
                        scores = cheapestSegmentStations,
                        routeTotalKm = routeTotalKm,
                        meta = meta,
                        tripAlertState = tripState,
                        initialSearchQuery = activeSearchQuery.ifBlank { activeDestinationName ?: "" },
                        mapsApiKey = mapsApiKey,
                        onUserPrefsChanged = { userPrefs = it },
                        onConfirmAutonomy = { km ->
                            tripState = alertStateMachine.updateAutonomy(km)
                        },
                        onDismissAlert = {
                            tripState = alertStateMachine.suppressAlert()
                        },
                        onSelectCityDestination = { city ->
                            if (city == null || city.name.isBlank()) {
                                activeDestinationName = null
                                activeDestinationLatLng = null
                                activeSearchQuery = ""
                                selectedDestinationCity = null
                            } else {
                                val latLng = LatLng(city.latitude, city.longitude)
                                activeDestinationName = city.name
                                activeDestinationLatLng = latLng
                                activeSearchQuery = city.name
                                selectedDestinationCity = city
                                tripState = alertStateMachine.startTrip(35.0, vehicle.maxRangeKm)
                            }
                        }
                    )
                    2 -> GarageScreen(
                        activeVehicle = vehicle,
                        savedVehicles = savedVehicles,
                        onSelectActiveVehicle = { selected ->
                            vehicle = selected
                            fileStorage.saveVehicles(savedVehicles, selected.name)
                        },
                        onSaveVehicle = { updated ->
                            val saved = if (updated.isDefault) {
                                updated.copy(id = "veh_" + java.util.UUID.randomUUID().toString().take(8))
                            } else {
                                updated
                            }
                            vehicle = saved
                            val index = savedVehicles.indexOfFirst { it.id == updated.id }
                            val updatedList = if (index >= 0) {
                                savedVehicles.toMutableList().apply { set(index, saved) }
                            } else {
                                savedVehicles + saved
                            }
                            savedVehicles = updatedList
                            fileStorage.saveVehicles(updatedList, saved.name)
                        },
                        onDeleteVehicle = { toDelete ->
                            val updatedList = savedVehicles.filter { it.id != toDelete.id }
                            if (updatedList.isEmpty()) {
                                savedVehicles = listOf(defaultInitialVehicle)
                                vehicle = defaultInitialVehicle
                                fileStorage.saveVehicles(savedVehicles, vehicle.name)
                            } else {
                                savedVehicles = updatedList
                                if (vehicle.id == toDelete.id) {
                                    vehicle = updatedList.first()
                                }
                                fileStorage.saveVehicles(updatedList, vehicle.name)
                            }
                        }
                    )
                    3 -> LoyaltyScreen(
                        vehicle = vehicle,
                        onVehicleUpdated = { updatedVehicle ->
                            vehicle = updatedVehicle
                            fileStorage.saveDiscounts(updatedVehicle.loyaltyDiscounts)
                        }
                    )
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
private fun requestDeviceLocation(
    context: Context,
    client: FusedLocationProviderClient,
    onResult: (LatLng?) -> Unit
) {
    fun systemFallback() {
        val last = try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        } catch (_: SecurityException) {
            null
        }
        onResult(last?.let { LatLng(it.latitude, it.longitude) })
    }

    fun lastKnown() {
        client.lastLocation
            .addOnSuccessListener { loc ->
                if (loc != null) onResult(LatLng(loc.latitude, loc.longitude)) else systemFallback()
            }
            .addOnFailureListener { systemFallback() }
    }

    try {
        client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token)
            .addOnSuccessListener { loc ->
                if (loc != null) onResult(LatLng(loc.latitude, loc.longitude)) else lastKnown()
            }
            .addOnFailureListener { lastKnown() }
    } catch (_: SecurityException) {
        onResult(null)
    }
}

@Composable
private fun NoticeBanner(
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}
