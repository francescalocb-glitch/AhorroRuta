package com.ahorroruta.autonomy

import com.ahorroruta.scoring.RoutePolylineEvaluator

data class RouteFix(
    /** Km recorridos sobre la ruta hasta la proyección de la posición. */
    val alongKm: Double,
    /** Distancia de la posición a la ruta (km). */
    val offRouteKm: Double,
    /** Km que quedan hasta el final de la ruta desde la proyección. */
    val remainingKm: Double,
    val segmentIndex: Int,
    val projectionLat: Double,
    val projectionLng: Double
)

/** Sitúa una posición sobre la polilínea de la ruta, como hace un navegador. */
object RouteProgress {

    fun locate(route: List<Pair<Double, Double>>, lat: Double, lng: Double): RouteFix? {
        if (route.size < 2) return null
        val cumulative = DoubleArray(route.size)
        for (i in 1 until route.size) {
            cumulative[i] = cumulative[i - 1] + RoutePolylineEvaluator.haversineDistanceKm(
                route[i - 1].first, route[i - 1].second, route[i].first, route[i].second
            )
        }
        var bestIdx = 0
        var bestDist = Double.MAX_VALUE
        var bestT = 0.0
        for (i in 0 until route.size - 1) {
            val (d, t) = RoutePolylineEvaluator.distanceToSegmentKm(lat, lng, route[i], route[i + 1])
            if (d < bestDist) { bestDist = d; bestIdx = i; bestT = t }
        }
        val a = route[bestIdx]
        val b = route[bestIdx + 1]
        val segLen = cumulative[bestIdx + 1] - cumulative[bestIdx]
        val along = cumulative[bestIdx] + bestT * segLen
        return RouteFix(
            alongKm = along,
            offRouteKm = bestDist,
            remainingKm = (cumulative.last() - along).coerceAtLeast(0.0),
            segmentIndex = bestIdx,
            projectionLat = a.first + bestT * (b.first - a.first),
            projectionLng = a.second + bestT * (b.second - a.second)
        )
    }

    /** Parte de la ruta que queda por delante: desde la proyección de la posición hasta el final. */
    fun remainingRoute(route: List<Pair<Double, Double>>, fix: RouteFix): List<Pair<Double, Double>> =
        listOf(fix.projectionLat to fix.projectionLng) + route.drop(fix.segmentIndex + 1)
}

/** Acumula los km realmente conducidos a partir de posiciones GPS, ignorando el ruido parado. */
class DriveOdometer(private val minStepKm: Double = 0.02) {
    private var lastLat: Double? = null
    private var lastLng: Double? = null

    /** Devuelve los km que se han añadido con esta posición (0 si no se ha movido lo suficiente). */
    fun add(lat: Double, lng: Double): Double {
        val la = lastLat
        val ln = lastLng
        if (la == null || ln == null) {
            lastLat = lat; lastLng = lng
            return 0.0
        }
        val step = RoutePolylineEvaluator.haversineDistanceKm(la, ln, lat, lng)
        if (step < minStepKm) return 0.0
        lastLat = lat; lastLng = lng
        return step
    }

    fun reset() { lastLat = null; lastLng = null }
}

/** Detecta que el conductor se ha salido de la ruta: varias posiciones seguidas lejos de ella. */
class OffRouteDetector(private val thresholdKm: Double = 0.12, private val consecutive: Int = 3) {
    private var count = 0

    /** true cuando hay que recalcular la ruta. */
    fun update(offRouteKm: Double): Boolean {
        count = if (offRouteKm > thresholdKm) count + 1 else 0
        if (count >= consecutive) { count = 0; return true }
        return false
    }

    fun reset() { count = 0 }
}
