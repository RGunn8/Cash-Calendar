package com.rgunn.lunchcashflow.ui.util

import kotlinx.datetime.LocalDate

object DateFormat {
    private val monthShort = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    )

    /** Format as `MMM d, yyyy` (e.g. `Apr 30, 2026`). */
    fun display(date: LocalDate): String {
        val m = monthShort.getOrElse(date.monthNumber - 1) { date.monthNumber.toString() }
        return "$m ${date.dayOfMonth}, ${date.year}"
    }

    /** Parse ISO `yyyy-mm-dd` and format as `MMM d, yyyy`. Falls back to original if parse fails. */
    fun displayIso(dateIso: String): String {
        return runCatching { LocalDate.parse(dateIso) }.getOrNull()?.let(::display) ?: dateIso
    }
}

