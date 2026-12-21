package com.example.ahorroruta.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.ahorroruta.model.StationScore
import com.ahorroruta.util.formatPrice
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberMarkerState

fun createGasStationMarkerIcon(
    priceText: String,
    isCheapest: Boolean = false
): BitmapDescriptor {
    val width = 230
    val height = 95
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val bgPaint = Paint().apply {
        color = if (isCheapest) 0xFF2E7D32.toInt() else 0xFF1565C0.toInt() // Green if cheapest in route, Deep Blue otherwise
        isAntiAlias = true
        style = Paint.Style.FILL
    }

    val borderPaint = Paint().apply {
        color = android.graphics.Color.WHITE
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    val textPaint = Paint().apply {
        color = android.graphics.Color.WHITE
        textSize = 34f
        isAntiAlias = true
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    val rect = RectF(4f, 4f, width.toFloat() - 4f, height.toFloat() - 4f)
    canvas.drawRoundRect(rect, 24f, 24f, bgPaint)
    canvas.drawRoundRect(rect, 24f, 24f, borderPaint)

    val label = "⛽ $priceText"
    val textY = (height / 2f) - ((textPaint.descent() + textPaint.ascent()) / 2f)
    canvas.drawText(label, width / 2f, textY, textPaint)

    return BitmapDescriptorFactory.fromBitmap(bitmap)
}

@Composable
fun GoogleMapViewComponent(
    stations: List<StationScore>,
    centerLat: Double = 40.48,
    centerLng: Double = -3.36,
    zoomLevel: Float = 11.0f,
    hasLocationPermission: Boolean = false,
    routePoints: List<LatLng> = emptyList(),
    modifier: Modifier = Modifier.fillMaxSize(),
    onStationClick: (StationScore) -> Unit = {}
) {
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(centerLat, centerLng), zoomLevel)
    }

    LaunchedEffect(centerLat, centerLng, routePoints, stations) {
        if (routePoints.size >= 2) {
            val boundsBuilder = LatLngBounds.builder()
            routePoints.forEach { boundsBuilder.include(it) }
            stations.forEach { boundsBuilder.include(LatLng(it.station.latitude, it.station.longitude)) }
            try {
                cameraPositionState.animate(
                    CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 120)
                )
            } catch (_: Exception) {
                cameraPositionState.animate(
                    CameraUpdateFactory.newLatLngZoom(LatLng(centerLat, centerLng), zoomLevel)
                )
            }
        } else {
            cameraPositionState.animate(
                CameraUpdateFactory.newLatLngZoom(LatLng(centerLat, centerLng), zoomLevel)
            )
        }
    }

    val mapProperties = MapProperties(
        isMyLocationEnabled = hasLocationPermission
    )

    val mapUiSettings = MapUiSettings(
        myLocationButtonEnabled = hasLocationPermission,
        zoomControlsEnabled = false
    )

    val cheapestPrice = remember(stations) {
        stations.minOfOrNull { it.effectivePrice } ?: 0.0
    }

    GoogleMap(
        modifier = modifier,
        cameraPositionState = cameraPositionState,
        properties = mapProperties,
        uiSettings = mapUiSettings
    ) {
        // Draw Route Polyline following real roads
        if (routePoints.size >= 2) {
            Polyline(
                points = routePoints,
                color = Color(0xFF1976D2),
                width = 12f
            )
        }

        // Draw Custom Gas Station Markers with ⛽ Fuel Pump Icon and Price Badge
        stations.forEach { item ->
            val position = LatLng(item.station.latitude, item.station.longitude)
            val markerState = rememberMarkerState(
                key = "gas_marker_${item.station.id}_${item.effectivePrice}",
                position = position
            )
            val isCheapest = item.effectivePrice == cheapestPrice
            val iconDescriptor = remember(item.effectivePrice, isCheapest) {
                createGasStationMarkerIcon(item.effectivePrice.formatPrice(), isCheapest)
            }

            Marker(
                state = markerState,
                icon = iconDescriptor,
                title = "⛽ ${item.station.name} (${item.station.brand})",
                snippet = "Precio: ${item.effectivePrice.formatPrice()} | Surtidor: ${item.pumpPrice.formatPrice()} | Tramo: ${item.leg.displayName}",
                onClick = {
                    onStationClick(item)
                    false
                }
            )
        }
    }
}
