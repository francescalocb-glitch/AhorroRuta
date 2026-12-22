package com.example.ahorroruta.car

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.ahorroruta.api.GasolineRepository
import com.ahorroruta.model.StationScore
import com.ahorroruta.model.Vehicle
import com.ahorroruta.scoring.RoutePolylineEvaluator
import com.ahorroruta.scoring.ScoreEngine
import com.ahorroruta.util.formatPrice
import com.example.ahorroruta.storage.LocalFileStorage
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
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

/** Gasolineras reales cercanas, con el vehículo, las ofertas y el radio guardados en el teléfono. */
class PoiListScreen(carContext: CarContext) : Screen(carContext) {

    private val storage = LocalFileStorage(carContext)
    private val repository = GasolineRepository(initialCache = storage.loadGasStationsCache())
    private val locationClient = LocationServices.getFusedLocationProviderClient(carContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var loadJob: Job? = null
    private var isLoading = true
    private var isStale = false
    private var message = ""
    private var scores: List<StationScore> = emptyList()

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                scope.cancel()
            }
        })
        load()
    }

    private fun load() {
        loadJob?.cancel()
        isLoading = true
        loadJob = scope.launch {
            scores = emptyList()
            isStale = false
            try {
                val location = currentLocation()
                if (location == null) {
                    message = "Sin ubicación. Abre AhorroRuta en el teléfono y concede el permiso."
                } else {
                    val (lat, lng) = location
                    // Se leen en cada carga para recoger los cambios hechos en el teléfono
                    var vehicle = storage.loadVehicles()?.second ?: Vehicle()
                    storage.loadDiscounts()?.let { vehicle = vehicle.copy(loyaltyDiscounts = it) }
                    val radiusKm = storage.loadUserPreferences().gasolinerasCercanas.coerceIn(1.0, 50.0)

                    val result = repository.getNearbyStations(lat, lng, vehicle.fuel, forceRefresh = true)
                    isStale = result.isStale
                    val candidates = RoutePolylineEvaluator.evaluateNearbyCandidates(lat, lng, result.stations, radiusKm)
                    scores = ScoreEngine().calculateScores(candidates, vehicle).sortedBy { it.effectivePrice }
                    message = "No hay gasolineras en el radio configurado."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "No se pudieron cargar las gasolineras. Revisa la conexión."
            }
            isLoading = false
            invalidate()
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(): Pair<Double, Double>? {
        val granted = listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ).any { carContext.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        if (!granted) return null

        val current = withTimeoutOrNull(10_000L) {
            suspendCancellableCoroutine<Pair<Double, Double>?> { continuation ->
                val token = CancellationTokenSource()
                continuation.invokeOnCancellation { token.cancel() }
                locationClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, token.token)
                    .addOnCompleteListener { task ->
                        val loc = if (task.isSuccessful) task.result else null
                        if (continuation.isActive) continuation.resume(loc?.let { it.latitude to it.longitude })
                    }
            }
        }
        return current ?: suspendCancellableCoroutine { continuation ->
            locationClient.lastLocation.addOnCompleteListener { task ->
                val loc = if (task.isSuccessful) task.result else null
                if (continuation.isActive) continuation.resume(loc?.let { it.latitude to it.longitude })
            }
        }
    }

    override fun onGetTemplate(): Template {
        val builder = ListTemplate.Builder()
            .setTitle(if (isStale) "AhorroRuta - Precios sin actualizar" else "AhorroRuta - Gasolineras cercanas")
            .setHeaderAction(Action.APP_ICON)

        if (isLoading) return builder.setLoading(true).build()

        val maxRows = if (carContext.carAppApiLevel >= 2) {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        } else {
            6
        }

        val items = ItemList.Builder().setNoItemsMessage(message)
        scores.take(maxRows).forEach { item ->
            val offer = if (item.applicableDiscount > 0.0) " | Oferta" else ""
            items.addItem(
                Row.Builder()
                    .setTitle(item.station.name.ifBlank { item.station.brand.ifBlank { "Gasolinera" } })
                    .addText("${item.effectivePrice.formatPrice()} | A ${item.detourKm} km$offer")
                    .setOnClickListener { navigateTo(item) }
                    .build()
            )
        }

        val refresh = Action.Builder()
            .setTitle("Actualizar")
            .setOnClickListener {
                load()
                invalidate()
            }
            .build()

        return builder
            .setSingleList(items.build())
            .setActionStrip(ActionStrip.Builder().addAction(refresh).build())
            .build()
    }

    private fun navigateTo(item: StationScore) {
        val uri = Uri.parse("geo:${item.station.latitude},${item.station.longitude}")
        carContext.startCarApp(Intent(CarContext.ACTION_NAVIGATE, uri))
    }
}
