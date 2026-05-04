package com.rgunn.lunchcashflow.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.rgunn.lunchcashflow.db.LunchCashFlowDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal class LocalRepositorySync(private val db: LunchCashFlowDatabase) {
    // region Sync state
    fun observeSyncState(key: String): Flow<String?> {
        return db.lunchcashflowQueries.getSyncState(key)
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows -> rows.firstOrNull() }
    }
    
    fun observeSyncStateBoolean(key: String, default: Boolean): Flow<Boolean> {
        return observeSyncState(key).map { v ->
            when (v?.trim()?.lowercase()) {
                null -> default
                "" -> default
                "true" -> true
                "false" -> false
                "1" -> true
                "0" -> false
                else -> default
            }
        }
    }
    
    suspend fun setSyncState(key: String, value: String) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.setSyncState(key, value)
        }
    }
    
    suspend fun getSyncState(key: String): String? {
        return withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.getSyncState(key).executeAsOneOrNull()
        }
    }
    // endregion

}
