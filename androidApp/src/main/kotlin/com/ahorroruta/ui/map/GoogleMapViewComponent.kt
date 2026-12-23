package com.ahorroruta.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ahorroruta.model.StationScore
import com.ahorroruta.scoring.RoutePolylineEvaluator
import com.ahorroruta.util.GeoMath
import com.ahorroruta.util.formatPrice
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.CameraMoveStartedReason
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
    val width = 260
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

/** Icono de la posición del usuario: círculo azul con flecha de navegación apuntando hacia arriba. */
fun createUserLocationIcon(): BitmapDescriptor {
    val size = 110
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val c = size / 2f

    val halo = Paint().apply { color = 0x401565C0; isAntiAlias = true; style = Paint.Style.FILL }
    canvas.drawCircle(c, c, c - 2f, halo)

    val fill = Paint().apply { color = 0xFF1565C0.toInt(); isAntiAlias = true; style = Paint.Style.FILL }
    val border = Paint().apply {
        color = android.graphics.Color.WHITE; isAntiAlias = true; style = Paint.Style.STROKE; strokeWidth = 6f
    }
    canvas.drawCircle(c, c, 36f, fill)
    canvas.drawCircle(c, c, 36f, border)

    val arrow = Path().apply {
        moveTo(c, c - 22f)
        lineTo(c + 16f, c + 18f)
        lineTo(c, c + 8f)
        lineTo(c - 16f, c + 18f)
        close()
    }
    canvas.drawPath(arrow, Paint().apply { color = android.graphics.Color.WHITE; isAntiAlias = true; style = Paint.Style.FILL })
    return BitmapDescriptorFactory.fromBitmap(bitmap)
}

/** Icono del punto de destino: marcador con la bandera a cuadros. */
fun createDestinationMarkerIcon(): BitmapDescriptor {
    val size = 110
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val c = size / 2f

    val bgPaint = Paint().apply {
        color = android.graphics.Color.WHITE
        isAntiAlias = true
        style = Paint.Style.FILL
    }
    val borderPaint = Paint().apply {
        color = 0xFFD32F2F.toInt()
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }
    canvas.drawCircle(c, c, 44f, bgPaint)
    canvas.drawCircle(c, c, 44f, borderPaint)

    val textPaint = Paint().apply {
        textSize = 52f
        isAntiAlias = true
        textAlign = Paint.Align.CENTER
    }

    val textY = c - ((textPaint.descent() + textPaint.ascent()) / 2f)
    canvas.drawText("🏁", c, textY, textPaint)

    return BitmapDescriptorFactory.fromBitmap(bitmap)
}

@Composable
fun GoogleMapViewComponent(
    stations: List<StationScore>,
    modifier: Modifier = Modifier.fillMaxSize(),
    centerLat: Double = 40.48,
    centerLng: Double = -3.36,
    zoomLevel: Float = 11.0f,
    hasLocationPermission: Boolean = false,
    routePoints: List<LatLng> = emptyList(),
    /** Posición en vivo del usuario: se dibuja su icono y, con ruta activa, la cámara puede seguirla. */
    userLocation: LatLng? = null,
    /** Ubicación del destino final para mostrar el icono de la bandera a cuadros. */
    destinationLatLng: LatLng? = null,
    destinationTitle: String? = null,
    onStationClick: (StationScore) -> Unit = {}
) {
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(centerLat, centerLng), zoomLevel)
    }

    val hasRoute = routePoints.size >= 2
    val routeEnd = routePoints.lastOrNull()

    // Seguimiento tipo navegador: la cámara va con el usuario y gira según su rumbo. Arranca solo en
    // cuanto se mueve 50 m con la ruta activa; si el usuario toca el mapa, deja de seguir hasta que
    // pulse "Seguir".
    var following by remember(routeEnd) { mutableStateOf(false) }
    var manuallyStopped by remember(routeEnd) { mutableStateOf(false) }
    var anchorLocation by remember(routeEnd) { mutableStateOf<LatLng?>(null) }
    var heading by remember(routeEnd) { mutableStateOf<Float?>(null) }
    var previousLocation by remember(routeEnd) { mutableStateOf<LatLng?>(null) }

    LaunchedEffect(userLocation, hasRoute) {
        val loc = userLocation
        if (loc == null || !hasRoute) {
            following = false
            return@LaunchedEffect
        }
        val anchor = anchorLocation ?: loc.also { anchorLocation = it }
        if (!following && !manuallyStopped &&
            RoutePolylineEvaluator.haversineDistanceKm(anchor.latitude, anchor.longitude, loc.latitude, loc.longitude) >= 0.05
        ) {
            following = true
        }
        // Rumbo = dirección del último desplazamiento apreciable (≥ 15 m)
        val prev = previousLocation
        if (prev == null) {
            previousLocation = loc
        } else if (RoutePolylineEvaluator.haversineDistanceKm(prev.latitude, prev.longitude, loc.latitude, loc.longitude) >= 0.015) {
            heading = GeoMath.bearingDeg(prev.latitude, prev.longitude, loc.latitude, loc.longitude).toFloat()
            previousLocation = loc
        }
    }

    // Si el usuario mueve el mapa con el dedo, se deja de seguir.
    LaunchedEffect(cameraPositionState) {
        snapshotFlow { cameraPositionState.isMoving to cameraPositionState.cameraMoveStartedReason }
            .collect { (moving, reason) ->
                if (moving && reason == CameraMoveStartedReason.GESTURE) {
                    following = false
                    manuallyStopped = true
                }
            }
    }

    // Cámara siguiendo al coche
    LaunchedEffect(userLocation, heading, following) {
        val loc = userLocation
        if (!following || loc == null) return@LaunchedEffect
        cameraPositionState.animate(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder()
                    .target(loc)
                    .zoom(16f)
                    .bearing(heading ?: cameraPositionState.position.bearing)
                    .tilt(0f)
                    .build()
            ),
            800
        )
    }

    // Vista general (ruta completa, o la zona de búsqueda sin ruta). No se toca mientras se sigue
    // al coche; y con ruta no depende de la posición, que cambia en cada lectura del GPS.
    val centerKey = if (hasRoute) null else centerLat to centerLng
    LaunchedEffect(routeEnd, stations, centerKey) {
        if (following) return@LaunchedEffect
        if (hasRoute) {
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

    // Con ubicación conocida se dibuja nuestro icono; el punto azul de Google solo si aún no la hay.
    val mapProperties = MapProperties(
        isMyLocationEnabled = hasLocationPermission && userLocation == null
    )

    val mapUiSettings = MapUiSettings(
        myLocationButtonEnabled = hasLocationPermission && userLocation == null,
        zoomControlsEnabled = false
    )

    val cheapestPrice = remember(stations) {
        stations.minOfOrNull { it.effectivePrice } ?: 0.0
    }

    val userMarkerState = rememberMarkerState()
    LaunchedEffect(userLocation) {
        userLocation?.let { userMarkerState.position = it }
    }

    Box(modifier = modifier) {
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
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

            // Marcador del punto de destino con la bandera a cuadros
            val finalDestination = destinationLatLng ?: if (hasRoute) routePoints.last() else null
            if (finalDestination != null) {
                val destMarkerState = rememberMarkerState(
                    key = "dest_marker_${finalDestination.latitude}_${finalDestination.longitude}",
                    position = finalDestination
                )
                val destIcon = remember { createDestinationMarkerIcon() }
                Marker(
                    state = destMarkerState,
                    icon = destIcon,
                    anchor = Offset(0.5f, 0.5f),
                    title = "🏁 ${destinationTitle ?: "Destino"}",
                    snippet = "Punto final de la ruta",
                    zIndex = 5f
                )
            }

            // Icono del usuario. Con la cámara siguiéndole apunta siempre hacia arriba (la cámara gira);
            // si no, apunta según su rumbo respecto al norte del mapa.
            if (userLocation != null) {
                val userIcon = remember { createUserLocationIcon() }
                Marker(
                    state = userMarkerState,
                    icon = userIcon,
                    anchor = Offset(0.5f, 0.5f),
                    rotation = if (following) 0f else ((heading ?: 0f) - cameraPositionState.position.bearing),
                    zIndex = 10f,
                    title = "Tu ubicación"
                )
            }
        }

        if (hasRoute && userLocation != null) {
            FilledTonalButton(
                onClick = {
                    manuallyStopped = following
                    following = !following
                },
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)
            ) {
                Text(if (following) "🧭 Siguiendo" else "🎯 Seguir")
            }
        }
    }
}
