package com.rgunn.lunchcashflow.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.rgunn.lunchcashflow.db.LunchCashFlowDatabase
import com.rgunn.lunchcashflow.model.AmountType
import com.rgunn.lunchcashflow.model.Ids
import com.rgunn.lunchcashflow.model.IncomeEvent
import com.rgunn.lunchcashflow.model.IncomeOverride
import com.rgunn.lunchcashflow.model.ScheduleType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal class LocalRepositoryIncome(private val db: LunchCashFlowDatabase) {
    // region Income
    fun observeIncome(accountId: String?): Flow<List<IncomeEvent>> {
        val q = if (accountId == null) {
            db.lunchcashflowQueries.selectAllIncome()
        } else {
            db.lunchcashflowQueries.selectIncomeByAccount(accountId)
        }
        return q.asFlow().mapToList(Dispatchers.Default).map { rows ->
            rows.map { r ->
                IncomeEvent(
                    id = r.id,
                    accountId = r.account_id,
                    name = r.name,
                    amountType = AmountType.valueOf(r.amount_type),
                    defaultAmountCents = r.default_amount_cents,
                    scheduleType = ScheduleType.valueOf(r.schedule_type),
                    scheduleStartDateIso = r.schedule_start_date,
                    dueDayOfWeek = r.due_day_of_week?.toInt(),
                    dueDayOfMonth = r.due_day_of_month.toInt(),
                    active = r.active != 0L,
                )
            }
        }
    }
    
    suspend fun addIncome(
        accountId: String,
        name: String,
        amountType: AmountType,
        defaultAmountCents: Long,
        dueDayOfMonth: Int,
        active: Boolean,
    ) {
        // Backwards-compatible: monthly income
        addIncomeWithSchedule(
            accountId = accountId,
            name = name,
            amountType = amountType,
            defaultAmountCents = defaultAmountCents,
            scheduleType = ScheduleType.MONTHLY,
            scheduleStartDateIso = null,
            dueDayOfWeek = null,
            dueDayOfMonth = dueDayOfMonth,
            active = active,
        )
    }
    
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
    ) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.insertIncome(
                id = Ids.newId("inc"),
                account_id = accountId,
                name = name,
                amount_type = amountType.name,
                default_amount_cents = defaultAmountCents,
                schedule_type = scheduleType.name,
                schedule_start_date = scheduleStartDateIso,
                due_day_of_week = dueDayOfWeek?.toLong(),
                due_day_of_month = dueDayOfMonth.toLong(),
                active = if (active) 1L else 0L,
            )
        }
    }
    
    suspend fun updateIncome(income: IncomeEvent) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.updateIncome(
                account_id = income.accountId,
                name = income.name,
                amount_type = income.amountType.name,
                default_amount_cents = income.defaultAmountCents,
                schedule_type = income.scheduleType.name,
                schedule_start_date = income.scheduleStartDateIso,
                due_day_of_week = income.dueDayOfWeek?.toLong(),
                due_day_of_month = income.dueDayOfMonth.toLong(),
                active = if (income.active) 1L else 0L,
                id = income.id,
            )
        }
    }
    
    suspend fun deleteIncome(id: String) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.deleteIncome(id)
        }
    }
    
    fun observeIncomeOverridesInRange(startDateIso: String, endDateIso: String): Flow<List<IncomeOverride>> {
        return db.lunchcashflowQueries.selectIncomeOverridesInRange(startDateIso, endDateIso)
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows ->
                rows.map { r ->
                    IncomeOverride(
                        incomeId = r.income_id,
                        dateIso = r.date,
                        amountCents = r.amount_cents,
                    )
                }
            }
    }
    
    suspend fun setIncomeOverride(incomeId: String, dateIso: String, amountCents: Long) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.upsertIncomeOverride(
                income_id = incomeId,
                date = dateIso,
                amount_cents = amountCents,
            )
        }
    }
    // endregion

}
