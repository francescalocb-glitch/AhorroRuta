package com.ahorroruta.autonomy

import com.ahorroruta.model.StationScore
import com.ahorroruta.util.SpeechText
import com.ahorroruta.util.formatPrice
import kotlin.math.roundToInt

enum class ArrivalOutlook { ENOUGH, LOW_ON_ARRIVAL, CANNOT_REACH }

data class TripAssessment(
    val outlook: ArrivalOutlook,
    val routeRemainingKm: Double,
    val remainingRangeKm: Double,
    /** Autonomía con la que se llegaría al destino sin repostar (negativa si no se llega). */
    val arrivalRangeKm: Double,
    /** Gasolinera propuesta del trayecto; null si no hace falta repostar o no hay ninguna alcanzable. */
    val suggestedStop: StationScore?
) {
    val stopHasOffer: Boolean get() = (suggestedStop?.applicableDiscount ?: 0.0) > 0.0
    val needsRefuel: Boolean get() = outlook != ArrivalOutlook.ENOUGH
}

/**
 * Decide si el combustible llega al destino y, si no llega o llega justo (≤ 1/4 de depósito),
 * propone dónde repostar con el criterio de la app (puntuación) y priorizando las ofertas del usuario.
 */
object TripAdvisor {
    const val LOW_FRACTION = 0.25

    fun assess(
        routeRemainingKm: Double,
        remainingRangeKm: Double,
        tankRangeKm: Double,
        reserveKm: Double,
        scores: List<StationScore>
    ): TripAssessment {
        val arrival = remainingRangeKm - routeRemainingKm
        val lowLimit = tankRangeKm * LOW_FRACTION
        val outlook = when {
            arrival < 0.0 -> ArrivalOutlook.CANNOT_REACH
            arrival <= lowLimit -> ArrivalOutlook.LOW_ON_ARRIVAL
            else -> ArrivalOutlook.ENOUGH
        }
        val stop = if (outlook == ArrivalOutlook.ENOUGH) null else
            pickStop(routeRemainingKm, remainingRangeKm, tankRangeKm, reserveKm, scores)
        return TripAssessment(outlook, routeRemainingKm, remainingRangeKm, arrival, stop)
    }

    private fun pickStop(
        routeKm: Double,
        rangeKm: Double,
        tankKm: Double,
        reserveKm: Double,
        scores: List<StationScore>
    ): StationScore? {
        // Alcanzable: se llega a ella sin entrar en la reserva (el desvío cuenta de ida).
        val reachable = scores.filter { it.distanceAlongRouteKm + it.detourKm <= rangeKm - reserveKm }
        // Útil: tras llenar el depósito en ella se llega al destino con más de 1/4.
        val useful = reachable.filter { tankKm - (routeKm - it.distanceAlongRouteKm) > tankKm * LOW_FRACTION }

        fun best(list: List<StationScore>): StationScore? {
            val offers = list.filter { it.applicableDiscount > 0.0 }
            return (offers.ifEmpty { list }).maxByOrNull { it.totalScore }
        }
        return best(useful) ?: best(reachable)
    }

    private fun spokenPrice(price: Double): String {
        val cents = (price * 100).roundToInt()
        val decimals = (cents % 100).toString().padStart(2, '0')
        return "${cents / 100},$decimals"
    }

    /** Texto del aviso. Con [spoken] se omiten emojis y símbolos para la locución. */
    fun message(a: TripAssessment, spoken: Boolean = false): String {
        val head = when (a.outlook) {
            ArrivalOutlook.ENOUGH ->
                "${if (spoken) "" else "✅ "}Tienes autonomía suficiente: llegarás con unos ${a.arrivalRangeKm.roundToInt()} kilómetros de autonomía."
            ArrivalOutlook.LOW_ON_ARRIVAL ->
                "${if (spoken) "" else "⚠️ "}Llegarás con solo ${a.arrivalRangeKm.roundToInt()} kilómetros de autonomía, un cuarto de depósito o menos."
            ArrivalOutlook.CANNOT_REACH ->
                "${if (spoken) "" else "⛔ "}No llegas al destino con el combustible actual: te faltan ${(-a.arrivalRangeKm).roundToInt()} kilómetros."
        }
        if (a.outlook == ArrivalOutlook.ENOUGH) return head
        val s = a.suggestedStop
            ?: return "$head No hay ninguna gasolinera alcanzable en la ruta: busca una cuanto antes."
        val offer = when {
            !a.stopHasOffer -> ""
            spoken -> " con tu oferta de ${(s.applicableDiscount * 100).roundToInt().coerceAtLeast(1)} céntimos por litro"
            else -> " con tu oferta de ${(s.applicableDiscount * 1000).roundToInt() / 1000.0} €/L"
        }
        // Hablado: "1.459" se leería "mil cuatrocientos cincuenta y nueve", así que se dice con dos decimales
        val price = if (spoken) "${spokenPrice(s.effectivePrice)} euros por litro" else s.effectivePrice.formatPrice()
        val text = "$head Te propongo repostar en ${s.station.name}, a ${s.distanceAlongRouteKm.roundToInt()} kilómetros, a $price$offer."
        return if (spoken) SpeechText.forSpeech(text) else text
    }
}
