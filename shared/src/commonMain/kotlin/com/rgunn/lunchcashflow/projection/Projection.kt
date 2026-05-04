package com.rgunn.lunchcashflow.projection

import com.rgunn.lunchcashflow.model.CashEvent
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

data class ProjectedDay(
    val date: LocalDate,
    val endOfDayBalanceCents: Long,
    val events: List<CashEvent>
)

fun projectDailyBalances(
    startDate: LocalDate,
    days: Int,
    openingBalanceCents: Long,
    events: List<CashEvent>,
): List<ProjectedDay> {
    val eventsByDate = events.groupBy { it.date }
    val result = ArrayList<ProjectedDay>(days)

    var bal = openingBalanceCents
    for (i in 0 until days) {
        val d = startDate.plus(i, DateTimeUnit.DAY)
        val dayEvents = eventsByDate[d].orEmpty().sortedBy { it.kind.name }
        val delta = dayEvents.sumOf { it.amountCents }
        bal += delta
        result += ProjectedDay(
            date = d,
            endOfDayBalanceCents = bal,
            events = dayEvents
        )
    }
    return result
}
