package com.ahorroruta.scoring

import com.ahorroruta.model.StationScore
import kotlin.math.ceil

/** titulo es null cuando no hay ruta: la lista se muestra sin cabeceras. */
data class Tramo(val titulo: String?, val gasolineras: List<StationScore>)

fun agruparPorTramos(scores: List<StationScore>, totalKm: Double, tramoKm: Double = 20.0): List<Tramo> {
    if (totalKm <= 0.0) return listOf(Tramo(null, scores))

    val n = ceil(totalKm / tramoKm).toInt().coerceAtLeast(1)
    val porTramo = scores.groupBy { (it.distanceAlongRouteKm / tramoKm).toInt().coerceAtMost(n - 1) }

    return (0 until n).map { i ->
        val desde = (i * tramoKm).toInt()
        val hasta = minOf((i + 1) * tramoKm, totalKm).toInt()
        Tramo("km $desde–$hasta", porTramo[i].orEmpty().sortedBy { it.distanceAlongRouteKm })
    }
}
