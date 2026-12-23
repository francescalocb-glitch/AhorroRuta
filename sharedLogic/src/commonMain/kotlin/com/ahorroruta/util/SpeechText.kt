package com.ahorroruta.util

/**
 * Prepara un texto para el lector de voz en español. Los nombres y direcciones de las gasolineras
 * traen abreviaturas que el motor lee mal: "A-1 km. 187" sonaba como "a un kilómetro. 187".
 */
object SpeechText {
    private const val NUM = """\d+(?:[.,]\d+)?"""

    // Carretera + marcador de punto kilométrico: "A-1 km. 187", "AP-7, km 12", "N-II km 30"
    private val roadWithKm = Regex("""\b([A-Z]{1,3}-(?:\d{1,3}|[IVX]{1,4}))\b[\s,]*[kK][mM]\.?\s*($NUM)""")

    // Marcador de punto kilométrico suelto: "km. 187"
    private val kmMarker = Regex("""\b[kK][mM]\.?\s*($NUM)""")

    // Distancia: "5 km", "1,5 km"
    private val distance = Regex("""($NUM)\s*[kK][mM]\b""")

    fun forSpeech(text: String): String {
        var out = roadWithKm.replace(text) { "${it.groupValues[1]}, kilómetro ${it.groupValues[2]}" }
        out = kmMarker.replace(out) { "kilómetro ${it.groupValues[1]}" }
        out = distance.replace(out) {
            val n = it.groupValues[1]
            if (n == "1") "1 kilómetro" else "$n kilómetros"
        }
        return out
    }
}
