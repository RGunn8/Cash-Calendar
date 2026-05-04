package com.rgunn.lunchcashflow.model

import kotlinx.datetime.LocalDate

enum class AmountType { FIXED, VARIABLE }

data class Account(
    val id: String,
    val name: String,
    val openingBalanceCents: Long,
    val includeInProjection: Boolean,
    val lunchMoneyId: String? = null,
)

enum class ScheduleType { MONTHLY, BIMONTHLY, YEARLY, WEEKLY, BIWEEKLY }

data class Bill(
    val id: String,
    val accountId: String,
    val name: String,
    val amountType: AmountType,
    val defaultAmountCents: Long,
    val scheduleType: ScheduleType = ScheduleType.MONTHLY,
    val scheduleStartDateIso: String? = null, // anchor for weekly/biweekly (YYYY-MM-DD)
    val dueDayOfWeek: Int? = null,            // Sunday=0..Saturday=6
    val dueDayOfMonth: Int,
    val active: Boolean,
)

data class IncomeEvent(
    val id: String,
    val accountId: String,
    val name: String,
    val amountType: AmountType,
    val defaultAmountCents: Long,
    val scheduleType: ScheduleType = ScheduleType.MONTHLY,
    val scheduleStartDateIso: String? = null,
    val dueDayOfWeek: Int? = null,
    val dueDayOfMonth: Int,
    val active: Boolean,
)

data class Transaction(
    val id: String,
    val accountId: String,
    val dateIso: String,
    val amountCents: Long,
    val payee: String?,
    val notes: String?,
    /** Normalized lowercase tags (no leading '#'). */
    val tags: List<String> = emptyList(),
    val source: String,
    val lunchMoneyId: String?,
)

enum class RecurringLinkKind { BILL, INCOME }

data class TransactionRecurringLink(
    val id: String,
    val transactionId: String,
    val kind: RecurringLinkKind,
    val recurringId: String,
    val occurrenceDateIso: String,
)

data class AutoLinkReviewItem(
    val linkId: String,
    val transactionId: String,
    val transactionAccountId: String,
    val transactionDateIso: String,
    val transactionAmountCents: Long,
    val transactionPayee: String?,
    val transactionNotes: String?,
    val transactionSource: String,
    val kind: RecurringLinkKind,
    val recurringId: String,
    val occurrenceDateIso: String,
    val recurringName: String?,
    val createdAtIso: String,
)

data class RecurringMatchRule(
    val id: String,
    val kind: RecurringLinkKind,
    val recurringId: String,
    val keywordsCsv: String?,
    val windowDays: Int,
    val amountToleranceCents: Long,
    val amountToleranceBps: Int, // 100 bps = 1%
    val enabled: Boolean,
) {
    fun keywords(): List<String> {
        return keywordsCsv
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?: emptyList()
    }
}

data class GoalPaymentOverride(
    val goalId: String,
    val dateIso: String,
    val amountCents: Long,
)

data class ScenarioAdjustment(
    val id: String,
    val scenarioId: String,
    val accountId: String,
    val dateIso: String,
    val amountCents: Long,
    val description: String?,
)

data class BillOverride(
    val billId: String,
    val dateIso: String,
    val amountCents: Long,
)

data class IncomeOverride(
    val incomeId: String,
    val dateIso: String,
    val amountCents: Long,
)

enum class GoalScheduleType { WEEKLY, BIWEEKLY, MONTHLY }

enum class GoalMode { FIXED, TARGET }

data class Goal(
    val id: String,
    val goalAccountId: String,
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
    val active: Boolean,
)

data class PlannedExpense(
    val id: String,
    val accountId: String,
    val dateIso: String,
    val description: String,
    val amountCents: Long,
    val notes: String?,
    val active: Boolean,
)

data class PlannedIncome(
    val id: String,
    val accountId: String,
    val dateIso: String,
    val description: String,
    val amountCents: Long,
    val notes: String?,
    val active: Boolean,
)

data class CashEvent(
    val date: LocalDate,
    val accountId: String,
    val description: String,
    val amountCents: Long,
    val kind: Kind,
) {
    enum class Kind { BILL, INCOME, TRANSACTION, EXPENSE, SCENARIO, GOAL }
}
