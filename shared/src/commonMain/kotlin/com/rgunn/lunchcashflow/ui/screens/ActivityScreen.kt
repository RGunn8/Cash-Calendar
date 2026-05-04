package com.rgunn.lunchcashflow.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.BottomAppBar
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
import androidx.compose.material.SnackbarHostState
import androidx.compose.material.Switch
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rgunn.lunchcashflow.FeatureFlags
import com.rgunn.lunchcashflow.model.Account
import com.rgunn.lunchcashflow.model.AutoLinkReviewItem
import com.rgunn.lunchcashflow.model.Tags
import com.rgunn.lunchcashflow.model.PlannedExpense
import com.rgunn.lunchcashflow.model.PlannedIncome
import com.rgunn.lunchcashflow.model.ScenarioAdjustment
import com.rgunn.lunchcashflow.model.Transaction
import com.rgunn.lunchcashflow.model.centsToUsdString
import com.rgunn.lunchcashflow.ui.util.DateFormat
import com.rgunn.lunchcashflow.ui.components.DatePickerField
import com.rgunn.lunchcashflow.ui.stores.ActivityEffect
import com.rgunn.lunchcashflow.ui.stores.ActivityIntent
import com.rgunn.lunchcashflow.ui.stores.ActivityStore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.math.abs

@Composable
fun ActivityRoute(store: ActivityStore) {

    val state by store.state.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(store) {
        store.effects.collectLatest { e ->
            when (e) {
                is ActivityEffect.Snackbar -> snackbarHostState.showSnackbar(e.message)
            }
        }
    }

    val accounts = state.accounts

    val tz = remember { TimeZone.currentSystemDefault() }
    val today = remember { Clock.System.todayIn(tz) }

    val selectedAccountId = state.selectedAccountId
    val defaultPlanningAccountId = state.defaultPlanningAccountId

    val defaultActionAccountId = remember(accounts, selectedAccountId, defaultPlanningAccountId) {
        selectedAccountId ?: defaultPlanningAccountId ?: accounts.firstOrNull()?.id
    }

    val lmStatus = state.lunchMoneyStatus
    val lmLastSync = state.lunchMoneyLastSyncIso
    val lmStartDate = state.lunchMoneyStartDateIso

    val txns = state.recentTransactions
    var txnSearch by remember { mutableStateOf("") }

    val filteredTxns = remember(txns, txnSearch, accounts) {
        val tokens = txnSearch
            .trim()
            .split(Regex("[\\s,]+"), 0)
            .map { it.trim() }
            .filter { it.isNotBlank() }

        val tagFilters = tokens.filter { it.startsWith("#") }
            .map { it.removePrefix("#").lowercase() }

        val textFilters = tokens.filterNot { it.startsWith("#") }
            .map { it.lowercase() }

        if (tagFilters.isEmpty() && textFilters.isEmpty()) {
            txns
        } else {
            txns.filter { t ->
                val acctName = accounts.firstOrNull { it.id == t.accountId }?.name.orEmpty()
                val tags = t.tags
                val hay = (listOfNotNull(t.payee, t.notes, acctName).joinToString(" ") + " " + tags.joinToString(" "))
                    .lowercase()

                tagFilters.all { it in tags } && textFilters.all { it in hay }
            }
        }
    }

    val inboxItems = state.inboxItems

    val scenarioEnabled = state.scenarioEnabled
    val adjustments = state.adjustments

    val plannedExpensesAll = state.plannedExpensesAll
    val plannedIncomeAll = state.plannedIncomeAll

    val plannedExpenses = remember(plannedExpensesAll, selectedAccountId) {
        if (selectedAccountId == null) plannedExpensesAll else plannedExpensesAll.filter { it.accountId == selectedAccountId }
    }

    val plannedIncome = remember(plannedIncomeAll, selectedAccountId) {
        if (selectedAccountId == null) plannedIncomeAll else plannedIncomeAll.filter { it.accountId == selectedAccountId }
    }

    var showAdd by remember { mutableStateOf(false) }
    var showTransfer by remember { mutableStateOf(false) }
    val selectedTxn = state.selectedTransaction
    val selectedTxnLink = state.selectedTransactionLink
    val selectedTxnLinkName = state.selectedTransactionLinkName
    val selectedTxnLinkSuggestions = state.selectedTransactionLinkSuggestions

    var showImportCsv by remember { mutableStateOf(false) }
    var showBulkTxnImport by remember { mutableStateOf(false) }

    var editAdjustment: ScenarioAdjustment? by remember { mutableStateOf(null) }
    var showAddAdjustment by remember { mutableStateOf(false) }

    var showAddExpense by remember { mutableStateOf(false) }
    var showAddPlannedIncome by remember { mutableStateOf(false) }

    var editExpense: PlannedExpense? by remember { mutableStateOf(null) }
    var editPlannedIncome: PlannedIncome? by remember { mutableStateOf(null) }

    val popularTags = remember(txns) {
        txns
            .flatMap { it.tags }
            .groupingBy { it }
            .eachCount()
            .toList()
            .sortedByDescending { it.second }
            .map { it.first }
            .take(12)
    }

    selectedTxn?.let { txn ->
        TransactionDetailScreen(
            transaction = txn,
            accounts = accounts,
            tagSuggestions = popularTags,
            link = selectedTxnLink,
            linkName = selectedTxnLinkName,
            linkSuggestions = selectedTxnLinkSuggestions,
            onLink = { kind, recurringId, occurrenceDateIso ->
                store.dispatch(ActivityIntent.LinkTransactionToOccurrence(txn.id, kind, recurringId, occurrenceDateIso))
            },
            onUnlink = {
                store.dispatch(ActivityIntent.UnlinkTransaction(txn.id))
            },
            onBack = { store.dispatch(ActivityIntent.CloseTransaction) },
            onSave = { updated -> store.dispatch(ActivityIntent.SaveTransaction(updated)) },
        )
        return
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Activity", style = MaterialTheme.typography.h5, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Button(onClick = { showAdd = true }, enabled = accounts.isNotEmpty()) { Text("Add") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { showTransfer = true }, enabled = accounts.size >= 2) { Text("Transfer") }
        }
        Spacer(Modifier.height(8.dp))

        if (accounts.isEmpty()) {
            Text("Create an account first.")
            return
        }

        AccountFilterRow(
            accounts = accounts,
            selectedAccountId = selectedAccountId,
            onSelect = { store.dispatch(ActivityIntent.SelectAccount(it)) },
        )
        Spacer(Modifier.height(12.dp))

        LazyColumn {
            if (FeatureFlags.LUNCH_MONEY_UI_ENABLED) {
                item {
                    Text("Lunch Money", style = MaterialTheme.typography.h6)
                    Spacer(Modifier.height(6.dp))
                    Card(Modifier.fillMaxWidth(), elevation = 2.dp) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                "Load/sync transactions from Lunch Money.",
                                style = MaterialTheme.typography.body2,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Start: ${lmStartDate ?: "(set in Settings)"} • Last sync: ${lmLastSync ?: "(never)"}",
                                style = MaterialTheme.typography.caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )

                            lmStatus?.let {
                                Spacer(Modifier.height(6.dp))
                                Text(it, style = MaterialTheme.typography.caption)
                            }

                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { store.dispatch(ActivityIntent.LunchMoneySyncNow) }) { Text("Sync now") }

                                OutlinedButton(onClick = { store.dispatch(ActivityIntent.LunchMoneyRefreshStatus) }) { Text("Refresh") }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(14.dp))
                Text("Recent transactions", style = MaterialTheme.typography.h6)

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = txnSearch,
                    onValueChange = { txnSearch = it },
                    label = { Text("Search (payee, notes, #tag)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                val popularTags = remember(txns) {
                    txns
                        .flatMap { it.tags }
                        .groupingBy { it }
                        .eachCount()
                        .toList()
                        .sortedByDescending { it.second }
                        .map { it.first }
                        .take(12)
                }

                if (popularTags.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        popularTags.forEach { tag ->
                            val needle = "#$tag"
                            val selected = remember(txnSearch, tag) { txnSearch.split(Regex("[\\s,]+"), 0).any { it.equals(needle, ignoreCase = true) } }
                            OutlinedButton(
                                onClick = {
                                    val parts = txnSearch.split(Regex("[\\s,]+"), 0).filter { it.isNotBlank() }.toMutableList()
                                    val has = parts.any { it.equals(needle, ignoreCase = true) }
                                    val next = if (has) {
                                        parts.filterNot { it.equals(needle, ignoreCase = true) }
                                    } else {
                                        parts + needle
                                    }
                                    txnSearch = next.joinToString(" ")
                                },
                            ) {
                                Text(if (selected) "✓ #$tag" else "#$tag", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }


            if (filteredTxns.isEmpty()) {
                item {
                    Text(
                        if (txns.isEmpty()) "No transactions yet" else "No matches",
                        style = MaterialTheme.typography.body2,
                    )
                }
            } else {
                items(filteredTxns) { t ->
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clickable { store.dispatch(ActivityIntent.OpenTransaction(t)) },
                        elevation = 2.dp
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val acctName = accounts.firstOrNull { it.id == t.accountId }?.name ?: t.accountId
                            val transfer = parseTransferPayee(t.payee)

                            if (transfer != null) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "Transfer",
                                        style = MaterialTheme.typography.subtitle1,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    TransferPill(label = transfer.pillLabel)
                                }
                                Text(
                                    "${t.dateIso} • ${centsToUsdString(t.amountCents)}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "This: $acctName • Other: ${transfer.otherAccountName}",
                                    style = MaterialTheme.typography.caption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            } else {
                                Text(
                                    t.payee ?: "(no payee)",
                                    style = MaterialTheme.typography.subtitle1,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text("${DateFormat.displayIso(t.dateIso)} • ${centsToUsdString(t.amountCents)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "Acct: $acctName",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (t.tags.isNotEmpty()) {
                                Text(
                                    Tags.toDisplay(t.tags),
                                    style = MaterialTheme.typography.caption,
                                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            t.notes?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.body2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(14.dp))
                Text("Automation", style = MaterialTheme.typography.h6)
                Spacer(Modifier.height(6.dp))

                Card(Modifier.fillMaxWidth(), elevation = 2.dp) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            "Review auto-matched links and import transactions.",
                            style = MaterialTheme.typography.body2,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("Match inbox: ${inboxItems.size}", style = MaterialTheme.typography.caption)

                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { showImportCsv = true }, enabled = defaultActionAccountId != null) { Text("Import CSV") }
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = { showBulkTxnImport = true }, enabled = defaultActionAccountId != null) { Text("Bulk Txns") }
                        }
                    }
                }
            }

            if (inboxItems.isEmpty()) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Text("No matches to review.", style = MaterialTheme.typography.body2)
                }
            } else {
                items(inboxItems, key = { it.linkId }) { item ->
                    MatchInboxRow(
                        item = item,
                        accountName = accounts.firstOrNull { it.id == item.transactionAccountId }?.name,
                        onOpen = { store.dispatch(ActivityIntent.OpenTransactionById(item.transactionId)) },
                        onApprove = { store.dispatch(ActivityIntent.MarkInboxReviewed(item.transactionId)) },
                        onUnlink = { store.dispatch(ActivityIntent.UnlinkInboxItem(item.transactionId)) },
                    )
                }
            }

            item {
                Spacer(Modifier.height(14.dp))
                Text("What-if", style = MaterialTheme.typography.h6)
                Spacer(Modifier.height(6.dp))

                Card(Modifier.fillMaxWidth(), elevation = 2.dp) {
                    Column(Modifier.padding(12.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Enable what-if adjustments", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Switch(
                                checked = scenarioEnabled,
                                onCheckedChange = { enabled -> store.dispatch(ActivityIntent.SetScenarioEnabled(enabled)) },
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        OutlinedButton(
                            onClick = { showAddAdjustment = true },
                            enabled = defaultActionAccountId != null,
                        ) { Text("+ What-if") }

                        Spacer(Modifier.height(6.dp))
                        Text("Upcoming (next 90 days): ${adjustments.size}", style = MaterialTheme.typography.caption)
                    }
                }
            }

            if (adjustments.isEmpty()) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Text("No upcoming what-ifs.", style = MaterialTheme.typography.body2)
                }
            } else {
                items(adjustments, key = { it.id }) { a ->
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clickable { editAdjustment = a },
                        elevation = 2.dp,
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(a.description ?: "Adjustment", style = MaterialTheme.typography.subtitle1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${DateFormat.displayIso(a.dateIso)} • ${centsToUsdString(a.amountCents)}", style = MaterialTheme.typography.caption)
                            Text(
                                "Acct: ${accounts.firstOrNull { it.id == a.accountId }?.name ?: a.accountId}",
                                style = MaterialTheme.typography.caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Expenses", style = MaterialTheme.typography.h6)
                    OutlinedButton(onClick = { showAddExpense = true }, enabled = defaultActionAccountId != null) { Text("+ Expense") }
                }
            }

            if (plannedExpenses.isEmpty()) {
                item { Text("No planned expenses yet", style = MaterialTheme.typography.body2) }
            } else {
                items(plannedExpenses, key = { it.id }) { e ->
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clickable { editExpense = e },
                        elevation = 2.dp
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(e.description, style = MaterialTheme.typography.subtitle1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${DateFormat.displayIso(e.dateIso)} • ${centsToUsdString(-e.amountCents)}", style = MaterialTheme.typography.caption)
                            Text(
                                "Acct: ${accounts.firstOrNull { it.id == e.accountId }?.name ?: e.accountId}",
                                style = MaterialTheme.typography.caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            e.notes?.takeIf { it.isNotBlank() }?.let {
                                Spacer(Modifier.height(6.dp))
                                Text(it, style = MaterialTheme.typography.body2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Planned income", style = MaterialTheme.typography.h6)
                    OutlinedButton(onClick = { showAddPlannedIncome = true }, enabled = defaultActionAccountId != null) { Text("+ Income") }
                }
            }

            if (plannedIncome.isEmpty()) {
                item { Text("No planned income yet", style = MaterialTheme.typography.body2) }
            } else {
                items(plannedIncome, key = { it.id }) { inc ->
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clickable { editPlannedIncome = inc },
                        elevation = 2.dp
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(inc.description, style = MaterialTheme.typography.subtitle1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${DateFormat.displayIso(inc.dateIso)} • ${centsToUsdString(inc.amountCents)}", style = MaterialTheme.typography.caption)
                            Text(
                                "Acct: ${accounts.firstOrNull { it.id == inc.accountId }?.name ?: inc.accountId}",
                                style = MaterialTheme.typography.caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            inc.notes?.takeIf { it.isNotBlank() }?.let {
                                Spacer(Modifier.height(6.dp))
                                Text(it, style = MaterialTheme.typography.body2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showAdd) {
        AddTransactionDialog(
            accounts = accounts,
            defaultAccountId = defaultActionAccountId ?: accounts.first().id,
            onDismiss = { showAdd = false },
            onAdd = { accountId, dateIso, amountCents, payee, notes ->
                showAdd = false
                store.dispatch(
                    ActivityIntent.AddManualTransaction(
                        accountId = accountId,
                        dateIso = dateIso,
                        amountCents = amountCents,
                        payee = payee,
                        notes = notes,
                    )
                )
            },
            defaultDateIso = today.toString(),
        )
    }

    if (showTransfer && accounts.size >= 2) {
        TransferDialog(
            accounts = accounts.map { it.id to it.name },
            defaultFromAccountId = defaultActionAccountId ?: accounts.first().id,
            defaultToAccountId = accounts.firstOrNull { it.id != (defaultActionAccountId ?: accounts.first().id) }?.id
                ?: accounts.last().id,
            defaultDateIso = today.toString(),
            onDismiss = { showTransfer = false },
            onSave = { fromId, toId, dateIso, amountCentsAbs, notes ->
                showTransfer = false
                val fromName = accounts.firstOrNull { it.id == fromId }?.name ?: fromId
                val toName = accounts.firstOrNull { it.id == toId }?.name ?: toId
                store.dispatch(
                    ActivityIntent.AddTransfer(
                        fromAccountId = fromId,
                        fromAccountName = fromName,
                        toAccountId = toId,
                        toAccountName = toName,
                        dateIso = dateIso,
                        amountCentsAbs = amountCentsAbs,
                        notes = notes,
                    )
                )
            }
        )
    }

    if (showAddExpense && defaultActionAccountId != null) {
        AddExpenseDialog(
            accounts = accounts.map { it.id to it.name },
            defaultAccountId = defaultActionAccountId,
            defaultDateIso = today.toString(),
            onDismiss = { showAddExpense = false },
            onSave = { acctId, dateIso, desc, cents, notes ->
                showAddExpense = false
                store.dispatch(
                    ActivityIntent.AddPlannedExpense(
                        accountId = acctId,
                        dateIso = dateIso,
                        description = desc,
                        amountCents = cents,
                        notes = notes,
                    )
                )
            }
        )
    }

    if (showAddPlannedIncome && defaultActionAccountId != null) {
        AddPlannedIncomeDialog(
            accounts = accounts.map { it.id to it.name },
            defaultAccountId = defaultActionAccountId,
            defaultDateIso = today.toString(),
            onDismiss = { showAddPlannedIncome = false },
            onSave = { acctId, dateIso, desc, cents, notes ->
                showAddPlannedIncome = false
                store.dispatch(
                    ActivityIntent.AddPlannedIncome(
                        accountId = acctId,
                        dateIso = dateIso,
                        description = desc,
                        amountCents = cents,
                        notes = notes,
                    )
                )
            }
        )
    }

    editExpense?.let { e ->
        AddExpenseDialog(
            accounts = accounts.map { it.id to it.name },
            defaultAccountId = e.accountId,
            defaultDateIso = e.dateIso,
            defaultDescription = e.description,
            defaultAmountUsd = (e.amountCents.toDouble() / 100.0).toString(),
            defaultNotes = e.notes.orEmpty(),
            title = "Edit expense",
            confirmText = "Save",
            showDelete = true,
            onDismiss = { editExpense = null },
            onDelete = {
                editExpense = null
                store.dispatch(ActivityIntent.DeletePlannedExpense(e.id))
            },
            onSave = { acctId, dateIso, desc, cents, notes ->
                editExpense = null
                store.dispatch(
                    ActivityIntent.UpdatePlannedExpense(
                        e.copy(
                            accountId = acctId,
                            dateIso = dateIso,
                            description = desc,
                            amountCents = cents,
                            notes = notes,
                            active = true,
                        )
                    )
                )
            }
        )
    }

    editPlannedIncome?.let { inc ->
        AddPlannedIncomeDialog(
            accounts = accounts.map { it.id to it.name },
            defaultAccountId = inc.accountId,
            defaultDateIso = inc.dateIso,
            defaultDescription = inc.description,
            defaultAmountUsd = (inc.amountCents.toDouble() / 100.0).toString(),
            defaultNotes = inc.notes.orEmpty(),
            title = "Edit planned income",
            confirmText = "Save",
            showDelete = true,
            onDismiss = { editPlannedIncome = null },
            onDelete = {
                editPlannedIncome = null
                store.dispatch(ActivityIntent.DeletePlannedIncome(inc.id))
            },
            onSave = { acctId, dateIso, desc, cents, notes ->
                editPlannedIncome = null
                store.dispatch(
                    ActivityIntent.UpdatePlannedIncome(
                        inc.copy(
                            accountId = acctId,
                            dateIso = dateIso,
                            description = desc,
                            amountCents = cents,
                            notes = notes,
                            active = true,
                        )
                    )
                )
            }
        )
    }

    if (showImportCsv && defaultActionAccountId != null) {
        ImportCsvDialog(
            accounts = accounts.map { it.id to it.name },
            defaultAccountId = defaultActionAccountId,
            defaultDateIso = today.toString(),
            onDismiss = { showImportCsv = false },
            onImport = { accountId, rows ->
                rows.forEach { r ->
                    store.dispatch(
                        ActivityIntent.AddManualTransaction(
                            accountId = accountId,
                            dateIso = r.dateIso,
                            amountCents = r.amountCents,
                            payee = r.payee,
                            notes = r.notes,
                        )
                    )
                }
                showImportCsv = false
            },
        )
    }

    if (showBulkTxnImport && defaultActionAccountId != null) {
        BulkTransactionsImportDialog(
            accounts = accounts.map { it.id to it.name },
            defaultAccountId = defaultActionAccountId,
            onDismiss = { showBulkTxnImport = false },
            onImport = { accountId, rows, skipDupes ->
                store.dispatch(ActivityIntent.AddManualTransactionsBulk(accountId, rows, skipDupes))
                showBulkTxnImport = false
            },
        )
    }

    if (showAddAdjustment && defaultActionAccountId != null) {
        EditScenarioAdjustmentDialog(
            accounts = accounts.map { it.id to it.name },
            defaultAccountId = defaultActionAccountId,
            defaultDateIso = today.toString(),
            title = "New what-if",
            confirmText = "Add",
            onDismiss = { showAddAdjustment = false },
            onDelete = null,
            onSave = { accountId, dateIso, amountCents, description ->
                store.dispatch(ActivityIntent.AddScenarioAdjustment(accountId, dateIso, amountCents, description))
                showAddAdjustment = false
            },
        )
    }

    editAdjustment?.let { a ->
        EditScenarioAdjustmentDialog(
            accounts = accounts.map { it.id to it.name },
            defaultAccountId = a.accountId,
            defaultDateIso = a.dateIso,
            defaultAmountUsd = (a.amountCents.toDouble() / 100.0).toString(),
            defaultDescription = a.description.orEmpty(),
            title = "Edit what-if",
            confirmText = "Save",
            onDismiss = { editAdjustment = null },
            onDelete = {
                store.dispatch(ActivityIntent.DeleteScenarioAdjustment(a.id))
                editAdjustment = null
            },
            onSave = { accountId, dateIso, amountCents, description ->
                store.dispatch(
                    ActivityIntent.UpdateScenarioAdjustment(
                        a.copy(
                            accountId = accountId,
                            dateIso = dateIso,
                            amountCents = amountCents,
                            description = description,
                        )
                    )
                )
                editAdjustment = null
            },
        )
    }
}

private data class ParsedCsvTransactionRow(
    val dateIso: String,
    val amountCents: Long,
    val payee: String?,
    val notes: String?,
)

@Composable
private fun BulkTransactionsImportDialog(
    accounts: List<Pair<String, String>>,
    defaultAccountId: String,
    onDismiss: () -> Unit,
    onImport: (
        accountId: String,
        rows: List<com.rgunn.lunchcashflow.data.BulkManualTransactionRow>,
        skipDuplicates: Boolean,
    ) -> Unit,
) {
    var accountId by remember { mutableStateOf(defaultAccountId) }
    var csvText by remember { mutableStateOf("") }
    var skipDupes by remember { mutableStateOf(true) }
    var fileHint by remember { mutableStateOf<String?>(null) }

    fun parseCsv(text: String): List<List<String>> {
        val lines = text.trim().split("\n")
        return lines.map { line ->
            // simple CSV parser: supports quoted fields
            val out = mutableListOf<String>()
            var cur = StringBuilder()
            var inQuotes = false
            var i = 0
            while (i < line.length) {
                val ch = line[i]
                if (ch == '"') {
                    inQuotes = !inQuotes
                } else if (ch == ',' && !inQuotes) {
                    out += cur.toString().trim()
                    cur = StringBuilder()
                } else {
                    cur.append(ch)
                }
                i++
            }
            out += cur.toString().trim()
            out
        }
    }

    fun parseDateIso(raw: String?): String? {
        val s = raw?.trim().orEmpty()
        if (s.isBlank()) return null
        // ISO yyyy-mm-dd
        if (Regex("\\d{4}-\\d{2}-\\d{2}").matches(s)) return s
        // M/D/YYYY or MM/DD/YYYY
        val mdy = Regex("^(\\d{1,2})/(\\d{1,2})/(\\d{4})").find(s)
        if (mdy != null) {
            val mm = mdy.groupValues[1].toIntOrNull() ?: return null
            val dd = mdy.groupValues[2].toIntOrNull() ?: return null
            val yyyy = mdy.groupValues[3]
            return "$yyyy-${mm.toString().padStart(2, '0')}-${dd.toString().padStart(2, '0')}"
        }
        return null
    }

    fun parseMoney(raw: String?): Long? {
        val s = raw?.trim().orEmpty()
        if (s.isBlank()) return null
        val cleaned = s.replace("$", "").replace(",", "").trim()
        val v = cleaned.toDoubleOrNull() ?: return null
        return (kotlin.math.abs(v) * 100.0).toLong()
    }

    fun guessCol(names: List<String>, options: List<String>): Int {
        val lower = names.map { it.trim().lowercase() }
        for (opt in options) {
            val idx = lower.indexOf(opt)
            if (idx >= 0) return idx
        }
        return 0
    }

    val table = remember(csvText) { parseCsv(csvText) }
    val header = table.firstOrNull().orEmpty()
    val rows = table.drop(1)

    val colOptions = remember(header) {
        if (header.isNotEmpty()) header.mapIndexed { idx, h -> idx.toString() to (h.ifBlank { "Column ${idx + 1}" }) }
        else emptyList()
    }

    var dateCol by remember(header) { mutableStateOf(guessCol(header, listOf("date", "transaction date"))) }
    var debitCol by remember(header) { mutableStateOf(guessCol(header, listOf("debit", "withdrawal", "outflow"))) }
    var creditCol by remember(header) { mutableStateOf(guessCol(header, listOf("credit", "deposit", "inflow"))) }
    var payeeCol by remember(header) { mutableStateOf(guessCol(header, listOf("payee", "description", "name", "merchant"))) }
    var notesCol by remember(header) { mutableStateOf(header.indices.firstOrNull() ?: 0) }

    val parsed = remember(rows, dateCol, debitCol, creditCol, payeeCol, notesCol) {
        val ok = mutableListOf<com.rgunn.lunchcashflow.data.BulkManualTransactionRow>()
        for (r in rows) {
            if (r.isEmpty()) continue
            val dateIso = parseDateIso(r.getOrNull(dateCol)) ?: continue
            val debitAbs = parseMoney(r.getOrNull(debitCol))
            val creditAbs = parseMoney(r.getOrNull(creditCol))

            val amountCents = when {
                debitAbs != null && debitAbs != 0L -> -debitAbs
                creditAbs != null && creditAbs != 0L -> creditAbs
                else -> continue
            }

            val payee = r.getOrNull(payeeCol)?.trim()?.takeIf { it.isNotBlank() }
            val notes = r.getOrNull(notesCol)?.trim()?.takeIf { it.isNotBlank() }

            ok += com.rgunn.lunchcashflow.data.BulkManualTransactionRow(
                dateIso = dateIso,
                amountCents = amountCents,
                payee = payee,
                notes = notes,
            )
        }
        ok
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bulk import transactions") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DropdownPicker(
                    label = "Account",
                    items = accounts,
                    selectedId = accountId,
                    onSelect = { accountId = it },
                    enabled = true,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val scope = rememberCoroutineScope()
                    OutlinedButton(onClick = {
                        scope.launch {
                            val t = com.rgunn.lunchcashflow.platform.pickCsvFileText()
                            if (t != null) {
                                csvText = t
                                fileHint = null
                            } else {
                                fileHint = "File import is not available on this platform (paste works everywhere)."
                            }
                        }
                    }) { Text("Load file") }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = skipDupes, onCheckedChange = { skipDupes = it })
                        Text("Skip duplicates", style = MaterialTheme.typography.caption)
                    }
                }

                Text("Paste CSV with header row. Uses Debit/Credit columns.", style = MaterialTheme.typography.caption)

                OutlinedTextField(
                    value = csvText,
                    onValueChange = { csvText = it },
                    modifier = Modifier.fillMaxWidth().height(160.dp),
                    label = { Text("CSV") },
                )

                if (colOptions.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DropdownPicker(label = "Date", items = colOptions, selectedId = dateCol.toString(), onSelect = { dateCol = it.toIntOrNull() ?: 0 }, enabled = true)
                        DropdownPicker(label = "Debit", items = colOptions, selectedId = debitCol.toString(), onSelect = { debitCol = it.toIntOrNull() ?: 0 }, enabled = true)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DropdownPicker(label = "Credit", items = colOptions, selectedId = creditCol.toString(), onSelect = { creditCol = it.toIntOrNull() ?: 0 }, enabled = true)
                        DropdownPicker(label = "Payee", items = colOptions, selectedId = payeeCol.toString(), onSelect = { payeeCol = it.toIntOrNull() ?: 0 }, enabled = true)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DropdownPicker(label = "Notes", items = colOptions, selectedId = notesCol.toString(), onSelect = { notesCol = it.toIntOrNull() ?: 0 }, enabled = true)
                    }
                }

                fileHint?.let {
                    Text(it, style = MaterialTheme.typography.caption, color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f))
                }

                Text("Ready to import: ${parsed.size} rows", style = MaterialTheme.typography.caption)
                parsed.take(3).forEach {
                    Text("${DateFormat.displayIso(it.dateIso)} • ${centsToUsdString(it.amountCents)} • ${it.payee ?: ""}", style = MaterialTheme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onImport(accountId, parsed, skipDupes) },
                enabled = parsed.isNotEmpty(),
            ) { Text("Import") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun MatchInboxRow(
    item: AutoLinkReviewItem,
    accountName: String?,
    onOpen: () -> Unit,
    onApprove: () -> Unit,
    onUnlink: () -> Unit,
) {
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp), elevation = 2.dp) {
        Column(Modifier.padding(12.dp)) {
            Text(item.transactionPayee ?: "(no payee)", style = MaterialTheme.typography.subtitle1, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${DateFormat.displayIso(item.transactionDateIso)} • ${centsToUsdString(item.transactionAmountCents)}",
                style = MaterialTheme.typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "Acct: ${accountName ?: item.transactionAccountId} • ${item.transactionSource}",
                style = MaterialTheme.typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            val kindLabel = when (item.kind) {
                com.rgunn.lunchcashflow.model.RecurringLinkKind.BILL -> "Bill"
                com.rgunn.lunchcashflow.model.RecurringLinkKind.INCOME -> "Income"
            }
            Text(
                "Matched: $kindLabel ${item.recurringName ?: item.recurringId} • ${DateFormat.displayIso(item.occurrenceDateIso)}",
                style = MaterialTheme.typography.body2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpen) { Text("Open") }
                Button(onClick = onApprove) { Text("Approve") }
                TextButton(onClick = onUnlink) { Text("Unlink") }
            }
        }
    }
}

@Composable
private fun EditScenarioAdjustmentDialog(
    accounts: List<Pair<String, String>>,
    defaultAccountId: String,
    defaultDateIso: String,
    defaultAmountUsd: String = "0",
    defaultDescription: String = "",
    title: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (accountId: String, dateIso: String, amountCents: Long, description: String?) -> Unit,
) {
    var accountId by remember { mutableStateOf(defaultAccountId) }
    var dateIso by remember { mutableStateOf(defaultDateIso) }

    val initialWithdrawal = remember(defaultAmountUsd) { (defaultAmountUsd.toDoubleOrNull() ?: 0.0) < 0.0 }
    var isWithdrawal by remember { mutableStateOf(initialWithdrawal) }

    var amount by remember { mutableStateOf(kotlin.math.abs(defaultAmountUsd.toDoubleOrNull() ?: 0.0).toString()) }
    var desc by remember { mutableStateOf(defaultDescription) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                DropdownPicker(
                    label = "Account",
                    items = accounts,
                    selectedId = accountId,
                    onSelect = { accountId = it },
                    enabled = true,
                )
                Spacer(Modifier.height(8.dp))
                DatePickerField(label = "Date", dateIso = dateIso, onChange = { dateIso = it })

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
                OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount (USD)") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = {
                val absCents = (((amount.toDoubleOrNull() ?: 0.0).let { kotlin.math.abs(it) }) * 100).toLong()
                val cents = if (isWithdrawal) -absCents else absCents
                onSave(accountId, dateIso.trim(), cents, desc.trim().takeIf { it.isNotBlank() })
            }) { Text(confirmText) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Delete") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun ImportCsvDialog(
    accounts: List<Pair<String, String>>,
    defaultAccountId: String,
    defaultDateIso: String,
    onDismiss: () -> Unit,
    onImport: (accountId: String, rows: List<ParsedCsvTransactionRow>) -> Unit,
) {
    var accountId by remember { mutableStateOf(defaultAccountId) }
    var csvText by remember {
        mutableStateOf(
            "date,amount,payee,notes\n$defaultDateIso,-12.34,Coffee,"
        )
    }

    fun parseCsv(text: String): List<List<String>> {
        val out = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false

        fun endCell() {
            row.add(cell.toString())
            cell.setLength(0)
        }

        fun endRow() {
            endCell()
            // Drop trailing empty rows
            if (row.any { it.isNotBlank() }) out.add(row.toList())
            row = mutableListOf()
        }

        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when (ch) {
                '"' -> {
                    if (inQuotes && i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }

                ',' -> if (inQuotes) cell.append(ch) else endCell()
                '\n' -> if (inQuotes) cell.append(ch) else endRow()
                '\r' -> {
                    // ignore
                }

                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            endRow()
        }
        return out
    }

    fun parseDateIso(raw: String): String? {
        val s = raw.trim()
        if (s.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) return s
        // MM/DD/YYYY
        val mdy = Regex("(\\d{1,2})/(\\d{1,2})/(\\d{4})").matchEntire(s)
        if (mdy != null) {
            val mm = mdy.groupValues[1].toIntOrNull() ?: return null
            val dd = mdy.groupValues[2].toIntOrNull() ?: return null
            val yyyy = mdy.groupValues[3]
            val mm2 = mm.toString().padStart(2, '0')
            val dd2 = dd.toString().padStart(2, '0')
            return "$yyyy-$mm2-$dd2"
        }
        return null
    }

    val table = remember(csvText) { parseCsv(csvText) }
    val header = table.firstOrNull().orEmpty()
    val rows = table.drop(1)

    fun guessCol(names: List<String>, options: List<String>): Int {
        val lower = names.map { it.trim().lowercase() }
        for (opt in options) {
            val idx = lower.indexOf(opt)
            if (idx >= 0) return idx
        }
        return 0
    }

    val colOptions = remember(header) {
        if (header.isNotEmpty()) header.mapIndexed { idx, h -> idx.toString() to (h.ifBlank { "Column ${idx + 1}" }) }
        else emptyList()
    }

    var dateCol by remember(header) { mutableStateOf(guessCol(header, listOf("date", "transaction date"))) }
    var amountCol by remember(header) { mutableStateOf(guessCol(header, listOf("amount", "amt", "value"))) }
    var payeeCol by remember(header) { mutableStateOf(guessCol(header, listOf("payee", "description", "name", "merchant"))) }
    var notesCol by remember(header) { mutableStateOf(header.indices.firstOrNull() ?: 0) }

    val parsed = remember(rows, dateCol, amountCol, payeeCol, notesCol) {
        val ok = mutableListOf<ParsedCsvTransactionRow>()
        for (r in rows) {
            if (r.isEmpty()) continue
            val dateIso = r.getOrNull(dateCol)?.let(::parseDateIso) ?: continue
            val amountRaw = r.getOrNull(amountCol)?.trim()?.replace("$", "") ?: continue
            val amt = amountRaw.toDoubleOrNull() ?: continue
            val cents = (amt * 100).toLong()
            val payee = r.getOrNull(payeeCol)?.trim()?.takeIf { it.isNotBlank() }
            val notes = r.getOrNull(notesCol)?.trim()?.takeIf { it.isNotBlank() }
            ok.add(ParsedCsvTransactionRow(dateIso = dateIso, amountCents = cents, payee = payee, notes = notes))
        }
        ok
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import CSV") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DropdownPicker(
                    label = "Account",
                    items = accounts,
                    selectedId = accountId,
                    onSelect = { accountId = it },
                    enabled = true,
                )

                Text("Paste CSV with a header row.", style = MaterialTheme.typography.caption)

                OutlinedTextField(
                    value = csvText,
                    onValueChange = { csvText = it },
                    modifier = Modifier.fillMaxWidth().height(160.dp),
                    label = { Text("CSV") },
                )

                if (colOptions.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DropdownPicker(label = "Date", items = colOptions, selectedId = dateCol.toString(), onSelect = { dateCol = it.toIntOrNull() ?: 0 }, enabled = true)
                        DropdownPicker(label = "Amount", items = colOptions, selectedId = amountCol.toString(), onSelect = { amountCol = it.toIntOrNull() ?: 0 }, enabled = true)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DropdownPicker(label = "Payee", items = colOptions, selectedId = payeeCol.toString(), onSelect = { payeeCol = it.toIntOrNull() ?: 0 }, enabled = true)
                        DropdownPicker(label = "Notes", items = colOptions, selectedId = notesCol.toString(), onSelect = { notesCol = it.toIntOrNull() ?: 0 }, enabled = true)
                    }
                }

                Text("Ready to import: ${parsed.size} rows", style = MaterialTheme.typography.caption)

                parsed.take(3).forEach {
                    Text("${DateFormat.displayIso(it.dateIso)} • ${centsToUsdString(it.amountCents)} • ${it.payee ?: ""}", style = MaterialTheme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onImport(accountId, parsed) },
                enabled = parsed.isNotEmpty(),
            ) { Text("Import") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AddExpenseDialog(
    accounts: List<Pair<String, String>>,
    defaultAccountId: String,
    defaultDateIso: String,
    defaultDescription: String = "",
    defaultAmountUsd: String = "0",
    defaultNotes: String = "",
    title: String = "New expense",
    confirmText: String = "Create",
    showDelete: Boolean = false,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onSave: (accountId: String, dateIso: String, description: String, amountCents: Long, notes: String?) -> Unit,
) {
    var accountId by remember { mutableStateOf(defaultAccountId) }
    var dateIso by remember { mutableStateOf(defaultDateIso) }
    var description by remember { mutableStateOf(defaultDescription) }
    var amount by remember { mutableStateOf(defaultAmountUsd) }
    var notes by remember { mutableStateOf(defaultNotes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                DropdownPicker(
                    label = "Account",
                    items = accounts,
                    selectedId = accountId,
                    onSelect = { accountId = it },
                    enabled = true,
                )
                Spacer(Modifier.height(8.dp))

                DatePickerField(
                    label = "Date",
                    dateIso = dateIso,
                    onChange = { dateIso = it },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Amount (USD)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val cents = ((amount.toDoubleOrNull() ?: 0.0) * 100).toLong().let { abs(it) }
                onSave(
                    accountId,
                    dateIso.trim(),
                    description.trim().ifBlank { "Expense" },
                    cents,
                    notes.trim().ifBlank { null },
                )
            }) { Text(confirmText) }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showDelete && onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = MaterialTheme.colors.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun AddPlannedIncomeDialog(
    accounts: List<Pair<String, String>>,
    defaultAccountId: String,
    defaultDateIso: String,
    defaultDescription: String = "",
    defaultAmountUsd: String = "0",
    defaultNotes: String = "",
    title: String = "New planned income",
    confirmText: String = "Create",
    showDelete: Boolean = false,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onSave: (accountId: String, dateIso: String, description: String, amountCents: Long, notes: String?) -> Unit,
) {
    var accountId by remember { mutableStateOf(defaultAccountId) }
    var dateIso by remember { mutableStateOf(defaultDateIso) }
    var description by remember { mutableStateOf(defaultDescription) }
    var amount by remember { mutableStateOf(defaultAmountUsd) }
    var notes by remember { mutableStateOf(defaultNotes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                DropdownPicker(
                    label = "Account",
                    items = accounts,
                    selectedId = accountId,
                    onSelect = { accountId = it },
                    enabled = true,
                )
                Spacer(Modifier.height(8.dp))

                DatePickerField(
                    label = "Date",
                    dateIso = dateIso,
                    onChange = { dateIso = it },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Amount (USD)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val cents = ((amount.toDoubleOrNull() ?: 0.0) * 100).toLong().let { kotlin.math.abs(it) }
                onSave(
                    accountId,
                    dateIso.trim(),
                    description.trim().ifBlank { "Income" },
                    cents,
                    notes.trim().ifBlank { null },
                )
            }) { Text(confirmText) }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showDelete && onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = MaterialTheme.colors.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun AccountFilterRow(
    accounts: List<Account>,
    selectedAccountId: String?,
    onSelect: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = when (selectedAccountId) {
        null -> "All"
        else -> accounts.firstOrNull { it.id == selectedAccountId }?.name ?: "Account"
    }

    Box {
        OutlinedButton(onClick = { expanded = true }) { Text("Account: $label", maxLines = 1, overflow = TextOverflow.Ellipsis) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(onClick = { expanded = false; onSelect(null) }) { Text("All Accounts") }
            accounts.forEach { a ->
                DropdownMenuItem(onClick = { expanded = false; onSelect(a.id) }) { Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

@Composable
private fun TransactionDetailScreen(
    transaction: Transaction,
    accounts: List<Account>,
    tagSuggestions: List<String>,
    link: com.rgunn.lunchcashflow.model.TransactionRecurringLink?,
    linkName: String?,
    linkSuggestions: List<com.rgunn.lunchcashflow.model.RecurringLinkSuggestion>,
    onLink: (com.rgunn.lunchcashflow.model.RecurringLinkKind, recurringId: String, occurrenceDateIso: String) -> Unit,
    onUnlink: () -> Unit,
    onBack: () -> Unit,
    onSave: (Transaction) -> Unit,
) {
    var accountId by remember { mutableStateOf(transaction.accountId) }
    var dateIso by remember { mutableStateOf(transaction.dateIso) }
    var payee by remember { mutableStateOf(transaction.payee.orEmpty()) }
    var notes by remember { mutableStateOf(transaction.notes.orEmpty()) }
    var tagsInput by remember { mutableStateOf(Tags.toDisplay(transaction.tags)) }

    val editable = transaction.source == "MANUAL"

    var isDeposit by remember { mutableStateOf(transaction.amountCents >= 0) }
    var amountUsd by remember {
        mutableStateOf(centsToUsdString(abs(transaction.amountCents)).removePrefix("$"))
    }

    fun amountCentsFromUi(): Long {
        val dollars = amountUsd.trim().toDoubleOrNull() ?: 0.0
        val centsAbs = (dollars * 100.0).toLong()
        return if (isDeposit) centsAbs else -centsAbs
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Transaction", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Text("←") } },
                actions = {
                    TextButton(enabled = editable, onClick = {
                        onSave(
                            transaction.copy(
                                accountId = accountId,
                                dateIso = dateIso.trim(),
                                amountCents = amountCentsFromUi(),
                                payee = payee.trim().ifBlank { null },
                                notes = notes.trim().ifBlank { null },
                                tags = Tags.parse(tagsInput),
                            )
                        )
                    }) { Text("Save", fontWeight = FontWeight.SemiBold) }
                }
            )
        },
        bottomBar = {
            if (editable) {
                BottomAppBar {
                    Button(
                        onClick = {
                            onSave(
                                transaction.copy(
                                    accountId = accountId,
                                    dateIso = dateIso.trim(),
                                    amountCents = amountCentsFromUi(),
                                    payee = payee.trim().ifBlank { null },
                                    notes = notes.trim().ifBlank { null },
                                    tags = Tags.parse(tagsInput),
                                )
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text("Save changes", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val transfer = parseTransferPayee(transaction.payee)
            if (transfer != null) {
                Card(Modifier.fillMaxWidth(), elevation = 1.dp) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Transfer", fontWeight = FontWeight.SemiBold)
                            TransferPill(label = transfer.pillLabel)
                        }
                        Text(
                            "Transfers are represented as two manual transactions (one outflow, one inflow).",
                            style = MaterialTheme.typography.caption,
                            color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                        )
                    }
                }
            }

            DropdownPicker(
                label = "Account",
                items = accounts.map { it.id to it.name },
                selectedId = accountId,
                onSelect = { accountId = it },
                enabled = editable
            )

            OutlinedTextField(
                value = dateIso,
                onValueChange = { dateIso = it },
                label = { Text("Date (YYYY-MM-DD)") },
                singleLine = true,
                enabled = editable,
            )

            // Deposit/Withdrawal toggle
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(if (isDeposit) "Deposit" else "Withdrawal", fontWeight = FontWeight.SemiBold)
                Switch(checked = isDeposit, onCheckedChange = { isDeposit = it }, enabled = editable)
            }

            OutlinedTextField(
                value = amountUsd,
                onValueChange = { amountUsd = it },
                label = { Text("Amount (USD)") },
                singleLine = true,
                enabled = editable,
            )

            OutlinedTextField(
                value = payee,
                onValueChange = { payee = it },
                label = { Text("Payee") },
                singleLine = true,
                enabled = editable,
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes") },
                maxLines = 3,
                enabled = editable,
            )

            OutlinedTextField(
                value = tagsInput,
                onValueChange = { tagsInput = it },
                label = { Text("Tags (e.g. #rent, #utilities)") },
                singleLine = true,
                enabled = true,
            )

            if (tagSuggestions.isNotEmpty()) {
                val suggested = remember(tagsInput, tagSuggestions) {
                    val existing = Tags.parse(tagsInput).toSet()
                    tagSuggestions.filterNot { it in existing }.take(12)
                }

                if (suggested.isNotEmpty()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        suggested.forEach { tag ->
                            OutlinedButton(
                                onClick = {
                                    val cur = Tags.parse(tagsInput)
                                    tagsInput = Tags.toDisplay((cur + tag).distinct())
                                },
                            ) { Text("#$tag", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            }

            Text(
                "Preview: ${centsToUsdString(amountCentsFromUi())}",
                style = MaterialTheme.typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (!editable) {
                Text(
                    "Synced from ${transaction.source} (read-only)",
                    style = MaterialTheme.typography.caption,
                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = { onSave(transaction.copy(tags = Tags.parse(tagsInput))) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Save tags")
                }
            }

            Spacer(Modifier.height(8.dp))

            // Manual recurring link (to avoid double-counting in forecasts)
            Card(Modifier.fillMaxWidth(), elevation = 1.dp) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Recurring link", style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.SemiBold)

                    val linkLabel = if (link == null) {
                        "Not linked"
                    } else {
                        val name = linkName ?: link.recurringId
                        "${link.kind} • $name • ${DateFormat.displayIso(link.occurrenceDateIso)}"
                    }

                    Text(linkLabel, style = MaterialTheme.typography.body2, maxLines = 2, overflow = TextOverflow.Ellipsis)

                    var showLinkDialog by remember { mutableStateOf(false) }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showLinkDialog = true },
                        ) { Text("Link…") }

                        OutlinedButton(
                            onClick = onUnlink,
                            enabled = link != null,
                        ) { Text("Unlink") }
                    }

                    if (linkSuggestions.isEmpty()) {
                        Text(
                            "No suggested matches. Try adding keywords/tolerances in match rules or link from the Calendar day detail.",
                            style = MaterialTheme.typography.caption,
                            color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            "Suggestions are based on amount, date window, and match rule keywords.",
                            style = MaterialTheme.typography.caption,
                            color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (showLinkDialog) {
                        var selectedIdx by remember { mutableStateOf(0) }

                        AlertDialog(
                            onDismissRequest = { showLinkDialog = false },
                            title = { Text("Link transaction") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (linkSuggestions.isEmpty()) {
                                        Text(
                                            "No suggestions available for this transaction.",
                                            style = MaterialTheme.typography.body2,
                                        )
                                    } else {
                                        linkSuggestions.take(12).forEachIndexed { idx, s ->
                                            Row(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .clickable { selectedIdx = idx },
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                RadioButton(selected = selectedIdx == idx, onClick = { selectedIdx = idx })
                                                Spacer(Modifier.width(8.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        "${s.kind} • ${s.recurringName}",
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        "${DateFormat.displayIso(s.occurrenceDateIso)} • Δ${s.dayDiff}d • expected ${centsToUsdString(s.expectedAmountCentsAbs)}",
                                                        style = MaterialTheme.typography.caption,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        val s = linkSuggestions.getOrNull(selectedIdx)
                                        if (s != null) {
                                            onLink(s.kind, s.recurringId, s.occurrenceDateIso)
                                        }
                                        showLinkDialog = false
                                    },
                                    enabled = linkSuggestions.isNotEmpty(),
                                ) { Text("Link") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showLinkDialog = false }) { Text("Cancel") }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddTransactionDialog(
    accounts: List<Account>,
    defaultAccountId: String,
    defaultDateIso: String,
    onDismiss: () -> Unit,
    onAdd: (accountId: String, dateIso: String, amountCents: Long, payee: String?, notes: String?) -> Unit,
) {
    var accountId by remember { mutableStateOf(defaultAccountId) }
    var date by remember { mutableStateOf(defaultDateIso) }
    var amountUsd by remember { mutableStateOf("0") }
    var isDeposit by remember { mutableStateOf(false) }
    var payee by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    fun calcCents(): Long {
        val dollars = amountUsd.trim().toDoubleOrNull() ?: 0.0
        val centsAbs = (abs(dollars) * 100.0).toLong()
        return if (isDeposit) centsAbs else -centsAbs
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New transaction") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DropdownPicker(
                    label = "Account",
                    items = accounts.map { it.id to it.name },
                    selectedId = accountId,
                    onSelect = { accountId = it }
                )

                OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Date (YYYY-MM-DD)") }, singleLine = true)

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(if (isDeposit) "Deposit" else "Withdrawal", fontWeight = FontWeight.SemiBold)
                    Switch(checked = isDeposit, onCheckedChange = { isDeposit = it })
                }

                OutlinedTextField(value = amountUsd, onValueChange = { amountUsd = it }, label = { Text("Amount (USD)") }, singleLine = true)

                OutlinedTextField(value = payee, onValueChange = { payee = it }, label = { Text("Payee") }, singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") })

                Text(
                    "Preview: ${centsToUsdString(calcCents())}",
                    style = MaterialTheme.typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                onAdd(
                    accountId,
                    date.trim(),
                    calcCents(),
                    payee.trim().ifBlank { null },
                    notes.trim().ifBlank { null },
                )
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}



@Composable
private fun TransferDialog(
    accounts: List<Pair<String, String>>,
    defaultFromAccountId: String,
    defaultToAccountId: String,
    defaultDateIso: String,
    onDismiss: () -> Unit,
    onSave: (fromAccountId: String, toAccountId: String, dateIso: String, amountCentsAbs: Long, notes: String?) -> Unit,
) {
    var fromId by remember { mutableStateOf(defaultFromAccountId) }
    var toId by remember { mutableStateOf(defaultToAccountId) }
    var dateIso by remember { mutableStateOf(defaultDateIso) }
    var amountUsd by remember { mutableStateOf("0") }
    var notes by remember { mutableStateOf("") }

    // prevent selecting the same account
    LaunchedEffect(fromId) {
        if (toId == fromId) {
            toId = accounts.firstOrNull { it.first != fromId }?.first ?: toId
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Transfer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DropdownPicker(label = "From", items = accounts, selectedId = fromId, onSelect = { fromId = it }, enabled = true)
                DropdownPicker(
                    label = "To",
                    items = accounts.filter { it.first != fromId },
                    selectedId = toId,
                    onSelect = { toId = it },
                    enabled = true,
                )

                DatePickerField(
                    label = "Date",
                    dateIso = dateIso,
                    onChange = { dateIso = it },
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = amountUsd,
                    onValueChange = { amountUsd = it },
                    label = { Text("Amount (USD)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val absCents = (((amountUsd.toDoubleOrNull() ?: 0.0).let { kotlin.math.abs(it) }) * 100).toLong()
                    onSave(fromId, toId, dateIso.trim(), absCents, notes.trim().ifBlank { null })
                },
                enabled = fromId != toId,
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
@Composable
private fun DropdownPicker(
    label: String,
    items: List<Pair<String, String>>,
    selectedId: String,
    onSelect: (String) -> Unit,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    val text = items.firstOrNull { it.first == selectedId }?.second ?: label

    Box {
        OutlinedButton(enabled = enabled, onClick = { if (enabled) expanded = true }) {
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

private enum class TransferDirection {
    To,
    From,
}

private data class TransferInfo(
    val direction: TransferDirection,
    val otherAccountName: String,
) {
    val pillLabel: String
        get() = when (direction) {
            TransferDirection.To -> "→ $otherAccountName"
            TransferDirection.From -> "← $otherAccountName"
        }
}

private fun parseTransferPayee(payee: String?): TransferInfo? {
    val p = payee?.trim().orEmpty()
    if (p.isBlank()) return null

    val toPrefix = "Transfer to "
    val fromPrefix = "Transfer from "

    return when {
        p.startsWith(toPrefix) -> {
            val other = p.removePrefix(toPrefix).trim()
            if (other.isBlank()) null else TransferInfo(TransferDirection.To, other)
        }

        p.startsWith(fromPrefix) -> {
            val other = p.removePrefix(fromPrefix).trim()
            if (other.isBlank()) null else TransferInfo(TransferDirection.From, other)
        }

        else -> null
    }
}

@Composable
private fun TransferPill(
    label: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colors.primary,
) {
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.12f),
        contentColor = color,
        shape = RoundedCornerShape(999.dp),
        elevation = 0.dp,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.caption,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
