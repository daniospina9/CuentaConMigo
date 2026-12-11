package com.example.cuentaconmigo.core.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchMatcherTest {

    private val amount = 120_000_00L // $ 120.000,00

    @Test
    fun `blank query matches everything`() {
        assertTrue(matchesSearchQuery("", amount, "Mercado"))
        assertTrue(matchesSearchQuery("   ", amount))
    }

    @Test
    fun `is case insensitive`() {
        assertTrue(matchesSearchQuery("MERCADO", amount, "mercado del mes"))
    }

    @Test
    fun `is accent insensitive in both directions`() {
        assertTrue(matchesSearchQuery("energia", amount, "Pago Energía"))
        assertTrue(matchesSearchQuery("energía", amount, "Pago Energia"))
    }

    @Test
    fun `trims the query`() {
        assertTrue(matchesSearchQuery("  mercado  ", amount, "Mercado"))
    }

    @Test
    fun `matches any of the provided texts and ignores nulls`() {
        assertTrue(matchesSearchQuery("viajes", amount, null, "Compra", "Viajes"))
        assertFalse(matchesSearchQuery("viajes", amount, null, "Compra"))
    }

    @Test
    fun `matches amount typed without separators`() {
        assertTrue(matchesSearchQuery("120000", amount))
    }

    @Test
    fun `matches amount typed with thousands separator`() {
        assertTrue(matchesSearchQuery("120.000", amount))
    }

    @Test
    fun `matches amount typed with decimals`() {
        assertTrue(matchesSearchQuery("120.000,00", amount))
        assertTrue(matchesSearchQuery("120000,00", amount))
    }

    @Test
    fun `matches amount with cents`() {
        assertTrue(matchesSearchQuery("1.500,50", 1_500_50L))
    }

    @Test
    fun `does not match a different amount`() {
        assertFalse(matchesSearchQuery("999", amount, "Mercado"))
    }

    @Test
    fun `non matching text returns false`() {
        assertFalse(matchesSearchQuery("zzz", amount, "Mercado"))
    }

    @Test
    fun `decimal digits alone do not match by amount`() {
        assertFalse(matchesSearchQuery("00", 1_234_00L))
        assertFalse(matchesSearchQuery("0", 1_235_00L, "Mercado"))
    }

    @Test
    fun `whole-number digits still match`() {
        assertTrue(matchesSearchQuery("00", amount))
        assertTrue(matchesSearchQuery("234", 1_234_00L))
    }

    @Test
    fun `separators only never match by amount`() {
        assertFalse(matchesSearchQuery(",", amount))
        assertFalse(matchesSearchQuery(".", amount))
        assertFalse(matchesSearchQuery(",.", amount))
        assertTrue(matchesSearchQuery(",00", amount)) // has digits and a comma: decimal forms apply
    }

    @Test
    fun `separators only still match text containing them`() {
        assertTrue(matchesSearchQuery(".", amount, "a.b"))
    }

    @Test
    fun `comma query compares against decimal forms`() {
        assertTrue(matchesSearchQuery("1.234,00", 1_234_00L))
        assertFalse(matchesSearchQuery("1.234,50", 1_234_00L))
    }
}
