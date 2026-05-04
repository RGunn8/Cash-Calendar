package com.rgunn.lunchcashflow

import androidx.compose.desktop.ui.tooling.preview.Preview
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.database.DatabaseProvider
import com.rgunn.lunchcashflow.database.DesktopDatabaseDriverFactory
import com.rgunn.lunchcashflow.di.commonModule
import com.rgunn.lunchcashflow.di.initKoinOnce
import com.rgunn.lunchcashflow.sync.CloudSyncManager
import org.koin.dsl.module

@Composable
fun MainView() {
    // Create platform-specific DB + repo once, then boot Koin.
    // Must run before App() calls appKoin().
    remember {
        val db = DatabaseProvider.create(DesktopDatabaseDriverFactory())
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

@Preview
@Composable
fun AppPreview() {
    MainView()
}
