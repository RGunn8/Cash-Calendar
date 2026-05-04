package com.rgunn.lunchcashflow.network

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * Very small Supabase client using the public REST endpoints.
 *
 * - Auth: Email OTP (/auth/v1/otp, /auth/v1/verify)
 * - Session refresh: /auth/v1/token?grant_type=refresh_token
 * - PostgREST: /rest/v1/user_state
 */
class SupabaseApi(
    private val supabaseUrl: String,
    private val anonKey: String,
    private val client: HttpClient = createHttpClient(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private fun authBase(): String = supabaseUrl.trimEnd('/') + "/auth/v1"
    private fun restBase(): String = supabaseUrl.trimEnd('/') + "/rest/v1"

    private suspend inline fun <reified T> postAndDecode(
        url: String,
        body: Any,
        crossinline configure: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {},
    ): T {
        val resp = client.post(url) {
            header("apikey", anonKey)
            contentType(ContentType.Application.Json)
            setBody(body)
            configure()
        }

        val bodyText = resp.bodyAsText()
        if (!resp.status.isSuccess()) {
            throw IllegalStateException("Supabase HTTP ${resp.status.value}: $bodyText")
        }

        try {
            return json.decodeFromString(bodyText)
        } catch (e: SerializationException) {
            throw IllegalStateException("Failed to parse Supabase response from $url: ${e.message}. Body: $bodyText")
        }
    }

    private suspend inline fun <reified T> getAndDecode(
        url: String,
        crossinline configure: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {},
    ): T {
        val resp = client.get(url) {
            header("apikey", anonKey)
            configure()
        }

        val bodyText = resp.bodyAsText()
        if (!resp.status.isSuccess()) {
            throw IllegalStateException("Supabase HTTP ${resp.status.value}: $bodyText")
        }

        try {
            return json.decodeFromString(bodyText)
        } catch (e: SerializationException) {
            throw IllegalStateException("Failed to parse Supabase response from $url: ${e.message}. Body: $bodyText")
        }
    }

    suspend fun sendEmailOtp(email: String, shouldCreateUser: Boolean = true) {
        // /otp returns an empty-ish object; we only care about success.
        client.post(authBase() + "/otp") {
            header("apikey", anonKey)
            contentType(ContentType.Application.Json)
            setBody(OtpRequest(email = email, createUser = shouldCreateUser))
        }.also { resp ->
            val bodyText = resp.bodyAsText()
            if (!resp.status.isSuccess()) {
                throw IllegalStateException("Supabase HTTP ${resp.status.value}: $bodyText")
            }
        }
    }

    suspend fun verifyEmailOtp(email: String, token: String): AuthSessionResponse {
        return postAndDecode(
            url = authBase() + "/verify",
            body = VerifyOtpRequest(type = "email", email = email, token = token),
        )
    }

    suspend fun refreshSession(refreshToken: String): AuthSessionResponse {
        return postAndDecode(
            url = authBase() + "/token",
            body = RefreshTokenRequest(refreshToken = refreshToken),
        ) {
            parameter("grant_type", "refresh_token")
        }
    }

    suspend fun fetchUserState(accessToken: String, userId: String): UserStateRow? {
        val rows: List<UserStateRow> = getAndDecode(
            url = restBase() + "/user_state",
        ) {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
            parameter("select", "user_id,version,state_json")
            parameter("user_id", "eq.$userId")
        }
        return rows.firstOrNull()
    }

    suspend fun upsertUserState(accessToken: String, row: UserStateRow): UserStateRow {
        // Upsert on PK user_id
        val rows: List<UserStateRow> = postAndDecode(
            url = restBase() + "/user_state",
            body = listOf(row),
        ) {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
            header("Prefer", "resolution=merge-duplicates,return=representation")
        }
        return rows.firstOrNull() ?: throw IllegalStateException("Supabase upsert returned no rows")
    }

    @Serializable
    private data class OtpRequest(
        val email: String,
        @SerialName("create_user") val createUser: Boolean,
    )

    @Serializable
    private data class VerifyOtpRequest(
        val type: String,
        val email: String,
        val token: String,
    )

    @Serializable
    private data class RefreshTokenRequest(
        @SerialName("refresh_token") val refreshToken: String,
    )

    @Serializable
    data class AuthSessionResponse(
        @SerialName("access_token") val accessToken: String,
        @SerialName("refresh_token") val refreshToken: String,
        @SerialName("expires_in") val expiresIn: Long,
        @SerialName("token_type") val tokenType: String? = null,
        val user: AuthUser,
    )

    @Serializable
    data class AuthUser(
        val id: String,
        val email: String? = null,
    )

    @Serializable
    data class UserStateRow(
        @SerialName("user_id") val userId: String,
        val version: Long,
        @SerialName("state_json") val stateJson: JsonElement,
    )
}
