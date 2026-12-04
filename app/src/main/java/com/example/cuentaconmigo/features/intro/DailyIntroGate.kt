package com.example.cuentaconmigo.features.intro

import android.content.Context
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException

/** Persistence for the calendar day on which the intro was last shown. */
interface LastIntroDateStore {
    fun read(): LocalDate?
    fun write(date: LocalDate)
}

/**
 * Pure decision: show the intro unless it was already shown [today].
 * A [lastShown] in the future (clock moved backwards) counts as "not shown today".
 */
fun shouldShowDailyIntro(lastShown: LocalDate?, today: LocalDate): Boolean =
    lastShown != today

fun parseIsoDateOrNull(value: String?): LocalDate? =
    try {
        value?.let(LocalDate::parse)
    } catch (_: DateTimeParseException) {
        null
    }

/**
 * Decides whether the daily intro runs and records the day as seen in the same step.
 * [today] is resolved at the edge using the device default zone, never UTC.
 */
class DailyIntroGate(
    private val store: LastIntroDateStore,
    private val today: () -> LocalDate = { LocalDate.now(ZoneId.systemDefault()) },
) {
    fun shouldShowAndMark(): Boolean {
        val now = today()
        val show = shouldShowDailyIntro(store.read(), now)
        if (show) store.write(now)
        return show
    }
}

class SharedPreferencesLastIntroDateStore(context: Context) : LastIntroDateStore {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun read(): LocalDate? = parseIsoDateOrNull(prefs.getString(KEY_LAST_INTRO_DATE, null))

    override fun write(date: LocalDate) {
        prefs.edit().putString(KEY_LAST_INTRO_DATE, date.toString()).apply()
    }

    private companion object {
        const val PREFS_NAME = "daily_intro"
        const val KEY_LAST_INTRO_DATE = "last_intro_date"
    }
}
