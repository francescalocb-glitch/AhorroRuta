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

            for (i in routePoints.indices) {
                val pt = routePoints[i]
                val detour = haversineDistanceKm(station.latitude, station.longitude, pt.first, pt.second)
                if (detour < minDetourKm) {
                    minDetourKm = detour
                    bestDistanceAlongRouteKm = cumDistances[i]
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
                    distanceAlongRouteKm = 0.0
                )
            }
        }
    }
}
