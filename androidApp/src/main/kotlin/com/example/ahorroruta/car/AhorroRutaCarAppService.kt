package com.example.ahorroruta.car

import android.content.Intent
import android.net.Uri
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import com.ahorroruta.autonomy.TripAlertStateMachine
import com.ahorroruta.model.FuelType
import com.ahorroruta.model.GasStation
import com.ahorroruta.model.LoyaltyDiscount
import com.ahorroruta.model.StationLeg
import com.ahorroruta.model.Vehicle
import com.ahorroruta.scoring.ScoreEngine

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

class PoiListScreen(carContext: CarContext) : Screen(carContext) {

    private val vehicle = Vehicle(
        fuel = FuelType.GASOLINE_95,
        maxRangeKm = 600.0,
        reserveKm = 50.0,
        preferredBrands = listOf("repsol", "galp"),
        loyaltyDiscounts = listOf(
            LoyaltyDiscount("repsol", listOf(FuelType.GASOLINE_95), discountEurL = 0.36),
            LoyaltyDiscount("galp", listOf(FuelType.GASOLINE_95), discountEurL = 0.05)
        )
    )

    private val tripStateMachine = TripAlertStateMachine().apply { startTrip(400.0, vehicle.maxRangeKm) }

    private val mockStations = listOf(
        GasStation("1", "Repsol Alcala", "Repsol", "repsol", "Av. Complutense 20", 40.485, -3.362, mapOf(FuelType.GASOLINE_95 to 1.62, FuelType.DIESEL to 1.50)),
        GasStation("2", "Galp M-30", "Galp", "galp", "Autovia M-30 km 14", 40.430, -3.660, mapOf(FuelType.GASOLINE_95 to 1.58, FuelType.DIESEL to 1.48)),
        GasStation("3", "Plenoil San Fernando", "Plenoil", "plenoil", "Poligono Henares", 40.460, -3.520, mapOf(FuelType.GASOLINE_95 to 1.42, FuelType.DIESEL to 1.34)),
        GasStation("4", "Shell Atocha", "Shell", "shell", "Paseo Infanta Isabel", 40.407, -3.689, mapOf(FuelType.GASOLINE_95 to 1.64, FuelType.DIESEL to 1.52))
    )

    private val candidates = listOf(
        ScoreEngine.Candidate(mockStations[0], StationLeg.ORIGIN, detourKm = 0.8, distanceAlongRouteKm = 2.0),
        ScoreEngine.Candidate(mockStations[1], StationLeg.EN_ROUTE, detourKm = 0.4, distanceAlongRouteKm = 25.0),
        ScoreEngine.Candidate(mockStations[2], StationLeg.EN_ROUTE, detourKm = 0.9, distanceAlongRouteKm = 18.0),
        ScoreEngine.Candidate(mockStations[3], StationLeg.DESTINATION, detourKm = 0.5, distanceAlongRouteKm = 38.0)
    )

    override fun onGetTemplate(): Template {
        val scores = ScoreEngine().calculateScores(
            candidates = candidates,
            vehicle = vehicle,
            initialRangeKm = tripStateMachine.state?.initialRangeKm ?: vehicle.maxRangeKm,
            distanceDrivenKm = tripStateMachine.state?.distanceDrivenKm ?: 0.0
        )

        val itemListBuilder = ItemList.Builder()

        scores.forEach { item ->
            val title = "${item.station.name} (${item.leg.displayName})"
            val subText = "Efectivo: ${item.effectivePrice} €/L | Surtidor: ${item.pumpPrice} €/L | Desvío: ${item.detourKm} km | ${item.autonomyStatus.displayName}"

            val row = Row.Builder()
                .setTitle(title)
                .addText(subText)
                .setOnClickListener {
                    // 1-tap navigation intent
                    val uri = Uri.parse("geo:${item.station.latitude},${item.station.longitude}?q=${item.station.latitude},${item.station.longitude}(${item.station.name})")
                    val intent = Intent(Intent.ACTION_VIEW, uri)
                    carContext.startCarApp(intent)
                }
                .build()

            itemListBuilder.addItem(row)
        }

        return ListTemplate.Builder()
            .setTitle("AhorroRuta - Gasolineras en Ruta")
            .setSingleList(itemListBuilder.build())
            .setHeaderAction(Action.APP_ICON)
            .build()
    }
}
