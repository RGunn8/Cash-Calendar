package com.rgunn.lunchcashflow.ui.stores

import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.model.Account
import com.rgunn.lunchcashflow.model.Goal
import com.rgunn.lunchcashflow.model.Ids
import com.rgunn.lunchcashflow.mvi.BaseStore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class AccountsStore(
    private val repo: LocalRepository,
) : BaseStore<AccountsState, AccountsIntent, AccountsEffect>(AccountsState()) {

    init {
        scope.launch {
            repo.observeAccounts().collectLatest { accounts ->
                reduce { it.copy(accounts = accounts) }
            }
        }

        scope.launch {
            repo.observeGoals().collectLatest { goals ->
                reduce { it.copy(goals = goals) }
            }
        }
    }

    override suspend fun handleIntent(intent: AccountsIntent) {
        when (intent) {
            AccountsIntent.OpenAddAccount -> reduce { it.copy(showAddAccount = true) }
            AccountsIntent.CloseAddAccount -> reduce { it.copy(showAddAccount = false) }

            AccountsIntent.OpenAddGoal -> reduce { it.copy(showAddGoal = true) }
            AccountsIntent.CloseAddGoal -> reduce { it.copy(showAddGoal = false) }

            is AccountsIntent.SelectAccount -> reduce { it.copy(selectedAccountId = intent.accountId, selectedGoalId = null) }
            is AccountsIntent.SelectGoal -> reduce { it.copy(selectedGoalId = intent.goalId, selectedAccountId = null) }

            AccountsIntent.BackToList -> reduce { it.copy(selectedAccountId = null, selectedGoalId = null) }

            is AccountsIntent.AddAccount -> {
                repo.addAccount(intent.name, intent.openingCents)
                reduce { it.copy(showAddAccount = false) }
                emitEffect(AccountsEffect.Snackbar("Account added"))
            }

            is AccountsIntent.CreateGoal -> createGoal(intent.form)

            is AccountsIntent.ShowSnackbar -> emitEffect(AccountsEffect.Snackbar(intent.message))
        }
    }

    private suspend fun createGoal(form: GoalCreateForm) {
        // Create special goal account
        val goalAccountId = repo.createAccount(
            name = form.name.ifBlank { "Goal" },
            openingBalanceCents = form.startingBalanceCents,
            includeInProjection = true,
            lunchMoneyId = null,
            idPrefix = "goal",
        )

        val goalId = Ids.newId("goal")

        repo.addGoal(
            Goal(
                id = goalId,
                goalAccountId = goalAccountId,
                fundingAccountId = form.fundingAccountId,
                startDateIso = form.startDateIso,
                scheduleType = form.scheduleType,
                dayOfWeek = form.dayOfWeek,
                dayOfMonth = form.dayOfMonth,
                mode = form.mode,
                fixedAmountCents = form.fixedAmountCents,
                targetAmountCents = form.targetAmountCents,
                targetDateIso = form.targetDateIso,
                autoStop = form.autoStop,
                active = true,
            )
        )

        reduce { it.copy(showAddGoal = false) }
        emitEffect(AccountsEffect.Snackbar("Goal created"))
    }
}

data class AccountsState(
    val accounts: List<Account> = emptyList(),
    val goals: List<Goal> = emptyList(),

    val showAddAccount: Boolean = false,
    val showAddGoal: Boolean = false,

    val selectedAccountId: String? = null,
    val selectedGoalId: String? = null,
)

sealed interface AccountsIntent {
    data object OpenAddAccount : AccountsIntent
    data object CloseAddAccount : AccountsIntent

    data object OpenAddGoal : AccountsIntent
    data object CloseAddGoal : AccountsIntent

    data class SelectAccount(val accountId: String) : AccountsIntent
    data class SelectGoal(val goalId: String) : AccountsIntent
    data object BackToList : AccountsIntent

    data class AddAccount(val name: String, val openingCents: Long) : AccountsIntent

    data class CreateGoal(val form: GoalCreateForm) : AccountsIntent

    data class ShowSnackbar(val message: String) : AccountsIntent
}

sealed interface AccountsEffect {
    data class Snackbar(val message: String) : AccountsEffect
}

/** Store-facing equivalent of the UI GoalForm. */
data class GoalCreateForm(
    val name: String,
    val startingBalanceCents: Long,
    val fundingAccountId: String,
    val startDateIso: String,
    val scheduleType: com.rgunn.lunchcashflow.model.GoalScheduleType,
    val dayOfWeek: Int?,
    val dayOfMonth: Int?,
    val mode: com.rgunn.lunchcashflow.model.GoalMode,
    val fixedAmountCents: Long?,
    val targetAmountCents: Long?,
    val targetDateIso: String?,
    val autoStop: Boolean,
)
