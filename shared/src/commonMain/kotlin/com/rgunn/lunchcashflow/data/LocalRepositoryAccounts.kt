package com.rgunn.lunchcashflow.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.rgunn.lunchcashflow.db.LunchCashFlowDatabase
import com.rgunn.lunchcashflow.model.Account
import com.rgunn.lunchcashflow.model.Ids
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal class LocalRepositoryAccounts(private val db: LunchCashFlowDatabase) {
    // region Accounts
    fun observeAccounts(): Flow<List<Account>> {
        return db.lunchcashflowQueries.selectAllAccounts()
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows ->
                rows.map { r ->
                    Account(
                        id = r.id,
                        name = r.name,
                        openingBalanceCents = r.opening_balance_cents,
                        includeInProjection = r.include_in_projection != 0L,
                        lunchMoneyId = r.lunchmoney_id,
                    )
                }
            }
    }

    suspend fun addAccount(name: String, openingBalanceCents: Long) {
        createAccount(
            name = name,
            openingBalanceCents = openingBalanceCents,
            includeInProjection = true,
            lunchMoneyId = null,
        )
    }
    
    suspend fun createAccount(
        name: String,
        openingBalanceCents: Long,
        includeInProjection: Boolean,
        lunchMoneyId: String?,
        idPrefix: String = "acct",
    ): String {
        val id = Ids.newId(idPrefix)
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.insertAccount(
                id = id,
                name = name,
                currency = "USD",
                opening_balance_cents = openingBalanceCents,
                include_in_projection = if (includeInProjection) 1L else 0L,
                lunchmoney_id = lunchMoneyId,
            )
        }
        return id
    }
    
    suspend fun updateAccount(account: Account) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.updateAccount(
                name = account.name,
                opening_balance_cents = account.openingBalanceCents,
                include_in_projection = if (account.includeInProjection) 1L else 0L,
                lunchmoney_id = account.lunchMoneyId,
                id = account.id,
            )
        }
    }

    suspend fun deleteAccount(accountId: String) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.deleteAccountById(accountId)
        }
    }
    
    suspend fun upsertLunchMoneyAccount(
        lunchMoneyAssetId: String,
        name: String,
        openingBalanceCents: Long,
    ) {
        withContext(Dispatchers.Default) {
            val existing = db.lunchcashflowQueries.selectAccountByLunchmoneyId(lunchMoneyAssetId).executeAsOneOrNull()
            if (existing != null) {
                db.lunchcashflowQueries.updateAccount(
                    name = name,
                    opening_balance_cents = openingBalanceCents,
                    include_in_projection = 1L,
                    lunchmoney_id = lunchMoneyAssetId,
                    id = existing.id,
                )
            } else {
                db.lunchcashflowQueries.insertAccount(
                    id = "lm_asset_$lunchMoneyAssetId",
                    name = name,
                    currency = "USD",
                    opening_balance_cents = openingBalanceCents,
                    include_in_projection = 1L,
                    lunchmoney_id = lunchMoneyAssetId,
                )
            }
        }
    }
    
    suspend fun upsertLunchMoneyPlaidAccount(
        plaidAccountId: String,
        name: String,
        openingBalanceCents: Long,
    ) {
        val key = "plaid_$plaidAccountId"
        withContext(Dispatchers.Default) {
            val existing = db.lunchcashflowQueries.selectAccountByLunchmoneyId(key).executeAsOneOrNull()
            if (existing != null) {
                db.lunchcashflowQueries.updateAccount(
                    name = name,
                    opening_balance_cents = openingBalanceCents,
                    include_in_projection = 1L,
                    lunchmoney_id = key,
                    id = existing.id,
                )
            } else {
                db.lunchcashflowQueries.insertAccount(
                    id = "lm_plaid_$plaidAccountId",
                    name = name,
                    currency = "USD",
                    opening_balance_cents = openingBalanceCents,
                    include_in_projection = 1L,
                    lunchmoney_id = key,
                )
            }
        }
    }
    
    suspend fun findAccountIdByLunchMoneyId(lunchMoneyAssetId: String): String? {
        return withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.selectAccountByLunchmoneyId(lunchMoneyAssetId).executeAsOneOrNull()?.id
        }
    }
    // endregion

}
