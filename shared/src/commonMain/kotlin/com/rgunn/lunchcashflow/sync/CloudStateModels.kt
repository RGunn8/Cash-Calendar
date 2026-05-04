package com.rgunn.lunchcashflow.sync

import kotlinx.serialization.Serializable

@Serializable
data class CloudSnapshot(
    /** Epoch millis; used for last-write-wins. */
    val version: Long,
    val state: CloudState,
)

@Serializable
data class CloudState(
    val accounts: List<CloudAccount>,
    val bills: List<CloudBill>,
    val incomeEvents: List<CloudIncomeEvent>,
    val goals: List<CloudGoal>,

    val billOverrides: List<CloudBillOverride>,
    val incomeOverrides: List<CloudIncomeOverride>,
    val goalPaymentOverrides: List<CloudGoalPaymentOverride>,

    val plannedExpenses: List<CloudPlannedExpense>,
    val plannedIncome: List<CloudPlannedIncome>,

    val scenarios: List<CloudScenario>,
    val scenarioAdjustments: List<CloudScenarioAdjustment>,

    val recurringMatchRules: List<CloudRecurringMatchRule>,
    val transactionRecurringLinks: List<CloudTransactionRecurringLink>,

    /** Sync-state values (preferences, not secrets). */
    val syncState: Map<String, String>,
)

@Serializable
data class CloudAccount(
    val id: String,
    val name: String,
    val currency: String,
    val openingBalanceCents: Long,
    val includeInProjection: Boolean,
    val lunchMoneyId: String? = null,
)

@Serializable
data class CloudBill(
    val id: String,
    val accountId: String,
    val name: String,
    val amountType: String,
    val defaultAmountCents: Long,
    val scheduleType: String,
    val scheduleStartDateIso: String? = null,
    val dueDayOfWeek: Int? = null,
    val dueDayOfMonth: Int,
    val active: Boolean,
)

@Serializable
data class CloudIncomeEvent(
    val id: String,
    val accountId: String,
    val name: String,
    val amountType: String,
    val defaultAmountCents: Long,
    val scheduleType: String,
    val scheduleStartDateIso: String? = null,
    val dueDayOfWeek: Int? = null,
    val dueDayOfMonth: Int,
    val active: Boolean,
)

@Serializable
data class CloudBillOverride(
    val billId: String,
    val dateIso: String,
    val amountCents: Long,
)

@Serializable
data class CloudIncomeOverride(
    val incomeId: String,
    val dateIso: String,
    val amountCents: Long,
)

@Serializable
data class CloudPlannedExpense(
    val id: String,
    val accountId: String,
    val dateIso: String,
    val description: String,
    val amountCents: Long,
    val notes: String? = null,
    val active: Boolean,
)

@Serializable
data class CloudPlannedIncome(
    val id: String,
    val accountId: String,
    val dateIso: String,
    val description: String,
    val amountCents: Long,
    val notes: String? = null,
    val active: Boolean,
)

@Serializable
data class CloudGoal(
    val id: String,
    val goalAccountId: String,
    val fundingAccountId: String,
    val startDateIso: String,
    val scheduleType: String,
    val dayOfWeek: Int? = null,
    val dayOfMonth: Int? = null,
    val mode: String,
    val fixedAmountCents: Long? = null,
    val targetAmountCents: Long? = null,
    val targetDateIso: String? = null,
    val autoStop: Boolean,
    val active: Boolean,
)

@Serializable
data class CloudGoalPaymentOverride(
    val goalId: String,
    val dateIso: String,
    val amountCents: Long,
)

@Serializable
data class CloudScenario(
    val id: String,
    val name: String,
    val enabled: Boolean,
)

@Serializable
data class CloudScenarioAdjustment(
    val id: String,
    val scenarioId: String,
    val accountId: String,
    val dateIso: String,
    val amountCents: Long,
    val description: String? = null,
)

@Serializable
data class CloudRecurringMatchRule(
    val id: String,
    val kind: String,
    val recurringId: String,
    val keywordsCsv: String? = null,
    val windowDays: Int,
    val amountToleranceCents: Long,
    val amountToleranceBps: Int,
    val enabled: Boolean,
)

@Serializable
data class CloudTransactionRecurringLink(
    val id: String,
    val transactionId: String,
    val kind: String,
    val recurringId: String,
    val occurrenceDateIso: String,
    val createdAtIso: String,
    val createdBy: String,
    val reviewed: Boolean,
)
