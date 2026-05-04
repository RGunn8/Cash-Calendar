package com.rgunn.lunchcashflow.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.rgunn.lunchcashflow.db.LunchCashFlowDatabase
import com.rgunn.lunchcashflow.model.Ids
import com.rgunn.lunchcashflow.model.PlannedExpense
import com.rgunn.lunchcashflow.model.PlannedIncome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal class LocalRepositoryPlanned(private val db: LunchCashFlowDatabase) {
    // region Planned expenses
    fun observePlannedExpensesFrom(dateIso: String): Flow<List<PlannedExpense>> {
        return db.lunchcashflowQueries.selectPlannedExpensesFrom(dateIso)
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows ->
                rows.map { r ->
                    PlannedExpense(
                        id = r.id,
                        accountId = r.account_id,
                        dateIso = r.date,
                        description = r.description,
                        amountCents = r.amount_cents,
                        notes = r.notes,
                        active = r.active != 0L,
                    )
                }
            }
    }
    
    fun observePlannedExpensesInRange(startDateIso: String, endDateIso: String): Flow<List<PlannedExpense>> {
        return db.lunchcashflowQueries.selectPlannedExpensesInRange(startDateIso, endDateIso)
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows ->
                rows.map { r ->
                    PlannedExpense(
                        id = r.id,
                        accountId = r.account_id,
                        dateIso = r.date,
                        description = r.description,
                        amountCents = r.amount_cents,
                        notes = r.notes,
                        active = r.active != 0L,
                    )
                }
            }
    }
    
    suspend fun addPlannedExpense(
        accountId: String,
        dateIso: String,
        description: String,
        amountCents: Long,
        notes: String?,
        active: Boolean,
    ) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.insertPlannedExpense(
                id = Ids.newId("pexp"),
                account_id = accountId,
                date = dateIso,
                description = description,
                amount_cents = amountCents,
                notes = notes,
                active = if (active) 1L else 0L,
            )
        }
    }
    
    suspend fun updatePlannedExpense(expense: PlannedExpense) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.updatePlannedExpense(
                account_id = expense.accountId,
                date = expense.dateIso,
                description = expense.description,
                amount_cents = expense.amountCents,
                notes = expense.notes,
                active = if (expense.active) 1L else 0L,
                id = expense.id,
            )
        }
    }
    
    suspend fun deletePlannedExpense(id: String) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.deletePlannedExpense(id)
        }
    }
    // endregion

    // region Planned income
    fun observePlannedIncomeFrom(dateIso: String): Flow<List<PlannedIncome>> {
        return db.lunchcashflowQueries.selectPlannedIncomeFrom(dateIso)
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows ->
                rows.map { r ->
                    PlannedIncome(
                        id = r.id,
                        accountId = r.account_id,
                        dateIso = r.date,
                        description = r.description,
                        amountCents = r.amount_cents,
                        notes = r.notes,
                        active = r.active != 0L,
                    )
                }
            }
    }
    
    fun observePlannedIncomeInRange(startDateIso: String, endDateIso: String): Flow<List<PlannedIncome>> {
        return db.lunchcashflowQueries.selectPlannedIncomeInRange(startDateIso, endDateIso)
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows ->
                rows.map { r ->
                    PlannedIncome(
                        id = r.id,
                        accountId = r.account_id,
                        dateIso = r.date,
                        description = r.description,
                        amountCents = r.amount_cents,
                        notes = r.notes,
                        active = r.active != 0L,
                    )
                }
            }
    }
    
    suspend fun addPlannedIncome(
        accountId: String,
        dateIso: String,
        description: String,
        amountCents: Long,
        notes: String?,
        active: Boolean,
    ) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.insertPlannedIncome(
                id = Ids.newId("pinc"),
                account_id = accountId,
                date = dateIso,
                description = description,
                amount_cents = amountCents,
                notes = notes,
                active = if (active) 1L else 0L,
            )
        }
    }
    
    suspend fun updatePlannedIncome(income: PlannedIncome) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.updatePlannedIncome(
                account_id = income.accountId,
                date = income.dateIso,
                description = income.description,
                amount_cents = income.amountCents,
                notes = income.notes,
                active = if (income.active) 1L else 0L,
                id = income.id,
            )
        }
    }
    
    suspend fun deletePlannedIncome(id: String) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.deletePlannedIncome(id)
        }
    }
    // endregion

}
