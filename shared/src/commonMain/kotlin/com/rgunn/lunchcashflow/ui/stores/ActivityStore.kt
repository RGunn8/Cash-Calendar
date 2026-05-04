package com.rgunn.lunchcashflow.ui.stores

import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.model.Account
import com.rgunn.lunchcashflow.model.AutoLinkReviewItem
import com.rgunn.lunchcashflow.model.PlannedExpense
import com.rgunn.lunchcashflow.model.PlannedIncome
import com.rgunn.lunchcashflow.model.RecurringLinkKind
import com.rgunn.lunchcashflow.model.RecurringLinkSuggestion
import com.rgunn.lunchcashflow.model.ScenarioAdjustment
import com.rgunn.lunchcashflow.model.Transaction
import com.rgunn.lunchcashflow.model.TransactionRecurringLink
import com.rgunn.lunchcashflow.mvi.BaseStore
import com.rgunn.lunchcashflow.sync.LunchMoneySync
import com.rgunn.lunchcashflow.sync.SyncResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

class ActivityStore(
    private val repo: LocalRepository,
) : BaseStore<ActivityState, ActivityIntent, ActivityEffect>(ActivityState()) {

    private val lunchMoneySync = LunchMoneySync(repo)

    private var txnsJob: Job? = null
    private var inboxJob: Job? = null
    private var adjustmentsJob: Job? = null

    init {
        scope.launch {
            repo.ensureDefaultScenario()
        }

        scope.launch {
            repo.observeAccounts().collectLatest { accounts ->
                reduce { it.copy(accounts = accounts) }
                ensureDefaultPlanningAccount(accounts)

                // Keep selection valid
                val sel = state.value.selectedAccountId
                if (sel != null && accounts.none { it.id == sel }) {
                    reduce { it.copy(selectedAccountId = null) }
                    restartAccountDependentCollectors()
                }
            }
        }

        scope.launch {
            repo.observeScenarioEnabled().collectLatest { enabled ->
                reduce { it.copy(scenarioEnabled = enabled) }
            }
        }

        scope.launch {
            repo.observePlannedExpensesFrom(todayIso()).collectLatest { expenses ->
                reduce { it.copy(plannedExpensesAll = expenses) }
            }
        }

        scope.launch {
            repo.observePlannedIncomeFrom(todayIso()).collectLatest { inc ->
                reduce { it.copy(plannedIncomeAll = inc) }
            }
        }

        scope.launch {
            val last = lunchMoneySync.getLastSyncIso()
            val start = lunchMoneySync.getSyncStartDateIso()
            reduce { it.copy(lunchMoneyLastSyncIso = last, lunchMoneyStartDateIso = start) }
        }

        // Start initial collectors
        restartAccountDependentCollectors()
    }

    override suspend fun handleIntent(intent: ActivityIntent) {
        when (intent) {
            is ActivityIntent.SelectAccount -> {
                reduce { it.copy(selectedAccountId = intent.accountId) }
                restartAccountDependentCollectors()
            }

            is ActivityIntent.OpenTransaction -> {
                reduce { it.copy(selectedTransaction = intent.transaction) }
                loadSelectedTransactionLinkData(intent.transaction.id)
            }
            ActivityIntent.CloseTransaction -> reduce { it.copy(selectedTransaction = null, selectedTransactionLink = null, selectedTransactionLinkName = null, selectedTransactionLinkSuggestions = emptyList()) }

            is ActivityIntent.OpenTransactionById -> {
                val txn = repo.getTransactionById(intent.transactionId)
                reduce { it.copy(selectedTransaction = txn) }
                if (txn != null) loadSelectedTransactionLinkData(txn.id)
            }

            is ActivityIntent.SaveTransaction -> {
                repo.updateTransaction(intent.transaction)
                reduce { it.copy(selectedTransaction = null, selectedTransactionLink = null, selectedTransactionLinkName = null, selectedTransactionLinkSuggestions = emptyList()) }
            }

            is ActivityIntent.MarkInboxReviewed -> repo.markTransactionRecurringLinkReviewed(intent.transactionId)
            is ActivityIntent.UnlinkInboxItem -> repo.deleteTransactionRecurringLinkByTransactionId(intent.transactionId)

            is ActivityIntent.LinkTransactionToOccurrence -> {
                repo.linkTransactionToRecurringOccurrence(
                    transactionId = intent.transactionId,
                    kind = intent.kind,
                    recurringId = intent.recurringId,
                    occurrenceDateIso = intent.occurrenceDateIso,
                    createdBy = "MANUAL",
                    reviewed = true,
                )
                loadSelectedTransactionLinkData(intent.transactionId)
                emitEffect(ActivityEffect.Snackbar("Linked"))
            }

            is ActivityIntent.UnlinkTransaction -> {
                repo.deleteTransactionRecurringLinkByTransactionId(intent.transactionId)
                loadSelectedTransactionLinkData(intent.transactionId)
                emitEffect(ActivityEffect.Snackbar("Unlinked"))
            }

            is ActivityIntent.SetScenarioEnabled -> repo.setScenarioEnabled(intent.enabled)

            is ActivityIntent.AddManualTransaction -> {
                repo.addManualTransaction(
                    accountId = intent.accountId,
                    dateIso = intent.dateIso,
                    amountCents = intent.amountCents,
                    payee = intent.payee,
                    notes = intent.notes,
                )
                emitEffect(ActivityEffect.Snackbar("Added transaction"))
            }

            is ActivityIntent.AddManualTransactionsBulk -> {
                val inserted = repo.addManualTransactionsBulk(
                    accountId = intent.accountId,
                    rows = intent.rows,
                    skipDuplicates = intent.skipDuplicates,
                )
                emitEffect(ActivityEffect.Snackbar("Imported $inserted transactions"))
            }

            is ActivityIntent.AddTransfer -> {
                repo.addTransfer(
                    fromAccountId = intent.fromAccountId,
                    fromAccountName = intent.fromAccountName,
                    toAccountId = intent.toAccountId,
                    toAccountName = intent.toAccountName,
                    dateIso = intent.dateIso,
                    amountCentsAbs = intent.amountCentsAbs,
                    notes = intent.notes,
                )
                emitEffect(ActivityEffect.Snackbar("Transfer added"))
            }

            is ActivityIntent.AddPlannedExpense -> {
                repo.addPlannedExpense(
                    accountId = intent.accountId,
                    dateIso = intent.dateIso,
                    description = intent.description,
                    amountCents = intent.amountCents,
                    notes = intent.notes,
                    active = true,
                )
                emitEffect(ActivityEffect.Snackbar("Saved expense"))
            }

            is ActivityIntent.UpdatePlannedExpense -> {
                repo.updatePlannedExpense(intent.expense)
                emitEffect(ActivityEffect.Snackbar("Saved expense"))
            }

            is ActivityIntent.DeletePlannedExpense -> {
                repo.deletePlannedExpense(intent.id)
                emitEffect(ActivityEffect.Snackbar("Deleted expense"))
            }

            is ActivityIntent.AddPlannedIncome -> {
                repo.addPlannedIncome(
                    accountId = intent.accountId,
                    dateIso = intent.dateIso,
                    description = intent.description,
                    amountCents = intent.amountCents,
                    notes = intent.notes,
                    active = true,
                )
                emitEffect(ActivityEffect.Snackbar("Saved income"))
            }

            is ActivityIntent.UpdatePlannedIncome -> {
                repo.updatePlannedIncome(intent.income)
                emitEffect(ActivityEffect.Snackbar("Saved income"))
            }

            is ActivityIntent.DeletePlannedIncome -> {
                repo.deletePlannedIncome(intent.id)
                emitEffect(ActivityEffect.Snackbar("Deleted income"))
            }

            is ActivityIntent.AddScenarioAdjustment -> {
                repo.addScenarioAdjustment(
                    accountId = intent.accountId,
                    dateIso = intent.dateIso,
                    amountCents = intent.amountCents,
                    description = intent.description,
                )
                emitEffect(ActivityEffect.Snackbar("Saved adjustment"))
            }

            is ActivityIntent.UpdateScenarioAdjustment -> {
                repo.updateScenarioAdjustment(
                    id = intent.adjustment.id,
                    accountId = intent.adjustment.accountId,
                    dateIso = intent.adjustment.dateIso,
                    amountCents = intent.adjustment.amountCents,
                    description = intent.adjustment.description,
                )
                emitEffect(ActivityEffect.Snackbar("Saved adjustment"))
            }

            is ActivityIntent.DeleteScenarioAdjustment -> {
                repo.deleteScenarioAdjustment(intent.id)
                emitEffect(ActivityEffect.Snackbar("Deleted adjustment"))
            }

            ActivityIntent.LunchMoneySyncNow -> lunchMoneySyncNow()
            ActivityIntent.LunchMoneyRefreshStatus -> refreshLunchMoneyStatus()

            is ActivityIntent.ShowSnackbar -> emitEffect(ActivityEffect.Snackbar(intent.message))
        }
    }

    private suspend fun ensureDefaultPlanningAccount(accounts: List<Account>) {
        if (accounts.isEmpty()) return
        val saved = repo.getSyncState("default_planning_account_id")
        val effective = saved?.takeIf { id -> accounts.any { it.id == id } } ?: accounts.first().id
        if (effective != saved) repo.setSyncState("default_planning_account_id", effective)
        reduce { it.copy(defaultPlanningAccountId = effective) }
    }

    private fun restartAccountDependentCollectors() {
        txnsJob?.cancel()
        inboxJob?.cancel()
        adjustmentsJob?.cancel()

        val accountId = state.value.selectedAccountId

        txnsJob = scope.launch {
            repo.observeRecentTransactions(accountId = accountId, limit = 10)
                .collectLatest { txns ->
                    reduce { it.copy(recentTransactions = txns) }
                }
        }

        inboxJob = scope.launch {
            repo.observeAutoLinkReviewInbox(accountId = accountId, limit = 50L)
                .collectLatest { items ->
                    reduce { it.copy(inboxItems = items) }
                }
        }

        adjustmentsJob = scope.launch {
            val today = todayLocalDate()
            val end = plusDays(today, 90)
            repo.observeScenarioAdjustmentsInRange(
                startDateIso = today.toString(),
                endDateIso = end.toString(),
                accountId = accountId,
            ).collectLatest { adj ->
                reduce { it.copy(adjustments = adj) }
            }
        }
    }

    private suspend fun lunchMoneySyncNow() {
        reduce { it.copy(lunchMoneyStatus = "Syncing...") }
        try {
            when (val r = lunchMoneySync.syncSelectedFromStartDate()) {
                is SyncResult.MissingToken -> reduce { it.copy(lunchMoneyStatus = "Missing token (set it in Settings)") }
                is SyncResult.Success -> reduce {
                    it.copy(
                        lunchMoneyLastSyncIso = r.lastSyncIso,
                        lunchMoneyStatus = "Synced ${r.accountsUpserted} accounts, ${r.transactionsUpserted} txns",
                    )
                }
                is SyncResult.Error -> reduce { it.copy(lunchMoneyStatus = r.message) }
            }
        } catch (t: Throwable) {
            reduce { it.copy(lunchMoneyStatus = t.message ?: t.toString()) }
        }
    }

    private suspend fun refreshLunchMoneyStatus() {
        val last = lunchMoneySync.getLastSyncIso()
        val start = lunchMoneySync.getSyncStartDateIso()
        reduce {
            it.copy(
                lunchMoneyLastSyncIso = last,
                lunchMoneyStartDateIso = start,
                lunchMoneyStatus = null,
            )
        }
    }

    private suspend fun loadSelectedTransactionLinkData(transactionId: String) {
        val link = repo.getTransactionRecurringLinkByTransactionId(transactionId)
        val linkName = when (link?.kind) {
            RecurringLinkKind.BILL -> repo.getBillNameById(link.recurringId)
            RecurringLinkKind.INCOME -> repo.getIncomeNameById(link.recurringId)
            null -> null
        }
        val suggestions = repo.suggestRecurringLinksForTransaction(transactionId)

        reduce {
            it.copy(
                selectedTransactionLink = link,
                selectedTransactionLinkName = linkName,
                selectedTransactionLinkSuggestions = suggestions,
            )
        }
    }

    private fun todayLocalDate(): LocalDate {
        return Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    }

    private fun todayIso(): String = todayLocalDate().toString()

    private fun plusDays(date: LocalDate, days: Int): LocalDate {
        return LocalDate.fromEpochDays(date.toEpochDays() + days)
    }
}

data class ActivityState(
    val accounts: List<Account> = emptyList(),
    val selectedAccountId: String? = null,
    val defaultPlanningAccountId: String? = null,

    val lunchMoneyStatus: String? = null,
    val lunchMoneyLastSyncIso: String? = null,
    val lunchMoneyStartDateIso: String? = null,

    val recentTransactions: List<Transaction> = emptyList(),
    val inboxItems: List<AutoLinkReviewItem> = emptyList(),

    val scenarioEnabled: Boolean = true,
    val adjustments: List<ScenarioAdjustment> = emptyList(),

    val plannedExpensesAll: List<PlannedExpense> = emptyList(),
    val plannedIncomeAll: List<PlannedIncome> = emptyList(),

    val selectedTransaction: Transaction? = null,

    val selectedTransactionLink: TransactionRecurringLink? = null,
    val selectedTransactionLinkName: String? = null,
    val selectedTransactionLinkSuggestions: List<RecurringLinkSuggestion> = emptyList(),
)

sealed interface ActivityIntent {
    data class SelectAccount(val accountId: String?) : ActivityIntent

    data class OpenTransaction(val transaction: Transaction) : ActivityIntent
    data class OpenTransactionById(val transactionId: String) : ActivityIntent
    data object CloseTransaction : ActivityIntent

    data class SaveTransaction(val transaction: Transaction) : ActivityIntent

    data class MarkInboxReviewed(val transactionId: String) : ActivityIntent
    data class UnlinkInboxItem(val transactionId: String) : ActivityIntent

    data class LinkTransactionToOccurrence(
        val transactionId: String,
        val kind: RecurringLinkKind,
        val recurringId: String,
        val occurrenceDateIso: String,
    ) : ActivityIntent

    data class UnlinkTransaction(val transactionId: String) : ActivityIntent

    data class SetScenarioEnabled(val enabled: Boolean) : ActivityIntent

    data class AddManualTransaction(
        val accountId: String,
        val dateIso: String,
        val amountCents: Long,
        val payee: String?,
        val notes: String?,
    ) : ActivityIntent

    data class AddTransfer(
        val fromAccountId: String,
        val fromAccountName: String,
        val toAccountId: String,
        val toAccountName: String,
        val dateIso: String,
        val amountCentsAbs: Long,
        val notes: String?,
    ) : ActivityIntent

    data class AddManualTransactionsBulk(
        val accountId: String,
        val rows: List<com.rgunn.lunchcashflow.data.BulkManualTransactionRow>,
        val skipDuplicates: Boolean,
    ) : ActivityIntent

    data class AddPlannedExpense(
        val accountId: String,
        val dateIso: String,
        val description: String,
        val amountCents: Long,
        val notes: String?,
    ) : ActivityIntent

    data class UpdatePlannedExpense(val expense: PlannedExpense) : ActivityIntent
    data class DeletePlannedExpense(val id: String) : ActivityIntent

    data class AddPlannedIncome(
        val accountId: String,
        val dateIso: String,
        val description: String,
        val amountCents: Long,
        val notes: String?,
    ) : ActivityIntent

    data class UpdatePlannedIncome(val income: PlannedIncome) : ActivityIntent
    data class DeletePlannedIncome(val id: String) : ActivityIntent

    data class AddScenarioAdjustment(
        val accountId: String,
        val dateIso: String,
        val amountCents: Long,
        val description: String?,
    ) : ActivityIntent

    data class UpdateScenarioAdjustment(val adjustment: ScenarioAdjustment) : ActivityIntent
    data class DeleteScenarioAdjustment(val id: String) : ActivityIntent

    data object LunchMoneySyncNow : ActivityIntent
    data object LunchMoneyRefreshStatus : ActivityIntent

    data class ShowSnackbar(val message: String) : ActivityIntent
}

sealed interface ActivityEffect {
    data class Snackbar(val message: String) : ActivityEffect
}
