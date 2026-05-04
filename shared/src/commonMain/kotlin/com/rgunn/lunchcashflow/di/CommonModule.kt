package com.rgunn.lunchcashflow.di

import com.rgunn.lunchcashflow.sync.CloudSyncManager
import com.rgunn.lunchcashflow.ui.stores.*
import org.koin.dsl.module

fun commonModule() = module {
    // Cloud
    single { CloudSyncManager(get()) }

    // Tab stores
    factory { CalendarStore(get()) }
    factory { PlanningStore(get()) }
    factory { AccountsStore(get()) }
    factory { ActivityStore(get()) }
    factory { SettingsStore(get(), get()) }

    // Legacy/extra screens (kept store-driven for consistency)
    factory { BillsStore(get()) }
    factory { IncomeStore(get()) }

    // Detail stores (parameterized)
    factory { (accountId: String) -> AccountDetailStore(get(), accountId) }
    factory { (goalId: String) -> GoalDetailStore(get(), goalId) }
}
