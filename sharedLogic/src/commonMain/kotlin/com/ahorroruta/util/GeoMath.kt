package com.ahorroruta.util

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

object GeoMath {
    /** Rumbo inicial de A hacia B en grados (0 = norte, 90 = este), en [0, 360). */
    fun bearingDeg(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val p1 = lat1 * PI / 180.0
        val p2 = lat2 * PI / 180.0
        val dl = (lng2 - lng1) * PI / 180.0
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        val deg = atan2(y, x) * 180.0 / PI
        return (deg + 360.0) % 360.0
    }
}
