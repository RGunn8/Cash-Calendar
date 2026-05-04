package com.rgunn.lunchcashflow.ui.stores

import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.goals.GoalPlanner
import com.rgunn.lunchcashflow.model.Account
import com.rgunn.lunchcashflow.model.Goal
import com.rgunn.lunchcashflow.model.GoalMode
import com.rgunn.lunchcashflow.model.GoalPaymentOverride
import com.rgunn.lunchcashflow.model.Transaction
import com.rgunn.lunchcashflow.mvi.BaseStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

class GoalDetailStore(
    private val repo: LocalRepository,
    private val goalId: String,
) : BaseStore<GoalDetailState, GoalDetailIntent, GoalDetailEffect>(GoalDetailState(goalId = goalId)) {

    private var txnsJob: Job? = null
    private var overridesJob: Job? = null

    init {
        scope.launch {
            repo.observeAccounts().collectLatest { accounts ->
                reduce { it.copy(accounts = accounts) }
                recomputeDerived()
            }
        }

        scope.launch {
            repo.observeGoals().collectLatest { goals ->
                val goal = goals.firstOrNull { it.id == goalId }
                reduce { it.copy(goals = goals, goal = goal) }
                restartGoalDependentCollectors(goal)
                recomputeDerived()
            }
        }
    }

    override suspend fun handleIntent(intent: GoalDetailIntent) {
        when (intent) {
            is GoalDetailIntent.SavePaymentOverride -> savePaymentOverride(intent.dateIso, intent.newAmountCents, intent.defaultAmountCents)
            is GoalDetailIntent.ClearPaymentOverride -> repo.deleteGoalPaymentOverride(goalId, intent.dateIso)

            is GoalDetailIntent.SpendFromGoal -> {
                val goal = state.value.goal ?: return
                repo.addManualTransaction(
                    accountId = goal.goalAccountId,
                    dateIso = intent.dateIso,
                    amountCents = -kotlin.math.abs(intent.amountCents),
                    payee = intent.payee,
                    notes = intent.notes,
                )
                emitEffect(GoalDetailEffect.Snackbar("Spent from goal"))
            }

            is GoalDetailIntent.AddFundsToGoal -> {
                val goal = state.value.goal ?: return
                repo.addManualTransaction(
                    accountId = goal.goalAccountId,
                    dateIso = intent.dateIso,
                    amountCents = kotlin.math.abs(intent.amountCents),
                    payee = intent.payee,
                    notes = intent.notes,
                )
                emitEffect(GoalDetailEffect.Snackbar("Added funds"))
            }

            is GoalDetailIntent.SaveGoalEdits -> {
                // Update goal account (name/opening) and goal definition
                intent.updatedGoalAccount?.let { repo.updateAccount(it) }
                repo.updateGoal(intent.updatedGoal)
                emitEffect(GoalDetailEffect.Snackbar("Goal saved"))
            }
        }
    }

    private suspend fun savePaymentOverride(dateIso: String, newAmountCents: Long, defaultAmountCents: Long) {
        if (newAmountCents == defaultAmountCents) {
            repo.deleteGoalPaymentOverride(goalId, dateIso)
        } else {
            repo.setGoalPaymentOverride(goalId, dateIso, newAmountCents)
        }
    }

    private fun restartGoalDependentCollectors(goal: Goal?) {
        txnsJob?.cancel()
        overridesJob?.cancel()

        if (goal == null) {
            reduce { it.copy(transactionsOnGoalAccount = emptyList(), overridesAll = emptyList()) }
            return
        }

        val start = parseDateOrToday(goal.startDateIso)
        val today = todayLocalDate()

        txnsJob = scope.launch {
            repo.observeTransactionsInRange(
                startDateIso = start.toString(),
                endDateIso = today.toString(),
                accountId = goal.goalAccountId,
            ).collectLatest { txns ->
                reduce { it.copy(transactionsOnGoalAccount = txns) }
                recomputeDerived()
            }
        }

        val horizonEnd = horizonEnd(goal, today)
        val upcomingStart = maxOf(today, start)

        overridesJob = scope.launch {
            repo.observeGoalPaymentOverridesInRange(
                startDateIso = upcomingStart.toString(),
                endDateIso = horizonEnd.toString(),
            ).collectLatest { overrides ->
                reduce { it.copy(overridesAll = overrides) }
                recomputeDerived()
            }
        }
    }

    private fun recomputeDerived() {
        val s = state.value
        val goal = s.goal

        if (goal == null) {
            reduce {
                it.copy(
                    goalAccount = null,
                    fundingAccount = null,
                    goalCurrentBalanceCents = 0L,
                    horizonEnd = null,
                    upcomingStart = null,
                    defaultAmountByDate = emptyMap(),
                    overrideByDate = emptyMap(),
                    plannedAmountByDate = emptyMap(),
                    rows = emptyList(),
                )
            }
            return
        }

        val today = todayLocalDate()
        val start = parseDateOrToday(goal.startDateIso)

        val goalAccount = s.accounts.firstOrNull { it.id == goal.goalAccountId }
        val fundingAccount = s.accounts.firstOrNull { it.id == goal.fundingAccountId }

        val opening = goalAccount?.openingBalanceCents ?: 0L
        val currentBalance = opening + s.transactionsOnGoalAccount.sumOf { it.amountCents }

        val horizonEnd = horizonEnd(goal, today)
        val upcomingStart = maxOf(today, start)

        val overridesForGoal = s.overridesAll.filter { it.goalId == goalId }
        val overrideByDate = overridesForGoal.associate { it.dateIso to it.amountCents }

        val occurrences = GoalPlanner.occurrencesInRange(goal, upcomingStart, horizonEnd)

        val defaultAmountByDate: Map<String, Long> = buildDefaultAmountByDate(goal, occurrences, currentBalance)
        val plannedAmountByDate: Map<String, Long> = defaultAmountByDate.mapValues { (iso, def) -> overrideByDate[iso] ?: def }

        val rows = buildRows(goal, occurrences, defaultAmountByDate, plannedAmountByDate, currentBalance)

        reduce {
            it.copy(
                goalAccount = goalAccount,
                fundingAccount = fundingAccount,
                goalCurrentBalanceCents = currentBalance,
                horizonEnd = horizonEnd,
                upcomingStart = upcomingStart,
                defaultAmountByDate = defaultAmountByDate,
                overrideByDate = overrideByDate,
                plannedAmountByDate = plannedAmountByDate,
                rows = rows,
            )
        }
    }

    private fun buildDefaultAmountByDate(goal: Goal, occurrences: List<LocalDate>, currentBalanceCents: Long): Map<String, Long> {
        val out = LinkedHashMap<String, Long>()
        return when (goal.mode) {
            GoalMode.FIXED -> {
                val amt = (goal.fixedAmountCents ?: 0L).coerceAtLeast(0L)
                for (d in occurrences) out[d.toString()] = amt
                out
            }

            GoalMode.TARGET -> {
                val target = (goal.targetAmountCents ?: 0L).coerceAtLeast(0L)
                val remainingTotal = (target - currentBalanceCents).coerceAtLeast(0L)
                val n = occurrences.size
                val per = if (n > 0) ((remainingTotal + n - 1) / n.toLong()) else 0L
                for (d in occurrences) out[d.toString()] = per
                out
            }
        }
    }

    private fun buildRows(
        goal: Goal,
        occurrences: List<LocalDate>,
        defaultAmountByDate: Map<String, Long>,
        plannedAmountByDate: Map<String, Long>,
        startingBalanceCents: Long,
    ): List<GoalScheduleRowVm> {
        var running = startingBalanceCents
        val target = (goal.targetAmountCents ?: 0L).coerceAtLeast(0L)

        val out = ArrayList<GoalScheduleRowVm>(occurrences.size)

        for (d in occurrences) {
            val iso = d.toString()
            val def = defaultAmountByDate[iso] ?: 0L
            val used = plannedAmountByDate[iso] ?: def
            val delta = used - def

            if (goal.mode == GoalMode.TARGET && goal.autoStop && running >= target) break

            running += used
            out += GoalScheduleRowVm(
                dateIso = iso,
                defaultAmountCents = def,
                plannedAmountCents = used,
                deltaCents = delta,
                projectedBalanceAfterCents = running,
            )

            if (goal.mode == GoalMode.TARGET && goal.autoStop && running >= target) break
        }

        return out
    }

    private fun horizonEnd(goal: Goal, today: LocalDate): LocalDate {
        return when (goal.mode) {
            GoalMode.TARGET -> {
                goal.targetDateIso
                    ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    ?: plusDays(today, 180)
            }
            GoalMode.FIXED -> plusDays(today, 365)
        }
    }

    private fun plusDays(date: LocalDate, days: Int): LocalDate {
        return LocalDate.fromEpochDays(date.toEpochDays() + days)
    }

    private fun parseDateOrToday(iso: String): LocalDate {
        return runCatching { LocalDate.parse(iso) }.getOrNull() ?: todayLocalDate()
    }

    private fun todayLocalDate(): LocalDate {
        return Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    }
}

data class GoalDetailState(
    val goalId: String,
    val accounts: List<Account> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val goal: Goal? = null,

    val goalAccount: Account? = null,
    val fundingAccount: Account? = null,

    val transactionsOnGoalAccount: List<Transaction> = emptyList(),
    val overridesAll: List<GoalPaymentOverride> = emptyList(),

    val goalCurrentBalanceCents: Long = 0L,
    val upcomingStart: LocalDate? = null,
    val horizonEnd: LocalDate? = null,

    val defaultAmountByDate: Map<String, Long> = emptyMap(),
    val overrideByDate: Map<String, Long> = emptyMap(),
    val plannedAmountByDate: Map<String, Long> = emptyMap(),
    val rows: List<GoalScheduleRowVm> = emptyList(),
)

/** Store-facing schedule row view model. */
data class GoalScheduleRowVm(
    val dateIso: String,
    val defaultAmountCents: Long,
    val plannedAmountCents: Long,
    val deltaCents: Long,
    val projectedBalanceAfterCents: Long,
)

sealed interface GoalDetailIntent {
    data class SavePaymentOverride(val dateIso: String, val newAmountCents: Long, val defaultAmountCents: Long) : GoalDetailIntent
    data class ClearPaymentOverride(val dateIso: String) : GoalDetailIntent

    data class SpendFromGoal(val dateIso: String, val amountCents: Long, val payee: String?, val notes: String?) : GoalDetailIntent
    data class AddFundsToGoal(val dateIso: String, val amountCents: Long, val payee: String?, val notes: String?) : GoalDetailIntent

    data class SaveGoalEdits(val updatedGoal: Goal, val updatedGoalAccount: Account?) : GoalDetailIntent
}

sealed interface GoalDetailEffect {
    data class Snackbar(val message: String) : GoalDetailEffect
}
