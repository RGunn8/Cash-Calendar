package com.rgunn.lunchcashflow.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rgunn.lunchcashflow.ui.stores.AccountDetailEffect
import com.rgunn.lunchcashflow.ui.stores.AccountDetailIntent
import com.rgunn.lunchcashflow.ui.stores.AccountDetailStore
import com.rgunn.lunchcashflow.model.centsToUsdString
import com.rgunn.lunchcashflow.ui.util.DateFormat

@Composable
fun AccountDetailRoute(
    store: AccountDetailStore,
    onBack: () -> Unit,
) {
    val state by store.state.collectAsState()
    val account = state.account
    val recent = state.recentTransactions

    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(store) {
        store.effects.collect { e ->
            when (e) {
                AccountDetailEffect.NavigateBack -> onBack()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(account?.name ?: "Account", maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = { IconButton(onClick = onBack) { Text("←") } },
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            if (confirmDelete) {
                AlertDialog(
                    onDismissRequest = { confirmDelete = false },
                    title = { Text("Delete account?") },
                    text = {
                        Text(
                            "This will permanently delete the account and all associated data (transactions, bills, income, planned items, goals, links). This cannot be undone.",
                            style = MaterialTheme.typography.body2,
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                confirmDelete = false
                                store.dispatch(AccountDetailIntent.DeleteAccount)
                            },
                            colors = ButtonDefaults.buttonColors(backgroundColor = MaterialTheme.colors.error),
                        ) {
                            Text("Delete")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
                    }
                )
            }

            Text("Details", style = MaterialTheme.typography.h6)
            Spacer(Modifier.height(8.dp))

            Card(Modifier.fillMaxWidth(), elevation = 2.dp) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(account?.name ?: state.accountId, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Opening balance: ${centsToUsdString(account?.openingBalanceCents ?: 0)}")
                    Text("Include in projection: ${if (account?.includeInProjection == true) "Yes" else "No"}")
                    account?.lunchMoneyId?.let { Text("Lunch Money id: $it", style = MaterialTheme.typography.caption) }

                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Delete account", color = MaterialTheme.colors.error)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Text("Recent transactions", style = MaterialTheme.typography.h6)
            Spacer(Modifier.height(8.dp))

            if (recent.isEmpty()) {
                Text("No transactions yet", style = MaterialTheme.typography.body2)
            } else {
                LazyColumn {
                    items(recent) { t ->
                        Card(Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable { /* could open txn detail later */ }, elevation = 2.dp) {
                            Column(Modifier.padding(12.dp)) {
                                Text(t.payee ?: "(no payee)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${DateFormat.displayIso(t.dateIso)} • ${centsToUsdString(t.amountCents)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                t.notes?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, style = MaterialTheme.typography.body2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
