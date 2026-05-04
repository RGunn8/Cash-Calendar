package com.rgunn.lunchcashflow.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MeResponse(
    @SerialName("user_name") val userName: String,
    @SerialName("user_email") val userEmail: String,
    @SerialName("user_id") val userId: Long,
    @SerialName("account_id") val accountId: Long,
    @SerialName("budget_name") val budgetName: String,
    @SerialName("primary_currency") val primaryCurrency: String,
    @SerialName("api_key_label") val apiKeyLabel: String? = null,
)

@Serializable
data class AssetsResponse(
    val assets: List<Asset>
)

@Serializable
data class Asset(
    val id: Long,
    val type: String? = null,
    val subtype: String? = null,
    val name: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val currency: String? = null,
    val balance: String? = null,
    @SerialName("to_base") val toBase: Double? = null,
)

@Serializable
data class TransactionsResponse(
    val transactions: List<Transaction>,
    @SerialName("has_more") val hasMore: Boolean = false
)

@Serializable
data class Transaction(
    val id: Long,
    val date: String,
    val amount: String,
    val currency: String,
    @SerialName("to_base") val toBase: Double? = null,
    val payee: String? = null,
    val notes: String? = null,
    @SerialName("asset_id") val assetId: Long? = null,
    @SerialName("plaid_account_id") val plaidAccountId: Long? = null,
    @SerialName("account_display_name") val accountDisplayName: String? = null,
)

@Serializable
data class PlaidAccountsResponse(
    @SerialName("plaid_accounts") val plaidAccounts: List<PlaidAccount>
)

@Serializable
data class PlaidAccount(
    val id: Long,
    @SerialName("date_linked") val dateLinked: String,
    val name: String,
    @SerialName("display_name") val displayName: String,
    val type: String,
    val subtype: String? = null,
    val mask: String,
    @SerialName("institution_name") val institutionName: String,
    val status: String,
    val balance: String,
    @SerialName("to_base") val toBase: Double? = null,
    val currency: String,
    @SerialName("balance_last_update") val balanceLastUpdate: String,
    val limit: Long? = null,
    @SerialName("import_start_date") val importStartDate: String? = null,
    @SerialName("last_import") val lastImport: String? = null,
    @SerialName("last_fetch") val lastFetch: String? = null,
    @SerialName("plaid_last_successful_update") val plaidLastSuccessfulUpdate: String,
)



@Serializable
data class RecurringItem(
    val id: Long,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("end_date") val endDate: String? = null,
    val payee: String,
    val currency: String,
    @SerialName("billing_date") val billingDate: String,
    val description: String? = null,
    val notes: String? = null,
    @SerialName("plaid_account_id") val plaidAccountId: Long? = null,
    @SerialName("asset_id") val assetId: Long? = null,
    @SerialName("is_income") val isIncome: Boolean = false,
    val amount: String,
    val granularity: String,
    val quantity: Long? = null,
    @SerialName("to_base") val toBase: Double? = null,
)
