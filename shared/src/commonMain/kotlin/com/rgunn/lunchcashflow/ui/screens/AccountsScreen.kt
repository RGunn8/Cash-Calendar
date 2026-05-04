package com.rgunn.lunchcashflow.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rgunn.lunchcashflow.model.*
import com.rgunn.lunchcashflow.ui.stores.AccountDetailStore
import com.rgunn.lunchcashflow.ui.stores.AccountsEffect
import com.rgunn.lunchcashflow.ui.stores.AccountsIntent
import com.rgunn.lunchcashflow.ui.stores.AccountsStore
import com.rgunn.lunchcashflow.ui.stores.GoalCreateForm
import com.rgunn.lunchcashflow.ui.stores.GoalDetailStore
import com.rgunn.lunchcashflow.ui.util.DateFormat
import kotlinx.coroutines.flow.collectLatest
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

@Composable
fun AccountsRoute(
    store: AccountsStore,
    accountDetailStoreFactory: (accountId: String) -> AccountDetailStore,
    goalDetailStoreFactory: (goalId: String) -> GoalDetailStore,
) {
    val state by store.state.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(store) {
        store.effects.collectLatest { e ->
            when (e) {
                is AccountsEffect.Snackbar -> snackbarHostState.showSnackbar(e.message)
            }
        }
    }

    val accounts = state.accounts
    val goals = state.goals

    val goalAccountIds = remember(goals) { goals.map { it.goalAccountId }.toSet() }

    val normalAccounts = remember(accounts, goalAccountIds) { accounts.filter { it.id !in goalAccountIds } }

    val showAddAccount = state.showAddAccount
    val showAddGoal = state.showAddGoal

    val selectedAccountId = state.selectedAccountId
    val selectedGoalId = state.selectedGoalId

    selectedGoalId?.let { gid ->
        val goalStore = remember(gid) { goalDetailStoreFactory(gid) }
        DisposableEffect(goalStore) {
            onDispose { goalStore.close() }
        }

        GoalDetailRoute(
            store = goalStore,
            onBack = { store.dispatch(AccountsIntent.BackToList) },
        )
        return
    }

    selectedAccountId?.let { acctId ->
        val detailStore = remember(acctId) { accountDetailStoreFactory(acctId) }
        DisposableEffect(detailStore) {
            onDispose { detailStore.close() }
        }

        AccountDetailRoute(
            store = detailStore,
            onBack = { store.dispatch(AccountsIntent.BackToList) },
        )
        return
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Accounts", style = MaterialTheme.typography.h5, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Button(onClick = { store.dispatch(AccountsIntent.OpenAddAccount) }) { Text("Add") }
        }

        Spacer(Modifier.height(12.dp))

        // Goals section
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Goals", style = MaterialTheme.typography.h6, maxLines = 1, overflow = TextOverflow.Ellipsis)
            OutlinedButton(onClick = { store.dispatch(AccountsIntent.OpenAddGoal) }, enabled = normalAccounts.isNotEmpty()) {
                Text("Add goal", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        if (normalAccounts.isEmpty()) {
            Text("Create a regular account first (funding source).", style = MaterialTheme.typography.body2)
        }

        Spacer(Modifier.height(8.dp))

        if (goals.isEmpty()) {
            Text("No goals yet", style = MaterialTheme.typography.body2)
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
                items(goals) { g ->
                    val goalAcct = accounts.firstOrNull { it.id == g.goalAccountId }
                    val fundingAcct = accounts.firstOrNull { it.id == g.fundingAccountId }

                    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable { store.dispatch(AccountsIntent.SelectGoal(g.id)) }, elevation = 2.dp) {
                        Column(Modifier.padding(12.dp)) {
                            Text(goalAcct?.name ?: "Goal", style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "From: ${fundingAcct?.name ?: g.fundingAccountId}",
                                style = MaterialTheme.typography.body2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            Text(
                                scheduleLabel(g),
                                style = MaterialTheme.typography.body2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            if (g.mode == GoalMode.FIXED) {
                                Text(
                                    "Amount: ${centsToUsdString(g.fixedAmountCents ?: 0)}",
                                    style = MaterialTheme.typography.body2,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Text(
                                    "Target: ${centsToUsdString(g.targetAmountCents ?: 0)} by ${g.targetDateIso?.let(DateFormat::displayIso) ?: "—"}",
                                    style = MaterialTheme.typography.body2,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (!g.active) {
                                Text("Inactive", style = MaterialTheme.typography.caption)
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Text("Accounts", style = MaterialTheme.typography.h6, maxLines = 1)
        Spacer(Modifier.height(8.dp))

        LazyColumn {
            items(normalAccounts) { a ->
                Card(Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable { store.dispatch(AccountsIntent.SelectAccount(a.id)) }, elevation = 2.dp) {
                    Column(Modifier.padding(12.dp)) {
                        Text(a.name, style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Opening balance: ${centsToUsdString(a.openingBalanceCents)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    if (showAddAccount) {
        AddAccountDialog(
            onDismiss = { store.dispatch(AccountsIntent.CloseAddAccount) },
            onAdd = { name, openingCents ->
                store.dispatch(AccountsIntent.AddAccount(name, openingCents))
            }
        )
    }

    if (showAddGoal) {
        AddGoalDialog(
            accounts = normalAccounts,
            defaultStartDateIso = Clock.System.todayIn(TimeZone.currentSystemDefault()).toString(),
            onDismiss = { store.dispatch(AccountsIntent.CloseAddGoal) },
            onCreate = { form ->
                store.dispatch(
                    AccountsIntent.CreateGoal(
                        GoalCreateForm(
                            name = form.name,
                            startingBalanceCents = form.startingBalanceCents,
                            fundingAccountId = form.fundingAccountId,
                            startDateIso = form.startDateIso,
                            scheduleType = form.scheduleType,
                            dayOfWeek = form.dayOfWeek,
                            dayOfMonth = form.dayOfMonth,
                            mode = form.mode,
                            fixedAmountCents = form.fixedAmountCents,
                            targetAmountCents = form.targetAmountCents,
                            targetDateIso = form.targetDateIso,
                            autoStop = form.autoStop,
                        )
                    )
                )
            }
        )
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

private data class GoalForm(
    val name: String,
    val startingBalanceCents: Long,
    val fundingAccountId: String,
    val startDateIso: String,
    val scheduleType: GoalScheduleType,
    val dayOfWeek: Int?,
    val dayOfMonth: Int?,
    val mode: GoalMode,
    val fixedAmountCents: Long?,
    val targetAmountCents: Long?,
    val targetDateIso: String?,
    val autoStop: Boolean,
)

@Composable
private fun AddGoalDialog(
    accounts: List<Account>,
    defaultStartDateIso: String,
    onDismiss: () -> Unit,
    onCreate: (GoalForm) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var starting by remember { mutableStateOf("0") }

    var fundingAccountId by remember { mutableStateOf(accounts.first().id) }

    var startDateIso by remember { mutableStateOf(defaultStartDateIso) }

    var scheduleType by remember { mutableStateOf(GoalScheduleType.WEEKLY) }
    var dayOfWeek by remember { mutableStateOf(5) } // Fri default
    var dayOfMonth by remember { mutableStateOf("1") }

    var mode by remember { mutableStateOf(GoalMode.FIXED) }

    var fixedAmountUsd by remember { mutableStateOf("50") }
    var targetAmountUsd by remember { mutableStateOf("400") }
    var targetDateIso by remember { mutableStateOf(defaultStartDateIso) }

    var autoStop by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New goal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Goal name") }, singleLine = true)
                OutlinedTextField(value = starting, onValueChange = { starting = it }, label = { Text("Starting balance (USD)") }, singleLine = true)

                DropdownPicker(
                    label = "Funding account",
                    items = accounts.map { it.id to it.name },
                    selectedId = fundingAccountId,
                    onSelect = { fundingAccountId = it }
                )

                OutlinedTextField(value = startDateIso, onValueChange = { startDateIso = it }, label = { Text("Start date (YYYY-MM-DD)") }, singleLine = true)

                DropdownPicker(
                    label = "Schedule",
                    items = listOf(
                        GoalScheduleType.WEEKLY.name to "Weekly",
                        GoalScheduleType.BIWEEKLY.name to "Biweekly",
                        GoalScheduleType.MONTHLY.name to "Monthly",
                    ),
                    selectedId = scheduleType.name,
                    onSelect = { scheduleType = GoalScheduleType.valueOf(it) }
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
                            onSelect = { dayOfWeek = it.toIntOrNull() ?: 0 }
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
                    OutlinedTextField(value = targetDateIso, onValueChange = { targetDateIso = it }, label = { Text("Target date (YYYY-MM-DD)") }, singleLine = true)
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Stop when reached", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Checkbox(checked = autoStop, onCheckedChange = { autoStop = it })
                }

                Text(
                    "Note: funding account may go negative in projections.",
                    style = MaterialTheme.typography.caption
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val startingCents = ((starting.toDoubleOrNull() ?: 0.0) * 100).toLong()

                val fixedCents = if (mode == GoalMode.FIXED) ((fixedAmountUsd.toDoubleOrNull() ?: 0.0) * 100).toLong().coerceAtLeast(0) else null
                val targetCents = if (mode == GoalMode.TARGET) ((targetAmountUsd.toDoubleOrNull() ?: 0.0) * 100).toLong().coerceAtLeast(0) else null

                onCreate(
                    GoalForm(
                        name = name,
                        startingBalanceCents = startingCents,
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
                    )
                )
            }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddAccountDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, openingBalanceCents: Long) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var opening by remember { mutableStateOf("0") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New account") },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = opening, onValueChange = { opening = it }, label = { Text("Opening balance (USD)") })
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cents = ((opening.toDoubleOrNull() ?: 0.0) * 100).toLong()
                    onAdd(name.ifBlank { "Account" }, cents)
                }
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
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
