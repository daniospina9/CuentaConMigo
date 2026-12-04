package com.example.cuentaconmigo.features.intro

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyIntroGateTest {

    private val today = LocalDate.of(2026, 12, 4)

    private class FakeStore(var stored: LocalDate? = null) : LastIntroDateStore {
        override fun read(): LocalDate? = stored
        override fun write(date: LocalDate) {
            stored = date
        }
    }

    @Test
    fun `shows when never shown before`() {
        assertTrue(shouldShowDailyIntro(lastShown = null, today = today))
    }

    @Test
    fun `does not show when already shown today`() {
        assertFalse(shouldShowDailyIntro(lastShown = today, today = today))
    }

    @Test
    fun `shows when last shown yesterday`() {
        assertTrue(shouldShowDailyIntro(lastShown = today.minusDays(1), today = today))
    }

    @Test
    fun `shows when clock moved backwards and last shown is in the future`() {
        assertTrue(shouldShowDailyIntro(lastShown = today.plusDays(3), today = today))
    }

    @Test
    fun `gate marks today as seen when it decides to show`() {
        val store = FakeStore()
        val gate = DailyIntroGate(store) { today }

        assertTrue(gate.shouldShowAndMark())
        assertEquals(today, store.stored)
    }

    @Test
    fun `gate shows only once per day`() {
        val gate = DailyIntroGate(FakeStore()) { today }

        assertTrue(gate.shouldShowAndMark())
        assertFalse(gate.shouldShowAndMark())
    }

    @Test
    fun `gate does not rewrite the store when not showing`() {
        val store = FakeStore(today)
        val gate = DailyIntroGate(store) { today }

        assertFalse(gate.shouldShowAndMark())
        assertEquals(today, store.stored)
    }

    @Test
    fun `gate overwrites a future date when clock moved backwards`() {
        val store = FakeStore(today.plusDays(3))
        val gate = DailyIntroGate(store) { today }

        assertTrue(gate.shouldShowAndMark())
        assertEquals(today, store.stored)
    }

    @Test
    fun `gate shows again on the next day`() {
        var now = today
        val gate = DailyIntroGate(FakeStore()) { now }

        assertTrue(gate.shouldShowAndMark())
        now = today.plusDays(1)
        assertTrue(gate.shouldShowAndMark())
    }

    @Test
    fun `parses a valid ISO date`() {
        assertEquals(today, parseIsoDateOrNull("2026-12-04"))
    }

    @Test
    fun `returns null for null or corrupt values`() {
        assertNull(parseIsoDateOrNull(null))
        assertNull(parseIsoDateOrNull("not-a-date"))
        assertNull(parseIsoDateOrNull(""))
    }
}
