package com.rgunn.lunchcashflow.network

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class LunchMoneyApi(
    private val token: String,
    private val baseUrl: String = "https://dev.lunchmoney.app",
    private val client: HttpClient = createHttpClient(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private fun authHeaderValue(): String = "Bearer $token"

    private suspend inline fun <reified T> getAndDecode(
        url: String,
        crossinline configure: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {},
    ): T {
        val resp = client.get(url) {
            header(HttpHeaders.Authorization, authHeaderValue())
            configure()
        }

        val bodyText = resp.bodyAsText()

        if (!resp.status.isSuccess()) {
            throw IllegalStateException("Lunch Money HTTP ${resp.status.value}: $bodyText")
        }

        try {
            return json.decodeFromString(bodyText)
        } catch (e: SerializationException) {
            throw IllegalStateException("Failed to parse Lunch Money response from $url: ${e.message}. Body: $bodyText")
        }
    }

    suspend fun getMe(): MeResponse {
        return getAndDecode("$baseUrl/v1/me")
    }

    suspend fun getAssets(): AssetsResponse {
        return getAndDecode("$baseUrl/v1/assets")
    }

    suspend fun getPlaidAccounts(): PlaidAccountsResponse {
        return getAndDecode("$baseUrl/v1/plaid_accounts")
    }

    suspend fun getTransactions(
        startDate: String,
        endDate: String,
        debitAsNegative: Boolean = true,
        limit: Int = 1000,
        offset: Int = 0,
    ): TransactionsResponse {
        return getAndDecode("$baseUrl/v1/transactions") {
            parameter("start_date", startDate)
            parameter("end_date", endDate)
            parameter("debit_as_negative", debitAsNegative)
            parameter("limit", limit)
            parameter("offset", offset)
        }
    }


    suspend fun getRecurringItems(
        startDate: String? = null,
        endDate: String? = null,
        debitAsNegative: Boolean = true,
    ): List<RecurringItem> {
        return getAndDecode("$baseUrl/v1/recurring_items") {
            if (startDate != null) parameter("start_date", startDate)
            if (endDate != null) parameter("end_date", endDate)
            parameter("debit_as_negative", debitAsNegative)
        }
    }
}
