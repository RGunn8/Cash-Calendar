package com.rgunn.lunchcashflow

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.database.AndroidDatabaseDriverFactory
import com.rgunn.lunchcashflow.database.DatabaseProvider
import com.rgunn.lunchcashflow.di.commonModule
import com.rgunn.lunchcashflow.di.initKoinOnce
import com.rgunn.lunchcashflow.sync.CloudSyncManager
import org.koin.dsl.module

@Composable
fun MainView() {
    val context = LocalContext.current

    // Create platform-specific DB + repo once, then boot Koin.
    // Must run before App() calls appKoin().
    remember(context) {
        val db = DatabaseProvider.create(AndroidDatabaseDriverFactory(context))
        val repo = LocalRepository(db)
        val cloudSync = CloudSyncManager(repo)

        initKoinOnce(
            commonModule(),
            module {
                single { repo }
                single { cloudSync }
            }
        )
        true
    }

    App()
}
