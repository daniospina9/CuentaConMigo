package com.example.cuentaconmigo.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class DateInputTest {

    private val bogota = ZoneId.of("America/Bogota") // UTC-5
    private val today = LocalDate.of(2026, 12, 2)

    @Test
    fun `local date round trips through picker utc millis`() {
        val date = LocalDate.of(2026, 3, 15)
        assertEquals(date, date.toPickerMillis().pickerMillisToLocalDate())
    }

    @Test
    fun `picker millis are utc midnight`() {
        assertEquals(
            LocalDate.of(2026, 3, 15).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            LocalDate.of(2026, 3, 15).toPickerMillis()
        )
    }

    @Test
    fun `today and past are selectable`() {
        assertTrue(isSelectablePickerDate(today.toPickerMillis(), today))
        assertTrue(isSelectablePickerDate(today.minusDays(1).toPickerMillis(), today))
        assertTrue(isSelectablePickerDate(today.minusYears(2).toPickerMillis(), today))
    }

    @Test
    fun `future is not selectable`() {
        assertFalse(isSelectablePickerDate(today.plusDays(1).toPickerMillis(), today))
    }

    @Test
    fun `clamp keeps today and past and caps future`() {
        assertEquals(today, today.clampToToday(today))
        assertEquals(today.minusDays(3), today.minusDays(3).clampToToday(today))
        assertEquals(today, today.plusDays(5).clampToToday(today))
    }

    @Test
    fun `past date to system zone millis lands on same local day in negative offset zone`() {
        val date = LocalDate.of(2026, 3, 15)
        val ms = date.toZoneMillis(Instant.parse("2026-12-02T03:00:00Z"), bogota)
        assertEquals(date, Instant.ofEpochMilli(ms).atZone(bogota).toLocalDate())
    }

    @Test
    fun `today keeps current instant`() {
        val now = Instant.parse("2026-12-02T03:00:00Z") // 2026-12-01 22:00 in Bogota
        val localToday = now.atZone(bogota).toLocalDate()
        assertEquals(now.toEpochMilli(), localToday.toZoneMillis(now, bogota))
    }

    @Test
    fun `future date is clamped to today when converting to millis`() {
        val now = Instant.parse("2026-12-02T15:00:00Z")
        val ms = LocalDate.of(2027, 1, 1).toZoneMillis(now, bogota)
        assertEquals(now.atZone(bogota).toLocalDate(), Instant.ofEpochMilli(ms).atZone(bogota).toLocalDate())
    }
}
