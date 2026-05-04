package com.rgunn.lunchcashflow.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.AlertDialog
import androidx.compose.material.Button
import androidx.compose.material.Card
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Scaffold
import androidx.compose.material.SnackbarHost
import androidx.compose.material.SnackbarHostState
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rgunn.lunchcashflow.model.AmountType
import com.rgunn.lunchcashflow.model.ScheduleType
import com.rgunn.lunchcashflow.model.centsToUsdString
import com.rgunn.lunchcashflow.network.RecurringItem
import com.rgunn.lunchcashflow.network.amountStringToCents
import com.rgunn.lunchcashflow.ui.stores.PlanningEffect
import com.rgunn.lunchcashflow.ui.stores.PlanningIntent
import com.rgunn.lunchcashflow.ui.stores.PlanningStore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.datetime.todayIn

@Composable
fun PlanningRoute(store: PlanningStore) {
    val todayIso = remember {
        val tz = kotlinx.datetime.TimeZone.currentSystemDefault()
        kotlinx.datetime.Clock.System.todayIn(tz).toString()
    }

    val state by store.state.collectAsState()

    val accounts = state.accounts
    val bills = state.bills
    val income = state.income

    val defaultPlanningAccountId = state.defaultPlanningAccountId

    val lmRecurring = state.lmRecurring
    val lmStatus = state.lmStatus

    val createBillFrom = state.createBillFrom
    val createIncomeFrom = state.createIncomeFrom

    val showAddBill = state.showAddBill
    val showAddIncome = state.showAddIncome
    val editBill = state.editBill
    val editIncome = state.editIncome

    fun recurringCadenceLabel(r: RecurringItem): String {
        val q = r.quantity ?: 1
        val g = r.granularity.lowercase().removeSuffix("s")
        return if (q == 1L) {
            g.replaceFirstChar { it.uppercase() }
        } else {
            "Every $q ${g}s"
        }
    }

    fun dueDayFromBillingDate(billingDate: String): Int {
        return billingDate.substringAfterLast('-').toIntOrNull()?.coerceIn(1, 31) ?: 1
    }

    fun dayOfWeekFromBillingDate(billingDate: String): Int {
        return try {
            val d = kotlinx.datetime.LocalDate.parse(billingDate)
            when (d.dayOfWeek) {
                kotlinx.datetime.DayOfWeek.SUNDAY -> 0
                kotlinx.datetime.DayOfWeek.MONDAY -> 1
                kotlinx.datetime.DayOfWeek.TUESDAY -> 2
                kotlinx.datetime.DayOfWeek.WEDNESDAY -> 3
                kotlinx.datetime.DayOfWeek.THURSDAY -> 4
                kotlinx.datetime.DayOfWeek.FRIDAY -> 5
                kotlinx.datetime.DayOfWeek.SATURDAY -> 6
                else -> 0
            }
        } catch (_: Throwable) {
            0
        }
    }


    fun canImport(r: RecurringItem): Boolean {
        val q = r.quantity ?: 1
        val g = r.granularity.lowercase()
        return (g.startsWith("month") && q == 1L) || (g.startsWith("week") && (q == 1L || q == 2L))
    }

    fun amountCentsAbs(r: RecurringItem): Long {
        // debit_as_negative=true should yield expenses negative and income positive,
        // but we store bill/income defaults as positive cents.
        val cents = amountStringToCents(r.amount)
        return kotlin.math.abs(cents)
    }

    if (accounts.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Planning", style = MaterialTheme.typography.h5, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row {
                    OutlinedButton(onClick = { store.dispatch(PlanningIntent.OpenAddIncome) }, enabled = false) { Text("+ Income") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { store.dispatch(PlanningIntent.OpenAddBill) }, enabled = false) { Text("+ Bill") }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text("Create an account first.")
        }
        return
    }

    fun monthDayLabel(iso: String): String {
        return try {
            val d = kotlinx.datetime.LocalDate.parse(iso)
            val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
            val m = months.getOrElse(d.monthNumber - 1) { d.monthNumber.toString() }
            "$m ${d.dayOfMonth}"
        } catch (_: Throwable) {
            iso
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(store) {
        store.effects.collectLatest { e ->
            when (e) {
                is PlanningEffect.Snackbar -> snackbarHostState.showSnackbar(e.message)
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Planning", style = MaterialTheme.typography.h5, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row {
                    OutlinedButton(
                        onClick = { store.dispatch(PlanningIntent.OpenAddIncome) },
                        enabled = accounts.isNotEmpty()
                    ) { Text("+ Income") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { store.dispatch(PlanningIntent.OpenAddBill) },
                        enabled = accounts.isNotEmpty()
                    ) { Text("+ Bill") }
                }
            }
        }

        // Lunch Money recurring import
        item {
            Card(Modifier.fillMaxWidth(), elevation = 2.dp) {
                Column(Modifier.padding(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            "Lunch Money recurring items",
                            style = MaterialTheme.typography.subtitle1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        OutlinedButton(
                            onClick = { store.dispatch(PlanningIntent.LoadLunchMoneyRecurring) }
                        ) { Text("Load") }
                    }

                    lmStatus?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = MaterialTheme.typography.body2)
                    }

                    if (lmRecurring.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Scroll to view and import recurring items.",
                            style = MaterialTheme.typography.caption,
                            color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                        )
                    }
                }
            }
        }

        if (lmRecurring.isNotEmpty()) {
            items(lmRecurring, key = { it.id }) { r ->
                val importable = canImport(r)
                val amt = centsToUsdString(amountCentsAbs(r))
                val monthDay = monthDayLabel(r.billingDate)

                Card(Modifier.fillMaxWidth(), elevation = 1.dp) {
                    Column(Modifier.padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(r.payee, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${recurringCadenceLabel(r)} • $monthDay • $amt • ${if (r.isIncome) "Income" else "Bill"}",
                                    style = MaterialTheme.typography.caption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(Modifier.width(8.dp))

                            if (r.isIncome) {
                                OutlinedButton(
                                    onClick = { store.dispatch(PlanningIntent.CreateIncomeFromRecurring(r)) },
                                    enabled = importable,
                                ) { Text("Create") }
                            } else {
                                OutlinedButton(
                                    onClick = { store.dispatch(PlanningIntent.CreateBillFromRecurring(r)) },
                                    enabled = importable,
                                ) { Text("Create") }
                            }
                        }

                        if (!importable) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Only monthly/weekly/biweekly items can be imported right now (this one is ${r.quantity ?: 1} ${r.granularity}).",
                                style = MaterialTheme.typography.caption,
                                color = MaterialTheme.colors.onSurface.copy(alpha = 0.6f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text("Bills", style = MaterialTheme.typography.h6)
        }

        if (bills.isEmpty()) {
            item { Text("No bills yet", style = MaterialTheme.typography.body2) }
        } else {
            items(bills, key = { it.id }) { b ->
                Card(Modifier.fillMaxWidth().clickable { store.dispatch(PlanningIntent.EditBill(b)) }, elevation = 2.dp) {
                    Column(Modifier.padding(12.dp)) {
                        Text(b.name, style = MaterialTheme.typography.h6, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${scheduleLabel(b.scheduleType, b.dueDayOfMonth, b.dueDayOfWeek, b.scheduleStartDateIso)} • ${b.amountType} • ${centsToUsdString(-b.defaultAmountCents)}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "Acct: ${accounts.firstOrNull { it.id == b.accountId }?.name ?: b.accountId}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text("Income", style = MaterialTheme.typography.h6)
        }

        if (income.isEmpty()) {
            item { Text("No income events yet", style = MaterialTheme.typography.body2) }
        } else {
            items(income, key = { it.id }) { inc ->
                Card(Modifier.fillMaxWidth().clickable { store.dispatch(PlanningIntent.EditIncome(inc)) }, elevation = 2.dp) {
                    Column(Modifier.padding(12.dp)) {
                        Text(inc.name, style = MaterialTheme.typography.h6, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${scheduleLabel(inc.scheduleType, inc.dueDayOfMonth, inc.dueDayOfWeek, inc.scheduleStartDateIso)} • ${inc.amountType} • ${centsToUsdString(inc.defaultAmountCents)}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "Acct: ${accounts.firstOrNull { it.id == inc.accountId }?.name ?: inc.accountId}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }


        item { Spacer(Modifier.height(24.dp)) }
    }


    createBillFrom?.let { r ->
        AddBillDialog(
            accounts = accounts.map { it.id to it.name },
            defaultAccountId = defaultPlanningAccountId ?: accounts.first().id,
            titleText = "New bill",
            confirmText = "Create",
            defaultName = r.payee,
            defaultAmountUsd = (amountCentsAbs(r).toDouble() / 100.0).toString(),
            defaultDueDay = dueDayFromBillingDate(r.billingDate),
            defaultScheduleType = when {
                r.granularity.lowercase().startsWith("year") -> ScheduleType.YEARLY
                r.granularity.lowercase().startsWith("month") && (r.quantity ?: 1L) == 2L -> ScheduleType.BIMONTHLY
                r.granularity.lowercase().startsWith("month") && (r.quantity ?: 1L) >= 12L -> ScheduleType.YEARLY
                r.granularity.lowercase().startsWith("month") -> ScheduleType.MONTHLY
                r.granularity.lowercase().startsWith("week") && (r.quantity ?: 1L) == 2L -> ScheduleType.BIWEEKLY
                r.granularity.lowercase().startsWith("week") -> ScheduleType.WEEKLY
                else -> ScheduleType.MONTHLY
            },
            defaultDueDayOfWeek = dayOfWeekFromBillingDate(r.billingDate),
            defaultStartDateIso = r.billingDate,
            onDismiss = { store.dispatch(PlanningIntent.ClearCreateFromRecurring) },
            onAdd = { accountId, name, amountType, amountCents, scheduleType, scheduleStartDateIso, dueDayOfWeek, dueDay ->
                store.dispatch(
                    PlanningIntent.AddBillWithSchedule(
                        accountId = accountId,
                        name = name,
                        amountType = amountType,
                        amountCents = amountCents,
                        scheduleType = scheduleType,
                        scheduleStartDateIso = scheduleStartDateIso,
                        dueDayOfWeek = dueDayOfWeek,
                        dueDayOfMonth = dueDay,
                    )
                )
            }
        )
    }

    createIncomeFrom?.let { r ->
        AddIncomeDialog(
            accounts = accounts.map { it.id to it.name },
            defaultAccountId = defaultPlanningAccountId ?: accounts.first().id,
            titleText = "New income",
            confirmText = "Create",
            defaultName = r.payee,
            defaultAmountUsd = (amountCentsAbs(r).toDouble() / 100.0).toString(),
            defaultDueDay = dueDayFromBillingDate(r.billingDate),
            defaultScheduleType = when {
                r.granularity.lowercase().startsWith("year") -> ScheduleType.YEARLY
                r.granularity.lowercase().startsWith("month") && (r.quantity ?: 1L) == 2L -> ScheduleType.BIMONTHLY
                r.granularity.lowercase().startsWith("month") && (r.quantity ?: 1L) >= 12L -> ScheduleType.YEARLY
                r.granularity.lowercase().startsWith("month") -> ScheduleType.MONTHLY
                r.granularity.lowercase().startsWith("week") && (r.quantity ?: 1L) == 2L -> ScheduleType.BIWEEKLY
                r.granularity.lowercase().startsWith("week") -> ScheduleType.WEEKLY
                else -> ScheduleType.MONTHLY
            },
            defaultDueDayOfWeek = dayOfWeekFromBillingDate(r.billingDate),
            defaultStartDateIso = r.billingDate,
            onDismiss = { store.dispatch(PlanningIntent.ClearCreateFromRecurring) },
            onAdd = { accountId, name, amountType, amountCents, scheduleType, scheduleStartDateIso, dueDayOfWeek, dueDay ->
                store.dispatch(
                    PlanningIntent.AddIncomeWithSchedule(
                        accountId = accountId,
                        name = name,
                        amountType = amountType,
                        amountCents = amountCents,
                        scheduleType = scheduleType,
                        scheduleStartDateIso = scheduleStartDateIso,
                        dueDayOfWeek = dueDayOfWeek,
                        dueDayOfMonth = dueDay,
                    )
                )
            }
        )
    }

    if (showAddBill) {
        AddBillDialog(
            accounts = accounts.map { it.id to it.name },
            defaultAccountId = defaultPlanningAccountId ?: accounts.first().id,
            defaultStartDateIso = todayIso,
            titleText = "New bill",
            confirmText = "Create",
            onDismiss = { store.dispatch(PlanningIntent.CloseAddBill) },
            onAdd = { accountId, name, amountType, amountCents, scheduleType, scheduleStartDateIso, dueDayOfWeek, dueDay ->
                store.dispatch(
                    PlanningIntent.AddBillWithSchedule(
                        accountId = accountId,
                        name = name,
                        amountType = amountType,
                        amountCents = amountCents,
                        scheduleType = scheduleType,
                        scheduleStartDateIso = scheduleStartDateIso,
                        dueDayOfWeek = dueDayOfWeek,
                        dueDayOfMonth = dueDay,
                    )
                )
            }
        )
    }

    if (showAddIncome) {
        AddIncomeDialog(
            accounts = accounts.map { it.id to it.name },
            defaultAccountId = defaultPlanningAccountId ?: accounts.first().id,
            defaultStartDateIso = todayIso,
            titleText = "New income",
            confirmText = "Create",
            onDismiss = { store.dispatch(PlanningIntent.CloseAddIncome) },
            onAdd = { accountId, name, amountType, amountCents, scheduleType, scheduleStartDateIso, dueDayOfWeek, dueDay ->
                store.dispatch(
                    PlanningIntent.AddIncomeWithSchedule(
                        accountId = accountId,
                        name = name,
                        amountType = amountType,
                        amountCents = amountCents,
                        scheduleType = scheduleType,
                        scheduleStartDateIso = scheduleStartDateIso,
                        dueDayOfWeek = dueDayOfWeek,
                        dueDayOfMonth = dueDay,
                    )
                )
            }
        )
    }

    editBill?.let { b ->
        AddBillDialog(
            accounts = accounts.map { it.id to it.name },
            defaultAccountId = b.accountId,
            defaultName = b.name,
            defaultAmountUsd = (kotlin.math.abs(b.defaultAmountCents).toDouble() / 100.0).toString(),
            defaultDueDay = b.dueDayOfMonth,
            defaultScheduleType = b.scheduleType,
            defaultDueDayOfWeek = b.dueDayOfWeek ?: 0,
            defaultStartDateIso = b.scheduleStartDateIso ?: todayIso,
            titleText = "Edit bill",
            confirmText = "Save",
            onDelete = {
                store.dispatch(PlanningIntent.DeleteBill(b.id))
            },
            onDismiss = { store.dispatch(PlanningIntent.EditBill(null)) },
            onAdd = { accountId, name, amountType, amountCents, scheduleType, scheduleStartDateIso, dueDayOfWeek, dueDay ->
                store.dispatch(
                    PlanningIntent.UpdateBill(
                        b.copy(
                            accountId = accountId,
                            name = name,
                            amountType = amountType,
                            defaultAmountCents = amountCents,
                            scheduleType = scheduleType,
                            scheduleStartDateIso = scheduleStartDateIso,
                            dueDayOfWeek = dueDayOfWeek,
                            dueDayOfMonth = dueDay,
                        )
                    )
                )
            }
        )
    }

    editIncome?.let { inc ->
        AddIncomeDialog(
            accounts = accounts.map { it.id to it.name },
            defaultAccountId = inc.accountId,
            defaultName = inc.name,
            defaultAmountUsd = (kotlin.math.abs(inc.defaultAmountCents).toDouble() / 100.0).toString(),
            defaultDueDay = inc.dueDayOfMonth,
            defaultScheduleType = inc.scheduleType,
            defaultDueDayOfWeek = inc.dueDayOfWeek ?: 0,
            defaultStartDateIso = inc.scheduleStartDateIso ?: todayIso,
            titleText = "Edit income",
            confirmText = "Save",
            onDelete = {
                store.dispatch(PlanningIntent.DeleteIncome(inc.id))
            },
            onDismiss = { store.dispatch(PlanningIntent.EditIncome(null)) },
            onAdd = { accountId, name, amountType, amountCents, scheduleType, scheduleStartDateIso, dueDayOfWeek, dueDay ->
                store.dispatch(
                    PlanningIntent.UpdateIncome(
                        inc.copy(
                            accountId = accountId,
                            name = name,
                            amountType = amountType,
                            defaultAmountCents = amountCents,
                            scheduleType = scheduleType,
                            scheduleStartDateIso = scheduleStartDateIso,
                            dueDayOfWeek = dueDayOfWeek,
                            dueDayOfMonth = dueDay,
                        )
                    )
                )
            }
        )
    }

    }
}

private fun scheduleLabel(
    type: ScheduleType,
    dayOfMonth: Int,
    dayOfWeek: Int?,
    startDateIso: String?,
): String {
    val labels = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

    fun ordinal(n: Int): String {
        val mod100 = n % 100
        if (mod100 in 11..13) return "${n}th"
        return when (n % 10) {
            1 -> "${n}st"
            2 -> "${n}nd"
            3 -> "${n}rd"
            else -> "${n}th"
        }
    }

    fun monthDayLabel(iso: String): String {
        return try {
            val d = kotlinx.datetime.LocalDate.parse(iso)
            val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
            val m = months.getOrElse(d.monthNumber - 1) { d.monthNumber.toString() }
            "$m ${d.dayOfMonth}"
        } catch (_: Throwable) {
            iso
        }
    }

    return when (type) {
        ScheduleType.MONTHLY -> {
            val start = startDateIso?.let { " (starting ${monthDayLabel(it)})" } ?: ""
            "Monthly on the ${ordinal(dayOfMonth)}$start"
        }
        ScheduleType.BIMONTHLY -> {
            val start = startDateIso?.let { " (starting ${monthDayLabel(it)})" } ?: ""
            "Every 2 months on the ${ordinal(dayOfMonth)}$start"
        }
        ScheduleType.YEARLY -> {
            val start = startDateIso?.let { " (starting ${monthDayLabel(it)})" } ?: ""
            "Yearly$start"
        }
        ScheduleType.WEEKLY -> {
            val dow = labels.getOrElse(dayOfWeek ?: 0) { "Sun" }
            val start = startDateIso?.let { " (starting ${monthDayLabel(it)})" } ?: ""
            "Every week on $dow$start"
        }
        ScheduleType.BIWEEKLY -> {
            val dow = labels.getOrElse(dayOfWeek ?: 0) { "Sun" }
            val start = startDateIso?.let { " (starting ${monthDayLabel(it)})" } ?: ""
            "Every 2 weeks on $dow$start"
        }
    }
}

private fun nextDowOnOrAfter(dateIso: String, targetDow: Int): String? {
    return try {
        val d = kotlinx.datetime.LocalDate.parse(dateIso)

        fun sundayIndex(dowKx: kotlinx.datetime.DayOfWeek): Int = when (dowKx) {
            kotlinx.datetime.DayOfWeek.SUNDAY -> 0
            kotlinx.datetime.DayOfWeek.MONDAY -> 1
            kotlinx.datetime.DayOfWeek.TUESDAY -> 2
            kotlinx.datetime.DayOfWeek.WEDNESDAY -> 3
            kotlinx.datetime.DayOfWeek.THURSDAY -> 4
            kotlinx.datetime.DayOfWeek.FRIDAY -> 5
            kotlinx.datetime.DayOfWeek.SATURDAY -> 6
            else -> 0
        }

        val cur = sundayIndex(d.dayOfWeek)
        val delta = (targetDow - cur + 7) % 7
        kotlinx.datetime.LocalDate.fromEpochDays(d.toEpochDays() + delta).toString()
    } catch (_: Throwable) {
        null
    }
}

@Composable
private fun AddBillDialog(
    accounts: List<Pair<String, String>>,
    defaultAccountId: String,
    defaultName: String = "",
    defaultAmountUsd: String = "0",
    defaultDueDay: Int = 15,
    defaultScheduleType: ScheduleType = ScheduleType.MONTHLY,
    defaultDueDayOfWeek: Int = 0,
    defaultStartDateIso: String = "",
    titleText: String = "New bill",
    confirmText: String = "Create",
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onAdd: (
        accountId: String,
        name: String,
        amountType: AmountType,
        amountCents: Long,
        scheduleType: ScheduleType,
        scheduleStartDateIso: String?,
        dueDayOfWeek: Int?,
        dueDayOfMonth: Int,
    ) -> Unit,
) {
    var accountId by remember { mutableStateOf(defaultAccountId) }
    var name by remember { mutableStateOf(defaultName) }
    var amount by remember { mutableStateOf(defaultAmountUsd) }
    var dueDay by remember { mutableStateOf(defaultDueDay.toString()) }
    var scheduleType by remember { mutableStateOf(defaultScheduleType) }
    var dow by remember { mutableStateOf(defaultDueDayOfWeek) }

    fun nextMonthlyDueDate(anchorIso: String, dueDayOfMonth: Int): String {
        return try {
            val anchor = kotlinx.datetime.LocalDate.parse(anchorIso)

            fun daysInMonth(y: Int, m: Int): Int {
                val isLeap = (y % 4 == 0 && y % 100 != 0) || (y % 400 == 0)
                return when (m) {
                    1, 3, 5, 7, 8, 10, 12 -> 31
                    4, 6, 9, 11 -> 30
                    2 -> if (isLeap) 29 else 28
                    else -> 30
                }
            }

            fun due(y: Int, m: Int): kotlinx.datetime.LocalDate {
                val last = daysInMonth(y, m)
                val dom = dueDayOfMonth.coerceIn(1, last)
                return kotlinx.datetime.LocalDate(y, m, dom)
            }

            val d0 = due(anchor.year, anchor.monthNumber)
            if (d0 >= anchor) return d0.toString()

            val nextMonth = if (anchor.monthNumber == 12) 1 else anchor.monthNumber + 1
            val nextYear = if (anchor.monthNumber == 12) anchor.year + 1 else anchor.year
            due(nextYear, nextMonth).toString()
        } catch (_: Throwable) {
            anchorIso
        }
    }

    val initialStart = remember(defaultStartDateIso, defaultDueDay, defaultScheduleType) {
        if (defaultScheduleType == ScheduleType.MONTHLY || defaultScheduleType == ScheduleType.BIMONTHLY) {
            nextMonthlyDueDate(defaultStartDateIso.ifBlank { defaultStartDateIso }, defaultDueDay)
        } else {
            defaultStartDateIso
        }
    }

    var startDate by remember { mutableStateOf(initialStart) }
    var amountType by remember { mutableStateOf(AmountType.FIXED) }

    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(titleText) },
        text = {
            Column {
                AccountDropdown(accounts, accountId) { accountId = it }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount (USD)") })
                Spacer(Modifier.height(8.dp))

                Row {
                    Text("Schedule:")
                    Spacer(Modifier.width(8.dp))
                    DropdownSchedule(scheduleType) { scheduleType = it }
                }

                Spacer(Modifier.height(8.dp))

                when (scheduleType) {
                    ScheduleType.MONTHLY, ScheduleType.BIMONTHLY -> {
                        OutlinedTextField(
                            value = dueDay,
                            onValueChange = { dueDay = it },
                            label = { Text("Due day of month") },
                            singleLine = true,
                        )
                        Spacer(Modifier.height(8.dp))
                        com.rgunn.lunchcashflow.ui.components.DatePickerField(
                            label = "Start date",
                            dateIso = startDate,
                            onChange = { picked -> startDate = picked },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    ScheduleType.YEARLY -> {
                        com.rgunn.lunchcashflow.ui.components.DatePickerField(
                            label = "First due date",
                            dateIso = startDate,
                            onChange = { picked -> startDate = picked },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    ScheduleType.WEEKLY, ScheduleType.BIWEEKLY -> {
                        DropdownDayOfWeek(selected = dow, onSelect = { dow = it })
                        Spacer(Modifier.height(8.dp))
                        com.rgunn.lunchcashflow.ui.components.DatePickerField(
                            label = "Start date",
                            dateIso = startDate,
                            onChange = { picked ->
                                startDate = picked
                                runCatching { kotlinx.datetime.LocalDate.parse(picked) }.getOrNull()?.let { d ->
                                    dow = when (d.dayOfWeek) {
                                        kotlinx.datetime.DayOfWeek.SUNDAY -> 0
                                        kotlinx.datetime.DayOfWeek.MONDAY -> 1
                                        kotlinx.datetime.DayOfWeek.TUESDAY -> 2
                                        kotlinx.datetime.DayOfWeek.WEDNESDAY -> 3
                                        kotlinx.datetime.DayOfWeek.THURSDAY -> 4
                                        kotlinx.datetime.DayOfWeek.FRIDAY -> 5
                                        kotlinx.datetime.DayOfWeek.SATURDAY -> 6
                                        else -> dow
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row {
                    Text("Type:")
                    Spacer(Modifier.width(8.dp))
                    DropdownEnum(amountType) { amountType = it }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val cents = ((amount.toDoubleOrNull() ?: 0.0) * 100).toLong()
                val dom = (dueDay.toIntOrNull() ?: 15).coerceIn(1, 31)

                fun parseDateOrNull(iso: String?): kotlinx.datetime.LocalDate? {
                    if (iso == null) return null
                    return runCatching { kotlinx.datetime.LocalDate.parse(iso) }.getOrNull()
                }

                val startIso = startDate.trim().ifBlank { null }
                val startFallback = defaultStartDateIso.trim().ifBlank { null }
                val startUsed = startIso ?: startFallback

                val domUsed = when (scheduleType) {
                    ScheduleType.YEARLY -> (parseDateOrNull(startUsed)?.dayOfMonth ?: dom).coerceIn(1, 31)
                    ScheduleType.MONTHLY, ScheduleType.BIMONTHLY -> dom
                    ScheduleType.WEEKLY, ScheduleType.BIWEEKLY -> 1
                }

                val normalizedStart = when (scheduleType) {
                    ScheduleType.MONTHLY, ScheduleType.BIMONTHLY -> {
                        // For monthly-based schedules, default to next due date if blank.
                        val anchor = startUsed ?: defaultStartDateIso
                        nextMonthlyDueDate(anchor, domUsed)
                    }

                    ScheduleType.YEARLY -> {
                        // Anchor month/day comes from this date.
                        (startUsed ?: defaultStartDateIso).trim()
                    }

                    ScheduleType.WEEKLY, ScheduleType.BIWEEKLY -> {
                        val used = startUsed ?: defaultStartDateIso
                        nextDowOnOrAfter(used, dow)
                    }
                }

                onAdd(
                    accountId,
                    name.ifBlank { "Bill" },
                    amountType,
                    cents,
                    scheduleType,
                    normalizedStart,
                    if (scheduleType == ScheduleType.WEEKLY || scheduleType == ScheduleType.BIWEEKLY) dow else null,
                    domUsed,
                )
            }) { Text(confirmText) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = { confirmDelete = true }) { Text("Delete") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )

    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete bill?") },
            text = { Text("This will remove the bill and any overrides. This cannot be undone.") },
            confirmButton = {
                Button(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AddIncomeDialog(
    accounts: List<Pair<String, String>>,
    defaultAccountId: String,
    defaultName: String = "",
    defaultAmountUsd: String = "0",
    defaultDueDay: Int = 15,
    defaultScheduleType: ScheduleType = ScheduleType.MONTHLY,
    defaultDueDayOfWeek: Int = 0,
    defaultStartDateIso: String = "",
    titleText: String = "New income",
    confirmText: String = "Create",
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onAdd: (
        accountId: String,
        name: String,
        amountType: AmountType,
        amountCents: Long,
        scheduleType: ScheduleType,
        scheduleStartDateIso: String?,
        dueDayOfWeek: Int?,
        dueDayOfMonth: Int,
    ) -> Unit,
) {
    var accountId by remember { mutableStateOf(defaultAccountId) }
    var name by remember { mutableStateOf(defaultName) }
    var amount by remember { mutableStateOf(defaultAmountUsd) }
    var dueDay by remember { mutableStateOf(defaultDueDay.toString()) }
    var scheduleType by remember { mutableStateOf(defaultScheduleType) }
    var dow by remember { mutableStateOf(defaultDueDayOfWeek) }

    fun nextMonthlyDueDate(anchorIso: String, dueDayOfMonth: Int): String {
        return try {
            val anchor = kotlinx.datetime.LocalDate.parse(anchorIso)

            fun daysInMonth(y: Int, m: Int): Int {
                val isLeap = (y % 4 == 0 && y % 100 != 0) || (y % 400 == 0)
                return when (m) {
                    1, 3, 5, 7, 8, 10, 12 -> 31
                    4, 6, 9, 11 -> 30
                    2 -> if (isLeap) 29 else 28
                    else -> 30
                }
            }

            fun due(y: Int, m: Int): kotlinx.datetime.LocalDate {
                val last = daysInMonth(y, m)
                val dom = dueDayOfMonth.coerceIn(1, last)
                return kotlinx.datetime.LocalDate(y, m, dom)
            }

            val d0 = due(anchor.year, anchor.monthNumber)
            if (d0 >= anchor) return d0.toString()

            val nextMonth = if (anchor.monthNumber == 12) 1 else anchor.monthNumber + 1
            val nextYear = if (anchor.monthNumber == 12) anchor.year + 1 else anchor.year
            due(nextYear, nextMonth).toString()
        } catch (_: Throwable) {
            anchorIso
        }
    }

    val initialStart = remember(defaultStartDateIso, defaultDueDay, defaultScheduleType) {
        if (defaultScheduleType == ScheduleType.MONTHLY || defaultScheduleType == ScheduleType.BIMONTHLY) {
            nextMonthlyDueDate(defaultStartDateIso.ifBlank { defaultStartDateIso }, defaultDueDay)
        } else {
            defaultStartDateIso
        }
    }

    var startDate by remember { mutableStateOf(initialStart) }
    var amountType by remember { mutableStateOf(AmountType.FIXED) }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(titleText) },
        text = {
            Column {
                AccountDropdown(accounts, accountId) { accountId = it }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount (USD)") })
                Spacer(Modifier.height(8.dp))

                Row {
                    Text("Schedule:")
                    Spacer(Modifier.width(8.dp))
                    DropdownSchedule(scheduleType) { scheduleType = it }
                }

                Spacer(Modifier.height(8.dp))

                when (scheduleType) {
                    ScheduleType.MONTHLY, ScheduleType.BIMONTHLY -> {
                        OutlinedTextField(
                            value = dueDay,
                            onValueChange = { dueDay = it },
                            label = { Text("Due day of month") },
                            singleLine = true,
                        )
                        Spacer(Modifier.height(8.dp))
                        com.rgunn.lunchcashflow.ui.components.DatePickerField(
                            label = "Start date",
                            dateIso = startDate,
                            onChange = { picked -> startDate = picked },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    ScheduleType.YEARLY -> {
                        com.rgunn.lunchcashflow.ui.components.DatePickerField(
                            label = "First due date",
                            dateIso = startDate,
                            onChange = { picked -> startDate = picked },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    ScheduleType.WEEKLY, ScheduleType.BIWEEKLY -> {
                        DropdownDayOfWeek(selected = dow, onSelect = { dow = it })
                        Spacer(Modifier.height(8.dp))
                        com.rgunn.lunchcashflow.ui.components.DatePickerField(
                            label = "Start date",
                            dateIso = startDate,
                            onChange = { picked ->
                                startDate = picked
                                runCatching { kotlinx.datetime.LocalDate.parse(picked) }.getOrNull()?.let { d ->
                                    dow = when (d.dayOfWeek) {
                                        kotlinx.datetime.DayOfWeek.SUNDAY -> 0
                                        kotlinx.datetime.DayOfWeek.MONDAY -> 1
                                        kotlinx.datetime.DayOfWeek.TUESDAY -> 2
                                        kotlinx.datetime.DayOfWeek.WEDNESDAY -> 3
                                        kotlinx.datetime.DayOfWeek.THURSDAY -> 4
                                        kotlinx.datetime.DayOfWeek.FRIDAY -> 5
                                        kotlinx.datetime.DayOfWeek.SATURDAY -> 6
                                        else -> dow
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row {
                    Text("Type:")
                    Spacer(Modifier.width(8.dp))
                    DropdownEnum(amountType) { amountType = it }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val cents = ((amount.toDoubleOrNull() ?: 0.0) * 100).toLong()
                val dom = (dueDay.toIntOrNull() ?: 15).coerceIn(1, 31)

                fun parseDateOrNull(iso: String?): kotlinx.datetime.LocalDate? {
                    if (iso == null) return null
                    return runCatching { kotlinx.datetime.LocalDate.parse(iso) }.getOrNull()
                }

                val startIso = startDate.trim().ifBlank { null }
                val startFallback = defaultStartDateIso.trim().ifBlank { null }
                val startUsed = startIso ?: startFallback

                val domUsed = when (scheduleType) {
                    ScheduleType.YEARLY -> (parseDateOrNull(startUsed)?.dayOfMonth ?: dom).coerceIn(1, 31)
                    ScheduleType.MONTHLY, ScheduleType.BIMONTHLY -> dom
                    ScheduleType.WEEKLY, ScheduleType.BIWEEKLY -> 1
                }

                val normalizedStart = when (scheduleType) {
                    ScheduleType.MONTHLY, ScheduleType.BIMONTHLY -> {
                        // For monthly-based schedules, default to next due date if blank.
                        val anchor = startUsed ?: defaultStartDateIso
                        nextMonthlyDueDate(anchor, domUsed)
                    }

                    ScheduleType.YEARLY -> {
                        // Anchor month/day comes from this date.
                        (startUsed ?: defaultStartDateIso).trim()
                    }

                    ScheduleType.WEEKLY, ScheduleType.BIWEEKLY -> {
                        val used = startUsed ?: defaultStartDateIso
                        nextDowOnOrAfter(used, dow)
                    }
                }

                onAdd(
                    accountId,
                    name.ifBlank { "Income" },
                    amountType,
                    cents,
                    scheduleType,
                    normalizedStart,
                    if (scheduleType == ScheduleType.WEEKLY || scheduleType == ScheduleType.BIWEEKLY) dow else null,
                    domUsed,
                )
            }) { Text(confirmText) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = { confirmDelete = true }) { Text("Delete") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )

    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete income?") },
            text = { Text("This will remove the income item and any overrides. This cannot be undone.") },
            confirmButton = {
                Button(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AccountDropdown(
    accounts: List<Pair<String, String>>,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = accounts.firstOrNull { it.first == selectedId }?.second ?: "Account"

    Box {
        OutlinedButton(onClick = { expanded = true }) { Text("Account: $label", maxLines = 1, overflow = TextOverflow.Ellipsis) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            accounts.forEach { (id, nm) ->
                DropdownMenuItem(onClick = { expanded = false; onSelect(id) }) { Text(nm, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

@Composable
private fun DropdownSchedule(selected: ScheduleType, onSelect: (ScheduleType) -> Unit) {
    var expanded by remember { mutableStateOf(false) }

    fun label(t: ScheduleType): String = when (t) {
        ScheduleType.MONTHLY -> "Monthly"
        ScheduleType.BIMONTHLY -> "Every 2 months"
        ScheduleType.YEARLY -> "Yearly"
        ScheduleType.WEEKLY -> "Weekly"
        ScheduleType.BIWEEKLY -> "Biweekly"
    }

    Box {
        OutlinedButton(onClick = { expanded = true }) { Text(label(selected)) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ScheduleType.entries.forEach { t ->
                DropdownMenuItem(onClick = { expanded = false; onSelect(t) }) { Text(label(t)) }
            }
        }
    }
}

@Composable
private fun DropdownDayOfWeek(selected: Int, onSelect: (Int) -> Unit) {
    val labels = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text("Day: ${labels.getOrElse(selected) { "Sun" }}") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            labels.forEachIndexed { idx, lab ->
                DropdownMenuItem(onClick = { expanded = false; onSelect(idx) }) { Text(lab) }
            }
        }
    }
}

@Composable
private fun DropdownEnum(selected: AmountType, onSelect: (AmountType) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text(selected.name) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            AmountType.entries.forEach {
                DropdownMenuItem(onClick = { expanded = false; onSelect(it) }) { Text(it.name) }
            }
        }
    }
}
