package com.rgunn.lunchcashflow.network

import kotlin.math.abs

/**
 * Converts an API decimal string (up to 4 decimal places) to cents (2 decimals) using string math.
 * Examples:
 *  - "53.1900" -> 5319
 *  - "-14.1800" -> -1418
 */
fun amountStringToCents(amount: String): Long {
    val trimmed = amount.trim()
    if (trimmed.isEmpty()) return 0L

    val negative = trimmed.startsWith("-")
    val normalized = if (negative) trimmed.drop(1) else trimmed

    val parts = normalized.split(".")
    val whole = parts[0].ifEmpty { "0" }
    val fracRaw = parts.getOrNull(1) ?: ""

    // take up to 2 decimals but round using 3rd decimal (from up to 4)
    val fracPadded = (fracRaw + "0000").take(4)
    val first2 = fracPadded.take(2)
    val third = fracPadded.getOrNull(2)?.digitToIntOrNull() ?: 0

    val centsBase = (whole.toLongOrNull() ?: 0L) * 100L + (first2.toLongOrNull() ?: 0L)
    val rounded = centsBase + if (third >= 5) 1L else 0L

    return if (negative) -abs(rounded) else abs(rounded)
}
