package com.rgunn.lunchcashflow.data

import com.rgunn.lunchcashflow.db.LunchCashFlowDatabase
import com.rgunn.lunchcashflow.model.Account
import com.rgunn.lunchcashflow.model.AmountType
import com.rgunn.lunchcashflow.model.AutoLinkReviewItem
import com.rgunn.lunchcashflow.model.Bill
import com.rgunn.lunchcashflow.model.BillOverride
import com.rgunn.lunchcashflow.model.Goal
import com.rgunn.lunchcashflow.model.GoalPaymentOverride
import com.rgunn.lunchcashflow.model.IncomeEvent
import com.rgunn.lunchcashflow.model.IncomeOverride
import com.rgunn.lunchcashflow.model.PlannedExpense
import com.rgunn.lunchcashflow.model.PlannedIncome
import com.rgunn.lunchcashflow.model.RecurringLinkKind
import com.rgunn.lunchcashflow.model.RecurringLinkSuggestion
import com.rgunn.lunchcashflow.model.RecurringMatchRule
import com.rgunn.lunchcashflow.model.ScenarioAdjustment
import com.rgunn.lunchcashflow.model.ScheduleType
import com.rgunn.lunchcashflow.model.Transaction
import com.rgunn.lunchcashflow.model.TransactionRecurringLink
import kotlinx.coroutines.flow.Flow

/**
 * LocalRepository facade.
 *
 * This file intentionally contains minimal logic; implementation is split into domain files:
 * - LocalRepositoryAccounts/Bills/Income/Transactions/Goals/Scenarios/Planned/Sync/Cloud
 */
class LocalRepository(
    private val db: LunchCashFlowDatabase
) {
    private val accountsRepo = LocalRepositoryAccounts(db)
    private val billsRepo = LocalRepositoryBills(db)
    private val incomeRepo = LocalRepositoryIncome(db)
    private val txnsRepo = LocalRepositoryTransactions(db)
    private val goalsRepo = LocalRepositoryGoals(db)
    private val scenariosRepo = LocalRepositoryScenarios(db)
    private val plannedRepo = LocalRepositoryPlanned(db)
    private val syncRepo = LocalRepositorySync(db)
    private val cloudRepo = LocalRepositoryCloud(db)

    // region Accounts
    fun observeAccounts(): Flow<List<Account>>
        = accountsRepo.observeAccounts()

    suspend fun addAccount(name: String, openingBalanceCents: Long)
        = accountsRepo.addAccount(name = name, openingBalanceCents = openingBalanceCents)

    suspend fun createAccount(
        name: String,
        openingBalanceCents: Long,
        includeInProjection: Boolean,
        lunchMoneyId: String?,
        idPrefix: String = "acct",
    ): String
        = accountsRepo.createAccount(name = name, openingBalanceCents = openingBalanceCents, includeInProjection = includeInProjection, lunchMoneyId = lunchMoneyId, idPrefix = idPrefix)

    suspend fun updateAccount(account: Account)
        = accountsRepo.updateAccount(account = account)

    suspend fun deleteAccount(accountId: String) {
        accountsRepo.deleteAccount(accountId = accountId)

        // Cleanup preferences that reference deleted account.
        val defaultPlanning = getSyncState("default_planning_account_id")
        if (defaultPlanning == accountId) {
            setSyncState("default_planning_account_id", "")
        }

        val csv = getSyncState("calendar_selected_account_ids").orEmpty()
        if (csv.isNotBlank()) {
            val kept = csv.split(',').map { it.trim() }.filter { it.isNotBlank() && it != accountId }
            setSyncState("calendar_selected_account_ids", kept.joinToString(","))
        }
    }

    suspend fun upsertLunchMoneyAccount(
        lunchMoneyAssetId: String,
        name: String,
        openingBalanceCents: Long,
    )
        = accountsRepo.upsertLunchMoneyAccount(lunchMoneyAssetId = lunchMoneyAssetId, name = name, openingBalanceCents = openingBalanceCents)

    suspend fun upsertLunchMoneyPlaidAccount(
        plaidAccountId: String,
        name: String,
        openingBalanceCents: Long,
    )
        = accountsRepo.upsertLunchMoneyPlaidAccount(plaidAccountId = plaidAccountId, name = name, openingBalanceCents = openingBalanceCents)

    suspend fun findAccountIdByLunchMoneyId(lunchMoneyAssetId: String): String?
        = accountsRepo.findAccountIdByLunchMoneyId(lunchMoneyAssetId = lunchMoneyAssetId)

    // endregion

    // region Bills
    fun observeBills(accountId: String?): Flow<List<Bill>>
        = billsRepo.observeBills(accountId = accountId)

    suspend fun addBill(
        accountId: String,
        name: String,
        amountType: AmountType,
        defaultAmountCents: Long,
        dueDayOfMonth: Int,
        active: Boolean,
    )
        = billsRepo.addBill(accountId = accountId, name = name, amountType = amountType, defaultAmountCents = defaultAmountCents, dueDayOfMonth = dueDayOfMonth, active = active)

    suspend fun addBillWithSchedule(
        accountId: String,
        name: String,
        amountType: AmountType,
        defaultAmountCents: Long,
        scheduleType: ScheduleType,
        scheduleStartDateIso: String?,
        dueDayOfWeek: Int?,
        dueDayOfMonth: Int,
        active: Boolean,
    )
        = billsRepo.addBillWithSchedule(accountId = accountId, name = name, amountType = amountType, defaultAmountCents = defaultAmountCents, scheduleType = scheduleType, scheduleStartDateIso = scheduleStartDateIso, dueDayOfWeek = dueDayOfWeek, dueDayOfMonth = dueDayOfMonth, active = active)

    suspend fun updateBill(bill: Bill)
        = billsRepo.updateBill(bill = bill)

    suspend fun deleteBill(id: String)
        = billsRepo.deleteBill(id = id)

    fun observeBillOverridesInRange(startDateIso: String, endDateIso: String): Flow<List<BillOverride>>
        = billsRepo.observeBillOverridesInRange(startDateIso = startDateIso, endDateIso = endDateIso)

    suspend fun setBillOverride(billId: String, dateIso: String, amountCents: Long)
        = billsRepo.setBillOverride(billId = billId, dateIso = dateIso, amountCents = amountCents)

    // endregion

    // region Income
    fun observeIncome(accountId: String?): Flow<List<IncomeEvent>>
        = incomeRepo.observeIncome(accountId = accountId)

    suspend fun addIncome(
        accountId: String,
        name: String,
        amountType: AmountType,
        defaultAmountCents: Long,
        dueDayOfMonth: Int,
        active: Boolean,
    )
        = incomeRepo.addIncome(accountId = accountId, name = name, amountType = amountType, defaultAmountCents = defaultAmountCents, dueDayOfMonth = dueDayOfMonth, active = active)

    suspend fun addIncomeWithSchedule(
        accountId: String,
        name: String,
        amountType: AmountType,
        defaultAmountCents: Long,
        scheduleType: ScheduleType,
        scheduleStartDateIso: String?,
        dueDayOfWeek: Int?,
        dueDayOfMonth: Int,
        active: Boolean,
    )
        = incomeRepo.addIncomeWithSchedule(accountId = accountId, name = name, amountType = amountType, defaultAmountCents = defaultAmountCents, scheduleType = scheduleType, scheduleStartDateIso = scheduleStartDateIso, dueDayOfWeek = dueDayOfWeek, dueDayOfMonth = dueDayOfMonth, active = active)

    suspend fun updateIncome(income: IncomeEvent)
        = incomeRepo.updateIncome(income = income)

    suspend fun deleteIncome(id: String)
        = incomeRepo.deleteIncome(id = id)

    fun observeIncomeOverridesInRange(startDateIso: String, endDateIso: String): Flow<List<IncomeOverride>>
        = incomeRepo.observeIncomeOverridesInRange(startDateIso = startDateIso, endDateIso = endDateIso)

    suspend fun setIncomeOverride(incomeId: String, dateIso: String, amountCents: Long)
        = incomeRepo.setIncomeOverride(incomeId = incomeId, dateIso = dateIso, amountCents = amountCents)

    // endregion

    // region Transactions
    fun observeTransactionsInRange(
        startDateIso: String,
        endDateIso: String,
        accountId: String?,
    ): Flow<List<Transaction>>
        = txnsRepo.observeTransactionsInRange(startDateIso = startDateIso, endDateIso = endDateIso, accountId = accountId)

    fun observeRecentTransactions(accountId: String?, limit: Long): Flow<List<Transaction>>
        = txnsRepo.observeRecentTransactions(accountId = accountId, limit = limit)

    suspend fun addManualTransaction(
        accountId: String,
        dateIso: String,
        amountCents: Long,
        payee: String?,
        notes: String?,
    )
        = txnsRepo.addManualTransaction(accountId = accountId, dateIso = dateIso, amountCents = amountCents, payee = payee, notes = notes)

    suspend fun addTransfer(
        fromAccountId: String,
        fromAccountName: String,
        toAccountId: String,
        toAccountName: String,
        dateIso: String,
        amountCentsAbs: Long,
        notes: String?,
    )
        = txnsRepo.addTransfer(
            fromAccountId = fromAccountId,
            fromAccountName = fromAccountName,
            toAccountId = toAccountId,
            toAccountName = toAccountName,
            dateIso = dateIso,
            amountCentsAbs = amountCentsAbs,
            notes = notes,
        )

    suspend fun addManualTransactionsBulk(
        accountId: String,
        rows: List<BulkManualTransactionRow>,
        skipDuplicates: Boolean,
    ): Int
        = txnsRepo.addManualTransactionsBulk(accountId = accountId, rows = rows, skipDuplicates = skipDuplicates)

    suspend fun updateTransaction(transaction: Transaction)
        = txnsRepo.updateTransaction(transaction = transaction)

    suspend fun getTransactionById(id: String): Transaction?
        = txnsRepo.getTransactionById(id = id)

    suspend fun upsertLunchMoneyTransaction(
        lunchMoneyTransactionId: String,
        accountId: String,
        dateIso: String,
        amountCents: Long,
        payee: String?,
        notes: String?,
    )
        = txnsRepo.upsertLunchMoneyTransaction(lunchMoneyTransactionId = lunchMoneyTransactionId, accountId = accountId, dateIso = dateIso, amountCents = amountCents, payee = payee, notes = notes)

    // endregion

    // region Transaction ↔ Schedule links
    fun observeTransactionRecurringLinksInRange(startDateIso: String, endDateIso: String): Flow<List<TransactionRecurringLink>>
        = txnsRepo.observeTransactionRecurringLinksInRange(startDateIso = startDateIso, endDateIso = endDateIso)

    fun observeRecurringMatchRules(): Flow<List<RecurringMatchRule>>
        = txnsRepo.observeRecurringMatchRules()

    suspend fun upsertRecurringMatchRule(
        kind: RecurringLinkKind,
        recurringId: String,
        keywordsCsv: String?,
        windowDays: Int,
        amountToleranceCents: Long,
        amountToleranceBps: Int,
        enabled: Boolean,
    )
        = txnsRepo.upsertRecurringMatchRule(kind = kind, recurringId = recurringId, keywordsCsv = keywordsCsv, windowDays = windowDays, amountToleranceCents = amountToleranceCents, amountToleranceBps = amountToleranceBps, enabled = enabled)

    suspend fun deleteRecurringMatchRule(kind: RecurringLinkKind, recurringId: String)
        = txnsRepo.deleteRecurringMatchRule(kind = kind, recurringId = recurringId)

    suspend fun deleteTransactionRecurringLinkByTransactionId(transactionId: String)
        = txnsRepo.deleteTransactionRecurringLinkByTransactionId(transactionId = transactionId)

    suspend fun getTransactionRecurringLinkByTransactionId(transactionId: String): TransactionRecurringLink?
        = txnsRepo.getTransactionRecurringLinkByTransactionId(transactionId = transactionId)

    suspend fun getBillNameById(id: String): String?
        = txnsRepo.getBillNameById(id = id)

    suspend fun getIncomeNameById(id: String): String?
        = txnsRepo.getIncomeNameById(id = id)

    suspend fun suggestRecurringLinksForTransaction(transactionId: String): List<RecurringLinkSuggestion>
        = txnsRepo.suggestRecurringLinksForTransaction(transactionId = transactionId)

    suspend fun markTransactionRecurringLinkReviewed(transactionId: String)
        = txnsRepo.markTransactionRecurringLinkReviewed(transactionId = transactionId)

    suspend fun linkTransactionToRecurringOccurrence(
        transactionId: String,
        kind: RecurringLinkKind,
        recurringId: String,
        occurrenceDateIso: String,
        createdBy: String = "MANUAL",
        reviewed: Boolean = true,
    )
        = txnsRepo.linkTransactionToRecurringOccurrence(transactionId = transactionId, kind = kind, recurringId = recurringId, occurrenceDateIso = occurrenceDateIso, createdBy = createdBy, reviewed = reviewed)

    fun observeAutoLinkReviewInbox(accountId: String?, limit: Long = 50L): Flow<List<AutoLinkReviewItem>>
        = txnsRepo.observeAutoLinkReviewInbox(accountId = accountId, limit = limit)

    suspend fun autoLinkTransactionToSchedule(transactionId: String): Boolean
        = txnsRepo.autoLinkTransactionToSchedule(transactionId = transactionId)

    // endregion

    // region Goals
    fun observeGoals(): Flow<List<Goal>>
        = goalsRepo.observeGoals()

    suspend fun addGoal(goal: Goal)
        = goalsRepo.addGoal(goal = goal)

    suspend fun updateGoal(goal: Goal)
        = goalsRepo.updateGoal(goal = goal)

    suspend fun deleteGoal(id: String)
        = goalsRepo.deleteGoal(id = id)

    fun observeGoalPaymentOverridesInRange(startDateIso: String, endDateIso: String): Flow<List<GoalPaymentOverride>>
        = goalsRepo.observeGoalPaymentOverridesInRange(startDateIso = startDateIso, endDateIso = endDateIso)

    suspend fun setGoalPaymentOverride(goalId: String, dateIso: String, amountCents: Long)
        = goalsRepo.setGoalPaymentOverride(goalId = goalId, dateIso = dateIso, amountCents = amountCents)

    suspend fun deleteGoalPaymentOverride(goalId: String, dateIso: String)
        = goalsRepo.deleteGoalPaymentOverride(goalId = goalId, dateIso = dateIso)

    // endregion

    // region Scenarios
    suspend fun ensureDefaultScenario()
        = scenariosRepo.ensureDefaultScenario()

    fun observeScenarioEnabled(): Flow<Boolean>
        = scenariosRepo.observeScenarioEnabled()

    suspend fun setScenarioEnabled(enabled: Boolean)
        = scenariosRepo.setScenarioEnabled(enabled = enabled)

    fun observeScenarioAdjustmentsInRange(
        startDateIso: String,
        endDateIso: String,
        accountId: String?,
    ): Flow<List<ScenarioAdjustment>>
        = scenariosRepo.observeScenarioAdjustmentsInRange(startDateIso = startDateIso, endDateIso = endDateIso, accountId = accountId)

    suspend fun addScenarioAdjustment(
        accountId: String,
        dateIso: String,
        amountCents: Long,
        description: String?,
    )
        = scenariosRepo.addScenarioAdjustment(accountId = accountId, dateIso = dateIso, amountCents = amountCents, description = description)

    suspend fun deleteScenarioAdjustment(id: String)
        = scenariosRepo.deleteScenarioAdjustment(id = id)

    suspend fun updateScenarioAdjustment(
        id: String,
        accountId: String,
        dateIso: String,
        amountCents: Long,
        description: String?,
    )
        = scenariosRepo.updateScenarioAdjustment(id = id, accountId = accountId, dateIso = dateIso, amountCents = amountCents, description = description)

    // endregion

    // region Planned expenses
    fun observePlannedExpensesFrom(dateIso: String): Flow<List<PlannedExpense>>
        = plannedRepo.observePlannedExpensesFrom(dateIso = dateIso)

    fun observePlannedExpensesInRange(startDateIso: String, endDateIso: String): Flow<List<PlannedExpense>>
        = plannedRepo.observePlannedExpensesInRange(startDateIso = startDateIso, endDateIso = endDateIso)

    suspend fun addPlannedExpense(
        accountId: String,
        dateIso: String,
        description: String,
        amountCents: Long,
        notes: String?,
        active: Boolean,
    )
        = plannedRepo.addPlannedExpense(accountId = accountId, dateIso = dateIso, description = description, amountCents = amountCents, notes = notes, active = active)

    suspend fun updatePlannedExpense(expense: PlannedExpense)
        = plannedRepo.updatePlannedExpense(expense = expense)

    suspend fun deletePlannedExpense(id: String)
        = plannedRepo.deletePlannedExpense(id = id)

    // endregion

    // region Planned income
    fun observePlannedIncomeFrom(dateIso: String): Flow<List<PlannedIncome>>
        = plannedRepo.observePlannedIncomeFrom(dateIso = dateIso)

    fun observePlannedIncomeInRange(startDateIso: String, endDateIso: String): Flow<List<PlannedIncome>>
        = plannedRepo.observePlannedIncomeInRange(startDateIso = startDateIso, endDateIso = endDateIso)

    suspend fun addPlannedIncome(
        accountId: String,
        dateIso: String,
        description: String,
        amountCents: Long,
        notes: String?,
        active: Boolean,
    )
        = plannedRepo.addPlannedIncome(accountId = accountId, dateIso = dateIso, description = description, amountCents = amountCents, notes = notes, active = active)

    suspend fun updatePlannedIncome(income: PlannedIncome)
        = plannedRepo.updatePlannedIncome(income = income)

    suspend fun deletePlannedIncome(id: String)
        = plannedRepo.deletePlannedIncome(id = id)

    // endregion

    // region Sync state
    fun observeSyncState(key: String): Flow<String?>
        = syncRepo.observeSyncState(key = key)

    fun observeSyncStateBoolean(key: String, default: Boolean): Flow<Boolean>
        = syncRepo.observeSyncStateBoolean(key = key, default = default)

    suspend fun setSyncState(key: String, value: String)
        = syncRepo.setSyncState(key = key, value = value)

    suspend fun getSyncState(key: String): String?
        = syncRepo.getSyncState(key = key)

    // endregion

    // region Cloud snapshot export/import (Supabase)
    suspend fun exportCloudState(): com.rgunn.lunchcashflow.sync.CloudState
        = cloudRepo.exportCloudState()

    suspend fun importCloudState(state: com.rgunn.lunchcashflow.sync.CloudState)
        {
            cloudRepo.importCloudState(state = state)
            runCatching { scenariosRepo.ensureDefaultScenario() }
        }

    // endregion
}
