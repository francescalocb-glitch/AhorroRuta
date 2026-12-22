package com.example.ahorroruta.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.ahorroruta.api.ApiMetaDto
import com.ahorroruta.api.GasolineRepository
import com.ahorroruta.api.RoutesApiClient
import com.ahorroruta.autonomy.TripAlertStateMachine
import com.ahorroruta.model.CityLocation
import com.ahorroruta.model.FuelType
import com.ahorroruta.model.Vehicle
import com.ahorroruta.scoring.RoutePolylineEvaluator
import com.ahorroruta.scoring.ScoreEngine
import com.example.ahorroruta.storage.LocalFileStorage
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.PolyUtil
import kotlin.coroutines.cancellation.CancellationException

@SuppressLint("MissingPermission")
@Composable
fun MainAppScreen(
    mapsApiKey: String = ""
) {
    val context = LocalContext.current
    val fileStorage = remember { LocalFileStorage(context) }
    val gasolineRepository = remember { GasolineRepository() }

    var currentDeviceLocation by remember { mutableStateOf<LatLng?>(null) }

    val fusedLocationClient = remember {
        LocationServices.getFusedLocationProviderClient(context)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[android.Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[android.Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            try {
                fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                    if (location != null) {
                        currentDeviceLocation = LatLng(location.latitude, location.longitude)
                    }
                }
            } catch (_: Exception) {
                try {
                    val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                    val lastLoc = locationManager?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                        ?: locationManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                    if (lastLoc != null) {
                        currentDeviceLocation = LatLng(lastLoc.latitude, lastLoc.longitude)
                    }
                } catch (_: Exception) {}
            }
        }
    }

    LaunchedEffect(Unit) {
        permissionLauncher.launch(
            arrayOf(
                android.Manifest.permission.ACCESS_FINE_LOCATION,
                android.Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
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
            id = "veh_default",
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

    LaunchedEffect(activeDestinationLatLng, currentDeviceLocation, mapsApiKey) {
        val dest = activeDestinationLatLng
        val deviceLocation = currentDeviceLocation
        // Se vacía primero para no evaluar gasolineras contra la ruta de un destino anterior.
        realRoutePoints = emptyList()
        if (dest == null) return@LaunchedEffect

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

    // Descarga de gasolineras: con destino, a lo largo de toda la ruta (varias consultas repartidas
    // sobre la polilínea); sin destino, alrededor de la posición actual.
    LaunchedEffect(currentDeviceLocation, activeDestinationLatLng, resolvedRouteFor, routePolylinePoints, vehicle.fuel) {
        val dest = activeDestinationLatLng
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
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Fallback to disk cache if network fails
            fileStorage.loadGasStationsCache()?.let { diskCache ->
                fetchedRealStations = diskCache.stations
                meta = diskCache.meta
            }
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
            val origin = currentDeviceLocation ?: LatLng(40.485, -3.362)
            RoutePolylineEvaluator.evaluateNearbyCandidates(
                latitude = origin.latitude,
                longitude = origin.longitude,
                fetchedStations = fetchedRealStations,
                radiusKm = nearbyRadiusKm
            )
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
            // Sin destino la lista se muestra "ordenada por precio efectivo" (así lo indica la pantalla);
            // calculateScores devuelve por puntuación total, así que se reordena aquí.
            scores.sortedBy { it.effectivePrice }
        }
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
        Box(modifier = Modifier.padding(paddingValues)) {
            when (selectedTab) {
                0 -> MapHomeScreen(
                    vehicle = vehicle,
                    scores = cheapestSegmentStations,
                    tripAlertState = tripState,
                    meta = meta,
                    mapsApiKey = mapsApiKey,
                    activeDestinationName = activeDestinationName,
                    activeDestinationLatLng = activeDestinationLatLng,
                    baseRoutePoints = realRoutePoints,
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
                    meta = meta,
                    tripAlertState = tripState,
                    initialSearchQuery = activeSearchQuery.ifBlank { activeDestinationName ?: "" },
                    mapsApiKey = mapsApiKey,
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
                        vehicle = updated
                        val index = savedVehicles.indexOfFirst { it.id == updated.id }
                        val updatedList = if (index >= 0) {
                            savedVehicles.toMutableList().apply { set(index, updated) }
                        } else {
                            savedVehicles + updated
                        }
                        savedVehicles = updatedList
                        fileStorage.saveVehicles(updatedList, updated.name)
                    },
                    onDeleteVehicle = { toDelete ->
                        val updatedList = savedVehicles.filter { it.id != toDelete.id }
                        savedVehicles = updatedList
                        if (vehicle.id == toDelete.id && updatedList.isNotEmpty()) {
                            vehicle = updatedList.first()
                        }
                        fileStorage.saveVehicles(updatedList, vehicle.name)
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
