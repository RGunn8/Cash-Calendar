package com.rgunn.lunchcashflow.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rgunn.lunchcashflow.model.*
import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.projection.ProjectedDay
import com.rgunn.lunchcashflow.projection.projectDailyBalances
import com.rgunn.lunchcashflow.goals.GoalPlanner
import com.rgunn.lunchcashflow.sync.LunchMoneySync
import com.rgunn.lunchcashflow.ui.stores.CalendarIntent
import com.rgunn.lunchcashflow.ui.stores.CalendarStore
import com.rgunn.lunchcashflow.ui.util.DateFormat
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.datetime.*

enum class CalendarView(val days: Int?, val label: String) {
    MONTH(null, "Month"),
    D7(7, "7"),
    D14(14, "14"),
}

enum class CalendarDataMode { FORECAST, ACTUALS }

private enum class PhoneCalendarView { AGENDA, WEEK }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalendarRoute(repo: LocalRepository, store: CalendarStore) {
    val scope = rememberCoroutineScope()

    // Ensure scenario exists
    LaunchedEffect(Unit) { repo.ensureDefaultScenario() }

    val accountsAll by repo.observeAccounts().collectAsState(initial = emptyList())
    val bills by repo.observeBills(accountId = null).collectAsState(initial = emptyList())
    val income by repo.observeIncome(accountId = null).collectAsState(initial = emptyList())
    val goals by repo.observeGoals().collectAsState(initial = emptyList())

    val scenarioEnabled by repo.observeScenarioEnabled().collectAsState(initial = true)

    val config by store.state.collectAsState()

    val lmTokenRaw by repo
        .observeSyncState(LunchMoneySync.KEY_TOKEN)
        .collectAsState(initial = null)

    val defaultPlanningAccountIdRaw by repo
        .observeSyncState("default_planning_account_id")
        .collectAsState(initial = null)

    val tz = remember { TimeZone.currentSystemDefault() }
    val today = remember { Clock.System.todayIn(tz) }

    val view = config.view
    val dataMode = config.dataMode

    val goalAccountIds = remember(goals) { goals.map { it.goalAccountId }.toSet() }

    // Multi-account selection (accounts included in projection + goal accounts)
    val includedAccounts = remember(accountsAll, goalAccountIds) {
        accountsAll.filter { it.includeInProjection || it.id in goalAccountIds }
    }
    val includedAccountIds = remember(includedAccounts) { includedAccounts.map { it.id }.toSet() }

    // Let the store load/sanitize persisted calendar config once accounts are known.
    LaunchedEffect(includedAccountIds) {
        store.dispatch(CalendarIntent.SetIncludedAccountIds(includedAccountIds))
    }

    val selectedAccountIds = config.selectedAccountIds

    val anchorDate = config.anchorDate

    val gridStart = remember(anchorDate, view) {
        if (view == CalendarView.MONTH) {
            LocalDate(anchorDate.year, anchorDate.month, 1)
        } else {
            anchorDate
        }
    }

    val displayDates: List<LocalDate> = remember(gridStart, view) {
        if (view == CalendarView.MONTH) {
            val daysInMonth = when (gridStart.month) {
                Month.JANUARY, Month.MARCH, Month.MAY, Month.JULY, Month.AUGUST, Month.OCTOBER, Month.DECEMBER -> 31
                Month.APRIL, Month.JUNE, Month.SEPTEMBER, Month.NOVEMBER -> 30
                Month.FEBRUARY -> {
                    val y = gridStart.year
                    val leap = (y % 4 == 0 && y % 100 != 0) || (y % 400 == 0)
                    if (leap) 29 else 28
                }
                else -> 30
            }
            (0 until daysInMonth).map { i -> gridStart.plus(i, DateTimeUnit.DAY) }
        } else {
            val n = view.days ?: 14
            (0 until n).map { i -> gridStart.plus(i, DateTimeUnit.DAY) }
        }
    }

    val displayEnd = remember(displayDates) { displayDates.last() }

    // Projection accounts are those included AND selected in this calendar view
    val projectionAccounts = remember(includedAccounts, selectedAccountIds) {
        includedAccounts.filter { it.id in selectedAccountIds }
    }

    val projectionAccountIds = remember(projectionAccounts) { projectionAccounts.map { it.id }.toSet() }

    // Projection range covers the displayed grid.
    // If looking at a future month, start at today so balances incorporate current state.
    // If looking at a past month, start at the grid start (best-effort based on stored opening balances).
    val projStart = if (gridStart > today) today else gridStart
    val projEnd = displayEnd
    val projDays = daysBetweenInclusive(projStart, projEnd)

    val showLunchMoneyTxnsInCalendar by repo
        .observeSyncStateBoolean("calendar_show_lunchmoney_transactions", default = true)
        .collectAsState(initial = true)

    val showBillsInCalendar by repo
        .observeSyncStateBoolean("calendar_show_bills", default = true)
        .collectAsState(initial = true)

    val lmLastSyncIso by repo
        .observeSyncState(LunchMoneySync.KEY_LAST_SYNC_ISO)
        .collectAsState(initial = null)

    val lmSyncStartIsoRaw by repo
        .observeSyncState(LunchMoneySync.KEY_SYNC_START_DATE)
        .collectAsState(initial = null)

    val lmSyncStartDate: LocalDate? = remember(lmSyncStartIsoRaw) {
        val raw = lmSyncStartIsoRaw?.trim().orEmpty()
        val iso = raw.take(10)
        runCatching { LocalDate.parse(iso) }.getOrNull()
    }

    val balanceAsOfDate: LocalDate = remember(lmLastSyncIso, today) {
        val raw = lmLastSyncIso?.trim().orEmpty()
        val iso = raw.take(10)
        runCatching { LocalDate.parse(iso) }.getOrNull() ?: today
    }

    // Transactions used for events on the displayed grid
    val txnsAll by repo.observeTransactionsInRange(
        startDateIso = projStart.toString(),
        endDateIso = projEnd.toString(),
        accountId = null,
    ).collectAsState(initial = emptyList())

    // For Lunch Money accounts, opening_balance_cents is the synced balance "as of" last sync.
    // When looking at a past month, we roll back from that balance using transactions since projStart
    // so the daily curve shows actual ups/downs from Lunch Money transactions.
    val txnsForOpeningFlow = remember(projStart, balanceAsOfDate) {
        if (balanceAsOfDate < projStart) {
            flowOf(emptyList())
        } else {
            repo.observeTransactionsInRange(
                startDateIso = projStart.toString(),
                endDateIso = balanceAsOfDate.toString(),
                accountId = null,
            )
        }
    }

    val txnsForOpeningAll by txnsForOpeningFlow.collectAsState(initial = emptyList())

    val adjustmentsAll by repo.observeScenarioAdjustmentsInRange(
        startDateIso = projStart.toString(),
        endDateIso = projEnd.toString(),
        accountId = null,
    ).collectAsState(initial = emptyList())

    // Planned expenses/income (future one-offs)
    val plannedExpensesAll by repo.observePlannedExpensesInRange(
        startDateIso = projStart.toString(),
        endDateIso = projEnd.toString(),
    ).collectAsState(initial = emptyList())

    val plannedIncomeAll by repo.observePlannedIncomeInRange(
        startDateIso = projStart.toString(),
        endDateIso = projEnd.toString(),
    ).collectAsState(initial = emptyList())

    // Overrides for recurring items
    val billOverrides by repo.observeBillOverridesInRange(
        startDateIso = projStart.toString(),
        endDateIso = projEnd.toString(),
    ).collectAsState(initial = emptyList())

    val incomeOverrides by repo.observeIncomeOverridesInRange(
        startDateIso = projStart.toString(),
        endDateIso = projEnd.toString(),
    ).collectAsState(initial = emptyList())

    val goalPaymentOverrides by repo.observeGoalPaymentOverridesInRange(
        startDateIso = projStart.toString(),
        endDateIso = projEnd.toString(),
    ).collectAsState(initial = emptyList())

    val goalPaymentOverrideAmountByKey = remember(goalPaymentOverrides) {
        goalPaymentOverrides.associate { (it.goalId to it.dateIso) to it.amountCents }
    }

    // Links between actual transactions and scheduled occurrences (avoid double-counting)
    val txnLinks by repo.observeTransactionRecurringLinksInRange(
        startDateIso = projStart.toString(),
        endDateIso = projEnd.toString(),
    ).collectAsState(initial = emptyList())

    val billOverrideAmountByKey = remember(billOverrides) {
        billOverrides.associate { (it.billId to it.dateIso) to it.amountCents }
    }
    val incomeOverrideAmountByKey = remember(incomeOverrides) {
        incomeOverrides.associate { (it.incomeId to it.dateIso) to it.amountCents }
    }

    val openingByAccountId = remember(projectionAccounts, txnsForOpeningAll) {
        projectionAccounts.associate { a ->
            val isLunchMoney = !a.lunchMoneyId.isNullOrBlank()
            if (!isLunchMoney) {
                a.id to a.openingBalanceCents
            } else {
                val delta = txnsForOpeningAll
                    .asSequence()
                    .filter { it.accountId == a.id }
                    .sumOf { it.amountCents }
                a.id to (a.openingBalanceCents - delta)
            }
        }
    }

    val opening = projectionAccounts.sumOf { openingByAccountId[it.id] ?: it.openingBalanceCents }

    val goalOpeningBalanceByAccountId = remember(accountsAll) { accountsAll.associate { it.id to it.openingBalanceCents } }

    val events = remember(
        bills,
        income,
        goals,
        txnsAll,
        showLunchMoneyTxnsInCalendar,
        adjustmentsAll,
        plannedExpensesAll,
        plannedIncomeAll,
        txnLinks,
        scenarioEnabled,
        projStart,
        projEnd,
        today,
        dataMode,
        billOverrideAmountByKey,
        incomeOverrideAmountByKey,
        projectionAccountIds,
        goalOpeningBalanceByAccountId,
    ) {
        buildList {
            fun shouldIncludeForProjection(accountId: String): Boolean {
                return accountId in projectionAccountIds
            }

            fun sundayIndex(dow: DayOfWeek): Int = when (dow) {
                DayOfWeek.SUNDAY -> 0
                DayOfWeek.MONDAY -> 1
                DayOfWeek.TUESDAY -> 2
                DayOfWeek.WEDNESDAY -> 3
                DayOfWeek.THURSDAY -> 4
                DayOfWeek.FRIDAY -> 5
                DayOfWeek.SATURDAY -> 6
                else -> 0
            }

            fun scheduleDow(dueDayOfWeek: Int?, scheduleStartDateIso: String?): Int {
                if (dueDayOfWeek != null) return dueDayOfWeek
                val start = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                return start?.dayOfWeek?.let(::sundayIndex) ?: 0
            }

            fun nextDowOnOrAfter(date: LocalDate, targetDow: Int): LocalDate {
                val cur = sundayIndex(date.dayOfWeek)
                val delta = (targetDow - cur + 7) % 7
                return LocalDate.fromEpochDays(date.toEpochDays() + delta)
            }

            fun datesForSchedule(
                scheduleType: ScheduleType,
                scheduleStartDateIso: String?,
                dueDayOfWeek: Int?,
                dueDayOfMonth: Int,
            ): List<LocalDate> {
                return when (scheduleType) {
                    ScheduleType.MONTHLY -> {
                        val start = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                        val anchor = maxOf(projStart, start ?: projStart)
                        val months = monthsBetweenInclusive(anchor, projEnd)
                        months
                            .map { dueDateFor(dueDayOfMonth, it) }
                            .filter { it in projStart..projEnd }
                            .filter { start == null || it >= start }
                    }

                    ScheduleType.BIMONTHLY -> {
                        val base = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: projStart
                        val startAnchor = maxOf(projStart, base)
                        val endIdx = projEnd.year * 12 + (projEnd.monthNumber - 1)

                        val baseIdx = base.year * 12 + (base.monthNumber - 1)
                        val startIdx = startAnchor.year * 12 + (startAnchor.monthNumber - 1)

                        var idx = baseIdx
                        if (idx < startIdx) {
                            val diff = startIdx - idx
                            val steps = (diff + 1) / 2
                            idx += steps * 2
                        }

                        val out = mutableListOf<LocalDate>()
                        while (idx <= endIdx) {
                            val y = idx / 12
                            val m = (idx % 12) + 1
                            val d = dueDateFor(dueDayOfMonth, MonthRef(y, Month(m)))
                            if (d >= startAnchor && d in projStart..projEnd) out += d
                            idx += 2
                            if (out.size > 2000) break
                        }
                        out
                    }

                    ScheduleType.YEARLY -> {
                        val base = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: projStart
                        val startAnchor = maxOf(projStart, base)
                        val out = mutableListOf<LocalDate>()
                        for (y in startAnchor.year..projEnd.year) {
                            val d = dueDateFor(dueDayOfMonth, MonthRef(y, base.month))
                            if (d < base) continue
                            if (d < startAnchor) continue
                            if (d in projStart..projEnd) out += d
                        }
                        out
                    }

                    ScheduleType.WEEKLY -> {
                        val dow = scheduleDow(dueDayOfWeek, scheduleStartDateIso)
                        val startAnchor = maxOf(
                            projStart,
                            scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: projStart,
                        )

                        val out = mutableListOf<LocalDate>()
                        var d = nextDowOnOrAfter(startAnchor, dow)
                        while (d <= projEnd) {
                            if (d >= projStart) out += d
                            d = LocalDate.fromEpochDays(d.toEpochDays() + 7)
                        }
                        out
                    }

                    ScheduleType.BIWEEKLY -> {
                        val dow = scheduleDow(dueDayOfWeek, scheduleStartDateIso)
                        val base = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                            ?: nextDowOnOrAfter(projStart, dow)

                        val baseEpoch = base.toEpochDays()
                        val startEpoch = projStart.toEpochDays()

                        var epoch = baseEpoch
                        if (epoch < startEpoch) {
                            val diff = startEpoch - epoch
                            val steps = (diff + 13) / 14
                            epoch += steps * 14
                        }

                        val out = mutableListOf<LocalDate>()
                        var d = LocalDate.fromEpochDays(epoch)
                        while (d <= projEnd) {
                            if (d >= projStart && d >= base) out += d
                            d = LocalDate.fromEpochDays(d.toEpochDays() + 14)
                        }
                        out
                    }
                }
            }

            if (dataMode == CalendarDataMode.FORECAST) {
                val linkedBillKeys = txnLinks
                    .filter { it.kind == RecurringLinkKind.BILL }
                    .map { it.recurringId to it.occurrenceDateIso }
                    .toSet()

                val linkedIncomeKeys = txnLinks
                    .filter { it.kind == RecurringLinkKind.INCOME }
                    .map { it.recurringId to it.occurrenceDateIso }
                    .toSet()

                bills.filter { it.active }.forEach { b ->
                    if (!shouldIncludeForProjection(b.accountId)) return@forEach

                    val dates = datesForSchedule(
                        scheduleType = b.scheduleType,
                        scheduleStartDateIso = b.scheduleStartDateIso,
                        dueDayOfWeek = b.dueDayOfWeek,
                        dueDayOfMonth = b.dueDayOfMonth,
                    )

                    for (date in dates) {
                        // Only forecast future occurrences; past/present should be driven by actual transactions.
                        if (date <= today) continue

                        val key = b.id to date.toString()
                        if (key in linkedBillKeys) continue

                        val overrideCents = billOverrideAmountByKey[key]
                        val amountUsed = overrideCents ?: b.defaultAmountCents

                        add(
                            CashEvent(
                                date = date,
                                accountId = b.accountId,
                                description = "Bill: ${b.name}",
                                amountCents = -amountUsed,
                                kind = CashEvent.Kind.BILL,
                            )
                        )
                    }
                }

                income.filter { it.active }.forEach { inc ->
                    if (!shouldIncludeForProjection(inc.accountId)) return@forEach

                    val dates = datesForSchedule(
                        scheduleType = inc.scheduleType,
                        scheduleStartDateIso = inc.scheduleStartDateIso,
                        dueDayOfWeek = inc.dueDayOfWeek,
                        dueDayOfMonth = inc.dueDayOfMonth,
                    )

                    for (date in dates) {
                        // Only forecast future occurrences; past/present should be driven by actual transactions.
                        if (date <= today) continue

                        val key = inc.id to date.toString()
                        if (key in linkedIncomeKeys) continue

                        val overrideCents = incomeOverrideAmountByKey[key]
                        val amountUsed = overrideCents ?: inc.defaultAmountCents

                        add(
                            CashEvent(
                                date = date,
                                accountId = inc.accountId,
                                description = "Income: ${inc.name}",
                                amountCents = amountUsed,
                                kind = CashEvent.Kind.INCOME,
                            )
                        )
                    }
                }
            }

            // Transactions
            txnsAll.forEach { t ->
                if (!shouldIncludeForProjection(t.accountId)) return@forEach
                if (!showLunchMoneyTxnsInCalendar && t.source == "LUNCHMONEY") return@forEach
                val date = LocalDate.parse(t.dateIso)
                if (date in projStart..projEnd) {
                    add(
                        CashEvent(
                            date = date,
                            accountId = t.accountId,
                            description = "Txn: ${(t.payee ?: "(no payee)")}",
                            amountCents = t.amountCents,
                            kind = CashEvent.Kind.TRANSACTION,
                        )
                    )
                }
            }

            if (dataMode == CalendarDataMode.FORECAST) {
                // Planned expenses
                plannedExpensesAll.forEach { e ->
                    if (!shouldIncludeForProjection(e.accountId)) return@forEach
                    val date = LocalDate.parse(e.dateIso)
                    if (date <= today) return@forEach
                    if (date in projStart..projEnd) {
                        add(
                            CashEvent(
                                date = date,
                                accountId = e.accountId,
                                description = "Expense: ${e.description}",
                                amountCents = -kotlin.math.abs(e.amountCents),
                                kind = CashEvent.Kind.EXPENSE,
                            )
                        )
                    }
                }

                // Planned income
                plannedIncomeAll.forEach { inc ->
                    if (!shouldIncludeForProjection(inc.accountId)) return@forEach
                    val date = LocalDate.parse(inc.dateIso)
                    if (date <= today) return@forEach
                    if (date in projStart..projEnd) {
                        add(
                            CashEvent(
                                date = date,
                                accountId = inc.accountId,
                                description = "Income: ${inc.description}",
                                amountCents = kotlin.math.abs(inc.amountCents),
                                kind = CashEvent.Kind.INCOME,
                            )
                        )
                    }
                }

                // Scenario adjustments
                if (scenarioEnabled) {
                    adjustmentsAll.forEach { a ->
                        if (!shouldIncludeForProjection(a.accountId)) return@forEach
                        val date = LocalDate.parse(a.dateIso)
                        if (date <= today) return@forEach
                        if (date in projStart..projEnd) {
                            add(
                                CashEvent(
                                    date = date,
                                    accountId = a.accountId,
                                    description = "What-if: ${(a.description ?: "Adjustment")}",
                                    amountCents = a.amountCents,
                                    kind = CashEvent.Kind.SCENARIO,
                                )
                            )
                        }
                    }
                }

                // Goals (planned transfers)
                val goalEvents = GoalPlanner.generateEvents(
                    goals = goals,
                    rangeStart = projStart,
                    rangeEnd = projEnd,
                    goalOpeningBalanceByAccountId = goalOpeningBalanceByAccountId,
                    goalPaymentOverrideAmountByKey = goalPaymentOverrideAmountByKey,
                )

                goalEvents.forEach { e ->
                    // Apply same account filtering as other events
                    if (!shouldIncludeForProjection(e.accountId)) return@forEach
                    // Only forecast future goal events
                    if (e.date <= today) return@forEach
                    add(e)
                }
            }
        }
    }

    val projected: List<ProjectedDay> = remember(events, opening, projStart, projDays) {
        projectDailyBalances(
            startDate = projStart,
            days = projDays,
            openingBalanceCents = opening,
            events = events,
        )
    }

    val projectionMap = remember(projected) { projected.associateBy { it.date } }

    val accountPalette = listOf(
        Color(0xFF1976D2), // blue
        Color(0xFF2E7D32), // green
        Color(0xFFD32F2F), // red
        Color(0xFF7B1FA2), // purple
        Color(0xFFF57C00), // orange
        Color(0xFF00796B), // teal
        Color(0xFF5D4037), // brown
        Color(0xFF455A64), // blue-gray
    )

    // Stable colors per account (only for accounts included in projection).
    val accountColorById = remember(projectionAccounts) {
        projectionAccounts
            .sortedBy { it.name.lowercase() }
            .mapIndexed { idx, a -> a.id to accountPalette[idx % accountPalette.size] }
            .toMap()
    }

    // For "All accounts" view, compute a per-account projection so we can render a breakdown in each calendar cell.
    val perAccountProjectionMapById: Map<String, Map<LocalDate, ProjectedDay>> = remember(
        events,
        projectionAccounts,
        projStart,
        projDays,
    ) {
        if (projectionAccounts.size <= 1) {
            emptyMap()
        } else {
            projectionAccounts.associate { acct ->
                val acctEvents = events.filter { it.accountId == acct.id }
                val acctProjected = projectDailyBalances(
                    startDate = projStart,
                    days = projDays,
                    openingBalanceCents = openingByAccountId[acct.id] ?: acct.openingBalanceCents,
                    events = acctEvents,
                )
                acct.id to acctProjected.associateBy { it.date }
            }
        }
    }

    var selectedDay by remember { mutableStateOf<LocalDate?>(null) }
    var quickAddDay by remember { mutableStateOf<LocalDate?>(null) }
    var quickAddAction by remember { mutableStateOf<QuickAddAction?>(null) }

    // Quick add (long-press a day cell)
    quickAddDay?.let { day ->
        QuickAddMenuDialog(
            dateIso = day.toString(),
            canAddWhatIf = day >= today,
            onDismiss = { quickAddDay = null; quickAddAction = null },
            onPick = { quickAddAction = it },
        )
    }

    val quickDate = quickAddDay
    val action = quickAddAction
    if (quickDate != null && action != null) {
        val actionAccounts = accountsAll.filter { it.id in selectedAccountIds }.ifEmpty { accountsAll }
        val defaultId = selectedAccountIds.firstOrNull()
            ?: projectionAccounts.firstOrNull()?.id
            ?: actionAccounts.firstOrNull()?.id

        if (defaultId != null) {
            when (action) {
                QuickAddAction.TRANSACTION -> {
                    AddTransactionDialog(
                        accounts = actionAccounts,
                        defaultAccountId = defaultId,
                        onDismiss = { quickAddAction = null; quickAddDay = null },
                        onAdd = { acctId, amountUsd, payee, notes ->
                            quickAddAction = null
                            quickAddDay = null
                            val cents = ((amountUsd.toDoubleOrNull() ?: 0.0) * 100).toLong()
                            scope.launch {
                                repo.addManualTransaction(
                                    accountId = acctId,
                                    dateIso = quickDate.toString(),
                                    amountCents = cents,
                                    payee = payee,
                                    notes = notes,
                                )
                            }
                        }
                    )
                }

                QuickAddAction.PLANNED_EXPENSE -> {
                    PlannedOneOffDialog(
                        title = "Planned expense",
                        accounts = actionAccounts,
                        defaultAccountId = defaultId,
                        dateIso = quickDate.toString(),
                        onDismiss = { quickAddAction = null; quickAddDay = null },
                        onSave = { acctId, desc, amountUsd, notes ->
                            quickAddAction = null
                            quickAddDay = null
                            val cents = kotlin.math.abs(((amountUsd.toDoubleOrNull() ?: 0.0) * 100).toLong())
                            scope.launch {
                                repo.addPlannedExpense(
                                    accountId = acctId,
                                    dateIso = quickDate.toString(),
                                    description = desc.ifBlank { "Expense" },
                                    amountCents = cents,
                                    notes = notes,
                                    active = true,
                                )
                            }
                        }
                    )
                }

                QuickAddAction.PLANNED_INCOME -> {
                    PlannedOneOffDialog(
                        title = "Planned income",
                        accounts = actionAccounts,
                        defaultAccountId = defaultId,
                        dateIso = quickDate.toString(),
                        onDismiss = { quickAddAction = null; quickAddDay = null },
                        onSave = { acctId, desc, amountUsd, notes ->
                            quickAddAction = null
                            quickAddDay = null
                            val cents = kotlin.math.abs(((amountUsd.toDoubleOrNull() ?: 0.0) * 100).toLong())
                            scope.launch {
                                repo.addPlannedIncome(
                                    accountId = acctId,
                                    dateIso = quickDate.toString(),
                                    description = desc.ifBlank { "Income" },
                                    amountCents = cents,
                                    notes = notes,
                                    active = true,
                                )
                            }
                        }
                    )
                }

                QuickAddAction.WHAT_IF -> {
                    if (quickDate >= today) {
                        WhatIfDialog(
                            accounts = actionAccounts,
                            defaultAccountId = defaultId,
                            onDismiss = { quickAddAction = null; quickAddDay = null },
                            onAdd = { acctId, amountUsd, isWithdrawal, desc ->
                                quickAddAction = null
                                quickAddDay = null
                                val absCents = (((amountUsd.toDoubleOrNull() ?: 0.0).let { kotlin.math.abs(it) }) * 100).toLong()
                                val cents = if (isWithdrawal) -absCents else absCents
                                scope.launch {
                                    repo.addScenarioAdjustment(
                                        accountId = acctId,
                                        dateIso = quickDate.toString(),
                                        amountCents = cents,
                                        description = desc,
                                    )
                                }
                            }
                        )
                    } else {
                        quickAddAction = null
                    }
                }
            }
        }
    }

    // Day detail screen
    selectedDay?.let { day ->
        val txnsOnDate = remember(txnsAll, txnLinks, day, selectedAccountIds, showLunchMoneyTxnsInCalendar) {
            txnsAll
                .filter { it.dateIso == day.toString() }
                .filter { it.accountId in selectedAccountIds }
                .filter { showLunchMoneyTxnsInCalendar || it.source != "LUNCHMONEY" }
                .sortedByDescending { it.amountCents }
        }

        DayDetailScreen(
            date = day,
            projected = projectionMap[day],
            accountsAll = accountsAll,
            accountFilterIds = selectedAccountIds,
            bills = bills,
            income = income,
            billOverrideAmountByKey = billOverrideAmountByKey,
            incomeOverrideAmountByKey = incomeOverrideAmountByKey,
            transactionsOnDate = txnsOnDate,
            txnLinks = txnLinks,
            showForecastSections = dataMode == CalendarDataMode.FORECAST && day > today,
            showBillsCalendar = showBillsInCalendar,
            onBack = { selectedDay = null },
            onAddWhatIf = { accountId, amountCents, desc ->
                scope.launch {
                    repo.addScenarioAdjustment(
                        accountId = accountId,
                        dateIso = day.toString(),
                        amountCents = amountCents,
                        description = desc,
                    )
                }
            },
            onAddTransaction = { accountId, amountCents, payee, notes ->
                scope.launch {
                    repo.addManualTransaction(
                        accountId = accountId,
                        dateIso = day.toString(),
                        amountCents = amountCents,
                        payee = payee,
                        notes = notes,
                    )
                }
            },
            onUnlinkTransaction = { txnId ->
                scope.launch { repo.deleteTransactionRecurringLinkByTransactionId(txnId) }
            },
            onLinkTransactionToBill = { txnId, billId, occurrenceDateIso ->
                scope.launch {
                    repo.linkTransactionToRecurringOccurrence(
                        transactionId = txnId,
                        kind = RecurringLinkKind.BILL,
                        recurringId = billId,
                        occurrenceDateIso = occurrenceDateIso,
                        createdBy = "MANUAL",
                        reviewed = true,
                    )
                }
            },
            onLinkTransactionToIncome = { txnId, incomeId, occurrenceDateIso ->
                scope.launch {
                    repo.linkTransactionToRecurringOccurrence(
                        transactionId = txnId,
                        kind = RecurringLinkKind.INCOME,
                        recurringId = incomeId,
                        occurrenceDateIso = occurrenceDateIso,
                        createdBy = "MANUAL",
                        reviewed = true,
                    )
                }
            },
            onSetBillOverride = { billId, amountCents ->
                scope.launch { repo.setBillOverride(billId, day.toString(), amountCents) }
            },
            onSetIncomeOverride = { incomeId, amountCents ->
                scope.launch { repo.setIncomeOverride(incomeId, day.toString(), amountCents) }
            }
        )
        return
    }

    val density = LocalDensity.current
    var isNarrow by remember { mutableStateOf(false) }

    var mobileExpandedDay by remember { mutableStateOf<LocalDate?>(null) }
    var mobileDidInit by remember { mutableStateOf(false) }

    // Mobile defaults should run once when entering narrow mode, not on every recomposition.
    LaunchedEffect(isNarrow) {
        if (isNarrow) {
            if (!mobileDidInit) {
                store.dispatch(CalendarIntent.Today)
                if (view == CalendarView.MONTH) {
                    store.dispatch(CalendarIntent.SetView(CalendarView.D14))
                }
                mobileDidInit = true
            }
        } else {
            mobileDidInit = false
            mobileExpandedDay = null
        }
    }

    // In 3-day view, default the expanded panel to the first visible day when it is not set.
    LaunchedEffect(isNarrow, view, displayDates, mobileExpandedDay) {
        if (!isNarrow) return@LaunchedEffect
        if (view != CalendarView.D7) return@LaunchedEffect

        val first3 = displayDates.take(3)
        val preferred = if (today in first3) today else first3.firstOrNull()
        if (preferred != null && mobileExpandedDay == null) {
            mobileExpandedDay = preferred
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(6.dp)
            .onSizeChanged { size ->
                val w = with(density) { size.width.toDp() }
                isNarrow = w < 520.dp
            }
    ) {
        fun monthShiftStart(base: LocalDate, deltaMonths: Int): LocalDate {
            var y = base.year
            var m = base.monthNumber
            val total = (y * 12 + (m - 1)) + deltaMonths
            y = total / 12
            m = (total % 12) + 1
            return LocalDate(y, Month(m), 1)
        }

        if (!config.onboardingDismissed) {
            val hasAccounts = accountsAll.isNotEmpty()
            val hasBills = bills.any { it.active }
            val hasIncome = income.any { it.active }
            val hasDefaultAcct = defaultPlanningAccountIdRaw?.let { id -> accountsAll.any { it.id == id } } == true
            val hasLmToken = !lmTokenRaw?.trim().isNullOrBlank()

            val doneCount = listOf(hasAccounts, hasDefaultAcct, (hasBills || hasIncome), hasLmToken).count { it }

            Card(Modifier.fillMaxWidth(), elevation = 2.dp) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Getting started", style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { store.dispatch(CalendarIntent.DismissOnboarding) }) { Text("Dismiss") }
                    }

                    Text("$doneCount/4 complete", style = MaterialTheme.typography.caption)

                    Text("1. ${if (hasAccounts) "✓" else ""} Add at least one account", style = MaterialTheme.typography.body2)
                    Text("2. ${if (hasDefaultAcct) "✓" else ""} Set a default planning account (Settings)", style = MaterialTheme.typography.body2)
                    Text("3. ${if (hasBills || hasIncome) "✓" else ""} Add a bill and/or income (Planning)", style = MaterialTheme.typography.body2)
                    if (com.rgunn.lunchcashflow.FeatureFlags.LUNCH_MONEY_UI_ENABLED) {
                        Text("4. ${if (hasLmToken) "✓" else ""} Connect Lunch Money (Activity)", style = MaterialTheme.typography.body2)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }

        val headerEnd = remember(isNarrow, view, displayDates) {
            if (isNarrow && view == CalendarView.D7) displayDates.getOrNull(2) ?: displayDates.last() else displayDates.last()
        }

        val agendaListState = rememberLazyListState()
        var agendaNavTick by remember { mutableStateOf(0) }

        LaunchedEffect(agendaNavTick, isNarrow, view) {
            if (isNarrow && view != CalendarView.D7) {
                val alreadyTop = agendaListState.firstVisibleItemIndex == 0 && agendaListState.firstVisibleItemScrollOffset == 0
                if (!alreadyTop) {
                    agendaListState.animateScrollToItem(0)
                }
            }
        }

        val onPrevClick = {
            if (isNarrow && view == CalendarView.D7) {
                store.dispatch(CalendarIntent.SetAnchorDate(LocalDate.fromEpochDays(anchorDate.toEpochDays() - 3)))
                mobileExpandedDay = null
            } else {
                store.dispatch(CalendarIntent.Prev)
                if (isNarrow && view != CalendarView.D7) agendaNavTick++
            }
        }

        val onNextClick = {
            if (isNarrow && view == CalendarView.D7) {
                store.dispatch(CalendarIntent.SetAnchorDate(LocalDate.fromEpochDays(anchorDate.toEpochDays() + 3)))
                mobileExpandedDay = null
            } else {
                store.dispatch(CalendarIntent.Next)
                if (isNarrow && view != CalendarView.D7) agendaNavTick++
            }
        }

        val onTodayClick = {
            store.dispatch(CalendarIntent.Today)
            mobileExpandedDay = null
            if (isNarrow && view != CalendarView.D7) agendaNavTick++
        }

        if (isNarrow) {
            MobileHeaderRow(
                rangeStart = displayDates.first(),
                rangeEnd = headerEnd,
                onPrev = onPrevClick,
                onNext = onNextClick,
            )

            Spacer(Modifier.height(4.dp))

            // Controls row: Today on the leading side, Accounts on the trailing side.
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onTodayClick) { Text("Today", maxLines = 1) }
                MultiAccountFilter(
                    accounts = includedAccounts,
                    selectedAccountIds = selectedAccountIds,
                    onSelect = { store.dispatch(CalendarIntent.SetSelectedAccountIds(it)) },
                )
            }
        } else {
            HeaderRow(
                rangeStart = displayDates.first(),
                rangeEnd = headerEnd,
                onPrev = onPrevClick,
                onNext = onNextClick,
                onToday = onTodayClick,
                accounts = includedAccounts,
                selectedAccountIds = selectedAccountIds,
                onAccountSelect = { store.dispatch(CalendarIntent.SetSelectedAccountIds(it)) },
                showTodayButton = true,
            )
        }

        Spacer(Modifier.height(8.dp))

        if (isNarrow) {
            PhoneCalendarViewSelector(
                selected = if (view == CalendarView.D7) PhoneCalendarView.WEEK else PhoneCalendarView.AGENDA,
                onSelect = { pv ->
                    val v = when (pv) {
                        PhoneCalendarView.WEEK -> CalendarView.D7
                        PhoneCalendarView.AGENDA -> CalendarView.D14
                    }
                    store.dispatch(CalendarIntent.SetView(v))
                }
            )
        } else {
            CalendarViewSelector(view = view, onSelect = { store.dispatch(CalendarIntent.SetView(it)) })
        }

        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val forecastSelected = dataMode == CalendarDataMode.FORECAST
            if (forecastSelected) {
                Button(onClick = {
                    store.dispatch(CalendarIntent.SetDataMode(CalendarDataMode.FORECAST))
                    if (isNarrow && view != CalendarView.D7) agendaNavTick++
                }, modifier = Modifier.weight(1f)) { Text("Forecast", maxLines = 1) }
                OutlinedButton(onClick = {
                    store.dispatch(CalendarIntent.SetDataMode(CalendarDataMode.ACTUALS))
                    if (isNarrow && view != CalendarView.D7) agendaNavTick++
                }, modifier = Modifier.weight(1f)) { Text("Actuals", maxLines = 1) }
            } else {
                OutlinedButton(onClick = {
                    store.dispatch(CalendarIntent.SetDataMode(CalendarDataMode.FORECAST))
                    if (isNarrow && view != CalendarView.D7) agendaNavTick++
                }, modifier = Modifier.weight(1f)) { Text("Forecast", maxLines = 1) }
                Button(onClick = {
                    store.dispatch(CalendarIntent.SetDataMode(CalendarDataMode.ACTUALS))
                    if (isNarrow && view != CalendarView.D7) agendaNavTick++
                }, modifier = Modifier.weight(1f)) { Text("Actuals", maxLines = 1) }
            }
        }

        val hasLunchMoneyAccounts = remember(projectionAccounts) { projectionAccounts.any { !it.lunchMoneyId.isNullOrBlank() } }
        if (view == CalendarView.MONTH && hasLunchMoneyAccounts && showLunchMoneyTxnsInCalendar) {
            val start = lmSyncStartDate
            if (start != null && gridStart < start) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "History may be incomplete before $start (Lunch Money sync start date).",
                    style = MaterialTheme.typography.caption,
                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Account color legend (only needed when multiple accounts are selected)
        if (projectionAccounts.size > 1) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                projectionAccounts
                    .sortedBy { it.name.lowercase() }
                    .forEach { a ->
                        val c = accountColorById[a.id] ?: MaterialTheme.colors.primary
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(c, CircleShape))
                            Spacer(Modifier.width(6.dp))
                            Text(a.name, style = MaterialTheme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
            }
            Spacer(Modifier.height(8.dp))
        }

        // Event marker legend (always show, since dots appear even for a single account)
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBillsInCalendar) {
                if (showBillsInCalendar) {
                LegendDot(color = Color(0xFFE57373), label = "Bills")
            }
            }
            LegendDot(color = Color(0xFF2E7D32), label = "Income")
            LegendDot(color = Color(0xFF1976D2), label = "Txns")
            LegendDot(color = Color(0xFF616161), label = "Planned")
            LegendDot(color = Color(0xFF7E57C2), label = "What-if")
            LegendDot(color = Color(0xFFFFA000), label = "Goals")
        }
        Spacer(Modifier.height(8.dp))

        if (isNarrow) {
            @Composable
            fun InlineDetail(day: LocalDate) {
                val txnsOnDate = remember(txnsAll, txnLinks, day, selectedAccountIds, showLunchMoneyTxnsInCalendar) {
                    txnsAll
                        .filter { it.dateIso == day.toString() }
                        .filter { it.accountId in selectedAccountIds }
                        .filter { showLunchMoneyTxnsInCalendar || it.source != "LUNCHMONEY" }
                        .sortedByDescending { it.amountCents }
                }

                DayDetailScreen(
                    date = day,
                    projected = projectionMap[day],
                    accountsAll = accountsAll,
                    accountFilterIds = selectedAccountIds,
                    bills = bills,
                    income = income,
                    billOverrideAmountByKey = billOverrideAmountByKey,
                    incomeOverrideAmountByKey = incomeOverrideAmountByKey,
                    transactionsOnDate = txnsOnDate,
                    txnLinks = txnLinks,
                    showForecastSections = dataMode == CalendarDataMode.FORECAST && day > today,
                    showBillsCalendar = showBillsInCalendar,
                    embedded = true,
                    onBack = { mobileExpandedDay = null },
                    onAddWhatIf = { accountId, amountCents, desc ->
                        scope.launch {
                            repo.addScenarioAdjustment(
                                accountId = accountId,
                                dateIso = day.toString(),
                                amountCents = amountCents,
                                description = desc,
                            )
                        }
                    },
                    onAddTransaction = { accountId, amountCents, payee, notes ->
                        scope.launch {
                            repo.addManualTransaction(
                                accountId = accountId,
                                dateIso = day.toString(),
                                amountCents = amountCents,
                                payee = payee,
                                notes = notes,
                            )
                        }
                    },
                    onUnlinkTransaction = { txnId ->
                        scope.launch { repo.deleteTransactionRecurringLinkByTransactionId(txnId) }
                    },
                    onLinkTransactionToBill = { txnId, billId, occurrenceDateIso ->
                        scope.launch {
                            repo.linkTransactionToRecurringOccurrence(
                                transactionId = txnId,
                                kind = RecurringLinkKind.BILL,
                                recurringId = billId,
                                occurrenceDateIso = occurrenceDateIso,
                                createdBy = "MANUAL",
                                reviewed = true,
                            )
                        }
                    },
                    onLinkTransactionToIncome = { txnId, incomeId, occurrenceDateIso ->
                        scope.launch {
                            repo.linkTransactionToRecurringOccurrence(
                                transactionId = txnId,
                                kind = RecurringLinkKind.INCOME,
                                recurringId = incomeId,
                                occurrenceDateIso = occurrenceDateIso,
                                createdBy = "MANUAL",
                                reviewed = true,
                            )
                        }
                    },
                    onSetBillOverride = { billId, amountCents ->
                        scope.launch { repo.setBillOverride(billId, day.toString(), amountCents) }
                    },
                    onSetIncomeOverride = { incomeId, amountCents ->
                        scope.launch { repo.setIncomeOverride(incomeId, day.toString(), amountCents) }
                    }
                )
            }

            if (view == CalendarView.D7) {
                // Phone 3-day view (uses D7 backing range for projections, but shows 3 tiles + inline detail panel).
                val spacing = 2.dp

                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = true)
                ) {
                    val cellW: Dp = (maxWidth - spacing * 2) / 3
                    val headerH: Dp = 24.dp

                    // Make tiles shorter so the inline detail panel has more room on mobile.
                    // Target a shorter aspect ratio, and cap height based on available space.
                    val idealDayCellH: Dp = (cellW * 0.78f).coerceAtLeast(72.dp)
                    val maxForTiles: Dp = (maxHeight * 0.34f) - headerH
                    val dayCellH: Dp = minOf(idealDayCellH, maxForTiles.coerceAtLeast(72.dp))

                    val first3 = remember(displayDates) { displayDates.take(3) }

                    Column(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                            first3.forEach { d ->
                                val pd = projectionMap[d]
                                val modeLabel = if (dataMode == CalendarDataMode.FORECAST && d > today) "Forecast" else "Actuals"

                                Column(Modifier.width(cellW)) {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(headerH),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (d == today) {
                                            Text(
                                                "Today",
                                                style = MaterialTheme.typography.caption,
                                                color = MaterialTheme.colors.primary,
                                                maxLines = 1,
                                            )
                                        } else {
                                            Spacer(Modifier.width(1.dp))
                                        }

                                        Text(
                                            modeLabel,
                                            style = MaterialTheme.typography.caption,
                                            color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                                            maxLines = 1,
                                        )
                                    }

                                    DayCell(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(dayCellH),
                                        date = d,
                                        isToday = d == today,
                                        projected = pd,
                                        accountBreakdown = emptyList(),
                                        showBillsInCalendar = showBillsInCalendar,
                                        enabled = true,
                                        onClick = {
                                            mobileExpandedDay = if (mobileExpandedDay == d) null else d
                                        },
                                        onLongClick = {
                                            quickAddDay = d
                                            quickAddAction = null
                                        },
                                        isSelected = mobileExpandedDay == d,
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        mobileExpandedDay?.let { InlineDetail(it) }
                    }
                }
            } else {
                // Phone agenda: list-first. Tap expands inline detail.
                LazyColumn(
                    state = agendaListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = true),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(displayDates, key = { it.toString() }) { d ->
                        val pd = projectionMap[d]
                        val delta = pd?.events?.sumOf { it.amountCents } ?: 0L
                        val end = pd?.endOfDayBalanceCents

                        val dow = d.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)
                        val label = "$dow ${d.monthNumber}/${d.dayOfMonth}"
                        val modeLabel = if (dataMode == CalendarDataMode.FORECAST && d > today) "Forecast" else "Actuals"

                        Column(Modifier.fillMaxWidth()) {
                            val expanded = mobileExpandedDay == d

                            Card(
                                Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = 1.dp,
                                        color = if (expanded) MaterialTheme.colors.primary.copy(alpha = 0.75f) else MaterialTheme.colors.onSurface.copy(alpha = 0.08f),
                                    )
                                    .combinedClickable(
                                        onClick = {
                                            mobileExpandedDay = if (expanded) null else d
                                        },
                                        onLongClick = {
                                            quickAddDay = d
                                            quickAddAction = null
                                        },
                                    ),
                                elevation = if (expanded) 2.dp else 1.dp,
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (d == today) {
                                                Spacer(Modifier.width(8.dp))
                                                Text("Today", style = MaterialTheme.typography.caption, color = MaterialTheme.colors.primary)
                                            }
                                        }

                                        if (end != null) {
                                            Text(centsToUsdString(end), maxLines = 1)
                                        }
                                    }

                                    Text(
                                        "Net: ${centsToUsdString(delta)} • $modeLabel",
                                        style = MaterialTheme.typography.caption,
                                        color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )

                                    val counts = pd?.events?.groupingBy { it.kind }?.eachCount().orEmpty()
                                    val billsCt = if (showBillsInCalendar) (counts[CashEvent.Kind.BILL] ?: 0) else 0
                                    val incCt = counts[CashEvent.Kind.INCOME] ?: 0
                                    val txnCt = counts[CashEvent.Kind.TRANSACTION] ?: 0
                                    val plannedCt = counts[CashEvent.Kind.EXPENSE] ?: 0
                                    val whatIfCt = counts[CashEvent.Kind.SCENARIO] ?: 0
                                    val goalCt = counts[CashEvent.Kind.GOAL] ?: 0

                                    Text(
                                        (
                                            if (showBillsInCalendar) {
                                                "Bills $billsCt • Income $incCt • Txns $txnCt • Planned $plannedCt • What-if $whatIfCt • Goals $goalCt"
                                            } else {
                                                "Income $incCt • Txns $txnCt • Planned $plannedCt • What-if $whatIfCt • Goals $goalCt"
                                            }
                                        ),
                                        style = MaterialTheme.typography.caption,
                                        color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            if (mobileExpandedDay == d) {
                                Spacer(Modifier.height(6.dp))
                                InlineDetail(d)
                            }
                        }
                    }

                    item {
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onPrevClick() }, modifier = Modifier.weight(1f)) { Text("Show previous") }
                            OutlinedButton(onClick = { onNextClick() }, modifier = Modifier.weight(1f)) { Text("Show next") }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        } else {
            if (view == CalendarView.MONTH) {
                WeekdayHeaderStatic()
            } else {
                WeekdayHeader(startDate = gridStart)
            }
            Spacer(Modifier.height(4.dp))

            val spacing = 2.dp

            val paddedDates: List<LocalDate?> = remember(displayDates, view) {
                val dates = displayDates.map<LocalDate, LocalDate?> { it }

                val leading = if (view == CalendarView.MONTH && displayDates.isNotEmpty()) {
                    val first = displayDates.first()
                    val idx = when (first.dayOfWeek) {
                        DayOfWeek.SUNDAY -> 0
                        DayOfWeek.MONDAY -> 1
                        DayOfWeek.TUESDAY -> 2
                        DayOfWeek.WEDNESDAY -> 3
                        DayOfWeek.THURSDAY -> 4
                        DayOfWeek.FRIDAY -> 5
                        DayOfWeek.SATURDAY -> 6
                        else -> 0
                    }
                    List(idx) { null }
                } else {
                    emptyList()
                }

                val withLeading = leading + dates
                val pad = (7 - (withLeading.size % 7)).let { if (it == 7) 0 else it }
                withLeading + List(pad) { null }
            }

            val weeks = remember(paddedDates) { paddedDates.chunked(7) }

            if (view == CalendarView.MONTH) {
                // Month view: size cells based on available width AND height, so the whole grid fits the window.
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = true)
                ) {
                    val weekCount = weeks.size.coerceAtLeast(1)

                    // Prefer square cells (based on width). If the window is too short, compress height to fit.
                    val cellW: Dp = (maxWidth - spacing * 6) / 7
                    val idealCellH: Dp = cellW
                    val neededH: Dp = idealCellH * weekCount + spacing * (weekCount - 1)
                    val fitCellH: Dp = (maxHeight - spacing * (weekCount - 1)) / weekCount
                    val cellH: Dp = if (maxHeight >= neededH) idealCellH else fitCellH

                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
                        weeks.forEach { week ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                                week.forEach { dateOrNull ->
                                    if (dateOrNull == null) {
                                        Box(Modifier.width(cellW).height(cellH)) {}
                                    } else {
                                        val enabled = true
                                        val pd = projectionMap[dateOrNull]

                                        val breakdown = if (projectionAccounts.size > 1) {
                                            projectionAccounts
                                                .sortedBy { it.name.lowercase() }
                                                .mapNotNull { a ->
                                                    val bal = perAccountProjectionMapById[a.id]
                                                        ?.get(dateOrNull)
                                                        ?.endOfDayBalanceCents
                                                        ?: return@mapNotNull null
                                                    AccountBalanceLine(
                                                        accountName = a.name,
                                                        color = accountColorById[a.id] ?: MaterialTheme.colors.primary,
                                                        endOfDayBalanceCents = bal,
                                                    )
                                                }
                                        } else {
                                            emptyList()
                                        }

                                        DayCell(
                                            modifier = Modifier.width(cellW).height(cellH),
                                            date = dateOrNull,
                                            isToday = dateOrNull == today,
                                            projected = pd,
                                            accountBreakdown = breakdown,
                                            showBillsInCalendar = showBillsInCalendar,
                                            enabled = enabled,
                                            onClick = { selectedDay = dateOrNull },
                                            onLongClick = {
                                                quickAddDay = dateOrNull
                                                quickAddAction = null
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // 7/14-day views: keep the prior look (square cells based on width).
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val cell: Dp = maxWidth / 7

                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
                        weeks.forEach { week ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                                week.forEach { dateOrNull ->
                                    if (dateOrNull == null) {
                                        Box(Modifier.size(cell)) {}
                                    } else {
                                        val enabled = true
                                        val pd = projectionMap[dateOrNull]

                                        val breakdown = if (projectionAccounts.size > 1) {
                                            projectionAccounts
                                                .sortedBy { it.name.lowercase() }
                                                .mapNotNull { a ->
                                                    val bal = perAccountProjectionMapById[a.id]
                                                        ?.get(dateOrNull)
                                                        ?.endOfDayBalanceCents
                                                        ?: return@mapNotNull null
                                                    AccountBalanceLine(
                                                        accountName = a.name,
                                                        color = accountColorById[a.id] ?: MaterialTheme.colors.primary,
                                                        endOfDayBalanceCents = bal,
                                                    )
                                                }
                                        } else {
                                            emptyList()
                                        }

                                        DayCell(
                                            modifier = Modifier.size(cell),
                                            date = dateOrNull,
                                            isToday = dateOrNull == today,
                                            projected = pd,
                                            accountBreakdown = breakdown,
                                            showBillsInCalendar = showBillsInCalendar,
                                            enabled = enabled,
                                            onClick = { selectedDay = dateOrNull },
                                            onLongClick = {
                                                quickAddDay = dateOrNull
                                                quickAddAction = null
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            "${projStart} → ${projEnd} • opening ${centsToUsdString(opening)}",
            style = MaterialTheme.typography.caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MobileHeaderRow(
    rangeStart: LocalDate,
    rangeEnd: LocalDate,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onPrev) { Text("←") }
        Text(
            formatRange(rangeStart, rangeEnd),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.h6,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = onNext) { Text("→") }
    }
}

@Composable
private fun HeaderRow(
    rangeStart: LocalDate,
    rangeEnd: LocalDate,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
    accounts: List<Account>,
    selectedAccountIds: Set<String>,
    onAccountSelect: (Set<String>) -> Unit,
    showTodayButton: Boolean = true,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPrev) { Text("←") }
            Text(
                "${formatRange(rangeStart, rangeEnd)}",
                style = MaterialTheme.typography.h6,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            IconButton(onClick = onNext) { Text("→") }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (showTodayButton) {
                TextButton(onClick = onToday) { Text("Today", maxLines = 1) }
            }
            MultiAccountFilter(accounts = accounts, selectedAccountIds = selectedAccountIds, onSelect = onAccountSelect)
        }
    }
}

@Composable
private fun PhoneCalendarViewSelector(
    selected: PhoneCalendarView,
    onSelect: (PhoneCalendarView) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val agendaSelected = selected == PhoneCalendarView.AGENDA
        if (agendaSelected) {
            Button(onClick = { onSelect(PhoneCalendarView.AGENDA) }, modifier = Modifier.weight(1f)) { Text("Agenda", maxLines = 1) }
            OutlinedButton(onClick = { onSelect(PhoneCalendarView.WEEK) }, modifier = Modifier.weight(1f)) { Text("Week", maxLines = 1) }
        } else {
            OutlinedButton(onClick = { onSelect(PhoneCalendarView.AGENDA) }, modifier = Modifier.weight(1f)) { Text("Agenda", maxLines = 1) }
            Button(onClick = { onSelect(PhoneCalendarView.WEEK) }, modifier = Modifier.weight(1f)) { Text("Week", maxLines = 1) }
        }
    }
}

@Composable
private fun CalendarViewSelector(
    view: CalendarView,
    onSelect: (CalendarView) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CalendarView.entries.forEach { v ->
            val selected = v == view
            val text = if (v == CalendarView.MONTH) v.label else "${v.label}d"
            if (selected) {
                Button(onClick = { onSelect(v) }, modifier = Modifier.weight(1f)) { Text(text, maxLines = 1) }
            } else {
                OutlinedButton(onClick = { onSelect(v) }, modifier = Modifier.weight(1f)) { Text(text, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun WeekdayHeaderStatic() {
    val labels = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    Row(Modifier.fillMaxWidth()) {
        labels.forEach { label ->
            Box(Modifier.weight(1f).padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
                Text(label, style = MaterialTheme.typography.caption, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun MultiAccountFilter(
    accounts: List<Account>,
    selectedAccountIds: Set<String>,
    onSelect: (Set<String>) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    val sortedAccounts = remember(accounts) { accounts.sortedBy { it.name.lowercase() } }
    val selectedAccounts = remember(sortedAccounts, selectedAccountIds) {
        sortedAccounts.filter { it.id in selectedAccountIds }
    }

    val label = when {
        selectedAccounts.isEmpty() -> "None"
        selectedAccounts.size == 1 -> selectedAccounts.first().name
        selectedAccounts.size == sortedAccounts.size -> "All"
        else -> "${selectedAccounts.size}"
    }

    Box {
        OutlinedButton(onClick = { expanded = true }) {
            Text("Accts: $label", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                onClick = {
                    onSelect(sortedAccounts.map { it.id }.toSet())
                    expanded = false
                }
            ) { Text("All included accounts") }

            Divider()

            sortedAccounts.forEach { a ->
                val checked = a.id in selectedAccountIds
                DropdownMenuItem(
                    onClick = {
                        val next = if (checked) selectedAccountIds - a.id else selectedAccountIds + a.id
                        // Keep at least one selected
                        if (next.isNotEmpty()) onSelect(next)
                    }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekdayHeader(startDate: LocalDate) {
    val labels = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    Row(Modifier.fillMaxWidth()) {
        for (i in 0 until 7) {
            val d = startDate.plus(i, DateTimeUnit.DAY)
            val idx = when (d.dayOfWeek) {
                DayOfWeek.SUNDAY -> 0
                DayOfWeek.MONDAY -> 1
                DayOfWeek.TUESDAY -> 2
                DayOfWeek.WEDNESDAY -> 3
                DayOfWeek.THURSDAY -> 4
                DayOfWeek.FRIDAY -> 5
                DayOfWeek.SATURDAY -> 6
                else -> 0
            }
            val label = labels[idx]
            Box(Modifier.weight(1f).padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
                Text(label, style = MaterialTheme.typography.caption, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private data class AccountBalanceLine(
    val accountName: String,
    val color: Color,
    val endOfDayBalanceCents: Long,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DayCell(
    modifier: Modifier,
    date: LocalDate,
    isToday: Boolean,
    projected: ProjectedDay?,
    accountBreakdown: List<AccountBalanceLine>,
    showBillsInCalendar: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    isSelected: Boolean = false,
) {
    val bg = when {
        isToday -> MaterialTheme.colors.primary.copy(alpha = 0.14f)
        isSelected -> MaterialTheme.colors.primary.copy(alpha = 0.08f)
        else -> Color.Transparent
    }

    val borderColor = when {
        isToday -> MaterialTheme.colors.primary
        isSelected -> MaterialTheme.colors.primary.copy(alpha = 0.75f)
        else -> MaterialTheme.colors.onSurface.copy(alpha = 0.08f)
    }

    Box(
        modifier = modifier
            .border(1.dp, borderColor)
            .background(bg)
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = { onLongClick?.invoke() },
            )
            .padding(6.dp)
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Text(
                date.dayOfMonth.toString(),
                style = MaterialTheme.typography.body2,
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1
            )

            if (projected != null) {
                val bal = projected.endOfDayBalanceCents

                Column(Modifier.fillMaxWidth()) {
                    // Total (all accounts combined)
                    Text(
                        centsToUsdCompactString(bal),
                        style = MaterialTheme.typography.caption,
                        fontWeight = FontWeight.SemiBold,
                        color = if (bal < 0) Color(0xFFB00020) else MaterialTheme.colors.onSurface.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (accountBreakdown.isNotEmpty()) {
                        val shown = accountBreakdown.take(3)
                        Spacer(Modifier.height(2.dp))

                        shown.forEach { line ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(6.dp).background(line.color, CircleShape))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    centsToUsdCompactString(line.endOfDayBalanceCents),
                                    style = MaterialTheme.typography.overline,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        val remaining = accountBreakdown.size - shown.size
                        if (remaining > 0) {
                            Text(
                                "+$remaining",
                                style = MaterialTheme.typography.overline,
                                color = MaterialTheme.colors.onSurface.copy(alpha = 0.6f),
                                maxLines = 1,
                            )
                        }
                    }

                    Spacer(Modifier.height(2.dp))
                    EventMarkers(projected = projected, showBills = showBillsInCalendar)
                }
            } else {
                Spacer(Modifier.height(12.dp))
            }
        }

        if (!enabled) {
            Box(Modifier.matchParentSize().background(Color.White.copy(alpha = 0.35f)))
        }
    }
}

@Composable
private fun EventMarkers(projected: ProjectedDay, showBills: Boolean) {
    val counts = remember(projected.events) { projected.events.groupingBy { it.kind }.eachCount() }
    if (counts.isEmpty()) return

    Row(verticalAlignment = Alignment.CenterVertically) {
        MarkerDot(color = Color(0xFFE57373), count = if (showBills) (counts[CashEvent.Kind.BILL] ?: 0) else 0) // bills
        MarkerDot(color = Color(0xFF2E7D32), count = counts[CashEvent.Kind.INCOME] ?: 0) // income
        MarkerDot(color = Color(0xFF1976D2), count = counts[CashEvent.Kind.TRANSACTION] ?: 0) // txn
        MarkerDot(color = Color(0xFF616161), count = counts[CashEvent.Kind.EXPENSE] ?: 0) // planned expense
        MarkerDot(color = Color(0xFF7E57C2), count = counts[CashEvent.Kind.SCENARIO] ?: 0) // what-if
        MarkerDot(color = Color(0xFFFFA000), count = counts[CashEvent.Kind.GOAL] ?: 0) // goals
    }
}

@Composable
private fun MarkerDot(color: Color, count: Int) {
    if (count <= 0) return
    Box(
        Modifier
            .padding(end = 3.dp)
            .size(6.dp)
            .background(color = color, shape = CircleShape)
    )
}

private enum class QuickAddAction { TRANSACTION, PLANNED_EXPENSE, PLANNED_INCOME, WHAT_IF }

@Composable
private fun QuickAddMenuDialog(
    dateIso: String,
    canAddWhatIf: Boolean,
    onDismiss: () -> Unit,
    onPick: (QuickAddAction) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quick add") },
        text = {
            Column {
                Text(dateIso, style = MaterialTheme.typography.caption)
                Spacer(Modifier.height(10.dp))

                Button(onClick = { onPick(QuickAddAction.TRANSACTION) }, modifier = Modifier.fillMaxWidth()) { Text("Transaction") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { onPick(QuickAddAction.PLANNED_EXPENSE) }, modifier = Modifier.fillMaxWidth()) { Text("Planned expense") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { onPick(QuickAddAction.PLANNED_INCOME) }, modifier = Modifier.fillMaxWidth()) { Text("Planned income") }

                if (canAddWhatIf) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { onPick(QuickAddAction.WHAT_IF) }, modifier = Modifier.fillMaxWidth()) { Text("What-if") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun PlannedOneOffDialog(
    title: String,
    accounts: List<Account>,
    defaultAccountId: String,
    dateIso: String,
    onDismiss: () -> Unit,
    onSave: (accountId: String, description: String, amountUsd: String, notes: String?) -> Unit,
) {
    var accountId by remember { mutableStateOf(defaultAccountId) }
    var description by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("0") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(dateIso, style = MaterialTheme.typography.caption)
                Spacer(Modifier.height(8.dp))
                AccountPicker(accounts = accounts, selectedAccountId = accountId, onSelect = { accountId = it })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount (USD)") })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") })
            }
        },
        confirmButton = {
            Button(onClick = { onSave(accountId, description.trim(), amount.trim(), notes.trim().ifBlank { null }) }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun DayDetailScreen(
    date: LocalDate,
    projected: ProjectedDay?,
    accountsAll: List<Account>,
    accountFilterIds: Set<String>,
    bills: List<Bill>,
    income: List<IncomeEvent>,
    billOverrideAmountByKey: Map<Pair<String, String>, Long>,
    incomeOverrideAmountByKey: Map<Pair<String, String>, Long>,
    transactionsOnDate: List<Transaction>,
    txnLinks: List<TransactionRecurringLink>,
    showForecastSections: Boolean,
    showBillsCalendar: Boolean = true,
    embedded: Boolean = false,
    onBack: () -> Unit,
    onAddWhatIf: (accountId: String, amountCents: Long, description: String?) -> Unit,
    onAddTransaction: (accountId: String, amountCents: Long, payee: String?, notes: String?) -> Unit,
    onUnlinkTransaction: (transactionId: String) -> Unit,
    onLinkTransactionToBill: (transactionId: String, billId: String, occurrenceDateIso: String) -> Unit,
    onLinkTransactionToIncome: (transactionId: String, incomeId: String, occurrenceDateIso: String) -> Unit,
    onSetBillOverride: (billId: String, amountCents: Long) -> Unit,
    onSetIncomeOverride: (incomeId: String, amountCents: Long) -> Unit,
) { 
    var showWhatIf by remember { mutableStateOf(false) }
    var showTxn by remember { mutableStateOf(false) }
    var showBillOverride by remember { mutableStateOf(false) }
    var showIncomeOverride by remember { mutableStateOf(false) }

    val today = remember { Clock.System.todayIn(TimeZone.currentSystemDefault()) }

    val actionAccounts = remember(accountsAll, accountFilterIds) {
        accountsAll.filter { it.id in accountFilterIds }
    }

    val monthRef = remember(date) { MonthRef(date.year, date.month) }

    fun sundayIndex(dow: DayOfWeek): Int = when (dow) {
        DayOfWeek.SUNDAY -> 0
        DayOfWeek.MONDAY -> 1
        DayOfWeek.TUESDAY -> 2
        DayOfWeek.WEDNESDAY -> 3
        DayOfWeek.THURSDAY -> 4
        DayOfWeek.FRIDAY -> 5
        DayOfWeek.SATURDAY -> 6
        else -> 0
    }

    fun occursOn(
        scheduleType: ScheduleType,
        scheduleStartDateIso: String?,
        dueDayOfWeek: Int?,
        dueDayOfMonth: Int,
        date: LocalDate,
    ): Boolean {
        return when (scheduleType) {
            ScheduleType.MONTHLY -> {
                val start = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                dueDateFor(dueDayOfMonth, monthRef) == date && (start == null || date >= start)
            }
            ScheduleType.BIMONTHLY -> {
                val base = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
                if (date < base) return false
                val baseIdx = base.year * 12 + (base.monthNumber - 1)
                val curIdx = date.year * 12 + (date.monthNumber - 1)
                val diffMonths = curIdx - baseIdx
                if (diffMonths < 0 || diffMonths % 2 != 0) return false
                dueDateFor(dueDayOfMonth, monthRef) == date
            }
            ScheduleType.YEARLY -> {
                val base = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
                if (date < base) return false
                if (date.monthNumber != base.monthNumber) return false
                val yrRef = MonthRef(date.year, base.month)
                dueDateFor(dueDayOfMonth, yrRef) == date
            }
            ScheduleType.WEEKLY -> {
                val dow = dueDayOfWeek ?: scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.dayOfWeek?.let(::sundayIndex) ?: 0
                val start = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                sundayIndex(date.dayOfWeek) == dow && (start == null || date >= start)
            }
            ScheduleType.BIWEEKLY -> {
                val dow = dueDayOfWeek ?: scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.dayOfWeek?.let(::sundayIndex) ?: 0
                val base = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
                if (date < base) return false
                if (sundayIndex(date.dayOfWeek) != dow) return false
                val diff = date.toEpochDays() - base.toEpochDays()
                diff % 14 == 0
            }
        }
    }

    val eligibleBills = remember(bills, accountFilterIds, date, monthRef) {
        bills
            .filter { it.active }
            .filter { it.accountId in accountFilterIds }
            .filter { occursOn(it.scheduleType, it.scheduleStartDateIso, it.dueDayOfWeek, it.dueDayOfMonth, date) }
            .sortedBy { it.name }
    }

    val eligibleIncome = remember(income, accountFilterIds, date, monthRef) {
        income
            .filter { it.active }
            .filter { it.accountId in accountFilterIds }
            .filter { occursOn(it.scheduleType, it.scheduleStartDateIso, it.dueDayOfWeek, it.dueDayOfMonth, date) }
            .sortedBy { it.name }
    }

    val defaultAccountId = remember(actionAccounts) {
        actionAccounts.firstOrNull()?.id
    }

    @Composable
    fun DetailContent(modifier: Modifier) {
        Column(modifier.padding(if (embedded) 12.dp else 16.dp)) {
            if (embedded) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(date.toString(), style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = onBack) { Text("Close") }
                }
                Spacer(Modifier.height(6.dp))
            }

            Text(
                projected?.let { "End of day: ${centsToUsdString(it.endOfDayBalanceCents)}" } ?: "No projection for this date.",
                style = MaterialTheme.typography.h6,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(12.dp))

            // Mobile embedded detail: keep it read-first. No What-if / Transaction / Override action rows.
            if (!embedded) {
                // Actions
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { showWhatIf = true },
                        enabled = showForecastSections && actionAccounts.isNotEmpty() && date >= today,
                        modifier = Modifier.weight(1f)
                    ) { Text("What-if", maxLines = 1, overflow = TextOverflow.Ellipsis) }

                    OutlinedButton(
                        onClick = { showTxn = true },
                        enabled = actionAccounts.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) { Text("Transaction", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }

                Spacer(Modifier.height(8.dp))

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showBillOverride = true },
                        enabled = showForecastSections && eligibleBills.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) { Text("Bill override", maxLines = 1, overflow = TextOverflow.Ellipsis) }

                    OutlinedButton(
                        onClick = { showIncomeOverride = true },
                        enabled = showForecastSections && eligibleIncome.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) { Text("Income override", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }

                Spacer(Modifier.height(16.dp))
            } else {
                Spacer(Modifier.height(8.dp))
            }

            val accountNameById = remember(accountsAll) { accountsAll.associate { it.id to it.name } }
            val linkByTxnId = remember(txnLinks) { txnLinks.associateBy { it.transactionId } }

            val forecastEvents = remember(projected) {
                projected?.events?.filter { it.kind != CashEvent.Kind.TRANSACTION }.orEmpty()
            }

            val listModifier = if (embedded) {
                Modifier.fillMaxWidth().heightIn(max = 520.dp)
            } else {
                Modifier.fillMaxWidth().weight(1f, fill = true)
            }

            LazyColumn(listModifier) {
                item {
                    Text("Actuals", style = MaterialTheme.typography.h6)
                    Spacer(Modifier.height(6.dp))
                }

                if (transactionsOnDate.isEmpty()) {
                    item { Text("No transactions", style = MaterialTheme.typography.body2) }
                } else {
                    items(transactionsOnDate, key = { it.id }) { t ->
                        val link = linkByTxnId[t.id]
                        val linkText = if (link == null) {
                            "Not linked"
                        } else {
                            val nm = when (link.kind) {
                                RecurringLinkKind.BILL -> bills.firstOrNull { it.id == link.recurringId }?.name
                                RecurringLinkKind.INCOME -> income.firstOrNull { it.id == link.recurringId }?.name
                            }
                            val prefix = when (link.kind) {
                                RecurringLinkKind.BILL -> "Bill"
                                RecurringLinkKind.INCOME -> "Income"
                            }
                            "Linked: $prefix ${nm ?: link.recurringId} • ${DateFormat.displayIso(link.occurrenceDateIso)}"
                        }

                        Card(Modifier.fillMaxWidth().padding(vertical = 6.dp), elevation = 1.dp) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(t.payee ?: "(no payee)", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(centsToUsdString(t.amountCents), maxLines = 1)
                                }

                                Text(
                                    "Acct: ${accountNameById[t.accountId] ?: t.accountId} • ${t.source}",
                                    style = MaterialTheme.typography.caption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )

                                Text(linkText, style = MaterialTheme.typography.caption, maxLines = 2, overflow = TextOverflow.Ellipsis)

                                if (link != null) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        TextButton(onClick = { onUnlinkTransaction(t.id) }) { Text("Unlink") }
                                    }
                                }
                            }
                        }
                    }
                }

                if (showForecastSections || showBillsCalendar) {
                    if (showForecastSections) {
                        item {
                        Spacer(Modifier.height(12.dp))
                        Text("Forecast", style = MaterialTheme.typography.h6)
                        Spacer(Modifier.height(6.dp))
                    }

                    if (forecastEvents.isEmpty()) {
                        item { Text("No forecast events", style = MaterialTheme.typography.body2) }
                    } else {
                        items(forecastEvents) { e ->
                            Card(Modifier.fillMaxWidth().padding(vertical = 6.dp), elevation = 1.dp) {
                                Row(
                                    Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        e.description,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(centsToUsdString(e.amountCents), maxLines = 1)
                                }
                            }
                        }
                    }

                    }

                    item {
                        Spacer(Modifier.height(12.dp))
                        Text(if (showForecastSections) "Scheduled items" else "Bills", style = MaterialTheme.typography.h6)
                        Spacer(Modifier.height(6.dp))
                    }

                    // Bills and income that occur on this date, with manual link/unlink
                    val showIncome = showForecastSections
                    val incomeToShow = if (showIncome) eligibleIncome else emptyList()

                    if (eligibleBills.isEmpty() && incomeToShow.isEmpty()) {
                        item {
                            Text(
                                if (showIncome) "No scheduled bills/income" else "No scheduled bills",
                                style = MaterialTheme.typography.body2,
                            )
                        }
                    } else {
                        items(eligibleBills, key = { it.id }) { b ->
                            val occIso = date.toString()
                            val linked = txnLinks.firstOrNull { it.kind == RecurringLinkKind.BILL && it.recurringId == b.id && it.occurrenceDateIso == occIso }
                            val linkedTxn = linked?.let { l -> transactionsOnDate.firstOrNull { it.id == l.transactionId } }

                            val overrideKey = b.id to occIso
                            val used = billOverrideAmountByKey[overrideKey] ?: b.defaultAmountCents

                            val candidates = transactionsOnDate.filter { it.accountId == b.accountId && it.amountCents < 0 }

                            Card(Modifier.fillMaxWidth().padding(vertical = 6.dp), elevation = 1.dp) {
                                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Bill: ${b.name}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(centsToUsdString(-used), maxLines = 1)
                                    }
                                    Text("Acct: ${accountNameById[b.accountId] ?: b.accountId}", style = MaterialTheme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)

                                    if (linked != null) {
                                        Text(
                                            "Paid via txn: ${(linkedTxn?.payee ?: linked.transactionId)}",
                                            style = MaterialTheme.typography.caption,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (showForecastSections) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                                TextButton(onClick = { onUnlinkTransaction(linked.transactionId) }) { Text("Unlink") }
                                            }
                                        }
                                    } else if (showForecastSections && candidates.isNotEmpty()) {
                                        var expanded by remember { mutableStateOf(false) }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                            OutlinedButton(onClick = { expanded = true }) { Text("Link txn") }
                                        }
                                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                            candidates.forEach { t ->
                                                DropdownMenuItem(onClick = {
                                                    expanded = false
                                                    onLinkTransactionToBill(t.id, b.id, occIso)
                                                }) {
                                                    Text("${t.payee ?: "(no payee)"} • ${centsToUsdString(t.amountCents)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                        }
                                    } else {
                                        Text(
                                            if (showForecastSections) "No candidate transactions on this date." else "Not paid yet (no linked transaction).",
                                            style = MaterialTheme.typography.caption,
                                        )
                                    }
                                }
                            }
                        }

                        items(incomeToShow, key = { it.id }) { inc ->
                            val occIso = date.toString()
                            val linked = txnLinks.firstOrNull { it.kind == RecurringLinkKind.INCOME && it.recurringId == inc.id && it.occurrenceDateIso == occIso }
                            val linkedTxn = linked?.let { l -> transactionsOnDate.firstOrNull { it.id == l.transactionId } }

                            val overrideKey = inc.id to occIso
                            val used = incomeOverrideAmountByKey[overrideKey] ?: inc.defaultAmountCents

                            val candidates = transactionsOnDate.filter { it.accountId == inc.accountId && it.amountCents > 0 }

                            Card(Modifier.fillMaxWidth().padding(vertical = 6.dp), elevation = 1.dp) {
                                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Income: ${inc.name}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(centsToUsdString(used), maxLines = 1)
                                    }
                                    Text("Acct: ${accountNameById[inc.accountId] ?: inc.accountId}", style = MaterialTheme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)

                                    if (linked != null) {
                                        Text(
                                            "Received via txn: ${(linkedTxn?.payee ?: linked.transactionId)}",
                                            style = MaterialTheme.typography.caption,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                            TextButton(onClick = { onUnlinkTransaction(linked.transactionId) }) { Text("Unlink") }
                                        }
                                    } else if (candidates.isNotEmpty()) {
                                        var expanded by remember { mutableStateOf(false) }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                            OutlinedButton(onClick = { expanded = true }) { Text("Link txn") }
                                        }
                                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                            candidates.forEach { t ->
                                                DropdownMenuItem(onClick = {
                                                    expanded = false
                                                    onLinkTransactionToIncome(t.id, inc.id, occIso)
                                                }) {
                                                    Text("${t.payee ?: "(no payee)"} • ${centsToUsdString(t.amountCents)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                        }
                                    } else {
                                        Text("No candidate transactions on this date.", style = MaterialTheme.typography.caption)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (embedded) {
        Card(Modifier.fillMaxWidth(), elevation = 2.dp) {
            DetailContent(Modifier.fillMaxWidth())
        }
    } else {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(date.toString(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = { IconButton(onClick = onBack) { Text("←") } }
                )
            }
        ) { padding ->
            DetailContent(Modifier.fillMaxSize().padding(padding))
        }
    }

    if (!embedded) {
        if (showWhatIf && defaultAccountId != null) {
            WhatIfDialog(
                accounts = actionAccounts,
                defaultAccountId = defaultAccountId,
                onDismiss = { showWhatIf = false },
                onAdd = { acctId, amountUsd, isWithdrawal, desc ->
                    showWhatIf = false
                    val absCents = (((amountUsd.toDoubleOrNull() ?: 0.0).let { kotlin.math.abs(it) }) * 100).toLong()
                    val cents = if (isWithdrawal) -absCents else absCents
                    onAddWhatIf(acctId, cents, desc)
                }
            )
        }

        if (showTxn && defaultAccountId != null) {
            AddTransactionDialog(
                accounts = actionAccounts,
                defaultAccountId = defaultAccountId,
                onDismiss = { showTxn = false },
                onAdd = { acctId, amountUsd, payee, notes ->
                    showTxn = false
                    val cents = ((amountUsd.toDoubleOrNull() ?: 0.0) * 100).toLong()
                    onAddTransaction(acctId, cents, payee, notes)
                }
            )
        }

        if (showBillOverride) {
            BillOverrideDialog(
                dateIso = date.toString(),
                bills = eligibleBills,
                accountsById = accountsAll.associateBy { it.id },
                existingOverrideAmountByKey = billOverrideAmountByKey,
                onDismiss = { showBillOverride = false },
                onSetOverride = { billId, amountUsd ->
                    showBillOverride = false
                    val cents = (((amountUsd.toDoubleOrNull() ?: 0.0).let { kotlin.math.abs(it) }) * 100).toLong()
                    onSetBillOverride(billId, cents)
                }
            )
        }

        if (showIncomeOverride) {
            IncomeOverrideDialog(
                dateIso = date.toString(),
                income = eligibleIncome,
                accountsById = accountsAll.associateBy { it.id },
                existingOverrideAmountByKey = incomeOverrideAmountByKey,
                onDismiss = { showIncomeOverride = false },
                onSetOverride = { incomeId, amountUsd ->
                    showIncomeOverride = false
                    val cents = (((amountUsd.toDoubleOrNull() ?: 0.0).let { kotlin.math.abs(it) }) * 100).toLong()
                    onSetIncomeOverride(incomeId, cents)
                }
            )
        }
    }
}

@Composable
private fun WhatIfDialog(
    accounts: List<Account>,
    defaultAccountId: String,
    onDismiss: () -> Unit,
    onAdd: (accountId: String, amountUsd: String, isWithdrawal: Boolean, description: String?) -> Unit,
) {
    var accountId by remember { mutableStateOf(defaultAccountId) }
    var amount by remember { mutableStateOf("0") }
    var isWithdrawal by remember { mutableStateOf(true) }
    var desc by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("What-if adjustment") },
        text = {
            Column {
                AccountPicker(accounts = accounts, selectedAccountId = accountId, onSelect = { accountId = it })
                Spacer(Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!isWithdrawal) {
                        Button(onClick = { isWithdrawal = false }, modifier = Modifier.weight(1f)) { Text("Deposit") }
                        OutlinedButton(onClick = { isWithdrawal = true }, modifier = Modifier.weight(1f)) { Text("Withdraw") }
                    } else {
                        OutlinedButton(onClick = { isWithdrawal = false }, modifier = Modifier.weight(1f)) { Text("Deposit") }
                        Button(onClick = { isWithdrawal = true }, modifier = Modifier.weight(1f)) { Text("Withdraw") }
                    }
                }

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount (USD)") })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
            }
        },
        confirmButton = {
            Button(onClick = {
                onAdd(accountId, amount.trim(), isWithdrawal, desc.trim().ifBlank { null })
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddTransactionDialog(
    accounts: List<Account>,
    defaultAccountId: String,
    onDismiss: () -> Unit,
    onAdd: (accountId: String, amountUsd: String, payee: String?, notes: String?) -> Unit,
) {
    var accountId by remember { mutableStateOf(defaultAccountId) }
    var amount by remember { mutableStateOf("0") }
    var payee by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New transaction") },
        text = {
            Column {
                AccountPicker(accounts = accounts, selectedAccountId = accountId, onSelect = { accountId = it })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount (USD; negative = expense)") })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = payee, onValueChange = { payee = it }, label = { Text("Payee") })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") })
            }
        },
        confirmButton = { Button(onClick = { onAdd(accountId, amount.trim(), payee.trim().ifBlank { null }, notes.trim().ifBlank { null }) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun BillOverrideDialog(
    dateIso: String,
    bills: List<Bill>,
    accountsById: Map<String, Account>,
    existingOverrideAmountByKey: Map<Pair<String, String>, Long>,
    onDismiss: () -> Unit,
    onSetOverride: (billId: String, amountUsd: String) -> Unit,
) {
    if (bills.isEmpty()) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Bill override") },
            text = { Text("No bills due on $dateIso") },
            confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } }
        )
        return
    }

    var selectedId by remember { mutableStateOf(bills.first().id) }
    var amount by remember { mutableStateOf("0") }
    val selected = remember(selectedId, bills) { bills.first { it.id == selectedId } }
    val existingOverride = existingOverrideAmountByKey[selectedId to dateIso]

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bill override") },
        text = {
            Column {
                DropdownPicker(
                    label = "Bill",
                    items = bills.map { it.id to "${it.name} (${accountsById[it.accountId]?.name ?: "Acct"})" },
                    selectedId = selectedId,
                    onSelect = { selectedId = it }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Default: ${centsToUsdString(selected.defaultAmountCents)}" +
                        (existingOverride?.let { " • Current override: ${centsToUsdString(it)}" } ?: ""),
                    style = MaterialTheme.typography.caption,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Override amount (USD)") }
                )
            }
        },
        confirmButton = { Button(onClick = { onSetOverride(selectedId, amount.trim()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun IncomeOverrideDialog(
    dateIso: String,
    income: List<IncomeEvent>,
    accountsById: Map<String, Account>,
    existingOverrideAmountByKey: Map<Pair<String, String>, Long>,
    onDismiss: () -> Unit,
    onSetOverride: (incomeId: String, amountUsd: String) -> Unit,
) {
    if (income.isEmpty()) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Income override") },
            text = { Text("No income due on $dateIso") },
            confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } }
        )
        return
    }

    var selectedId by remember { mutableStateOf(income.first().id) }
    var amount by remember { mutableStateOf("0") }
    val selected = remember(selectedId, income) { income.first { it.id == selectedId } }
    val existingOverride = existingOverrideAmountByKey[selectedId to dateIso]

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Income override") },
        text = {
            Column {
                DropdownPicker(
                    label = "Income",
                    items = income.map { it.id to "${it.name} (${accountsById[it.accountId]?.name ?: "Acct"})" },
                    selectedId = selectedId,
                    onSelect = { selectedId = it }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Default: ${centsToUsdString(selected.defaultAmountCents)}" +
                        (existingOverride?.let { " • Current override: ${centsToUsdString(it)}" } ?: ""),
                    style = MaterialTheme.typography.caption,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Override amount (USD)") }
                )
            }
        },
        confirmButton = { Button(onClick = { onSetOverride(selectedId, amount.trim()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AccountPicker(
    accounts: List<Account>,
    selectedAccountId: String,
    onSelect: (String) -> Unit,
) {
    DropdownPicker(
        label = "Account",
        items = accounts.map { it.id to it.name },
        selectedId = selectedAccountId,
        onSelect = onSelect
    )
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DropdownPicker(
    label: String,
    items: List<Pair<String, String>>,
    selectedId: String,
    onSelect: (String) -> Unit,
) { 
    var expanded by remember { mutableStateOf(false) }
    val text = items.firstOrNull { it.first == selectedId }?.second ?: label

    Box {
        OutlinedButton(onClick = { expanded = true }) {
            Text("$label: $text", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            items.forEach { (id, nm) ->
                DropdownMenuItem(onClick = { expanded = false; onSelect(id) }) {
                    Text(nm, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// --- date helpers

private data class MonthRef(val year: Int, val month: Month)

private fun monthsBetweenInclusive(start: LocalDate, end: LocalDate): List<MonthRef> {
    val out = mutableListOf<MonthRef>()
    var y = start.year
    var m = start.month

    val endKey = end.year * 12 + end.monthNumber
    while (true) {
        val key = y * 12 + m.number
        out += MonthRef(y, m)
        if (key >= endKey) break
        if (m == Month.DECEMBER) {
            y += 1
            m = Month.JANUARY
        } else {
            m = Month.values()[m.ordinal + 1]
        }
    }
    return out
}

private fun daysBetweenInclusive(start: LocalDate, end: LocalDate): Int {
    var d = start
    var count = 1
    while (d < end) {
        d = d.plus(1, DateTimeUnit.DAY)
        count++
        if (count > 1200) break
    }
    return count
}

private fun dueDateFor(dayOfMonth: Int, monthRef: MonthRef): LocalDate {
    val lastDay = daysInMonth(monthRef.year, monthRef.month)
    val dom = dayOfMonth.coerceIn(1, lastDay)
    return LocalDate(monthRef.year, monthRef.month, dom)
}

private fun daysInMonth(year: Int, month: Month): Int {
    return when (month) {
        Month.JANUARY, Month.MARCH, Month.MAY, Month.JULY, Month.AUGUST, Month.OCTOBER, Month.DECEMBER -> 31
        Month.APRIL, Month.JUNE, Month.SEPTEMBER, Month.NOVEMBER -> 30
        Month.FEBRUARY -> if (isLeapYear(year)) 29 else 28
        else -> 30
    }
}

private fun isLeapYear(year: Int): Boolean {
    return (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)
}

private fun formatRange(start: LocalDate, end: LocalDate): String {
    val sm = start.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)
    val em = end.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)
    return if (start.year == end.year) {
        if (start.month == end.month) {
            "$sm ${start.dayOfMonth}–${end.dayOfMonth}, ${start.year}"
        } else {
            "$sm ${start.dayOfMonth} – $em ${end.dayOfMonth}, ${start.year}"
        }
    } else {
        "$sm ${start.dayOfMonth}, ${start.year} – $em ${end.dayOfMonth}, ${end.year}"
    }
}
