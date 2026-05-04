package com.rgunn.lunchcashflow

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.ui.theme.LunchCashFlowTheme
import com.rgunn.lunchcashflow.di.appKoin
import com.rgunn.lunchcashflow.sync.CloudSyncManager
import com.rgunn.lunchcashflow.ui.screens.*
import com.rgunn.lunchcashflow.ui.stores.*
import org.koin.core.parameter.parametersOf

private enum class Tab { Calendar, Planning, Accounts, Activity, Settings }


@Composable
fun App() {
    val koin = remember { appKoin() }

    val repo = remember { koin.get<LocalRepository>() }
    val cloudSync = remember { koin.get<CloudSyncManager>() }

    LaunchedEffect(Unit) {
        cloudSync.start()
    }

    // Stores (homegrown MVI, created via Koin factories)
    val calendarStore = remember { koin.get<CalendarStore>() }
    val planningStore = remember { koin.get<PlanningStore>() }
    val accountsStore = remember { koin.get<AccountsStore>() }
    val activityStore = remember { koin.get<ActivityStore>() }
    val settingsStore = remember { koin.get<SettingsStore>() }

    val accountDetailStoreFactory: (String) -> AccountDetailStore = remember {
        { accountId: String ->
            koin.get(parameters = { parametersOf(accountId) })
        }
    }
    val goalDetailStoreFactory: (String) -> GoalDetailStore = remember {
        { goalId: String ->
            koin.get(parameters = { parametersOf(goalId) })
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            calendarStore.close()
            planningStore.close()
            accountsStore.close()
            activityStore.close()
            settingsStore.close()
        }
    }

    LunchCashFlowTheme {
        var tab by remember { mutableStateOf(Tab.Calendar) }

        Scaffold(
            bottomBar = {
                BottomNavigation {
                    BottomNavigationItem(
                        selected = tab == Tab.Calendar,
                        onClick = { tab = Tab.Calendar },
                        icon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                        label = { Text("Calendar", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                    BottomNavigationItem(
                        selected = tab == Tab.Planning,
                        onClick = { tab = Tab.Planning },
                        icon = { Icon(Icons.Default.Autorenew, contentDescription = null) },
                        label = { Text("Planning", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                    BottomNavigationItem(
                        selected = tab == Tab.Accounts,
                        onClick = { tab = Tab.Accounts },
                        icon = { Icon(Icons.Default.AccountBalance, contentDescription = null) },
                        label = { Text("Accounts", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                    BottomNavigationItem(
                        selected = tab == Tab.Activity,
                        onClick = { tab = Tab.Activity },
                        icon = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null) },
                        label = { Text("Activity", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                    BottomNavigationItem(
                        selected = tab == Tab.Settings,
                        onClick = { tab = Tab.Settings },
                        icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        label = { Text("Settings", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        ) { innerPadding ->
            Box(Modifier.padding(innerPadding)) {
                when (tab) {
                    Tab.Calendar -> CalendarRoute(repo, calendarStore)
                    Tab.Planning -> PlanningRoute(planningStore)
                    Tab.Accounts -> AccountsRoute(
                        store = accountsStore,
                        accountDetailStoreFactory = accountDetailStoreFactory,
                        goalDetailStoreFactory = goalDetailStoreFactory,
                    )
                    Tab.Activity -> ActivityRoute(activityStore)
                    Tab.Settings -> SettingsRoute(settingsStore)
                }
            }
        }
    }
}
