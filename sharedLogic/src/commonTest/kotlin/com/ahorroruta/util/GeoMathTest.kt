package com.ahorroruta.util

import kotlin.test.Test
import kotlin.test.assertEquals

class GeoMathTest {
    @Test fun rumbosCardinales() {
        assertEquals(0.0, GeoMath.bearingDeg(40.0, -3.0, 41.0, -3.0), 0.5)
        assertEquals(90.0, GeoMath.bearingDeg(40.0, -3.0, 40.0, -2.0), 0.5)
        assertEquals(180.0, GeoMath.bearingDeg(40.0, -3.0, 39.0, -3.0), 0.5)
        assertEquals(270.0, GeoMath.bearingDeg(40.0, -3.0, 40.0, -4.0), 0.5)
    }
}
