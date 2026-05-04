package com.rgunn.lunchcashflow.model

/** Suggested recurring occurrence to link a transaction to (for avoiding double-counting in forecasts). */
data class RecurringLinkSuggestion(
    val kind: RecurringLinkKind,
    val recurringId: String,
    val recurringName: String,
    val occurrenceDateIso: String,
    val score: Int,
    val dayDiff: Int,
    val expectedAmountCentsAbs: Long,
)
