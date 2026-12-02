package com.example.cuentaconmigo.core.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

// Material3 DatePicker works with UTC-midnight epoch millis.
fun Long.pickerMillisToLocalDate(): LocalDate =
    Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

fun LocalDate.toPickerMillis(): Long =
    atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

/** Only today or earlier can be picked. */
fun isSelectablePickerDate(pickerMillis: Long, today: LocalDate = LocalDate.now()): Boolean =
    !pickerMillis.pickerMillisToLocalDate().isAfter(today)

/** Guard against future dates: anything after today becomes today. */
fun LocalDate.clampToToday(today: LocalDate = LocalDate.now()): LocalDate =
    if (isAfter(today)) today else this

/**
 * Epoch millis in [zone] for APIs that interpret millis in the system zone.
 * Today keeps the current instant; other days use the start of that day.
 * Future dates are clamped to today.
 */
fun LocalDate.toZoneMillis(
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault()
): Long {
    val today = now.atZone(zone).toLocalDate()
    val date = clampToToday(today)
    return if (date == today) now.toEpochMilli()
    else date.atStartOfDay(zone).toInstant().toEpochMilli()
}
