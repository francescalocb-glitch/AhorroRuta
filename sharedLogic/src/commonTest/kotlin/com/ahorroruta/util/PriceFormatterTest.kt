package com.ahorroruta.util

import kotlin.test.Test
import kotlin.test.assertEquals

class PriceFormatterTest {

    @Test
    fun testFormatPriceTwoDecimals() {
        assertEquals("1.42 €/L", 1.420000001.formatPrice())
        assertEquals("1.43 €/L", 1.425.formatPrice())
        assertEquals("1.50 €/L", 1.5.formatPrice())
        assertEquals("0.36 €/L", 0.36.formatPrice())
    }
}
