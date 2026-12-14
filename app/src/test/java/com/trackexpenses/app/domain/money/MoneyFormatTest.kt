package com.trackexpenses.app.domain.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyFormatTest {
    @Test
    fun formatsRupeesWithIndianGrouping() {
        assertEquals("₹0.00", MoneyFormat.format(0, "INR"))
        assertEquals("₹500.00", MoneyFormat.format(50_000, "INR"))
        assertEquals("₹1,250.50", MoneyFormat.format(125_050, "INR"))
        assertEquals("₹1,25,000.50", MoneyFormat.format(12_500_050, "INR"))
        assertEquals("-₹1.00", MoneyFormat.format(-100, "INR"))
    }

    @Test
    fun formatsDollars() {
        assertEquals("\$12.50", MoneyFormat.format(1_250, "USD"))
    }

    @Test
    fun parsesUserInput() {
        assertEquals(125_050L, MoneyFormat.parseUserAmount("1,250.50"))
        assertEquals(50_000L, MoneyFormat.parseUserAmount("₹500"))
        assertEquals(1_000L, MoneyFormat.parseUserAmount("10"))
        assertEquals(1_050L, MoneyFormat.parseUserAmount("10.5"))
        assertNull(MoneyFormat.parseUserAmount(""))
        assertNull(MoneyFormat.parseUserAmount("12.345"))
        assertNull(MoneyFormat.parseUserAmount("0"))
    }

    @Test
    fun inputRoundTripDropsTrailingZeros() {
        assertEquals("1250", MoneyFormat.toInput(125_000))
        assertEquals("1250.50", MoneyFormat.toInput(125_050))
    }
}
