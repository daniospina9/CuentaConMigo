package com.example.cuentaconmigo.core.util

import java.text.Normalizer
import kotlin.math.abs

private val diacritics = Regex("\\p{M}+")

/** Lowercases, strips accents and trims, so "Energía " and "energia" compare equal. */
internal fun normalizeForSearch(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(diacritics, "")
        .lowercase()
        .trim()

/** Representations a user may type for an amount stored in centavos (e.g. 12000000 -> "120000", "120.000", "120.000,00"). */
private fun amountVariants(amountCentavos: Long, withDecimals: Boolean): List<String> {
    val absolute = abs(amountCentavos)
    val grouped = absolute.toCopString().removePrefix("$").trim()   // "120.000,00"
    val plain = grouped.replace(".", "")                              // "120000,00"
    val groupedWhole = grouped.substringBefore(',')                   // "120.000"
    val plainWhole = plain.substringBefore(',')                       // "120000"
    // Decimal-bearing forms only when the user typed a comma, so "00" or "," don't match every row.
    return if (withDecimals) listOf(grouped, plain) else listOf(groupedWhole, plainWhole)
}

/**
 * Case- and accent-insensitive search used by the movement lists.
 * A blank [query] matches everything. Otherwise it matches when it is contained in any of [texts]
 * or in any usual written form of [amountCentavos].
 */
fun matchesSearchQuery(query: String, amountCentavos: Long, vararg texts: String?): Boolean {
    val q = normalizeForSearch(query)
    if (q.isEmpty()) return true
    if (texts.any { it != null && normalizeForSearch(it).contains(q) }) return true
    val amountQuery = q.removePrefix("$").trim()
    if (!amountQuery.any { it.isDigit() } || !amountQuery.all { it.isDigit() || it == '.' || it == ',' }) return false
    return amountVariants(amountCentavos, withDecimals = ',' in amountQuery).any { it.contains(amountQuery) }
}
