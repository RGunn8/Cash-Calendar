package com.rgunn.lunchcashflow.ui.stores

import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.model.Account
import com.rgunn.lunchcashflow.mvi.BaseStore
import com.rgunn.lunchcashflow.sync.CloudSyncManager
import com.rgunn.lunchcashflow.sync.LunchMoneySync
import com.rgunn.lunchcashflow.sync.SyncResult
import com.rgunn.lunchcashflow.sync.SyncResultWithAccounts
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

class SettingsStore(
    private val repo: LocalRepository,
    private val cloudSync: CloudSyncManager,
) : BaseStore<SettingsState, SettingsIntent, SettingsEffect>(SettingsState()) {

    private val lunchMoneySync = LunchMoneySync(repo)

    init {
        // One-time init / defaults
        scope.launch {
            repo.ensureDefaultScenario()
        }

        // Reactive state
        scope.launch {
            repo.observeScenarioEnabled().collectLatest { enabled ->
                reduce { it.copy(scenarioEnabled = enabled) }
            }
        }

        scope.launch {
            repo.observeAccounts().collectLatest { accounts ->
                reduce { it.copy(localAccounts = accounts) }
                ensureValidDefaultPlanningAccount(accounts)
            }
        }

        scope.launch {
            repo.observeSyncStateBoolean("calendar_show_lunchmoney_transactions", default = true)
                .collectLatest { show ->
                    reduce { it.copy(showLunchMoneyTxnsInCalendar = show) }
                }
        }

        scope.launch {
            repo.observeSyncStateBoolean("calendar_show_bills", default = true)
                .collectLatest { show ->
                    reduce { it.copy(showBillsInCalendar = show) }
                }
        }

        // Supabase status (written by CloudSyncManager)
        scope.launch {
            repo.observeSyncState("supabase_email").collectLatest { email ->
                reduce { it.copy(supabaseSignedInEmail = email?.trim()?.ifBlank { null }) }
            }
        }

        scope.launch {
            repo.observeSyncState("supabase_last_sync_status").collectLatest { st ->
                reduce { it.copy(supabaseStatus = st) }
            }
        }

        // Load initial settings
        dispatch(SettingsIntent.LoadInitial)
    }

    override suspend fun handleIntent(intent: SettingsIntent) {
        when (intent) {
            SettingsIntent.LoadInitial -> loadInitial()

            is SettingsIntent.SetScenarioEnabled -> repo.setScenarioEnabled(intent.enabled)

            is SettingsIntent.SetDefaultPlanningAccount -> {
                repo.setSyncState("default_planning_account_id", intent.accountId)
                reduce { it.copy(defaultPlanningAccountId = intent.accountId, status = "Default account saved") }
            }

            is SettingsIntent.SetShowLunchMoneyTxnsInCalendar -> {
                repo.setSyncState("calendar_show_lunchmoney_transactions", intent.show.toString())
                reduce { it.copy(status = "Calendar setting saved") }
            }

            is SettingsIntent.SetShowBillsInCalendar -> {
                repo.setSyncState("calendar_show_bills", intent.show.toString())
                reduce { it.copy(status = "Calendar setting saved") }
            }

            is SettingsIntent.UpdateSupabaseEmail -> reduce { it.copy(supabaseEmailInput = intent.email) }
            is SettingsIntent.UpdateSupabaseCode -> reduce { it.copy(supabaseCodeInput = intent.code) }

            SettingsIntent.SendSupabaseCode -> sendSupabaseCode()
            SettingsIntent.VerifySupabaseCode -> verifySupabaseCode()
            SettingsIntent.SupabaseSignOut -> supabaseSignOut()

            is SettingsIntent.ToggleSupabaseAdvanced -> reduce { it.copy(showSupabaseAdvanced = intent.show) }
            is SettingsIntent.UpdateSupabaseOverrideUrl -> reduce { it.copy(supabaseOverrideUrl = intent.url) }
            is SettingsIntent.UpdateSupabaseOverrideAnon -> reduce { it.copy(supabaseOverrideAnonKey = intent.anonKey) }
            SettingsIntent.SaveSupabaseOverride -> saveSupabaseOverride()
            SettingsIntent.ClearSupabaseOverride -> clearSupabaseOverride()

            is SettingsIntent.UpdateLunchMoneyToken -> reduce { it.copy(lunchMoneyTokenInput = intent.token) }
            is SettingsIntent.UpdateLunchMoneySyncStartDate -> reduce { it.copy(lunchMoneySyncStartDate = intent.iso) }

            is SettingsIntent.SetShowLunchMoneyTokenEditor -> reduce { it.copy(showLunchMoneyTokenEditor = intent.show, lunchMoneyTokenInput = if (intent.show) "" else it.lunchMoneyTokenInput) }
            SettingsIntent.DisconnectLunchMoney -> disconnectLunchMoney()

            SettingsIntent.SaveLunchMoneyToken -> saveLunchMoneyToken()
            SettingsIntent.SaveLunchMoneySyncStartDate -> saveLunchMoneySyncStartDate()
            SettingsIntent.RefreshLunchMoneyAccounts -> refreshLunchMoneyAccounts()
            SettingsIntent.SelectAllLunchMoneyAccounts -> selectAllLunchMoneyAccounts()
            SettingsIntent.SelectNoneLunchMoneyAccounts -> selectNoneLunchMoneyAccounts()
            is SettingsIntent.ToggleLunchMoneyAccount -> toggleLunchMoneyAccount(intent.key, intent.checked)

            SettingsIntent.SyncLunchMoneyNow -> syncLunchMoneyNow()
        }
    }

    private suspend fun loadInitial() {
        // Lunch Money
        val token = lunchMoneySync.getToken().orEmpty()
        val hasToken = token.isNotBlank()
        val lastSync = lunchMoneySync.getLastSyncIso()
        val startDate = lunchMoneySync.getSyncStartDateIso() ?: todayIso()
        val selected = lunchMoneySync.getSelectedAccountKeys()

        // Defaults
        val defaultPlanning = repo.getSyncState("default_planning_account_id")

        // Supabase (optional overrides)
        val supabaseEmail = repo.getSyncState("supabase_email")?.trim().orEmpty()
        val overrideUrl = repo.getSyncState("supabase_url").orEmpty()
        val overrideAnon = repo.getSyncState("supabase_anon_key").orEmpty()

        reduce {
            it.copy(
                lunchMoneyConnected = hasToken,
                // Never display the stored token back to the user.
                lunchMoneyTokenInput = "",
                showLunchMoneyTokenEditor = !hasToken,
                lunchMoneyLastSyncIso = lastSync,
                lunchMoneySyncStartDate = startDate,
                lunchMoneySelectedAccountKeys = selected,
                defaultPlanningAccountId = defaultPlanning,
                supabaseEmailInput = supabaseEmail,
                supabaseOverrideUrl = overrideUrl,
                supabaseOverrideAnonKey = overrideAnon,
            )
        }

        // Load LM accounts if we have a token
        if (hasToken) {
            refreshLunchMoneyAccounts()
        }

        // Ensure default planning account id is sane
        ensureValidDefaultPlanningAccount(state.value.localAccounts)
    }

    private suspend fun ensureValidDefaultPlanningAccount(accounts: List<Account>) {
        if (accounts.isEmpty()) return
        val saved = state.value.defaultPlanningAccountId ?: repo.getSyncState("default_planning_account_id")
        val exists = saved != null && accounts.any { it.id == saved }
        if (!exists) {
            val newDefault = accounts.first().id
            repo.setSyncState("default_planning_account_id", newDefault)
            reduce { it.copy(defaultPlanningAccountId = newDefault) }
        } else {
            reduce { it.copy(defaultPlanningAccountId = saved) }
        }
    }

    private fun todayIso(): String {
        val tz = TimeZone.currentSystemDefault()
        return Clock.System.todayIn(tz).toString()
    }

    private suspend fun sendSupabaseCode() {
        val email = state.value.supabaseEmailInput.trim()
        if (email.isBlank()) return

        reduce { it.copy(supabaseStatus = null) }

        runCatching { cloudSync.sendLoginCode(email) }
            .onSuccess {
                reduce { it.copy(supabaseStatus = "Sent code to $email") }
            }
            .onFailure { t ->
                reduce { s -> s.copy(supabaseStatus = t.message ?: t.toString()) }
            }
    }

    private suspend fun verifySupabaseCode() {
        val email = state.value.supabaseEmailInput.trim()
        val code = state.value.supabaseCodeInput.trim()
        if (email.isBlank() || code.isBlank()) return

        reduce { it.copy(supabaseStatus = null) }

        runCatching { cloudSync.verifyLoginCode(email, code) }
            .onSuccess {
                reduce { it.copy(supabaseStatus = "Signed in", supabaseCodeInput = "") }
            }
            .onFailure { t ->
                reduce { s -> s.copy(supabaseStatus = t.message ?: t.toString()) }
            }
    }

    private suspend fun supabaseSignOut() {
        runCatching { cloudSync.signOut() }
        reduce { it.copy(supabaseStatus = "Signed out") }
    }

    private suspend fun saveSupabaseOverride() {
        val url = state.value.supabaseOverrideUrl
        val anon = state.value.supabaseOverrideAnonKey
        if (url.isBlank() || anon.isBlank()) return

        runCatching { cloudSync.setSupabaseConfig(url, anon) }
            .onSuccess { reduce { it.copy(supabaseStatus = "Override saved") } }
            .onFailure { t -> reduce { s -> s.copy(supabaseStatus = t.message ?: t.toString()) } }
    }

    private suspend fun clearSupabaseOverride() {
        cloudSync.clearSupabaseOverride()
        reduce {
            it.copy(
                supabaseOverrideUrl = "",
                supabaseOverrideAnonKey = "",
                supabaseStatus = "Using default Supabase",
            )
        }
    }

    private suspend fun saveLunchMoneyToken() {
        val token = state.value.lunchMoneyTokenInput.trim().ifBlank { null }
        lunchMoneySync.setToken(token)

        if (state.value.lunchMoneySyncStartDate.isBlank()) {
            reduce { it.copy(lunchMoneySyncStartDate = todayIso()) }
        }

        lunchMoneySync.setSyncStartDateIso(state.value.lunchMoneySyncStartDate.trim())
        reduce {
            it.copy(
                status = if (token == null) "Token cleared" else "Token saved",
                lunchMoneyConnected = token != null,
                lunchMoneyTokenInput = "",
                showLunchMoneyTokenEditor = token == null,
            )
        }
        if (token != null) {
            refreshLunchMoneyAccounts()
        } else {
            reduce { it.copy(lunchMoneyAccounts = emptyList(), lunchMoneySelectedAccountKeys = emptySet()) }
        }
    }

    private suspend fun disconnectLunchMoney() {
        lunchMoneySync.setToken(null)
        lunchMoneySync.setSelectedAccountKeys(emptySet())
        lunchMoneySync.setSyncStartDateIso(null)
        repo.setSyncState(LunchMoneySync.KEY_LAST_SYNC_ISO, "")

        reduce {
            it.copy(
                lunchMoneyConnected = false,
                showLunchMoneyTokenEditor = true,
                lunchMoneyTokenInput = "",
                lunchMoneyAccounts = emptyList(),
                lunchMoneySelectedAccountKeys = emptySet(),
                lunchMoneyLastSyncIso = null,
                status = "Lunch Money disconnected",
            )
        }
    }

    private suspend fun saveLunchMoneySyncStartDate() {
        val start = state.value.lunchMoneySyncStartDate.trim().ifBlank { todayIso() }
        lunchMoneySync.setSyncStartDateIso(start)
        reduce { it.copy(lunchMoneySyncStartDate = start, status = "Sync start date saved") }
    }

    private suspend fun refreshLunchMoneyAccounts() {
        when (val r = lunchMoneySync.fetchAccounts()) {
            is SyncResultWithAccounts.MissingToken -> {
                reduce { it.copy(lunchMoneyAccounts = emptyList()) }
            }

            is SyncResultWithAccounts.Error -> {
                reduce { it.copy(status = r.message, lunchMoneyAccounts = emptyList()) }
            }

            is SyncResultWithAccounts.Success -> {
                val existing = lunchMoneySync.getSelectedAccountKeys()
                val selected = if (existing.isEmpty()) r.accounts.map { it.key }.toSet() else existing
                if (existing.isEmpty() && r.accounts.isNotEmpty()) {
                    lunchMoneySync.setSelectedAccountKeys(selected)
                }

                reduce {
                    it.copy(
                        lunchMoneyAccounts = r.accounts,
                        lunchMoneySelectedAccountKeys = selected,
                        status = "Loaded ${r.accounts.size} accounts",
                    )
                }
            }
        }
    }

    private suspend fun selectAllLunchMoneyAccounts() {
        val selected = state.value.lunchMoneyAccounts.map { it.key }.toSet()
        lunchMoneySync.setSelectedAccountKeys(selected)
        reduce { it.copy(lunchMoneySelectedAccountKeys = selected, status = "Selected all") }
    }

    private suspend fun selectNoneLunchMoneyAccounts() {
        lunchMoneySync.setSelectedAccountKeys(emptySet())
        reduce { it.copy(lunchMoneySelectedAccountKeys = emptySet(), status = "Selected none") }
    }

    private suspend fun toggleLunchMoneyAccount(key: String, checked: Boolean) {
        val cur = state.value.lunchMoneySelectedAccountKeys
        val next = if (checked) cur + key else cur - key
        lunchMoneySync.setSelectedAccountKeys(next)
        reduce { it.copy(lunchMoneySelectedAccountKeys = next) }
    }

    private suspend fun syncLunchMoneyNow() {
        reduce { it.copy(status = "Syncing...") }

        try {
            val start = state.value.lunchMoneySyncStartDate.trim().ifBlank { todayIso() }
            lunchMoneySync.setSyncStartDateIso(start)
            lunchMoneySync.setSelectedAccountKeys(state.value.lunchMoneySelectedAccountKeys)

            when (val r = lunchMoneySync.syncSelectedFromStartDate()) {
                is SyncResult.MissingToken -> reduce { it.copy(status = "Missing token") }
                is SyncResult.Success -> reduce {
                    it.copy(
                        lunchMoneyLastSyncIso = r.lastSyncIso,
                        status = "Synced ${r.accountsUpserted} accounts, ${r.transactionsUpserted} txns",
                    )
                }

                is SyncResult.Error -> reduce { it.copy(status = r.message) }
            }
        } catch (t: Throwable) {
            reduce { it.copy(status = "Sync error: ${t.message}") }
        }
    }
}

data class SettingsState(
    // General
    val scenarioEnabled: Boolean = true,

    // Defaults
    val localAccounts: List<Account> = emptyList(),
    val defaultPlanningAccountId: String? = null,
    val showLunchMoneyTxnsInCalendar: Boolean = true,
    val showBillsInCalendar: Boolean = true,

    // Supabase
    val supabaseSignedInEmail: String? = null,
    val supabaseEmailInput: String = "",
    val supabaseCodeInput: String = "",
    val supabaseStatus: String? = null,
    val showSupabaseAdvanced: Boolean = false,
    val supabaseOverrideUrl: String = "",
    val supabaseOverrideAnonKey: String = "",

    // Lunch Money
    val lunchMoneyConnected: Boolean = false,
    val showLunchMoneyTokenEditor: Boolean = false,
    val lunchMoneyTokenInput: String = "",
    val lunchMoneyLastSyncIso: String? = null,
    val lunchMoneySyncStartDate: String = "",
    val lunchMoneyAccounts: List<LunchMoneySync.LunchMoneyAccountChoice> = emptyList(),
    val lunchMoneySelectedAccountKeys: Set<String> = emptySet(),

    // Misc
    val status: String? = null,
)

sealed interface SettingsIntent {
    data object LoadInitial : SettingsIntent

    data class SetScenarioEnabled(val enabled: Boolean) : SettingsIntent

    data class SetDefaultPlanningAccount(val accountId: String) : SettingsIntent

    data class SetShowLunchMoneyTxnsInCalendar(val show: Boolean) : SettingsIntent
    data class SetShowBillsInCalendar(val show: Boolean) : SettingsIntent

    data class UpdateSupabaseEmail(val email: String) : SettingsIntent
    data class UpdateSupabaseCode(val code: String) : SettingsIntent
    data object SendSupabaseCode : SettingsIntent
    data object VerifySupabaseCode : SettingsIntent
    data object SupabaseSignOut : SettingsIntent

    data class ToggleSupabaseAdvanced(val show: Boolean) : SettingsIntent
    data class UpdateSupabaseOverrideUrl(val url: String) : SettingsIntent
    data class UpdateSupabaseOverrideAnon(val anonKey: String) : SettingsIntent
    data object SaveSupabaseOverride : SettingsIntent
    data object ClearSupabaseOverride : SettingsIntent

    data class UpdateLunchMoneyToken(val token: String) : SettingsIntent
    data class SetShowLunchMoneyTokenEditor(val show: Boolean) : SettingsIntent
    data object SaveLunchMoneyToken : SettingsIntent
    data object DisconnectLunchMoney : SettingsIntent

    data class UpdateLunchMoneySyncStartDate(val iso: String) : SettingsIntent
    data object SaveLunchMoneySyncStartDate : SettingsIntent

    data object RefreshLunchMoneyAccounts : SettingsIntent
    data object SelectAllLunchMoneyAccounts : SettingsIntent
    data object SelectNoneLunchMoneyAccounts : SettingsIntent
    data class ToggleLunchMoneyAccount(val key: String, val checked: Boolean) : SettingsIntent

    data object SyncLunchMoneyNow : SettingsIntent
}

sealed interface SettingsEffect
