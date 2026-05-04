package com.rgunn.lunchcashflow.data

import com.rgunn.lunchcashflow.db.LunchCashFlowDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class LocalRepositoryCloud(private val db: LunchCashFlowDatabase) {
    // region Cloud snapshot export/import (Supabase)
    private val cloudSyncedSyncStateKeys: Set<String> = setOf(
        // Defaults / prefs
        "default_planning_account_id",
        "calendar_mode",
        "calendar_show_lunchmoney_transactions",
        "calendar_show_bills",
    
        // LunchMoney non-secret preferences
        com.rgunn.lunchcashflow.sync.LunchMoneySync.KEY_SELECTED_ACCOUNT_KEYS,
        com.rgunn.lunchcashflow.sync.LunchMoneySync.KEY_SYNC_START_DATE,
    )
    
    suspend fun exportCloudState(): com.rgunn.lunchcashflow.sync.CloudState {
        return withContext(Dispatchers.Default) {
            val accounts = db.lunchcashflowQueries.selectAllAccounts().executeAsList().map { r ->
                com.rgunn.lunchcashflow.sync.CloudAccount(
                    id = r.id,
                    name = r.name,
                    currency = r.currency,
                    openingBalanceCents = r.opening_balance_cents,
                    includeInProjection = r.include_in_projection != 0L,
                    lunchMoneyId = r.lunchmoney_id,
                )
            }
    
            val bills = db.lunchcashflowQueries.selectAllBills().executeAsList().map { r ->
                com.rgunn.lunchcashflow.sync.CloudBill(
                    id = r.id,
                    accountId = r.account_id,
                    name = r.name,
                    amountType = r.amount_type,
                    defaultAmountCents = r.default_amount_cents,
                    scheduleType = r.schedule_type,
                    scheduleStartDateIso = r.schedule_start_date,
                    dueDayOfWeek = r.due_day_of_week?.toInt(),
                    dueDayOfMonth = r.due_day_of_month.toInt(),
                    active = r.active != 0L,
                )
            }
    
            val income = db.lunchcashflowQueries.selectAllIncome().executeAsList().map { r ->
                com.rgunn.lunchcashflow.sync.CloudIncomeEvent(
                    id = r.id,
                    accountId = r.account_id,
                    name = r.name,
                    amountType = r.amount_type,
                    defaultAmountCents = r.default_amount_cents,
                    scheduleType = r.schedule_type,
                    scheduleStartDateIso = r.schedule_start_date,
                    dueDayOfWeek = r.due_day_of_week?.toInt(),
                    dueDayOfMonth = r.due_day_of_month.toInt(),
                    active = r.active != 0L,
                )
            }
    
            val goals = db.lunchcashflowQueries.selectAllGoals().executeAsList().map { r ->
                com.rgunn.lunchcashflow.sync.CloudGoal(
                    id = r.id,
                    goalAccountId = r.goal_account_id,
                    fundingAccountId = r.funding_account_id,
                    startDateIso = r.start_date,
                    scheduleType = r.schedule_type,
                    dayOfWeek = r.day_of_week?.toInt(),
                    dayOfMonth = r.day_of_month?.toInt(),
                    mode = r.mode,
                    fixedAmountCents = r.fixed_amount_cents,
                    targetAmountCents = r.target_amount_cents,
                    targetDateIso = r.target_date,
                    autoStop = r.auto_stop != 0L,
                    active = r.active != 0L,
                )
            }
    
            val billOverrides = db.lunchcashflowQueries.selectAllBillOverrides().executeAsList().map { r ->
                com.rgunn.lunchcashflow.sync.CloudBillOverride(
                    billId = r.bill_id,
                    dateIso = r.date,
                    amountCents = r.amount_cents,
                )
            }
    
            val incomeOverrides = db.lunchcashflowQueries.selectAllIncomeOverrides().executeAsList().map { r ->
                com.rgunn.lunchcashflow.sync.CloudIncomeOverride(
                    incomeId = r.income_id,
                    dateIso = r.date,
                    amountCents = r.amount_cents,
                )
            }
    
            val goalPaymentOverrides = db.lunchcashflowQueries.selectAllGoalPaymentOverrides().executeAsList().map { r ->
                com.rgunn.lunchcashflow.sync.CloudGoalPaymentOverride(
                    goalId = r.goal_id,
                    dateIso = r.date,
                    amountCents = r.amount_cents,
                )
            }
    
            val plannedExpenses = db.lunchcashflowQueries.selectAllPlannedExpenses().executeAsList().map { r ->
                com.rgunn.lunchcashflow.sync.CloudPlannedExpense(
                    id = r.id,
                    accountId = r.account_id,
                    dateIso = r.date,
                    description = r.description,
                    amountCents = r.amount_cents,
                    notes = r.notes,
                    active = r.active != 0L,
                )
            }
    
            val plannedIncome = db.lunchcashflowQueries.selectAllPlannedIncome().executeAsList().map { r ->
                com.rgunn.lunchcashflow.sync.CloudPlannedIncome(
                    id = r.id,
                    accountId = r.account_id,
                    dateIso = r.date,
                    description = r.description,
                    amountCents = r.amount_cents,
                    notes = r.notes,
                    active = r.active != 0L,
                )
            }
    
            val scenarios = db.lunchcashflowQueries.selectAllScenarios().executeAsList().map { r ->
                com.rgunn.lunchcashflow.sync.CloudScenario(
                    id = r.id,
                    name = r.name,
                    enabled = r.enabled != 0L,
                )
            }
    
            val adjustments = db.lunchcashflowQueries.selectAllScenarioAdjustments().executeAsList().map { r ->
                com.rgunn.lunchcashflow.sync.CloudScenarioAdjustment(
                    id = r.id,
                    scenarioId = r.scenario_id,
                    accountId = r.account_id,
                    dateIso = r.date,
                    amountCents = r.amount_cents,
                    description = r.description,
                )
            }
    
            val rules = db.lunchcashflowQueries.selectAllRecurringMatchRules().executeAsList().map { r ->
                com.rgunn.lunchcashflow.sync.CloudRecurringMatchRule(
                    id = r.id,
                    kind = r.kind,
                    recurringId = r.recurring_id,
                    keywordsCsv = r.keywords_csv,
                    windowDays = r.window_days.toInt(),
                    amountToleranceCents = r.amount_tolerance_cents,
                    amountToleranceBps = r.amount_tolerance_bps.toInt(),
                    enabled = r.enabled != 0L,
                )
            }
    
            val links = db.lunchcashflowQueries.selectAllTransactionRecurringLinks().executeAsList().map { r ->
                com.rgunn.lunchcashflow.sync.CloudTransactionRecurringLink(
                    id = r.id,
                    transactionId = r.transaction_id,
                    kind = r.kind,
                    recurringId = r.recurring_id,
                    occurrenceDateIso = r.occurrence_date,
                    createdAtIso = r.created_at,
                    createdBy = r.created_by,
                    reviewed = r.reviewed != 0L,
                )
            }
    
            val syncState = db.lunchcashflowQueries.selectAllSyncState().executeAsList()
                .filter { it.key in cloudSyncedSyncStateKeys }
                .associate { it.key to it.value_ }
    
            com.rgunn.lunchcashflow.sync.CloudState(
                accounts = accounts,
                bills = bills,
                incomeEvents = income,
                goals = goals,
                billOverrides = billOverrides,
                incomeOverrides = incomeOverrides,
                goalPaymentOverrides = goalPaymentOverrides,
                plannedExpenses = plannedExpenses,
                plannedIncome = plannedIncome,
                scenarios = scenarios,
                scenarioAdjustments = adjustments,
                recurringMatchRules = rules,
                transactionRecurringLinks = links,
                syncState = syncState,
            )
        }
    }
    
    suspend fun importCloudState(state: com.rgunn.lunchcashflow.sync.CloudState) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.transaction {
                // Upsert accounts first (FKs depend on them). We don't delete accounts (transactions may reference them).
                state.accounts.forEach { a ->
                    db.lunchcashflowQueries.upsertAccountById(
                        id = a.id,
                        name = a.name,
                        currency = a.currency,
                        opening_balance_cents = a.openingBalanceCents,
                        include_in_projection = if (a.includeInProjection) 1L else 0L,
                        lunchmoney_id = a.lunchMoneyId,
                    )
                }
    
                // Replace planning tables
                db.lunchcashflowQueries.deleteAllTransactionRecurringLinks()
                db.lunchcashflowQueries.deleteAllRecurringMatchRules()
    
                db.lunchcashflowQueries.deleteAllGoalPaymentOverrides()
                db.lunchcashflowQueries.deleteAllGoals()
    
                db.lunchcashflowQueries.deleteAllIncomeOverrides()
                db.lunchcashflowQueries.deleteAllIncome()
    
                db.lunchcashflowQueries.deleteAllBillOverrides()
                db.lunchcashflowQueries.deleteAllBills()
    
                db.lunchcashflowQueries.deleteAllPlannedExpenses()
                db.lunchcashflowQueries.deleteAllPlannedIncome()
    
                db.lunchcashflowQueries.deleteAllScenarioAdjustments()
                db.lunchcashflowQueries.deleteAllScenarios()
    
                // Insert scenarios
                state.scenarios.forEach { s ->
                    db.lunchcashflowQueries.insertScenario(
                        id = s.id,
                        name = s.name,
                        enabled = if (s.enabled) 1L else 0L,
                    )
                }
    
                // Insert bills/income
                state.bills.forEach { b ->
                    db.lunchcashflowQueries.insertBill(
                        id = b.id,
                        account_id = b.accountId,
                        name = b.name,
                        amount_type = b.amountType,
                        default_amount_cents = b.defaultAmountCents,
                        schedule_type = b.scheduleType,
                        schedule_start_date = b.scheduleStartDateIso,
                        due_day_of_week = b.dueDayOfWeek?.toLong(),
                        due_day_of_month = b.dueDayOfMonth.toLong(),
                        active = if (b.active) 1L else 0L,
                    )
                }
    
                state.incomeEvents.forEach { inc ->
                    db.lunchcashflowQueries.insertIncome(
                        id = inc.id,
                        account_id = inc.accountId,
                        name = inc.name,
                        amount_type = inc.amountType,
                        default_amount_cents = inc.defaultAmountCents,
                        schedule_type = inc.scheduleType,
                        schedule_start_date = inc.scheduleStartDateIso,
                        due_day_of_week = inc.dueDayOfWeek?.toLong(),
                        due_day_of_month = inc.dueDayOfMonth.toLong(),
                        active = if (inc.active) 1L else 0L,
                    )
                }
    
                // Overrides
                state.billOverrides.forEach { o ->
                    db.lunchcashflowQueries.upsertBillOverride(
                        bill_id = o.billId,
                        date = o.dateIso,
                        amount_cents = o.amountCents,
                    )
                }
    
                state.incomeOverrides.forEach { o ->
                    db.lunchcashflowQueries.upsertIncomeOverride(
                        income_id = o.incomeId,
                        date = o.dateIso,
                        amount_cents = o.amountCents,
                    )
                }
    
                // Goals
                state.goals.forEach { g ->
                    db.lunchcashflowQueries.insertGoal(
                        id = g.id,
                        goal_account_id = g.goalAccountId,
                        funding_account_id = g.fundingAccountId,
                        start_date = g.startDateIso,
                        schedule_type = g.scheduleType,
                        day_of_week = g.dayOfWeek?.toLong(),
                        day_of_month = g.dayOfMonth?.toLong(),
                        mode = g.mode,
                        fixed_amount_cents = g.fixedAmountCents,
                        target_amount_cents = g.targetAmountCents,
                        target_date = g.targetDateIso,
                        auto_stop = if (g.autoStop) 1L else 0L,
                        active = if (g.active) 1L else 0L,
                    )
                }
    
                state.goalPaymentOverrides.forEach { o ->
                    db.lunchcashflowQueries.upsertGoalPaymentOverride(
                        goal_id = o.goalId,
                        date = o.dateIso,
                        amount_cents = o.amountCents,
                    )
                }
    
                // Planned items
                state.plannedExpenses.forEach { e ->
                    db.lunchcashflowQueries.insertPlannedExpense(
                        id = e.id,
                        account_id = e.accountId,
                        date = e.dateIso,
                        description = e.description,
                        amount_cents = e.amountCents,
                        notes = e.notes,
                        active = if (e.active) 1L else 0L,
                    )
                }
    
                state.plannedIncome.forEach { inc ->
                    db.lunchcashflowQueries.insertPlannedIncome(
                        id = inc.id,
                        account_id = inc.accountId,
                        date = inc.dateIso,
                        description = inc.description,
                        amount_cents = inc.amountCents,
                        notes = inc.notes,
                        active = if (inc.active) 1L else 0L,
                    )
                }
    
                // Scenario adjustments
                state.scenarioAdjustments.forEach { a ->
                    db.lunchcashflowQueries.insertAdjustment(
                        id = a.id,
                        scenario_id = a.scenarioId,
                        account_id = a.accountId,
                        date = a.dateIso,
                        amount_cents = a.amountCents,
                        description = a.description,
                    )
                }
    
                // Rules
                state.recurringMatchRules.forEach { r ->
                    db.lunchcashflowQueries.upsertRecurringMatchRule(
                        id = r.id,
                        kind = r.kind,
                        recurring_id = r.recurringId,
                        keywords_csv = r.keywordsCsv,
                        window_days = r.windowDays.toLong(),
                        amount_tolerance_cents = r.amountToleranceCents,
                        amount_tolerance_bps = r.amountToleranceBps.toLong(),
                        enabled = if (r.enabled) 1L else 0L,
                    )
                }
    
                // Links: insert only if the transaction exists locally (LunchMoney sync might not have run yet).
                state.transactionRecurringLinks.forEach { l ->
                    val exists = db.lunchcashflowQueries.selectTransactionById(l.transactionId).executeAsOneOrNull() != null
                    if (exists) {
                        db.lunchcashflowQueries.insertTransactionRecurringLinkWithMeta(
                            id = l.id,
                            transaction_id = l.transactionId,
                            kind = l.kind,
                            recurring_id = l.recurringId,
                            occurrence_date = l.occurrenceDateIso,
                            created_by = l.createdBy,
                            reviewed = if (l.reviewed) 1L else 0L,
                        )
                    }
                }
    
                // Preferences (non-secret sync_state keys)
                state.syncState.forEach { (k, v) ->
                    if (k in cloudSyncedSyncStateKeys) {
                        db.lunchcashflowQueries.setSyncState(k, v)
                    }
                }
            }
        }
    
    }
    // endregion

}
