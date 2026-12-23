package com.ahorroruta.car

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.ahorroruta.api.GasolineRepository
import com.ahorroruta.model.FuelType
import com.ahorroruta.model.StationScore
import com.ahorroruta.model.Vehicle
import com.ahorroruta.scoring.RoutePolylineEvaluator
import com.ahorroruta.scoring.ScoreEngine
import com.ahorroruta.storage.LocalFileStorage
import com.ahorroruta.util.formatPrice
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class AhorroRutaCarAppService : CarAppService() {

    override fun createHostValidator(): HostValidator {
        return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    }

    override fun onCreateSession(): Session {
        return AhorroRutaSession()
    }
}

class AhorroRutaSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen {
        return PoiListScreen(carContext)
    }
}

@SuppressLint("MissingPermission")
class PoiListScreen(carContext: CarContext) : Screen(carContext) {

    private val storage = LocalFileStorage(carContext)
    private val repository = GasolineRepository(initialCache = storage.loadGasStationsCache())
    private val locationClient = LocationServices.getFusedLocationProviderClient(carContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var isLoading = true
    private var dataWarning: String? = null
    private var scores: List<StationScore> = emptyList()
    private var vehicle: Vehicle = Vehicle()

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                scope.cancel()
            }
        })
        loadData()
    }

    private fun loadData() {
        isLoading = true
        invalidate()

        scope.launch {
            val stored = storage.loadVehicles()
            vehicle = stored?.second ?: stored?.first?.firstOrNull() ?: Vehicle(
                fuel = FuelType.GASOLINE_95,
                maxRangeKm = 600.0,
                reserveKm = 50.0
            )
            val discounts = storage.loadDiscounts()
            if (discounts != null) {
                vehicle = vehicle.copy(loyaltyDiscounts = discounts)
            }

            val loc = fetchLocation()
            val userLat = loc?.latitude ?: 40.485
            val userLng = loc?.longitude ?: -3.362

            try {
                val result = repository.getNearbyStations(
                    latitude = userLat,
                    longitude = userLng,
                    fuel = vehicle.fuel,
                    forceRefresh = true,
                    radiusKm = storage.loadUserPreferences().gasolineras_cercanas.coerceIn(1.0, 50.0),
                    offerBrands = vehicle.offerBrandSlugs()
                )
                dataWarning = if (result.isStale) "⚠️ Datos desactualizados" else null

                val candidates = RoutePolylineEvaluator.evaluateNearbyCandidates(
                    latitude = userLat,
                    longitude = userLng,
                    fetchedStations = result.stations,
                    radiusKm = storage.loadUserPreferences().gasolineras_cercanas.coerceIn(1.0, 50.0)
                )

                val engine = ScoreEngine()
                scores = engine.calculateScores(
                    candidates = candidates,
                    vehicle = vehicle,
                    initialRangeKm = vehicle.maxRangeKm,
                    distanceDrivenKm = 0.0
                ).take(12) // Car App list limits
            } catch (_: Exception) {
                dataWarning = "⚠️ Error de red"
                val cached = storage.loadGasStationsCache()?.takeIf { it.fuelSlug == vehicle.fuel.slug }
                if (cached != null) {
                    val candidates = RoutePolylineEvaluator.evaluateNearbyCandidates(
                        latitude = userLat,
                        longitude = userLng,
                        fetchedStations = cached.stations,
                        radiusKm = storage.loadUserPreferences().gasolineras_cercanas.coerceIn(1.0, 50.0)
                    )
                    scores = ScoreEngine().calculateScores(candidates, vehicle, vehicle.maxRangeKm, 0.0).take(12)
                }
            } finally {
                isLoading = false
                invalidate()
            }
        }
    }

    private suspend fun fetchLocation(): LatLng? = suspendCancellableCoroutine { continuation ->
        if (ContextCompat.checkSelfPermission(carContext, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(carContext, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            continuation.resume(null)
            return@suspendCancellableCoroutine
        }

        try {
            locationClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token)
                .addOnSuccessListener { loc ->
                    continuation.resume(loc?.let { LatLng(it.latitude, it.longitude) })
                }
                .addOnFailureListener {
                    continuation.resume(null)
                }
        } catch (_: SecurityException) {
            continuation.resume(null)
        }
    }

    override fun onGetTemplate(): Template {
        val headerTitle = if (dataWarning != null) "AhorroRuta ($dataWarning)" else "AhorroRuta - Gasolineras Cercanas"
        val header = Header.Builder()
            .setTitle(headerTitle)
            .setStartHeaderAction(Action.APP_ICON)
            .build()

        if (isLoading) {
            return ListTemplate.Builder()
                .setHeader(header)
                .setLoading(true)
                .build()
        }

        if (scores.isEmpty()) {
            val emptyList = ItemList.Builder()
                .setNoItemsMessage("No se encontraron gasolineras cercanas")
                .build()

            return ListTemplate.Builder()
                .setHeader(header)
                .setSingleList(emptyList)
                .build()
        }

        val itemListBuilder = ItemList.Builder()

        scores.forEach { item ->
            val title = "${item.station.name} (${item.effectivePrice.formatPrice()})"
            val offerText = if (item.applicableDiscount > 0.0) " 🏷️ Oferta" else ""
            val subText = "Surtidor: ${item.pumpPrice.formatPrice()}$offerText | Desvío: ${item.detourKm} km | ${item.station.address}"

            val row = Row.Builder()
                .setTitle(title)
                .addText(subText)
                .setOnClickListener {
                    val uri = "geo:${item.station.latitude},${item.station.longitude}?q=${item.station.latitude},${item.station.longitude}(${item.station.name})".toUri()
                    val intent = Intent(Intent.ACTION_VIEW, uri)
                    carContext.startCarApp(intent)
                }
                .build()

            itemListBuilder.addItem(row)
        }

        return ListTemplate.Builder()
            .setHeader(header)
            .setSingleList(itemListBuilder.build())
            .build()
    }
}
