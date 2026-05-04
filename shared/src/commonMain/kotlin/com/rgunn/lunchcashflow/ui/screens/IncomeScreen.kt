package com.rgunn.lunchcashflow.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rgunn.lunchcashflow.model.AmountType
import com.rgunn.lunchcashflow.model.RecurringLinkKind
import com.rgunn.lunchcashflow.model.centsToUsdString
import com.rgunn.lunchcashflow.ui.stores.IncomeEffect
import com.rgunn.lunchcashflow.ui.stores.IncomeIntent
import com.rgunn.lunchcashflow.ui.stores.IncomeStore
import kotlinx.coroutines.flow.collectLatest

@Composable
fun IncomeRoute(store: IncomeStore) {
    val state by store.state.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(store) {
        store.effects.collectLatest { e ->
            when (e) {
                is IncomeEffect.Snackbar -> snackbarHostState.showSnackbar(e.message)
            }
        }
    }

    val accounts = state.accounts
    val income = state.income
    val matchRules = state.matchRules

    val defaultPlanningAccountId = state.defaultPlanningAccountId

    val showAdd = state.showAdd
    val editRuleIncomeId = state.editRuleIncomeId

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Income", style = MaterialTheme.typography.h5)
            Button(onClick = { store.dispatch(IncomeIntent.OpenAdd) }, enabled = accounts.isNotEmpty()) { Text("Add") }
        }
        Spacer(Modifier.height(12.dp))

        if (accounts.isEmpty()) {
            Text("Create an account first.")
            return
        }

        LazyColumn {
            items(income) { inc ->
                val rule = matchRules.firstOrNull { it.kind == RecurringLinkKind.INCOME && it.recurringId == inc.id }

                Card(Modifier.fillMaxWidth().padding(vertical = 6.dp), elevation = 2.dp) {
                    Column(Modifier.padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(inc.name, style = MaterialTheme.typography.h6, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            TextButton(onClick = { store.dispatch(IncomeIntent.OpenEditRule(inc.id)) }) { Text("Match rule") }
                        }

                        Text("Due: day ${inc.dueDayOfMonth} • ${inc.amountType} • ${centsToUsdString(inc.defaultAmountCents)}")
                        Text("Account: ${accounts.firstOrNull { it.id == inc.accountId }?.name ?: inc.accountId}")

                        if (rule != null && rule.enabled) {
                            val kw = rule.keywords().joinToString(", ").ifBlank { "(none)" }
                            val pct = (rule.amountToleranceBps / 100.0)
                            Text(
                                "Auto-match: ±${rule.windowDays}d, tol ${rule.amountToleranceCents}¢ / ${pct}% • $kw",
                                style = MaterialTheme.typography.caption,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else if (rule != null && !rule.enabled) {
                            Text("Auto-match: disabled", style = MaterialTheme.typography.caption)
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddIncomeDialog(
            accounts = accounts.map { it.id to it.name },
            defaultAccountId = defaultPlanningAccountId ?: accounts.first().id,
            onDismiss = { store.dispatch(IncomeIntent.CloseAdd) },
            onAdd = { accountId, name, amountType, amountCents, dueDay ->
                store.dispatch(
                    IncomeIntent.AddIncome(
                        accountId = accountId,
                        name = name,
                        amountType = amountType,
                        amountCents = amountCents,
                        dueDayOfMonth = dueDay,
                    )
                )
            }
        )
    }

    val editingIncome = remember(editRuleIncomeId, income) { income.firstOrNull { it.id == editRuleIncomeId } }
    val existingRule = remember(editRuleIncomeId, matchRules) {
        matchRules.firstOrNull { it.kind == RecurringLinkKind.INCOME && it.recurringId == editRuleIncomeId }
    }

    if (editingIncome != null && editRuleIncomeId != null) {
        EditMatchRuleDialog(
            title = "Income match rule",
            defaultKeywords = existingRule?.keywordsCsv ?: editingIncome.name,
            defaultWindowDays = existingRule?.windowDays ?: 3,
            defaultTolCents = existingRule?.amountToleranceCents ?: 0L,
            defaultTolBps = existingRule?.amountToleranceBps ?: 0,
            defaultEnabled = existingRule?.enabled ?: true,
            onDismiss = { store.dispatch(IncomeIntent.CloseEditRule) },
            onSave = { keywordsCsv, windowDays, tolCents, tolBps, enabled ->
                store.dispatch(
                    IncomeIntent.SaveMatchRule(
                        incomeId = editingIncome.id,
                        keywordsCsv = keywordsCsv,
                        windowDays = windowDays,
                        amountToleranceCents = tolCents,
                        amountToleranceBps = tolBps,
                        enabled = enabled,
                    )
                )
            },
            onDelete = if (existingRule != null) {
                { store.dispatch(IncomeIntent.DeleteMatchRule(editingIncome.id)) }
            } else null,
        )
    }
}

@Composable
private fun EditMatchRuleDialog(
    title: String,
    defaultKeywords: String?,
    defaultWindowDays: Int,
    defaultTolCents: Long,
    defaultTolBps: Int,
    defaultEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (keywordsCsv: String?, windowDays: Int, tolCents: Long, tolBps: Int, enabled: Boolean) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var enabled by remember { mutableStateOf(defaultEnabled) }
    var keywords by remember { mutableStateOf(defaultKeywords?.trim().orEmpty()) }
    var windowDays by remember { mutableStateOf(defaultWindowDays.toString()) }
    var tolCents by remember { mutableStateOf(defaultTolCents.toString()) }
    var tolPct by remember { mutableStateOf((defaultTolBps / 100.0).toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = enabled, onCheckedChange = { enabled = it })
                    Spacer(Modifier.width(6.dp))
                    Text("Enable auto-match")
                }

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = keywords,
                    onValueChange = { keywords = it },
                    label = { Text("Keywords (comma-separated)") },
                    singleLine = false,
                )

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = windowDays,
                    onValueChange = { windowDays = it },
                    label = { Text("Window days (±)") },
                    singleLine = true,
                )

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = tolCents,
                    onValueChange = { tolCents = it },
                    label = { Text("Amount tolerance (cents)") },
                    singleLine = true,
                )

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = tolPct,
                    onValueChange = { tolPct = it },
                    label = { Text("Amount tolerance (%)") },
                    singleLine = true,
                )

                Spacer(Modifier.height(6.dp))
                Text(
                    "Tip: For variable income, set keywords + a small tolerance (e.g. 2%).",
                    style = MaterialTheme.typography.caption,
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val wd = windowDays.toIntOrNull() ?: defaultWindowDays
                val tc = tolCents.toLongOrNull() ?: defaultTolCents
                val pct = tolPct.toDoubleOrNull() ?: (defaultTolBps / 100.0)
                val bps = (pct * 100.0).toInt()
                onSave(
                    keywords.trim().takeIf { it.isNotBlank() },
                    wd.coerceIn(0, 14),
                    tc.coerceAtLeast(0L),
                    bps.coerceIn(0, 5000),
                    enabled,
                )
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Delete") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun AddIncomeDialog(
    accounts: List<Pair<String, String>>,
    defaultAccountId: String,
    onDismiss: () -> Unit,
    onAdd: (accountId: String, name: String, amountType: AmountType, amountCents: Long, dueDay: Int) -> Unit,
) {
    var accountId by remember { mutableStateOf(defaultAccountId) }
    var name by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("0") }
    var dueDay by remember { mutableStateOf("15") }
    var amountType by remember { mutableStateOf(AmountType.FIXED) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New income") },
        text = {
            Column {
                var expanded by remember { mutableStateOf(false) }
                val label = accounts.firstOrNull { it.first == accountId }?.second ?: "Account"
                Box {
                    OutlinedButton(onClick = { expanded = true }) { Text("Account: $label") }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        accounts.forEach { (id, nm) ->
                            DropdownMenuItem(onClick = { expanded = false; accountId = id }) { Text(nm) }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount (USD)") })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = dueDay, onValueChange = { dueDay = it }, label = { Text("Due day of month") })
                Spacer(Modifier.height(8.dp))
                Row {
                    Text("Type:")
                    Spacer(Modifier.width(8.dp))
                    var expandedType by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(onClick = { expandedType = true }) { Text(amountType.name) }
                        DropdownMenu(expanded = expandedType, onDismissRequest = { expandedType = false }) {
                            AmountType.entries.forEach {
                                DropdownMenuItem(onClick = { expandedType = false; amountType = it }) { Text(it.name) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val cents = ((amount.toDoubleOrNull() ?: 0.0) * 100).toLong()
                onAdd(
                    accountId,
                    name.ifBlank { "Income" },
                    amountType,
                    cents,
                    (dueDay.toIntOrNull() ?: 15).coerceIn(1, 31)
                )
            }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
