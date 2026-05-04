package com.rgunn.lunchcashflow.goals

import com.rgunn.lunchcashflow.model.*
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.plus

object GoalPlanner {
    private const val MAX_OCCURRENCES_GUARD = 5000
    private const val TRANSFER_LABEL = "Goal transfer"

    /**
     * Generates goal transfer events between [rangeStart] and [rangeEnd] inclusive.
     *
     * Each occurrence generates two CashEvents:
     * - funding account: negative
     * - goal account: positive
     */
    fun generateEvents(
        goals: List<Goal>,
        rangeStart: LocalDate,
        rangeEnd: LocalDate,
        goalOpeningBalanceByAccountId: Map<String, Long>,
        goalPaymentOverrideAmountByKey: Map<Pair<String, String>, Long> = emptyMap(),
    ): List<CashEvent> {
        val out = ArrayList<CashEvent>()

        for (goal in goals) {
            if (!goal.active) continue

            val goalStart = LocalDate.parse(goal.startDateIso)
            val from = maxOf(rangeStart, goalStart)
            if (from > rangeEnd) continue

            when (goal.mode) {
                GoalMode.FIXED -> out += generateFixedEvents(
                    goal = goal,
                    from = from,
                    to = rangeEnd,
                    overrideAmountByKey = goalPaymentOverrideAmountByKey,
                )

                GoalMode.TARGET -> out += generateTargetEvents(
                    goal = goal,
                    goalStart = goalStart,
                    rangeStart = rangeStart,
                    rangeEnd = rangeEnd,
                    from = from,
                    overrideAmountByKey = goalPaymentOverrideAmountByKey,
                    goalOpeningBalanceByAccountId = goalOpeningBalanceByAccountId,
                )
            }
        }

        return out
    }

    private fun generateFixedEvents(
        goal: Goal,
        from: LocalDate,
        to: LocalDate,
        overrideAmountByKey: Map<Pair<String, String>, Long>,
    ): List<CashEvent> {
        val occurrences = occurrencesInRangeInternal(goal, from, to)
        if (occurrences.isEmpty()) return emptyList()

        val defaultAmount = (goal.fixedAmountCents ?: 0L).coerceAtLeast(0L)
        if (defaultAmount <= 0L && overrideAmountByKey.none { it.key.first == goal.id }) return emptyList()

        val out = ArrayList<CashEvent>(occurrences.size * 2)
        for (date in occurrences) {
            val override = overrideAmountByKey[goal.id to date.toString()]?.coerceAtLeast(0L)
            val amount = override ?: defaultAmount
            if (amount <= 0L) continue
            out += transferEvents(goal, date, amount)
        }
        return out
    }

    private fun generateTargetEvents(
        goal: Goal,
        goalStart: LocalDate,
        rangeStart: LocalDate,
        rangeEnd: LocalDate,
        from: LocalDate,
        overrideAmountByKey: Map<Pair<String, String>, Long>,
        goalOpeningBalanceByAccountId: Map<String, Long>,
    ): List<CashEvent> {
        val targetDateIso = goal.targetDateIso ?: return emptyList()
        val targetDate = LocalDate.parse(targetDateIso)
        val target = (goal.targetAmountCents ?: 0L).coerceAtLeast(0L)

        // Only plan occurrences up to targetDate (but still bounded by our projection range).
        val occToTarget = occurrencesInRangeInternal(goal, from, minOf(rangeEnd, targetDate))
        if (occToTarget.isEmpty()) return emptyList()

        val opening = goalOpeningBalanceByAccountId[goal.goalAccountId] ?: 0L
        val remainingTotal = (target - opening).coerceAtLeast(0L)
        if (remainingTotal == 0L) return emptyList()

        // Use count of occurrences from (max(goal start, range start)) to (min(target date, range end))
        // so per-occurrence is stable across the projection range.
        val allOcc = occurrencesInRangeInternal(goal, maxOf(goalStart, rangeStart), minOf(targetDate, rangeEnd))
        val n = allOcc.size
        if (n <= 0) return emptyList()
        val per = divCeil(remainingTotal, n.toLong())

        var current = opening
        val out = ArrayList<CashEvent>(occToTarget.size * 2)
        for (date in occToTarget) {
            if (goal.autoStop && current >= target) break

            val needed = (target - current).coerceAtLeast(0L)
            val defaultAmount = if (goal.autoStop) minOf(per, needed) else per
            val override = overrideAmountByKey[goal.id to date.toString()]?.coerceAtLeast(0L)
            val amount = override ?: defaultAmount
            if (amount <= 0L) continue

            out += transferEvents(goal, date, amount)
            current += amount
        }
        return out
    }

    private fun transferEvents(goal: Goal, date: LocalDate, amountCents: Long): List<CashEvent> {
        return listOf(
            CashEvent(
                date = date,
                accountId = goal.fundingAccountId,
                description = "$TRANSFER_LABEL → ${goal.goalAccountId}",
                amountCents = -amountCents,
                kind = CashEvent.Kind.GOAL,
            ),
            CashEvent(
                date = date,
                accountId = goal.goalAccountId,
                description = "$TRANSFER_LABEL from ${goal.fundingAccountId}",
                amountCents = amountCents,
                kind = CashEvent.Kind.GOAL,
            )
        )
    }

    private fun sundayIndex(dow: kotlinx.datetime.DayOfWeek): Int = when (dow) {
        kotlinx.datetime.DayOfWeek.SUNDAY -> 0
        kotlinx.datetime.DayOfWeek.MONDAY -> 1
        kotlinx.datetime.DayOfWeek.TUESDAY -> 2
        kotlinx.datetime.DayOfWeek.WEDNESDAY -> 3
        kotlinx.datetime.DayOfWeek.THURSDAY -> 4
        kotlinx.datetime.DayOfWeek.FRIDAY -> 5
        else -> 6
    }

    fun occurrencesInRange(goal: Goal, rangeStart: LocalDate, rangeEnd: LocalDate): List<LocalDate> {
        return occurrencesInRangeInternal(goal, rangeStart, rangeEnd)
    }

    private fun occurrencesInRangeInternal(goal: Goal, rangeStart: LocalDate, rangeEnd: LocalDate): List<LocalDate> {
        return when (goal.scheduleType) {
            GoalScheduleType.WEEKLY -> weeklyOccurrences(goal, rangeStart, rangeEnd, stepWeeks = 1)
            GoalScheduleType.BIWEEKLY -> weeklyOccurrences(goal, rangeStart, rangeEnd, stepWeeks = 2)
            GoalScheduleType.MONTHLY -> monthlyOccurrences(goal, rangeStart, rangeEnd)
        }
    }

    private fun weeklyOccurrences(goal: Goal, rangeStart: LocalDate, rangeEnd: LocalDate, stepWeeks: Int): List<LocalDate> {
        val dow = goal.dayOfWeek ?: return emptyList() // 0..6 Sun..Sat

        // Find the first date >= rangeStart that matches the desired day-of-week.
        val currentDow = sundayIndex(rangeStart.dayOfWeek)
        val deltaDays = (dow - currentDow + 7) % 7
        var d = rangeStart.plus(deltaDays, DateTimeUnit.DAY)
        if (d > rangeEnd) return emptyList()

        val out = ArrayList<LocalDate>()
        while (d <= rangeEnd) {
            out += d
            d = d.plus((7 * stepWeeks), DateTimeUnit.DAY)
            if (out.size > MAX_OCCURRENCES_GUARD) break
        }
        return out
    }

    private fun monthlyOccurrences(goal: Goal, rangeStart: LocalDate, rangeEnd: LocalDate): List<LocalDate> {
        val dom = (goal.dayOfMonth ?: 1).coerceIn(1, 31)
        val out = ArrayList<LocalDate>()

        var y = rangeStart.year
        var m = rangeStart.month
        while (compareYearMonth(y, m, rangeEnd.year, rangeEnd.month) <= 0) {
            val lastDay = daysInMonth(y, m)
            val day = dom.coerceIn(1, lastDay)
            val candidate = LocalDate(y, m, day)

            if (candidate in rangeStart..rangeEnd) {
                out += candidate
            }

            val next = nextYearMonth(y, m)
            y = next.first
            m = next.second

            if (out.size > MAX_OCCURRENCES_GUARD) break
        }

        return out
    }

    private fun compareYearMonth(y1: Int, m1: Month, y2: Int, m2: Month): Int {
        val yd = y1 - y2
        if (yd != 0) return yd
        return m1.ordinal - m2.ordinal
    }

    private fun nextYearMonth(year: Int, month: Month): Pair<Int, Month> {
        return if (month == Month.DECEMBER) {
            (year + 1) to Month.JANUARY
        } else {
            year to Month.entries[month.ordinal + 1]
        }
    }

    private fun daysInMonth(year: Int, month: Month): Int {
        return when (month) {
            Month.JANUARY, Month.MARCH, Month.MAY, Month.JULY, Month.AUGUST, Month.OCTOBER, Month.DECEMBER -> 31
            Month.APRIL, Month.JUNE, Month.SEPTEMBER, Month.NOVEMBER -> 30
            Month.FEBRUARY -> if (isLeapYear(year)) 29 else 28
            else -> {30}
        }
    }

    private fun isLeapYear(year: Int): Boolean {
        return (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)
    }

    private fun divCeil(a: Long, b: Long): Long {
        if (b <= 0) return 0
        return (a + b - 1) / b
    }
}
