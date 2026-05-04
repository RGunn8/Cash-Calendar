package com.rgunn.lunchcashflow.ui.stores

import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.model.Account
import com.rgunn.lunchcashflow.model.AmountType
import com.rgunn.lunchcashflow.model.IncomeEvent
import com.rgunn.lunchcashflow.model.RecurringLinkKind
import com.rgunn.lunchcashflow.model.RecurringMatchRule
import com.rgunn.lunchcashflow.mvi.BaseStore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class IncomeStore(
    private val repo: LocalRepository,
) : BaseStore<IncomeState, IncomeIntent, IncomeEffect>(IncomeState()) {

    init {
        scope.launch {
            repo.observeAccounts().collectLatest { accounts ->
                reduce { it.copy(accounts = accounts) }
                ensureDefaultPlanningAccount(accounts)
            }
        }

        scope.launch {
            repo.observeIncome(accountId = null).collectLatest { income ->
                reduce { it.copy(income = income) }
            }
        }

        scope.launch {
            repo.observeRecurringMatchRules().collectLatest { rules ->
                reduce { it.copy(matchRules = rules) }
            }
        }

        scope.launch {
            repo.observeSyncState("default_planning_account_id").collectLatest { id ->
                reduce { it.copy(defaultPlanningAccountId = id) }
            }
        }
    }

    override suspend fun handleIntent(intent: IncomeIntent) {
        when (intent) {
            IncomeIntent.OpenAdd -> reduce { it.copy(showAdd = true) }
            IncomeIntent.CloseAdd -> reduce { it.copy(showAdd = false) }

            is IncomeIntent.OpenEditRule -> reduce { it.copy(editRuleIncomeId = intent.incomeId) }
            IncomeIntent.CloseEditRule -> reduce { it.copy(editRuleIncomeId = null) }

            is IncomeIntent.AddIncome -> {
                repo.addIncome(
                    accountId = intent.accountId,
                    name = intent.name,
                    amountType = intent.amountType,
                    defaultAmountCents = intent.amountCents,
                    dueDayOfMonth = intent.dueDayOfMonth,
                    active = true,
                )
                reduce { it.copy(showAdd = false) }
                emitEffect(IncomeEffect.Snackbar("Income added"))
            }

            is IncomeIntent.SaveMatchRule -> {
                repo.upsertRecurringMatchRule(
                    kind = RecurringLinkKind.INCOME,
                    recurringId = intent.incomeId,
                    keywordsCsv = intent.keywordsCsv,
                    windowDays = intent.windowDays,
                    amountToleranceCents = intent.amountToleranceCents,
                    amountToleranceBps = intent.amountToleranceBps,
                    enabled = intent.enabled,
                )
                reduce { it.copy(editRuleIncomeId = null) }
                emitEffect(IncomeEffect.Snackbar("Match rule saved"))
            }

            is IncomeIntent.DeleteMatchRule -> {
                repo.deleteRecurringMatchRule(RecurringLinkKind.INCOME, intent.incomeId)
                reduce { it.copy(editRuleIncomeId = null) }
                emitEffect(IncomeEffect.Snackbar("Match rule deleted"))
            }
        }
    }

    private suspend fun ensureDefaultPlanningAccount(accounts: List<Account>) {
        if (accounts.isEmpty()) return
        val saved = repo.getSyncState("default_planning_account_id")
        val effective = saved?.takeIf { id -> accounts.any { it.id == id } } ?: accounts.first().id
        if (effective != saved) repo.setSyncState("default_planning_account_id", effective)
        reduce { it.copy(defaultPlanningAccountId = effective) }
    }
}

data class IncomeState(
    val accounts: List<Account> = emptyList(),
    val income: List<IncomeEvent> = emptyList(),
    val matchRules: List<RecurringMatchRule> = emptyList(),

    val defaultPlanningAccountId: String? = null,

    val showAdd: Boolean = false,
    val editRuleIncomeId: String? = null,
)

sealed interface IncomeIntent {
    data object OpenAdd : IncomeIntent
    data object CloseAdd : IncomeIntent

    data class AddIncome(
        val accountId: String,
        val name: String,
        val amountType: AmountType,
        val amountCents: Long,
        val dueDayOfMonth: Int,
    ) : IncomeIntent

    data class OpenEditRule(val incomeId: String) : IncomeIntent
    data object CloseEditRule : IncomeIntent

    data class SaveMatchRule(
        val incomeId: String,
        val keywordsCsv: String?,
        val windowDays: Int,
        val amountToleranceCents: Long,
        val amountToleranceBps: Int,
        val enabled: Boolean,
    ) : IncomeIntent

    data class DeleteMatchRule(val incomeId: String) : IncomeIntent
}

sealed interface IncomeEffect {
    data class Snackbar(val message: String) : IncomeEffect
}
