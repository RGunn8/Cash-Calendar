package com.rgunn.lunchcashflow.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.Checkbox
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Switch
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rgunn.lunchcashflow.sync.LunchMoneySync
import com.rgunn.lunchcashflow.ui.stores.SettingsIntent
import com.rgunn.lunchcashflow.FeatureFlags
import com.rgunn.lunchcashflow.ui.stores.SettingsStore

@Composable
fun SettingsRoute(store: SettingsStore) {
    val state by store.state.collectAsState()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.h5, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(12.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Enable What-if", maxLines = 1, overflow = TextOverflow.Ellipsis)
            Switch(
                checked = state.scenarioEnabled,
                onCheckedChange = { store.dispatch(SettingsIntent.SetScenarioEnabled(it)) },
            )
        }

        Spacer(Modifier.height(16.dp))
        Text("Defaults", style = MaterialTheme.typography.h6)
        Spacer(Modifier.height(8.dp))

        if (state.localAccounts.isEmpty()) {
            Text("Create an account to set defaults.", style = MaterialTheme.typography.body2)
        } else {
            var expanded by remember { mutableStateOf(false) }
            val label = state.localAccounts
                .firstOrNull { it.id == state.defaultPlanningAccountId }
                ?.name
                ?: "Account"

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Default account for new Bills/Income", maxLines = 1, overflow = TextOverflow.Ellipsis)

                Box {
                    OutlinedButton(onClick = { expanded = true }) {
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        state.localAccounts.sortedBy { it.name.lowercase() }.forEach { a ->
                            DropdownMenuItem(
                                onClick = {
                                    expanded = false
                                    store.dispatch(SettingsIntent.SetDefaultPlanningAccount(a.id))
                                }
                            ) { Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (FeatureFlags.LUNCH_MONEY_UI_ENABLED) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Show Lunch Money transactions in Calendar", maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            "Turn off if you prefer entering transactions manually.",
                            style = MaterialTheme.typography.caption,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Switch(
                        checked = state.showLunchMoneyTxnsInCalendar,
                        onCheckedChange = { checked ->
                            store.dispatch(SettingsIntent.SetShowLunchMoneyTxnsInCalendar(checked))
                        }
                    )
                }

                Spacer(Modifier.height(12.dp))
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Show bills/subscriptions in Calendar", maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "Shows upcoming bill markers and a read-only bill list in day details.",
                        style = MaterialTheme.typography.caption,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Switch(
                    checked = state.showBillsInCalendar,
                    onCheckedChange = { checked ->
                        store.dispatch(SettingsIntent.SetShowBillsInCalendar(checked))
                    }
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("Cloud Sync (Supabase)", style = MaterialTheme.typography.h6)
        Spacer(Modifier.height(8.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Signed in: ${state.supabaseSignedInEmail ?: "Not signed in"}",
                style = MaterialTheme.typography.caption,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (state.supabaseSignedInEmail != null) {
                OutlinedButton(onClick = { store.dispatch(SettingsIntent.SupabaseSignOut) }) {
                    Text("Sign out")
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = state.supabaseEmailInput,
            onValueChange = { store.dispatch(SettingsIntent.UpdateSupabaseEmail(it)) },
            label = { Text("Email") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = state.supabaseSignedInEmail == null,
        )

        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { store.dispatch(SettingsIntent.SendSupabaseCode) },
            enabled = state.supabaseSignedInEmail == null && state.supabaseEmailInput.isNotBlank(),
        ) { Text("Send code") }

        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = state.supabaseCodeInput,
            onValueChange = { store.dispatch(SettingsIntent.UpdateSupabaseCode(it)) },
            label = { Text("Email code") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = state.supabaseSignedInEmail == null,
        )

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { store.dispatch(SettingsIntent.VerifySupabaseCode) },
            enabled = state.supabaseSignedInEmail == null &&
                state.supabaseEmailInput.isNotBlank() &&
                state.supabaseCodeInput.isNotBlank(),
        ) { Text("Verify") }

        Spacer(Modifier.height(8.dp))
        TextButton(onClick = { store.dispatch(SettingsIntent.ToggleSupabaseAdvanced(!state.showSupabaseAdvanced)) }) {
            Text(if (state.showSupabaseAdvanced) "Hide advanced" else "Advanced")
        }

        if (state.showSupabaseAdvanced) {
            Text(
                "Optional: override the default Supabase project (for dev/testing).",
                style = MaterialTheme.typography.caption,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = state.supabaseOverrideUrl,
                onValueChange = { store.dispatch(SettingsIntent.UpdateSupabaseOverrideUrl(it)) },
                label = { Text("Override Supabase URL") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = state.supabaseOverrideAnonKey,
                onValueChange = { store.dispatch(SettingsIntent.UpdateSupabaseOverrideAnon(it)) },
                label = { Text("Override anon key") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { store.dispatch(SettingsIntent.SaveSupabaseOverride) },
                    enabled = state.supabaseOverrideUrl.isNotBlank() && state.supabaseOverrideAnonKey.isNotBlank(),
                ) { Text("Save override") }

                OutlinedButton(
                    onClick = { store.dispatch(SettingsIntent.ClearSupabaseOverride) },
                ) { Text("Use default") }
            }
        }

        state.supabaseStatus?.takeIf { it.isNotBlank() }?.let { status ->
            Spacer(Modifier.height(8.dp))
            Text(status, style = MaterialTheme.typography.caption)
        }

        if (FeatureFlags.LUNCH_MONEY_UI_ENABLED) {
            Spacer(Modifier.height(16.dp))
            Text("Lunch Money", style = MaterialTheme.typography.h6)
            Spacer(Modifier.height(8.dp))

            if (state.lunchMoneyConnected && !state.showLunchMoneyTokenEditor) {
                Text(
                    "Connected (token saved)",
                    style = MaterialTheme.typography.caption,
                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { store.dispatch(SettingsIntent.SetShowLunchMoneyTokenEditor(true)) }) {
                        Text("Replace token")
                    }
                    OutlinedButton(onClick = { store.dispatch(SettingsIntent.DisconnectLunchMoney) }) {
                        Text("Disconnect", color = MaterialTheme.colors.error)
                    }
                    OutlinedButton(onClick = { store.dispatch(SettingsIntent.RefreshLunchMoneyAccounts) }) {
                        Text("Refresh accounts")
                    }
                }
            } else {
                Text(
                    "Paste your Lunch Money API token. It will be saved, but not shown again.",
                    style = MaterialTheme.typography.caption,
                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = state.lunchMoneyTokenInput,
                    onValueChange = { store.dispatch(SettingsIntent.UpdateLunchMoneyToken(it)) },
                    label = { Text("API Token") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { store.dispatch(SettingsIntent.SaveLunchMoneyToken) },
                        enabled = state.lunchMoneyTokenInput.isNotBlank(),
                    ) { Text("Save token") }

                    if (state.lunchMoneyConnected) {
                        OutlinedButton(onClick = { store.dispatch(SettingsIntent.SetShowLunchMoneyTokenEditor(false)) }) {
                            Text("Cancel")
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = state.lunchMoneySyncStartDate,
                onValueChange = { store.dispatch(SettingsIntent.UpdateLunchMoneySyncStartDate(it)) },
                label = { Text("Sync start date (YYYY-MM-DD)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = state.lunchMoneyConnected,
            )

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { store.dispatch(SettingsIntent.SaveLunchMoneySyncStartDate) },
                    enabled = state.lunchMoneyConnected,
                ) { Text("Save start date") }

                Text(
                    "Default: today",
                    style = MaterialTheme.typography.caption,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
            }

            Spacer(Modifier.height(16.dp))
            Text("Accounts to sync", style = MaterialTheme.typography.subtitle1)

            if (!state.lunchMoneyConnected) {
                Text("Connect Lunch Money to load accounts.", style = MaterialTheme.typography.body2)
            } else if (state.lunchMoneyAccounts.isEmpty()) {
                Text("No accounts loaded yet.", style = MaterialTheme.typography.body2)
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { store.dispatch(SettingsIntent.SelectAllLunchMoneyAccounts) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Select all", maxLines = 1, overflow = TextOverflow.Ellipsis) }

                    OutlinedButton(
                        onClick = { store.dispatch(SettingsIntent.SelectNoneLunchMoneyAccounts) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Select none", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }

                Spacer(Modifier.height(8.dp))

                val assets = state.lunchMoneyAccounts.filter { it.kind == LunchMoneySync.LunchMoneyAccountChoice.Kind.ASSET }
                val plaid = state.lunchMoneyAccounts.filter { it.kind == LunchMoneySync.LunchMoneyAccountChoice.Kind.PLAID }

                if (assets.isNotEmpty()) {
                    Text("Manual assets", style = MaterialTheme.typography.caption)
                    assets.forEach { row ->
                        AccountChoiceRow(row, state.lunchMoneySelectedAccountKeys) { key, checked ->
                            store.dispatch(SettingsIntent.ToggleLunchMoneyAccount(key, checked))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                if (plaid.isNotEmpty()) {
                    Text("Plaid accounts", style = MaterialTheme.typography.caption)
                    plaid.forEach { row ->
                        AccountChoiceRow(row, state.lunchMoneySelectedAccountKeys) { key, checked ->
                            store.dispatch(SettingsIntent.ToggleLunchMoneyAccount(key, checked))
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { store.dispatch(SettingsIntent.SyncLunchMoneyNow) },
                enabled = state.lunchMoneyConnected,
            ) { Text("Sync now") }

            Spacer(Modifier.height(8.dp))
            Text("Last sync: ${state.lunchMoneyLastSyncIso ?: "—"}")
        }

        state.status?.let {
            Spacer(Modifier.height(8.dp))
            Text(it)
        }

        Spacer(Modifier.height(24.dp))
        Text("Notes", style = MaterialTheme.typography.h6)
        Text("Lunch Money token is stored locally in the app database. It is intentionally not displayed after saving.")
    }
}

@Composable
private fun AccountChoiceRow(
    row: LunchMoneySync.LunchMoneyAccountChoice,
    selectedKeys: Set<String>,
    onChange: (key: String, checked: Boolean) -> Unit,
) {
    val checked = row.key in selectedKeys
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onChange(row.key, it) })
        Column(Modifier.padding(start = 8.dp)) {
            Text(row.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(row.key, style = MaterialTheme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
