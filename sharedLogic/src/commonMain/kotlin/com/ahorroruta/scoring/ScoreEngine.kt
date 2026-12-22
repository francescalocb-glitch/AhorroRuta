package com.ahorroruta.scoring

import com.ahorroruta.model.AutonomyStatus
import com.ahorroruta.model.GasStation
import com.ahorroruta.model.StationLeg
import com.ahorroruta.model.StationScore
import com.ahorroruta.model.Vehicle

class ScoreEngine(
    val wPrice: Double = 0.60,
    val wBrand: Double = 0.20,
    val wDetour: Double = 0.20
) {
    data class Candidate(
        val station: GasStation,
        val leg: StationLeg,
        val detourKm: Double,
        /** Km a lo largo de la ruta desde la posición ACTUAL del vehículo hasta el punto más cercano a la gasolinera. */
        val distanceAlongRouteKm: Double = 0.0,
        /** Radio máximo de desvío admitido. Por defecto el de su tramo (leg); en modo "cercanas" es el radio del usuario. */
        val maxRadiusKm: Double = leg.maxRadiusKm
    )

    fun calculateScores(
        candidates: List<Candidate>,
        vehicle: Vehicle,
        initialRangeKm: Double = vehicle.maxRangeKm,
        distanceDrivenKm: Double = 0.0
    ): List<StationScore> {
        val activeFuel = vehicle.fuel

        // 1. Hard filter: must have active fuel, not excluded, and detour within leg limit
        val filtered = candidates.filter { candidate ->
            val pumpPrice = candidate.station.prices[activeFuel]
            val notExcluded = !vehicle.excludedBrands.any { it.equals(candidate.station.brandSlug, ignoreCase = true) }
            val withinDetour = candidate.detourKm <= candidate.maxRadiusKm
            pumpPrice != null && pumpPrice > 0.0 && notExcluded && withinDetour
        }

        if (filtered.isEmpty()) return emptyList()

        // Compute effective prices (applying discounts configured in the Ofertas dashboard)
        val evaluated = filtered.map { candidate ->
            val pumpPrice = candidate.station.prices[activeFuel]!!
            val discount = vehicle.getApplicableDiscount(candidate.station.brandSlug, activeFuel)
            val effective = (pumpPrice - discount).coerceAtLeast(0.0)
            Triple(candidate, pumpPrice, effective)
        }

        val minPrice = evaluated.minOf { it.third }
        val maxPrice = evaluated.maxOf { it.third }

        val effectiveRemainingKm = (initialRangeKm - distanceDrivenKm).coerceAtLeast(0.0)

        return evaluated.map { (candidate, pumpPrice, effectivePrice) ->
            // 2. Price Score
            val priceScore = if (maxPrice > minPrice) {
                (maxPrice - effectivePrice) / (maxPrice - minPrice)
            } else {
                1.0
            }

            // 3. Brand Score
            val brandSlugLower = candidate.station.brandSlug.lowercase().trim()
            val isPreferred = vehicle.preferredBrands.any { it.lowercase().trim() == brandSlugLower }
            val brandScore = if (isPreferred) 1.0 else 0.5

            // 4. Detour Score
            val detourScore = (1.0 - (candidate.detourKm / candidate.maxRadiusKm)).coerceIn(0.0, 1.0)

            // 5. Total Score
            val totalScore = wPrice * priceScore + wBrand * brandScore + wDetour * detourScore

            // 6. Autonomy Status
            // distanceAlongRouteKm ya se mide desde la posición actual, y effectiveRemainingKm ya
            // descuenta distanceDrivenKm: sumarlo aquí contaría los km recorridos dos veces.
            // El desvío cuenta solo de ida: se llega a la gasolinera y allí se repostará.
            val totalDistanceToStation = candidate.distanceAlongRouteKm + candidate.detourKm
            val autonomyStatus = when {
                totalDistanceToStation <= (effectiveRemainingKm - vehicle.reserveKm) -> AutonomyStatus.REACHABLE
                totalDistanceToStation <= effectiveRemainingKm -> AutonomyStatus.RESERVE_LIMIT
                else -> AutonomyStatus.OUT_OF_RANGE
            }

            StationScore(
                station = candidate.station,
                pumpPrice = pumpPrice,
                applicableDiscount = vehicle.getApplicableDiscount(candidate.station.brandSlug, activeFuel),
                effectivePrice = effectivePrice,
                leg = candidate.leg,
                detourKm = candidate.detourKm,
                priceScore = priceScore,
                brandScore = brandScore,
                detourScore = detourScore,
                totalScore = totalScore,
                autonomyStatus = autonomyStatus,
                distanceAlongRouteKm = candidate.distanceAlongRouteKm
            )
        }.sortedByDescending { it.totalScore }
    }

    fun selectTop2CheapestPerSegment(
        scores: List<StationScore>,
        candidates: List<Candidate>,
        segmentSizeKm: Double = 20.0,
        topCountPerSegment: Int = 2
    ): List<StationScore> {
        if (scores.isEmpty()) return emptyList()

        val candidateMap = candidates.associateBy { it.station.id }

        // Group stations by route segment (e.g. 20 km segment)
        val groupedBySegment = scores.groupBy { score ->
            val distanceAlongRoute = candidateMap[score.station.id]?.distanceAlongRouteKm ?: 0.0
            (distanceAlongRoute / segmentSizeKm).toInt()
        }

        val result = mutableListOf<StationScore>()

        for (segmentIndex in groupedBySegment.keys.sorted()) {
            val segmentScores = groupedBySegment[segmentIndex] ?: continue

            // 1. Sort stations in segment by effective price (pumpPrice - applicableDiscount) ASC
            val sorted = segmentScores.sortedWith(
                compareBy<StationScore> { it.effectivePrice }
                    .thenByDescending { it.totalScore }
            )

            // Las más baratas y, además, todas las que tienen oferta del usuario
            result.addAll(sorted.take(topCountPerSegment))
            result.addAll(sorted.filter { it.applicableDiscount > 0.0 })
        }

        return result.distinctBy { it.station.id }
            .sortedBy { candidateMap[it.station.id]?.distanceAlongRouteKm ?: 0.0 }
    }

    fun selectCheapestPerSegment(
        scores: List<StationScore>,
        candidates: List<Candidate>,
        segmentSizeKm: Double = 20.0
    ): List<StationScore> {
        return selectTop2CheapestPerSegment(scores, candidates, segmentSizeKm, topCountPerSegment = 1)
    }

    fun selectCheapestPerSegmentWithPreferredBrands(
        scores: List<StationScore>,
        candidates: List<Candidate>,
        vehicle: Vehicle,
        segmentSizeKm: Double = 20.0
    ): List<StationScore> {
        return selectTop2CheapestPerSegment(scores, candidates, segmentSizeKm, topCountPerSegment = 2)
    }
}
