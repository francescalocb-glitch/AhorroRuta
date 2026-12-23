package com.ahorroruta.util

import kotlin.math.roundToInt

fun Double.formatPrice(): String {
    val milesimas = (this * 1000.0).roundToInt()
    val decimales = kotlin.math.abs(milesimas % 1000).toString().padStart(3, '0')
    return "${milesimas / 1000}.$decimales €/L"
}
