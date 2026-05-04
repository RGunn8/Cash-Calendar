package com.rgunn.lunchcashflow.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.AlertDialog
import androidx.compose.material.Button
import androidx.compose.material.Card
import androidx.compose.material.Checkbox
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.RadioButton
import androidx.compose.material.Scaffold
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rgunn.lunchcashflow.model.Account
import com.rgunn.lunchcashflow.model.Goal
import com.rgunn.lunchcashflow.model.GoalMode
import com.rgunn.lunchcashflow.model.GoalScheduleType
import com.rgunn.lunchcashflow.model.centsToUsdString
import com.rgunn.lunchcashflow.ui.components.DatePickerField
import com.rgunn.lunchcashflow.ui.stores.GoalDetailIntent
import com.rgunn.lunchcashflow.ui.stores.GoalDetailStore
import com.rgunn.lunchcashflow.ui.stores.GoalScheduleRowVm
import com.rgunn.lunchcashflow.ui.util.DateFormat
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

@Composable
fun GoalDetailRoute(
    store: GoalDetailStore,
    onBack: () -> Unit,
) {
    val state by store.state.collectAsState()

    val accounts = state.accounts
    val goals = state.goals
    val goal = state.goal

    val today = remember { Clock.System.todayIn(TimeZone.currentSystemDefault()) }

    if (goal == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Goal") },
                    navigationIcon = { IconButton(onClick = onBack) { Text("←") } },
                )
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                Text("Goal not found", style = MaterialTheme.typography.h6)
            }
        }
        return
    }

    val goalAccount = state.goalAccount
    val fundingAccount = state.fundingAccount

    val goalCurrentBalanceCents = state.goalCurrentBalanceCents

    val defaultAmountByDate: Map<String, Long> = state.defaultAmountByDate
    val overrideByDate: Map<String, Long> = state.overrideByDate

    val rows: List<GoalScheduleRowVm> = state.rows

    var editPaymentDateIso by remember { mutableStateOf<String?>(null) }
    var showSpend by remember { mutableStateOf(false) }
    var showAddFunds by remember { mutableStateOf(false) }
    var showEditGoal by remember { mutableStateOf(false) }

    val paymentsLeft = remember(rows) { rows.count { it.plannedAmountCents > 0L } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(goalAccount?.name ?: "Goal", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Text("←") } },
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Text("Current: ${centsToUsdString(goalCurrentBalanceCents)}", style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.SemiBold)
            Text(
                "Funding: ${fundingAccount?.name ?: goal.fundingAccountId}",
                style = MaterialTheme.typography.body2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Text(scheduleLabel(goal), style = MaterialTheme.typography.body2, maxLines = 2, overflow = TextOverflow.Ellipsis)

            if (goal.mode == GoalMode.TARGET) {
                Text(
                    "Target: ${centsToUsdString(goal.targetAmountCents ?: 0L)} by ${goal.targetDateIso?.let(DateFormat::displayIso) ?: "—"}",
                    style = MaterialTheme.typography.body2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { showEditGoal = true },
                    modifier = Modifier.weight(1f),
                ) { Text("Edit goal", maxLines = 1, overflow = TextOverflow.Ellipsis) }

                Button(
                    onClick = { showAddFunds = true },
                    modifier = Modifier.weight(1f),
                ) { Text("Add funds", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = { showSpend = true },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Spend", maxLines = 1, overflow = TextOverflow.Ellipsis) }

            Spacer(Modifier.height(12.dp))
            Text("Upcoming payments ($paymentsLeft left)", style = MaterialTheme.typography.h6)
            Spacer(Modifier.height(6.dp))

            if (rows.isEmpty()) {
                Text("No upcoming payments in range.", style = MaterialTheme.typography.body2)
            } else {
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = true)) {
                    itemsIndexed(rows) { idx, r ->
                        PaymentRow(index = idx + 1, row = r, onEdit = { editPaymentDateIso = r.dateIso })
                    }
                }
            }
        }
    }

    val editIso = editPaymentDateIso
    if (editIso != null) {
        val def = defaultAmountByDate[editIso] ?: 0L
        val existing = overrideByDate[editIso]

        EditGoalPaymentDialog(
            dateIso = editIso,
            defaultAmountCents = def,
            existingOverrideCents = existing,
            onDismiss = { editPaymentDateIso = null },
            onSave = { newAmountCents ->
                store.dispatch(GoalDetailIntent.SavePaymentOverride(editIso, newAmountCents, def))
                editPaymentDateIso = null
            },
            onClear = if (existing != null) {
                {
                    store.dispatch(GoalDetailIntent.ClearPaymentOverride(editIso))
                    editPaymentDateIso = null
                }
            } else null,
        )
    }

    if (showSpend) {
        SpendFromGoalDialog(
            defaultDateIso = today.toString(),
            onDismiss = { showSpend = false },
            onSpend = { dateIso, amountCents, payee, notes ->
                store.dispatch(GoalDetailIntent.SpendFromGoal(dateIso, amountCents, payee, notes))
                showSpend = false
            },
        )
    }

    if (showAddFunds) {
        AddFundsToGoalDialog(
            defaultDateIso = today.toString(),
            onDismiss = { showAddFunds = false },
            onAdd = { dateIso, amountCents, payee, notes ->
                store.dispatch(GoalDetailIntent.AddFundsToGoal(dateIso, amountCents, payee, notes))
                showAddFunds = false
            },
        )
    }

    if (showEditGoal) {
        EditGoalDialog(
            accounts = accounts,
            goals = goals,
            goal = goal,
            goalAccountName = goalAccount?.name ?: "Goal",
            goalAccountOpeningCents = goalAccount?.openingBalanceCents ?: 0L,
            onDismiss = { showEditGoal = false },
            onSave = { updatedGoal, updatedAccountName, updatedAccountOpeningCents ->
                val updatedAcct = goalAccount?.copy(
                    name = updatedAccountName,
                    openingBalanceCents = updatedAccountOpeningCents,
                )
                store.dispatch(GoalDetailIntent.SaveGoalEdits(updatedGoal = updatedGoal, updatedGoalAccount = updatedAcct))
                showEditGoal = false
            },
        )
    }
}

@Composable
private fun PaymentRow(index: Int, row: GoalScheduleRowVm, onEdit: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp), elevation = 1.dp) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("$index. ${DateFormat.displayIso(row.dateIso)}", style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = onEdit) { Text("Adjust") }
            }

            val deltaText = if (row.deltaCents == 0L) "" else " (Δ ${centsToUsdString(row.deltaCents)})"
            Text(
                "Payment: ${centsToUsdString(row.plannedAmountCents)}$deltaText",
                style = MaterialTheme.typography.body2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "After: ${centsToUsdString(row.projectedBalanceAfterCents)}",
                style = MaterialTheme.typography.body2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EditGoalPaymentDialog(
    dateIso: String,
    defaultAmountCents: Long,
    existingOverrideCents: Long?,
    onDismiss: () -> Unit,
    onSave: (Long) -> Unit,
    onClear: (() -> Unit)?,
) {
    var usd by remember { mutableStateOf(((existingOverrideCents ?: defaultAmountCents) / 100.0).toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Adjust payment") },
        text = {
            Column {
                Text("Date: $dateIso", style = MaterialTheme.typography.body2)
                Spacer(Modifier.height(8.dp))
                Text("Default: ${centsToUsdString(defaultAmountCents)}", style = MaterialTheme.typography.caption)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = usd,
                    onValueChange = { usd = it },
                    label = { Text("Payment (USD)") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val cents = ((usd.toDoubleOrNull() ?: (defaultAmountCents / 100.0)) * 100).toLong().coerceAtLeast(0L)
                onSave(cents)
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onClear != null) TextButton(onClick = onClear) { Text("Clear override") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun SpendFromGoalDialog(
    defaultDateIso: String,
    onDismiss: () -> Unit,
    onSpend: (dateIso: String, amountCents: Long, payee: String?, notes: String?) -> Unit,
) {
    var dateIso by remember { mutableStateOf(defaultDateIso) }
    var amount by remember { mutableStateOf("0") }
    var payee by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Spend from goal") },
        text = {
            Column {
                DatePickerField(label = "Date", dateIso = dateIso, onChange = { dateIso = it })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount (USD)") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = payee, onValueChange = { payee = it }, label = { Text("Payee") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, singleLine = false)
            }
        },
        confirmButton = {
            Button(onClick = {
                val cents = ((amount.toDoubleOrNull() ?: 0.0) * 100).toLong().coerceAtLeast(0L)
                onSpend(dateIso.trim(), cents, payee.trim().takeIf { it.isNotBlank() }, notes.trim().takeIf { it.isNotBlank() })
            }) { Text("Spend") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddFundsToGoalDialog(
    defaultDateIso: String,
    onDismiss: () -> Unit,
    onAdd: (dateIso: String, amountCents: Long, payee: String?, notes: String?) -> Unit,
) {
    var dateIso by remember { mutableStateOf(defaultDateIso) }
    var amount by remember { mutableStateOf("0") }
    var payee by remember { mutableStateOf("Contribution") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add funds") },
        text = {
            Column {
                DatePickerField(label = "Date", dateIso = dateIso, onChange = { dateIso = it })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount (USD)") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = payee, onValueChange = { payee = it }, label = { Text("Payee") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, singleLine = false)
            }
        },
        confirmButton = {
            Button(onClick = {
                val cents = ((amount.toDoubleOrNull() ?: 0.0) * 100).toLong().coerceAtLeast(0L)
                onAdd(dateIso.trim(), cents, payee.trim().takeIf { it.isNotBlank() }, notes.trim().takeIf { it.isNotBlank() })
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun EditGoalDialog(
    accounts: List<Account>,
    goals: List<Goal>,
    goal: Goal,
    goalAccountName: String,
    goalAccountOpeningCents: Long,
    onDismiss: () -> Unit,
    onSave: (updatedGoal: Goal, updatedAccountName: String, updatedAccountOpeningCents: Long) -> Unit,
) {
    val goalAccountIds = remember(goals) { goals.map { it.goalAccountId }.toSet() }
    val fundingAccounts = remember(accounts, goalAccountIds) {
        val nonGoal = accounts.filter { it.id !in goalAccountIds }
        if (nonGoal.isNotEmpty()) nonGoal else accounts
    }

    var name by remember { mutableStateOf(goalAccountName) }
    var openingUsd by remember { mutableStateOf((goalAccountOpeningCents / 100.0).toString()) }

    var fundingAccountId by remember { mutableStateOf(goal.fundingAccountId) }

    var startDateIso by remember { mutableStateOf(goal.startDateIso) }

    var scheduleType by remember { mutableStateOf(goal.scheduleType) }
    var dayOfWeek by remember { mutableStateOf(goal.dayOfWeek ?: 5) }
    var dayOfMonth by remember { mutableStateOf((goal.dayOfMonth ?: 1).toString()) }

    var mode by remember { mutableStateOf(goal.mode) }

    var fixedAmountUsd by remember { mutableStateOf(((goal.fixedAmountCents ?: 0L) / 100.0).toString()) }
    var targetAmountUsd by remember { mutableStateOf(((goal.targetAmountCents ?: 0L) / 100.0).toString()) }
    var targetDateIso by remember { mutableStateOf(goal.targetDateIso ?: startDateIso) }

    var autoStop by remember { mutableStateOf(goal.autoStop) }
    var active by remember { mutableStateOf(goal.active) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit goal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Goal name") }, singleLine = true)
                OutlinedTextField(value = openingUsd, onValueChange = { openingUsd = it }, label = { Text("Starting balance (USD)") }, singleLine = true)

                DropdownPicker(
                    label = "Funding account",
                    items = fundingAccounts.map { it.id to it.name },
                    selectedId = fundingAccountId,
                    onSelect = { fundingAccountId = it },
                )

                DatePickerField(label = "Start date", dateIso = startDateIso, onChange = { startDateIso = it })

                DropdownPicker(
                    label = "Schedule",
                    items = listOf(
                        GoalScheduleType.WEEKLY.name to "Weekly",
                        GoalScheduleType.BIWEEKLY.name to "Biweekly",
                        GoalScheduleType.MONTHLY.name to "Monthly",
                    ),
                    selectedId = scheduleType.name,
                    onSelect = { scheduleType = GoalScheduleType.valueOf(it) },
                )

                when (scheduleType) {
                    GoalScheduleType.MONTHLY -> {
                        OutlinedTextField(value = dayOfMonth, onValueChange = { dayOfMonth = it }, label = { Text("Day of month (1-31)") }, singleLine = true)
                    }
                    else -> {
                        DropdownPicker(
                            label = "Day",
                            items = listOf(
                                "0" to "Sunday",
                                "1" to "Monday",
                                "2" to "Tuesday",
                                "3" to "Wednesday",
                                "4" to "Thursday",
                                "5" to "Friday",
                                "6" to "Saturday",
                            ),
                            selectedId = dayOfWeek.toString(),
                            onSelect = { dayOfWeek = it.toIntOrNull() ?: 0 },
                        )
                    }
                }

                Text("Contribution", fontWeight = FontWeight.SemiBold)

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == GoalMode.FIXED, onClick = { mode = GoalMode.FIXED })
                        Text("Fixed")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == GoalMode.TARGET, onClick = { mode = GoalMode.TARGET })
                        Text("Target")
                    }
                }

                if (mode == GoalMode.FIXED) {
                    OutlinedTextField(value = fixedAmountUsd, onValueChange = { fixedAmountUsd = it }, label = { Text("Amount per period (USD)") }, singleLine = true)
                } else {
                    OutlinedTextField(value = targetAmountUsd, onValueChange = { targetAmountUsd = it }, label = { Text("Target amount (USD)") }, singleLine = true)
                    DatePickerField(label = "Target date", dateIso = targetDateIso, onChange = { targetDateIso = it })
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Stop when reached", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Checkbox(checked = autoStop, onCheckedChange = { autoStop = it })
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Active", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Checkbox(checked = active, onCheckedChange = { active = it })
                }

                Text(
                    "Note: changing the starting balance affects all past/future projections for this goal account.",
                    style = MaterialTheme.typography.caption,
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val openingCents = ((openingUsd.toDoubleOrNull() ?: (goalAccountOpeningCents / 100.0)) * 100).toLong()

                val fixedCents = if (mode == GoalMode.FIXED) ((fixedAmountUsd.toDoubleOrNull() ?: 0.0) * 100).toLong().coerceAtLeast(0L) else null
                val targetCents = if (mode == GoalMode.TARGET) ((targetAmountUsd.toDoubleOrNull() ?: 0.0) * 100).toLong().coerceAtLeast(0L) else null

                val updated = goal.copy(
                    fundingAccountId = fundingAccountId,
                    startDateIso = startDateIso.trim(),
                    scheduleType = scheduleType,
                    dayOfWeek = if (scheduleType == GoalScheduleType.MONTHLY) null else dayOfWeek,
                    dayOfMonth = if (scheduleType == GoalScheduleType.MONTHLY) (dayOfMonth.toIntOrNull() ?: 1).coerceIn(1, 31) else null,
                    mode = mode,
                    fixedAmountCents = fixedCents,
                    targetAmountCents = targetCents,
                    targetDateIso = if (mode == GoalMode.TARGET) targetDateIso.trim() else null,
                    autoStop = autoStop,
                    active = active,
                )

                onSave(updated, name.ifBlank { "Goal" }, openingCents)
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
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

private fun scheduleLabel(g: Goal): String {
    val start = g.startDateIso
    val cadence = when (g.scheduleType) {
        GoalScheduleType.WEEKLY -> "Weekly"
        GoalScheduleType.BIWEEKLY -> "Biweekly"
        GoalScheduleType.MONTHLY -> "Monthly"
    }

    val day = when (g.scheduleType) {
        GoalScheduleType.MONTHLY -> "Day ${g.dayOfMonth ?: 1}"
        else -> {
            val d = g.dayOfWeek ?: 0
            val labels = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
            labels.getOrElse(d) { "Sun" }
        }
    }

    val stop = if (g.autoStop) " • stop when reached" else ""

    return "$cadence ($day) • start $start$stop"
}
