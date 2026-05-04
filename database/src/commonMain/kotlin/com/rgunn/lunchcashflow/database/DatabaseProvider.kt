package com.rgunn.lunchcashflow.database

import app.cash.sqldelight.db.SqlDriver
import com.rgunn.lunchcashflow.db.LunchCashFlowDatabase

object DatabaseProvider {
    fun create(driverFactory: DatabaseDriverFactory, name: String = "lunchcashflow.db"): LunchCashFlowDatabase {
        val driver: SqlDriver = driverFactory.createDriver(LunchCashFlowDatabase.Schema, name)
        DatabaseMaintenance.ensure(driver)
        return LunchCashFlowDatabase(driver)
    }
}
