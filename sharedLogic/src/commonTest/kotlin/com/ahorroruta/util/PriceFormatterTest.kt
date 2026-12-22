package com.ahorroruta.util

import kotlin.test.Test
import kotlin.test.assertEquals

class PriceFormatterTest {

    @Test
    fun testFormatPriceThreeDecimals() {
        assertEquals("1.420 €/L", 1.420000001.formatPrice())
        assertEquals("1.425 €/L", 1.425.formatPrice())
        assertEquals("1.500 €/L", 1.5.formatPrice())
        assertEquals("0.360 €/L", 0.36.formatPrice())
    }
}
