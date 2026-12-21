package com.ahorroruta.util

import kotlin.math.roundToInt

fun Double.formatPrice(): String {
    val cents = (this * 100.0).roundToInt()
    val euros = cents / 100
    val remCents = kotlin.math.abs(cents % 100)
    val centsStr = if (remCents < 10) "0$remCents" else "$remCents"
    return "$euros.$centsStr €/L"
}
