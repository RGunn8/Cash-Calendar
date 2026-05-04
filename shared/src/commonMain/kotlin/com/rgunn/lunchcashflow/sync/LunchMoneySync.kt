package com.rgunn.lunchcashflow.sync

import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.network.*
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

class LunchMoneySync(
    private val repo: LocalRepository,
) {
    companion object {
        const val KEY_TOKEN = "lunchmoney_token"
        const val KEY_LAST_SYNC_ISO = "lunchmoney_last_sync_iso"

        // Comma-separated list of Lunch Money account keys the user wants to sync.
        // - Assets: "<assetId>" (e.g. "123")
        // - Plaid:  "plaid_<plaidAccountId>" (e.g. "plaid_89")
        const val KEY_SELECTED_ACCOUNT_KEYS = "lunchmoney_selected_account_keys"

        // Backwards compat (older builds stored only asset ids)
        const val KEY_SELECTED_ASSET_IDS_OLD = "lunchmoney_selected_asset_ids"

        // YYYY-MM-DD
        const val KEY_SYNC_START_DATE = "lunchmoney_sync_start_date"
    }

    data class LunchMoneyAccountChoice(
        val key: String,              // stored in selection + used as accounts.lunchmoney_id
        val displayName: String,
        val balanceCents: Long,
        val kind: Kind,
    ) {
        enum class Kind { ASSET, PLAID }
    }

    suspend fun setToken(token: String?) {
        repo.setSyncState(KEY_TOKEN, token.orEmpty())
    }

    suspend fun getToken(): String? {
        val t = repo.getSyncState(KEY_TOKEN)?.trim().orEmpty()
        return t.ifBlank { null }
    }

    suspend fun getLastSyncIso(): String? = repo.getSyncState(KEY_LAST_SYNC_ISO)

    suspend fun getSyncStartDateIso(): String? {
        return repo.getSyncState(KEY_SYNC_START_DATE)?.trim()?.ifBlank { null }
    }

    suspend fun setSyncStartDateIso(dateIso: String?) {
        repo.setSyncState(KEY_SYNC_START_DATE, dateIso.orEmpty())
    }

    suspend fun getSelectedAccountKeys(): Set<String> {
        val raw = repo.getSyncState(KEY_SELECTED_ACCOUNT_KEYS)?.trim().orEmpty()
        if (raw.isNotBlank()) {
            return raw.split(',').mapNotNull { it.trim().ifBlank { null } }.toSet()
        }

        // Backwards-compat: migrate old key
        val old = repo.getSyncState(KEY_SELECTED_ASSET_IDS_OLD)?.trim().orEmpty()
        if (old.isBlank()) return emptySet()
        val migrated = old.split(',').mapNotNull { it.trim().ifBlank { null } }.toSet()
        setSelectedAccountKeys(migrated)
        return migrated
    }

    suspend fun setSelectedAccountKeys(keys: Set<String>) {
        val value = keys.toList().sorted().joinToString(",")
        repo.setSyncState(KEY_SELECTED_ACCOUNT_KEYS, value)
    }

    suspend fun fetchAccounts(): SyncResultWithAccounts {
        val token = getToken() ?: return SyncResultWithAccounts.MissingToken
        val api = LunchMoneyApi(token = token)

        return try {
            val assets = api.getAssets().assets
            val plaid = api.getPlaidAccounts().plaidAccounts

            val choices = buildList {
                assets.forEach { a ->
                    val id = a.id.toString()
                    val name = a.displayName ?: a.name ?: "Asset $id"
                    add(
                        LunchMoneyAccountChoice(
                            key = id,
                            displayName = name,
                            balanceCents = amountStringToCents(a.balance ?: "0"),
                            kind = LunchMoneyAccountChoice.Kind.ASSET,
                        )
                    )
                }

                plaid.forEach { p ->
                    val id = p.id.toString()
                    val name = p.displayName.ifBlank { "${p.institutionName} ${p.name}" }
                    add(
                        LunchMoneyAccountChoice(
                            key = "plaid_$id",
                            displayName = name,
                            balanceCents = amountStringToCents(p.balance),
                            kind = LunchMoneyAccountChoice.Kind.PLAID,
                        )
                    )
                }
            }.sortedBy { it.displayName.lowercase() }

            SyncResultWithAccounts.Success(choices)
        } catch (t: Throwable) {
            SyncResultWithAccounts.Error(t.message ?: t.toString())
        }
    }

    suspend fun fetchRecurringItems(): SyncResultWithRecurringItems {
        val token = getToken() ?: return SyncResultWithRecurringItems.MissingToken
        val api = LunchMoneyApi(token = token)

        return try {
            val tz = TimeZone.currentSystemDefault()
            val today = Clock.System.todayIn(tz)
            val startMonth = kotlinx.datetime.LocalDate(today.year, today.monthNumber, 1)

            // Fetch a multi-month window so we include items that occur less frequently than monthly.
            // (Lunch Money returns the expected set per month.)
            val endMonthExclusive = kotlinx.datetime.LocalDate(today.year + 2, today.monthNumber, 1)

            val items = api.getRecurringItems(
                startDate = startMonth.toString(),
                endDate = endMonthExclusive.toString(),
                debitAsNegative = true,
            )

            // De-dupe by id (same item can appear across the requested month range).
            val deduped = items.associateBy { it.id }.values.toList()

            SyncResultWithRecurringItems.Success(deduped)
        } catch (t: Throwable) {
            SyncResultWithRecurringItems.Error(t.message ?: t.toString())
        }
    }

    suspend fun syncSelectedFromStartDate(): SyncResult {
        val token = getToken() ?: return SyncResult.MissingToken

        val api = LunchMoneyApi(token = token)

        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.todayIn(tz)

        fun normalizeDateIso(raw: String?, fallback: String): String {
            val s = raw?.trim().orEmpty()
            if (s.isBlank()) return fallback

            // Some older builds stored full timestamps (e.g. 2026-04-08T03:12:33Z).
            // Lunch Money expects YYYY-MM-DD.
            val datePart = s.substringBefore('T')
            return if (Regex("\\d{4}-\\d{2}-\\d{2}").matches(datePart)) datePart else fallback
        }

        // Lunch Money's /transactions appears to require end_date to be strictly AFTER start_date.
        // Treat end_date as "end-exclusive" for API calls.
        val startIso = normalizeDateIso(getSyncStartDateIso(), today.toString())
        // Persist normalization so Settings UI and future runs are consistent.
        setSyncStartDateIso(startIso)

        val startDate = runCatching { kotlinx.datetime.LocalDate.parse(startIso) }.getOrElse { today }
        val clampedStart = if (startDate > today) today else startDate

        val endExclusive = if (clampedStart == today) {
            // Avoid LocalDate.plus(...) to stay compatible with older kotlinx-datetime.
            kotlinx.datetime.LocalDate.fromEpochDays(today.toEpochDays() + 1)
        } else {
            today
        }

        val start = clampedStart.toString()
        val end = endExclusive.toString()

        val assets = api.getAssets().assets
        val plaid = api.getPlaidAccounts().plaidAccounts

        val allKeys = buildSet {
            assets.forEach { add(it.id.toString()) }
            plaid.forEach { add("plaid_${it.id}") }
        }

        val selected = getSelectedAccountKeys().ifEmpty { allKeys }

        var upsertedAccounts = 0

        for (a in assets) {
            val key = a.id.toString()
            if (key !in selected) continue

            val name = (a.displayName ?: a.name ?: "Asset $key")
            val balCents = amountStringToCents(a.balance ?: "0")

            repo.upsertLunchMoneyAccount(
                lunchMoneyAssetId = key,
                name = name,
                openingBalanceCents = balCents,
            )
            upsertedAccounts++
        }

        for (p in plaid) {
            val id = p.id.toString()
            val key = "plaid_$id"
            if (key !in selected) continue

            val name = p.displayName.ifBlank { "${p.institutionName} ${p.name}" }
            val balCents = amountStringToCents(p.balance)

            repo.upsertLunchMoneyPlaidAccount(
                plaidAccountId = id,
                name = name,
                openingBalanceCents = balCents,
            )
            upsertedAccounts++
        }

        var offset = 0
        var totalTxns = 0
        while (true) {
            val resp = api.getTransactions(
                startDate = start,
                endDate = end,
                debitAsNegative = true,
                limit = 1000,
                offset = offset,
            )

            for (t in resp.transactions) {
                val key = when {
                    t.assetId != null -> t.assetId.toString()
                    t.plaidAccountId != null -> "plaid_${t.plaidAccountId}"
                    else -> null
                } ?: continue

                if (key !in selected) continue

                val resolvedAccountId = repo.findAccountIdByLunchMoneyId(key)
                    ?: run {
                        if (key.startsWith("plaid_")) {
                            repo.upsertLunchMoneyPlaidAccount(
                                plaidAccountId = key.removePrefix("plaid_"),
                                name = t.accountDisplayName ?: "Plaid Account ${key.removePrefix("plaid_")}",
                                openingBalanceCents = 0,
                            )
                        } else {
                            repo.upsertLunchMoneyAccount(
                                lunchMoneyAssetId = key,
                                name = t.accountDisplayName ?: "Asset $key",
                                openingBalanceCents = 0,
                            )
                        }
                        repo.findAccountIdByLunchMoneyId(key)
                    }
                    ?: continue

                val cents = amountStringToCents(t.amount)
                repo.upsertLunchMoneyTransaction(
                    lunchMoneyTransactionId = t.id.toString(),
                    accountId = resolvedAccountId,
                    dateIso = t.date,
                    amountCents = cents,
                    payee = t.payee,
                    notes = t.notes,
                )
                totalTxns++
            }

            if (!resp.hasMore) break
            offset += 1000
        }

        val nowIso = Clock.System.now().toString()
        repo.setSyncState(KEY_LAST_SYNC_ISO, nowIso)

        return SyncResult.Success(
            accountsUpserted = upsertedAccounts,
            transactionsUpserted = totalTxns,
            lastSyncIso = nowIso,
        )
    }
}

sealed class SyncResult {
    data object MissingToken : SyncResult()

    data class Success(
        val accountsUpserted: Int,
        val transactionsUpserted: Int,
        val lastSyncIso: String,
    ) : SyncResult()

    data class Error(val message: String) : SyncResult()
}

sealed class SyncResultWithAccounts {
    data object MissingToken : SyncResultWithAccounts()
    data class Success(val accounts: List<LunchMoneySync.LunchMoneyAccountChoice>) : SyncResultWithAccounts()
    data class Error(val message: String) : SyncResultWithAccounts()
}

sealed class SyncResultWithRecurringItems {
    data object MissingToken : SyncResultWithRecurringItems()
    data class Success(val items: List<RecurringItem>) : SyncResultWithRecurringItems()
    data class Error(val message: String) : SyncResultWithRecurringItems()
}
