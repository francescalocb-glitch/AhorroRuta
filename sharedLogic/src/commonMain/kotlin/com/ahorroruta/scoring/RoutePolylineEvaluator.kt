package com.ahorroruta.scoring

import com.ahorroruta.model.GasStation
import com.ahorroruta.model.StationLeg
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object RoutePolylineEvaluator {

    private fun toRadians(deg: Double): Double = deg * PI / 180.0

    fun haversineDistanceKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371.0 // Radio de la Tierra en km
        val dLat = toRadians(lat2 - lat1)
        val dLng = toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(toRadians(lat1)) * cos(toRadians(lat2)) *
                sin(dLng / 2) * sin(dLng / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }

    /**
     * Distancia (km) de un punto al segmento [a, b] y posición del punto más cercano dentro del
     * segmento como fracción t en [0, 1]. Proyección plana local (equirectangular), suficiente
     * para tramos de carretera; la distancia final se calcula con haversine.
     */
    internal fun distanceToSegmentKm(
        lat: Double,
        lng: Double,
        a: Pair<Double, Double>,
        b: Pair<Double, Double>
    ): Pair<Double, Double> {
        val cosLat = cos(toRadians(a.first))
        val ax = 0.0
        val ay = 0.0
        val bx = (b.second - a.second) * cosLat
        val by = b.first - a.first
        val px = (lng - a.second) * cosLat
        val py = lat - a.first

        val lenSq = bx * bx + by * by
        val t = if (lenSq == 0.0) 0.0 else (((px - ax) * bx + (py - ay) * by) / lenSq).coerceIn(0.0, 1.0)

        val nearestLat = a.first + t * (b.first - a.first)
        val nearestLng = a.second + t * (b.second - a.second)
        return Pair(haversineDistanceKm(lat, lng, nearestLat, nearestLng), t)
    }

    /**
     * Aligera una polilínea densa (la de Google Routes trae miles de puntos) conservando el primer
     * y el último punto y dejando al menos [minSpacingKm] entre los demás. Evita que evaluar cientos
     * de gasolineras contra todos los tramos bloquee la interfaz; el error de forma es de decenas de metros.
     */
    fun thinRoute(
        points: List<Pair<Double, Double>>,
        minSpacingKm: Double = 0.5
    ): List<Pair<Double, Double>> {
        if (points.size <= 2) return points

        val result = mutableListOf(points.first())
        var last = points.first()
        for (i in 1 until points.size - 1) {
            val p = points[i]
            if (haversineDistanceKm(last.first, last.second, p.first, p.second) >= minSpacingKm) {
                result.add(p)
                last = p
            }
        }
        result.add(points.last())
        return result
    }

    fun routeLengthKm(routePoints: List<Pair<Double, Double>>): Double {
        var total = 0.0
        for (i in 0 until routePoints.size - 1) {
            val a = routePoints[i]
            val b = routePoints[i + 1]
            total += haversineDistanceKm(a.first, a.second, b.first, b.second)
        }
        return total
    }

    /**
     * Puntos repartidos a distancia regular a lo largo de la ruta (interpolados sobre los tramos,
     * no solo vértices), incluyendo origen y destino. La separación es como mucho [intervalKm],
     * salvo que eso exija más de [maxPoints] puntos: entonces se separan más para no pasar de ese tope.
     */
    fun samplePointsEvery(
        routePoints: List<Pair<Double, Double>>,
        intervalKm: Double,
        maxPoints: Int
    ): List<Pair<Double, Double>> {
        if (routePoints.size < 2) return routePoints
        require(intervalKm > 0.0) { "intervalKm debe ser > 0" }

        val segmentKm = DoubleArray(routePoints.size - 1) { i ->
            val a = routePoints[i]
            val b = routePoints[i + 1]
            haversineDistanceKm(a.first, a.second, b.first, b.second)
        }
        val total = segmentKm.sum()
        if (total == 0.0) return listOf(routePoints.first())

        val count = (kotlin.math.ceil(total / intervalKm).toInt() + 1).coerceIn(2, maxPoints.coerceAtLeast(2))
        val step = total / (count - 1)

        val result = ArrayList<Pair<Double, Double>>(count)
        var segIdx = 0
        var segStartKm = 0.0
        for (k in 0 until count) {
            val target = k * step
            while (segIdx < segmentKm.size - 1 && segStartKm + segmentKm[segIdx] < target) {
                segStartKm += segmentKm[segIdx]
                segIdx++
            }
            val len = segmentKm[segIdx]
            val t = if (len == 0.0) 0.0 else ((target - segStartKm) / len).coerceIn(0.0, 1.0)
            val a = routePoints[segIdx]
            val b = routePoints[segIdx + 1]
            result.add(Pair(a.first + t * (b.first - a.first), a.second + t * (b.second - a.second)))
        }
        return result
    }

    fun samplePointsAlongRoute(
        routePoints: List<Pair<Double, Double>>,
        sampleIntervalKm: Double = 25.0
    ): List<Pair<Double, Double>> {
        if (routePoints.isEmpty()) return emptyList()
        if (routePoints.size == 1) return routePoints

        val samples = mutableListOf<Pair<Double, Double>>()
        samples.add(routePoints.first())

        var accumulatedKm = 0.0
        var lastSampledKm = 0.0

        for (i in 0 until routePoints.size - 1) {
            val p1 = routePoints[i]
            val p2 = routePoints[i + 1]
            val dist = haversineDistanceKm(p1.first, p1.second, p2.first, p2.second)
            accumulatedKm += dist

            if (accumulatedKm - lastSampledKm >= sampleIntervalKm) {
                samples.add(p2)
                lastSampledKm = accumulatedKm
            }
        }

        val lastPoint = routePoints.last()
        if (samples.last().first != lastPoint.first || samples.last().second != lastPoint.second) {
            samples.add(lastPoint)
        }

        return samples
    }

    fun generateRoutePolyline(
        originLat: Double,
        originLng: Double,
        destLat: Double,
        destLng: Double,
        stepKm: Double = 20.0
    ): List<Pair<Double, Double>> {
        val totalDistanceKm = haversineDistanceKm(originLat, originLng, destLat, destLng)
        val steps = (totalDistanceKm / stepKm).toInt().coerceAtLeast(1)

        val points = mutableListOf<Pair<Double, Double>>()
        for (i in 0..steps) {
            val fraction = i.toDouble() / steps
            val lat = originLat + fraction * (destLat - originLat)
            val lng = originLng + fraction * (destLng - originLng)
            points.add(Pair(lat, lng))
        }
        return points
    }

    fun evaluateCandidatesAlongRoute(
        routePoints: List<Pair<Double, Double>>,
        fetchedStations: List<GasStation>
    ): List<ScoreEngine.Candidate> {
        if (routePoints.isEmpty() || fetchedStations.isEmpty()) return emptyList()

        // 1. Compute cumulative distances for polyline points
        val cumDistances = DoubleArray(routePoints.size)
        cumDistances[0] = 0.0
        for (i in 0 until routePoints.size - 1) {
            val p1 = routePoints[i]
            val p2 = routePoints[i + 1]
            cumDistances[i + 1] = cumDistances[i] + haversineDistanceKm(p1.first, p1.second, p2.first, p2.second)
        }

        val totalRouteKm = cumDistances.last()

        // 2. Deduplicate stations
        val uniqueStations = fetchedStations.distinctBy { it.id }

        // 3. For each station, find nearest point on polyline, detour, and distance along route
        val candidates = mutableListOf<ScoreEngine.Candidate>()

        for (station in uniqueStations) {
            var minDetourKm = Double.MAX_VALUE
            var bestDistanceAlongRouteKm = 0.0

            if (routePoints.size == 1) {
                val pt = routePoints[0]
                minDetourKm = haversineDistanceKm(station.latitude, station.longitude, pt.first, pt.second)
            }

            // Se mide contra cada TRAMO de la ruta (no solo contra sus vértices): con vértices
            // separados decenas de km, una gasolinera pegada a la carretera quedaba descartada.
            for (i in 0 until routePoints.size - 1) {
                val p1 = routePoints[i]
                val p2 = routePoints[i + 1]
                val segmentKm = cumDistances[i + 1] - cumDistances[i]
                val (detour, t) = distanceToSegmentKm(station.latitude, station.longitude, p1, p2)
                if (detour < minDetourKm) {
                    minDetourKm = detour
                    bestDistanceAlongRouteKm = cumDistances[i] + t * segmentKm
                }
            }

            // Determine leg classification based on position along route
            val leg = when {
                bestDistanceAlongRouteKm <= 5.0 -> StationLeg.ORIGIN
                (totalRouteKm - bestDistanceAlongRouteKm) <= 5.0 -> StationLeg.DESTINATION
                else -> StationLeg.EN_ROUTE
            }

            // Only keep candidate if detour is within maximum leg radius
            if (minDetourKm <= leg.maxRadiusKm) {
                candidates.add(
                    ScoreEngine.Candidate(
                        station = station,
                        leg = leg,
                        detourKm = (minDetourKm * 10.0).toInt() / 10.0,
                        distanceAlongRouteKm = (bestDistanceAlongRouteKm * 10.0).toInt() / 10.0
                    )
                )
            }
        }

        // 4. Sort candidates strictly by distance along route ASC (from origin to destination)
        return candidates.sortedBy { it.distanceAlongRouteKm }
    }

    fun evaluateNearbyCandidates(
        latitude: Double,
        longitude: Double,
        fetchedStations: List<GasStation>,
        radiusKm: Double
    ): List<ScoreEngine.Candidate> {
        if (fetchedStations.isEmpty() || radiusKm <= 0.0) return emptyList()

        return fetchedStations.distinctBy { it.id }.mapNotNull { station ->
            val distanceKm = haversineDistanceKm(
                latitude,
                longitude,
                station.latitude,
                station.longitude
            )
            if (distanceKm > radiusKm) {
                null
            } else {
                ScoreEngine.Candidate(
                    station = station,
                    leg = StationLeg.ORIGIN,
                    detourKm = (distanceKm * 10.0).toInt() / 10.0,
                    distanceAlongRouteKm = 0.0,
                    // El radio del usuario manda: sin esto ScoreEngine descartaba todo lo que
                    // superase los 3 km del tramo ORIGIN, aunque el radio fuese de 5 a 50 km.
                    maxRadiusKm = radiusKm
                )
            }
        }
    }
}
