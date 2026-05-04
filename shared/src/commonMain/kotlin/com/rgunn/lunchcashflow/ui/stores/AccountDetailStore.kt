package com.rgunn.lunchcashflow.ui.stores

import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.model.Account
import com.rgunn.lunchcashflow.model.Transaction
import com.rgunn.lunchcashflow.mvi.BaseStore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class AccountDetailStore(
    private val repo: LocalRepository,
    private val accountId: String,
) : BaseStore<AccountDetailState, AccountDetailIntent, AccountDetailEffect>(AccountDetailState(accountId = accountId)) {

    init {
        scope.launch {
            repo.observeAccounts().collectLatest { accounts ->
                reduce { it.copy(account = accounts.firstOrNull { it.id == accountId }) }
            }
        }

        scope.launch {
            repo.observeRecentTransactions(accountId = accountId, limit = 5)
                .collectLatest { recent ->
                    reduce { it.copy(recentTransactions = recent) }
                }
        }
    }

    override suspend fun handleIntent(intent: AccountDetailIntent) {
        when (intent) {
            AccountDetailIntent.Noop -> Unit

            AccountDetailIntent.DeleteAccount -> {
                repo.deleteAccount(accountId)
                emitEffect(AccountDetailEffect.NavigateBack)
            }
        }
    }
}

data class AccountDetailState(
    val accountId: String,
    val account: Account? = null,
    val recentTransactions: List<Transaction> = emptyList(),
)

sealed interface AccountDetailIntent {
    data object Noop : AccountDetailIntent
    data object DeleteAccount : AccountDetailIntent
}

sealed interface AccountDetailEffect {
    data object NavigateBack : AccountDetailEffect
}
