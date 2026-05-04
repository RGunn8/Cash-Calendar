package com.rgunn.lunchcashflow.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.rgunn.lunchcashflow.db.LunchCashFlowDatabase
import com.rgunn.lunchcashflow.model.Goal
import com.rgunn.lunchcashflow.model.GoalMode
import com.rgunn.lunchcashflow.model.GoalPaymentOverride
import com.rgunn.lunchcashflow.model.GoalScheduleType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal class LocalRepositoryGoals(private val db: LunchCashFlowDatabase) {
    // region Goals
    fun observeGoals(): Flow<List<Goal>> {
        return db.lunchcashflowQueries.selectAllGoals()
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows ->
                rows.map { r ->
                    Goal(
                        id = r.id,
                        goalAccountId = r.goal_account_id,
                        fundingAccountId = r.funding_account_id,
                        startDateIso = r.start_date,
                        scheduleType = GoalScheduleType.valueOf(r.schedule_type),
                        dayOfWeek = r.day_of_week?.toInt(),
                        dayOfMonth = r.day_of_month?.toInt(),
                        mode = GoalMode.valueOf(r.mode),
                        fixedAmountCents = r.fixed_amount_cents,
                        targetAmountCents = r.target_amount_cents,
                        targetDateIso = r.target_date,
                        autoStop = r.auto_stop != 0L,
                        active = r.active != 0L,
                    )
                }
            }
    }
    
    suspend fun addGoal(goal: Goal) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.insertGoal(
                id = goal.id,
                goal_account_id = goal.goalAccountId,
                funding_account_id = goal.fundingAccountId,
                start_date = goal.startDateIso,
                schedule_type = goal.scheduleType.name,
                day_of_week = goal.dayOfWeek?.toLong(),
                day_of_month = goal.dayOfMonth?.toLong(),
                mode = goal.mode.name,
                fixed_amount_cents = goal.fixedAmountCents,
                target_amount_cents = goal.targetAmountCents,
                target_date = goal.targetDateIso,
                auto_stop = if (goal.autoStop) 1L else 0L,
                active = if (goal.active) 1L else 0L,
            )
        }
    }
    
    suspend fun updateGoal(goal: Goal) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.updateGoal(
                goal_account_id = goal.goalAccountId,
                funding_account_id = goal.fundingAccountId,
                start_date = goal.startDateIso,
                schedule_type = goal.scheduleType.name,
                day_of_week = goal.dayOfWeek?.toLong(),
                day_of_month = goal.dayOfMonth?.toLong(),
                mode = goal.mode.name,
                fixed_amount_cents = goal.fixedAmountCents,
                target_amount_cents = goal.targetAmountCents,
                target_date = goal.targetDateIso,
                auto_stop = if (goal.autoStop) 1L else 0L,
                active = if (goal.active) 1L else 0L,
                id = goal.id,
            )
        }
    }
    
    suspend fun deleteGoal(id: String) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.deleteGoal(id)
        }
    }
    
    fun observeGoalPaymentOverridesInRange(startDateIso: String, endDateIso: String): Flow<List<GoalPaymentOverride>> {
        return db.lunchcashflowQueries.selectGoalPaymentOverridesInRange(startDateIso, endDateIso)
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows ->
                rows.map { r ->
                    GoalPaymentOverride(
                        goalId = r.goal_id,
                        dateIso = r.date,
                        amountCents = r.amount_cents,
                    )
                }
            }
    }
    
    suspend fun setGoalPaymentOverride(goalId: String, dateIso: String, amountCents: Long) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.upsertGoalPaymentOverride(goalId, dateIso, amountCents.coerceAtLeast(0L))
        }
    }
    
    suspend fun deleteGoalPaymentOverride(goalId: String, dateIso: String) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.deleteGoalPaymentOverride(goalId, dateIso)
        }
    }
    
    // endregion

}
