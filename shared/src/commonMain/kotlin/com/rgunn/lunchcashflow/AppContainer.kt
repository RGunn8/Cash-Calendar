package com.rgunn.lunchcashflow

import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.sync.CloudSyncManager

class AppContainer(
    val repo: LocalRepository,
    val cloudSync: CloudSyncManager,
)
