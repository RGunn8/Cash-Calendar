package com.rgunn.lunchcashflow.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.rgunn.lunchcashflow.db.LunchCashFlowDatabase
import com.rgunn.lunchcashflow.model.Ids
import com.rgunn.lunchcashflow.model.ScenarioAdjustment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal class LocalRepositoryScenarios(private val db: LunchCashFlowDatabase) {
    // region Scenarios
    private val defaultScenarioId = "default"
    
    suspend fun ensureDefaultScenario() {
        withContext(Dispatchers.Default) {
            val existing = db.lunchcashflowQueries.selectScenarioById(defaultScenarioId).executeAsOneOrNull()
            if (existing == null) {
                db.lunchcashflowQueries.insertScenario(
                    id = defaultScenarioId,
                    name = "What-if",
                    enabled = 1L,
                )
            }
        }
    }
    
    fun observeScenarioEnabled(): Flow<Boolean> {
        return db.lunchcashflowQueries.selectScenarioById(defaultScenarioId)
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows ->
                rows.firstOrNull()?.enabled?.let { it != 0L } ?: true
            }
    }
    
    suspend fun setScenarioEnabled(enabled: Boolean) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.upsertScenario(
                id = defaultScenarioId,
                name = "What-if",
                enabled = if (enabled) 1L else 0L,
            )
        }
    }
    
    fun observeScenarioAdjustmentsInRange(
        startDateIso: String,
        endDateIso: String,
        accountId: String?,
    ): Flow<List<ScenarioAdjustment>> {
        val q = if (accountId == null) {
            db.lunchcashflowQueries.selectAdjustmentsInRangeAllAccounts(startDateIso, endDateIso, defaultScenarioId)
        } else {
            db.lunchcashflowQueries.selectAdjustmentsInRange(startDateIso, endDateIso, defaultScenarioId, accountId)
        }
    
        return q.asFlow().mapToList(Dispatchers.Default).map { rows ->
            rows.map { r ->
                ScenarioAdjustment(
                    id = r.id,
                    scenarioId = r.scenario_id,
                    accountId = r.account_id,
                    dateIso = r.date,
                    amountCents = r.amount_cents,
                    description = r.description,
                )
            }
        }
    }
    
    suspend fun addScenarioAdjustment(
        accountId: String,
        dateIso: String,
        amountCents: Long,
        description: String?,
    ) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.insertAdjustment(
                id = Ids.newId("adj"),
                scenario_id = defaultScenarioId,
                account_id = accountId,
                date = dateIso,
                amount_cents = amountCents,
                description = description,
            )
        }
    }
    
    suspend fun deleteScenarioAdjustment(id: String) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.deleteAdjustment(id)
        }
    }
    
    suspend fun updateScenarioAdjustment(
        id: String,
        accountId: String,
        dateIso: String,
        amountCents: Long,
        description: String?,
    ) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.updateAdjustment(
                account_id = accountId,
                date = dateIso,
                amount_cents = amountCents,
                description = description,
                id = id,
            )
        }
    }
    // endregion

}
