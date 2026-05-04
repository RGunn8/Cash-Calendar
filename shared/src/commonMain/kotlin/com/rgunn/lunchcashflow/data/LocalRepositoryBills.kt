package com.rgunn.lunchcashflow.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.rgunn.lunchcashflow.db.LunchCashFlowDatabase
import com.rgunn.lunchcashflow.model.AmountType
import com.rgunn.lunchcashflow.model.Bill
import com.rgunn.lunchcashflow.model.BillOverride
import com.rgunn.lunchcashflow.model.Ids
import com.rgunn.lunchcashflow.model.ScheduleType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal class LocalRepositoryBills(private val db: LunchCashFlowDatabase) {
    // region Bills
    fun observeBills(accountId: String?): Flow<List<Bill>> {
        val q = if (accountId == null) {
            db.lunchcashflowQueries.selectAllBills()
        } else {
            db.lunchcashflowQueries.selectBillsByAccount(accountId)
        }
        return q.asFlow().mapToList(Dispatchers.Default).map { rows ->
            rows.map { r ->
                Bill(
                    id = r.id,
                    accountId = r.account_id,
                    name = r.name,
                    amountType = AmountType.valueOf(r.amount_type),
                    defaultAmountCents = r.default_amount_cents,
                    scheduleType = ScheduleType.valueOf(r.schedule_type),
                    scheduleStartDateIso = r.schedule_start_date,
                    dueDayOfWeek = r.due_day_of_week?.toInt(),
                    dueDayOfMonth = r.due_day_of_month.toInt(),
                    active = r.active != 0L,
                )
            }
        }
    }
    
    suspend fun addBill(
        accountId: String,
        name: String,
        amountType: AmountType,
        defaultAmountCents: Long,
        dueDayOfMonth: Int,
        active: Boolean,
    ) {
        // Backwards-compatible: monthly bills
        addBillWithSchedule(
            accountId = accountId,
            name = name,
            amountType = amountType,
            defaultAmountCents = defaultAmountCents,
            scheduleType = ScheduleType.MONTHLY,
            scheduleStartDateIso = null,
            dueDayOfWeek = null,
            dueDayOfMonth = dueDayOfMonth,
            active = active,
        )
    }
    
    suspend fun addBillWithSchedule(
        accountId: String,
        name: String,
        amountType: AmountType,
        defaultAmountCents: Long,
        scheduleType: ScheduleType,
        scheduleStartDateIso: String?,
        dueDayOfWeek: Int?,
        dueDayOfMonth: Int,
        active: Boolean,
    ) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.insertBill(
                id = Ids.newId("bill"),
                account_id = accountId,
                name = name,
                amount_type = amountType.name,
                default_amount_cents = defaultAmountCents,
                schedule_type = scheduleType.name,
                schedule_start_date = scheduleStartDateIso,
                due_day_of_week = dueDayOfWeek?.toLong(),
                due_day_of_month = dueDayOfMonth.toLong(),
                active = if (active) 1L else 0L,
            )
        }
    }
    
    suspend fun updateBill(bill: Bill) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.updateBill(
                account_id = bill.accountId,
                name = bill.name,
                amount_type = bill.amountType.name,
                default_amount_cents = bill.defaultAmountCents,
                schedule_type = bill.scheduleType.name,
                schedule_start_date = bill.scheduleStartDateIso,
                due_day_of_week = bill.dueDayOfWeek?.toLong(),
                due_day_of_month = bill.dueDayOfMonth.toLong(),
                active = if (bill.active) 1L else 0L,
                id = bill.id,
            )
        }
    }
    
    suspend fun deleteBill(id: String) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.deleteBill(id)
        }
    }
    
    fun observeBillOverridesInRange(startDateIso: String, endDateIso: String): Flow<List<BillOverride>> {
        return db.lunchcashflowQueries.selectBillOverridesInRange(startDateIso, endDateIso)
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows ->
                rows.map { r ->
                    BillOverride(
                        billId = r.bill_id,
                        dateIso = r.date,
                        amountCents = r.amount_cents,
                    )
                }
            }
    }
    
    suspend fun setBillOverride(billId: String, dateIso: String, amountCents: Long) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.upsertBillOverride(
                bill_id = billId,
                date = dateIso,
                amount_cents = amountCents,
            )
        }
    }
    // endregion

}
