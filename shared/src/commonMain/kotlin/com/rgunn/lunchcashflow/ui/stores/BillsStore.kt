package com.rgunn.lunchcashflow.ui.stores

import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.model.Account
import com.rgunn.lunchcashflow.model.AmountType
import com.rgunn.lunchcashflow.model.Bill
import com.rgunn.lunchcashflow.model.RecurringLinkKind
import com.rgunn.lunchcashflow.model.RecurringMatchRule
import com.rgunn.lunchcashflow.mvi.BaseStore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class BillsStore(
    private val repo: LocalRepository,
) : BaseStore<BillsState, BillsIntent, BillsEffect>(BillsState()) {

    init {
        scope.launch {
            repo.observeAccounts().collectLatest { accounts ->
                reduce { it.copy(accounts = accounts) }
                ensureDefaultPlanningAccount(accounts)
            }
        }

        scope.launch {
            repo.observeBills(accountId = null).collectLatest { bills ->
                reduce { it.copy(bills = bills) }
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

    override suspend fun handleIntent(intent: BillsIntent) {
        when (intent) {
            BillsIntent.OpenAdd -> reduce { it.copy(showAdd = true) }
            BillsIntent.CloseAdd -> reduce { it.copy(showAdd = false) }

            is BillsIntent.OpenEditRule -> reduce { it.copy(editRuleBillId = intent.billId) }
            BillsIntent.CloseEditRule -> reduce { it.copy(editRuleBillId = null) }

            is BillsIntent.AddBill -> {
                repo.addBill(
                    accountId = intent.accountId,
                    name = intent.name,
                    amountType = intent.amountType,
                    defaultAmountCents = intent.amountCents,
                    dueDayOfMonth = intent.dueDayOfMonth,
                    active = true,
                )
                reduce { it.copy(showAdd = false) }
                emitEffect(BillsEffect.Snackbar("Bill added"))
            }

            is BillsIntent.SaveMatchRule -> {
                repo.upsertRecurringMatchRule(
                    kind = RecurringLinkKind.BILL,
                    recurringId = intent.billId,
                    keywordsCsv = intent.keywordsCsv,
                    windowDays = intent.windowDays,
                    amountToleranceCents = intent.amountToleranceCents,
                    amountToleranceBps = intent.amountToleranceBps,
                    enabled = intent.enabled,
                )
                reduce { it.copy(editRuleBillId = null) }
                emitEffect(BillsEffect.Snackbar("Match rule saved"))
            }

            is BillsIntent.DeleteMatchRule -> {
                repo.deleteRecurringMatchRule(RecurringLinkKind.BILL, intent.billId)
                reduce { it.copy(editRuleBillId = null) }
                emitEffect(BillsEffect.Snackbar("Match rule deleted"))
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

data class BillsState(
    val accounts: List<Account> = emptyList(),
    val bills: List<Bill> = emptyList(),
    val matchRules: List<RecurringMatchRule> = emptyList(),

    val defaultPlanningAccountId: String? = null,

    val showAdd: Boolean = false,
    val editRuleBillId: String? = null,
)

sealed interface BillsIntent {
    data object OpenAdd : BillsIntent
    data object CloseAdd : BillsIntent

    data class AddBill(
        val accountId: String,
        val name: String,
        val amountType: AmountType,
        val amountCents: Long,
        val dueDayOfMonth: Int,
    ) : BillsIntent

    data class OpenEditRule(val billId: String) : BillsIntent
    data object CloseEditRule : BillsIntent

    data class SaveMatchRule(
        val billId: String,
        val keywordsCsv: String?,
        val windowDays: Int,
        val amountToleranceCents: Long,
        val amountToleranceBps: Int,
        val enabled: Boolean,
    ) : BillsIntent

    data class DeleteMatchRule(val billId: String) : BillsIntent
}

sealed interface BillsEffect {
    data class Snackbar(val message: String) : BillsEffect
}
