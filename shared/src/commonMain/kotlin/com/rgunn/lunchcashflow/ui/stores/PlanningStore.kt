package com.rgunn.lunchcashflow.ui.stores

import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.model.Account
import com.rgunn.lunchcashflow.model.AmountType
import com.rgunn.lunchcashflow.model.Bill
import com.rgunn.lunchcashflow.model.IncomeEvent
import com.rgunn.lunchcashflow.model.ScheduleType
import com.rgunn.lunchcashflow.mvi.BaseStore
import com.rgunn.lunchcashflow.network.RecurringItem
import com.rgunn.lunchcashflow.sync.LunchMoneySync
import com.rgunn.lunchcashflow.sync.SyncResultWithRecurringItems
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class PlanningStore(
    private val repo: LocalRepository,
) : BaseStore<PlanningState, PlanningIntent, PlanningEffect>(PlanningState()) {

    private val lunchMoneySync = LunchMoneySync(repo)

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
            repo.observeIncome(accountId = null).collectLatest { income ->
                reduce { it.copy(income = income) }
            }
        }

        scope.launch {
            repo.observeSyncState("default_planning_account_id").collectLatest { id ->
                reduce { it.copy(defaultPlanningAccountId = id) }
            }
        }
    }

    override suspend fun handleIntent(intent: PlanningIntent) {
        when (intent) {
            PlanningIntent.OpenAddBill -> reduce { it.copy(showAddBill = true) }
            PlanningIntent.CloseAddBill -> reduce { it.copy(showAddBill = false) }
            PlanningIntent.OpenAddIncome -> reduce { it.copy(showAddIncome = true) }
            PlanningIntent.CloseAddIncome -> reduce { it.copy(showAddIncome = false) }

            is PlanningIntent.EditBill -> reduce { it.copy(editBill = intent.bill) }
            is PlanningIntent.EditIncome -> reduce { it.copy(editIncome = intent.income) }

            is PlanningIntent.CreateBillFromRecurring -> reduce { it.copy(createBillFrom = intent.item) }
            is PlanningIntent.CreateIncomeFromRecurring -> reduce { it.copy(createIncomeFrom = intent.item) }
            PlanningIntent.ClearCreateFromRecurring -> reduce { it.copy(createBillFrom = null, createIncomeFrom = null) }

            PlanningIntent.LoadLunchMoneyRecurring -> loadLunchMoneyRecurring()

            is PlanningIntent.AddBillWithSchedule -> addBill(intent)
            is PlanningIntent.AddIncomeWithSchedule -> addIncome(intent)
            is PlanningIntent.UpdateBill -> updateBill(intent.bill)
            is PlanningIntent.UpdateIncome -> updateIncome(intent.income)
            is PlanningIntent.DeleteBill -> deleteBill(intent.billId)
            is PlanningIntent.DeleteIncome -> deleteIncome(intent.incomeId)

            is PlanningIntent.ShowSnackbar -> emitEffect(PlanningEffect.Snackbar(intent.message))
        }
    }

    private suspend fun ensureDefaultPlanningAccount(accounts: List<Account>) {
        if (accounts.isEmpty()) return
        val saved = repo.getSyncState("default_planning_account_id")
        val effective = saved?.takeIf { id -> accounts.any { it.id == id } } ?: accounts.first().id
        if (effective != saved) {
            repo.setSyncState("default_planning_account_id", effective)
        }
        reduce { it.copy(defaultPlanningAccountId = effective) }
    }

    private suspend fun loadLunchMoneyRecurring() {
        reduce { it.copy(lmStatus = "Loading...") }
        when (val r = lunchMoneySync.fetchRecurringItems()) {
            is SyncResultWithRecurringItems.MissingToken -> {
                reduce { it.copy(lmRecurring = emptyList(), lmStatus = "Missing token (set it in Settings)") }
            }
            is SyncResultWithRecurringItems.Error -> {
                reduce { it.copy(lmRecurring = emptyList(), lmStatus = r.message) }
            }
            is SyncResultWithRecurringItems.Success -> {
                reduce {
                    it.copy(
                        lmRecurring = r.items.sortedBy { it.payee.lowercase() },
                        lmStatus = "Loaded ${r.items.size} items",
                    )
                }
            }
        }
    }

    private suspend fun addBill(i: PlanningIntent.AddBillWithSchedule) {
        repo.addBillWithSchedule(
            accountId = i.accountId,
            name = i.name,
            amountType = i.amountType,
            defaultAmountCents = i.amountCents,
            scheduleType = i.scheduleType,
            scheduleStartDateIso = i.scheduleStartDateIso,
            dueDayOfWeek = i.dueDayOfWeek,
            dueDayOfMonth = i.dueDayOfMonth,
            active = true,
        )
        reduce { it.copy(showAddBill = false, editBill = null, createBillFrom = null) }
        emitEffect(PlanningEffect.Snackbar("Bill saved"))
    }

    private suspend fun addIncome(i: PlanningIntent.AddIncomeWithSchedule) {
        repo.addIncomeWithSchedule(
            accountId = i.accountId,
            name = i.name,
            amountType = i.amountType,
            defaultAmountCents = i.amountCents,
            scheduleType = i.scheduleType,
            scheduleStartDateIso = i.scheduleStartDateIso,
            dueDayOfWeek = i.dueDayOfWeek,
            dueDayOfMonth = i.dueDayOfMonth,
            active = true,
        )
        reduce { it.copy(showAddIncome = false, editIncome = null, createIncomeFrom = null) }
        emitEffect(PlanningEffect.Snackbar("Income saved"))
    }

    private suspend fun updateBill(bill: Bill) {
        repo.updateBill(bill)
        reduce { it.copy(editBill = null) }
        emitEffect(PlanningEffect.Snackbar("Bill saved"))
    }

    private suspend fun updateIncome(income: IncomeEvent) {
        repo.updateIncome(income)
        reduce { it.copy(editIncome = null) }
        emitEffect(PlanningEffect.Snackbar("Income saved"))
    }

    private suspend fun deleteBill(id: String) {
        repo.deleteBill(id)
        reduce { it.copy(editBill = null) }
        emitEffect(PlanningEffect.Snackbar("Bill deleted"))
    }

    private suspend fun deleteIncome(id: String) {
        repo.deleteIncome(id)
        reduce { it.copy(editIncome = null) }
        emitEffect(PlanningEffect.Snackbar("Income deleted"))
    }
}

data class PlanningState(
    val accounts: List<Account> = emptyList(),
    val bills: List<Bill> = emptyList(),
    val income: List<IncomeEvent> = emptyList(),

    val defaultPlanningAccountId: String? = null,

    val showAddBill: Boolean = false,
    val showAddIncome: Boolean = false,
    val editBill: Bill? = null,
    val editIncome: IncomeEvent? = null,

    val lmRecurring: List<RecurringItem> = emptyList(),
    val lmStatus: String? = null,

    val createBillFrom: RecurringItem? = null,
    val createIncomeFrom: RecurringItem? = null,
)

sealed interface PlanningIntent {
    data object OpenAddBill : PlanningIntent
    data object CloseAddBill : PlanningIntent
    data object OpenAddIncome : PlanningIntent
    data object CloseAddIncome : PlanningIntent

    data class EditBill(val bill: Bill?) : PlanningIntent
    data class EditIncome(val income: IncomeEvent?) : PlanningIntent

    data object LoadLunchMoneyRecurring : PlanningIntent

    data class CreateBillFromRecurring(val item: RecurringItem) : PlanningIntent
    data class CreateIncomeFromRecurring(val item: RecurringItem) : PlanningIntent
    data object ClearCreateFromRecurring : PlanningIntent

    data class AddBillWithSchedule(
        val accountId: String,
        val name: String,
        val amountType: AmountType,
        val amountCents: Long,
        val scheduleType: ScheduleType,
        val scheduleStartDateIso: String?,
        val dueDayOfWeek: Int?,
        val dueDayOfMonth: Int,
    ) : PlanningIntent

    data class AddIncomeWithSchedule(
        val accountId: String,
        val name: String,
        val amountType: AmountType,
        val amountCents: Long,
        val scheduleType: ScheduleType,
        val scheduleStartDateIso: String?,
        val dueDayOfWeek: Int?,
        val dueDayOfMonth: Int,
    ) : PlanningIntent

    data class UpdateBill(val bill: Bill) : PlanningIntent
    data class UpdateIncome(val income: IncomeEvent) : PlanningIntent
    data class DeleteBill(val billId: String) : PlanningIntent
    data class DeleteIncome(val incomeId: String) : PlanningIntent

    data class ShowSnackbar(val message: String) : PlanningIntent
}

sealed interface PlanningEffect {
    data class Snackbar(val message: String) : PlanningEffect
}
