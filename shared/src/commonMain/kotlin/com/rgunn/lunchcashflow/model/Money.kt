package com.rgunn.lunchcashflow.model

import kotlin.math.abs

fun centsToUsdString(cents: Long): String {
    val sign = if (cents < 0) "-" else ""
    val v = abs(cents)
    val dollars = v / 100
    val rem = v % 100
    return "$sign$$dollars.${rem.toString().padStart(2, '0')}"
}

/**
 * Compact format intended for tight UI like calendar cells.
 * Examples: $123.45, -$987.00, $12.3k, -$1.2M
 */
fun centsToUsdCompactString(cents: Long): String {
    val negative = cents < 0
    val v = abs(cents)
    val dollars = v / 100.0

    fun fmt(x: Double, suffix: String): String {
        val s = if (x >= 100) x.toInt().toString() else {
            // show 1 decimal for smaller compact values
            val rounded = kotlin.math.round(x * 10.0) / 10.0
            if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
        }
        return "$" + s + suffix
    }

    val base = when {
        dollars >= 1_000_000 -> fmt(dollars / 1_000_000.0, "M")
        dollars >= 10_000 -> fmt(dollars / 1_000.0, "k")
        else -> centsToUsdString(if (negative) -v else v)
    }

    return if (negative && !base.startsWith("-")) "-$base" else base
}
