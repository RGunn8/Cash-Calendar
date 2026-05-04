package com.rgunn.lunchcashflow

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.database.DatabaseProvider
import com.rgunn.lunchcashflow.database.IosDatabaseDriverFactory
import com.rgunn.lunchcashflow.di.commonModule
import com.rgunn.lunchcashflow.di.initKoinOnce
import com.rgunn.lunchcashflow.sync.CloudSyncManager
import org.koin.dsl.module

fun MainViewController() = ComposeUIViewController {
    // Create platform-specific DB + repo once, then boot Koin.
    // Must run before App() calls appKoin().
    remember {
        val db = DatabaseProvider.create(IosDatabaseDriverFactory())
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
