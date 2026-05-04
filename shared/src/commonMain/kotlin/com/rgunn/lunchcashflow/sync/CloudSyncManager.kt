package com.rgunn.lunchcashflow.sync

import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.network.SupabaseApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

/**
 * Background Supabase snapshot sync.
 *
 * Assumptions (per your requirements):
 * - Online-only
 * - Single device active at a time (last-write-wins)
 */
class CloudSyncManager(
    private val repo: LocalRepository,
) {
    companion object {
        private const val KEY_URL = "supabase_url"
        private const val KEY_ANON = "supabase_anon_key"
        private const val KEY_EMAIL = "supabase_email"
        private const val KEY_SESSION = "supabase_session_json"

        private const val KEY_LAST_PUSH_VERSION = "supabase_last_push_version"
        private const val KEY_LAST_PULL_VERSION = "supabase_last_pull_version"
        private const val KEY_LAST_SYNC_STATUS = "supabase_last_sync_status"
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val apiMutex = Mutex()
    private var api: SupabaseApi? = null

    private val syncMutex = Mutex()
    private var lastPushedHash: Int? = null

    fun start() {
        // Start background loops once per app process.
        scope.launch { refreshLoop() }
        scope.launch { pullLoop() }
        scope.launch { pushLoop() }
    }

    // region Settings/config
    suspend fun setSupabaseConfig(url: String, anonKey: String) {
        // Optional override.
        repo.setSyncState(KEY_URL, url.trim())
        repo.setSyncState(KEY_ANON, anonKey.trim())
        apiMutex.withLock { api = null }
        repo.setSyncState(KEY_LAST_SYNC_STATUS, "Supabase override saved")
    }

    suspend fun clearSupabaseOverride() {
        repo.setSyncState(KEY_URL, "")
        repo.setSyncState(KEY_ANON, "")
        apiMutex.withLock { api = null }
        repo.setSyncState(KEY_LAST_SYNC_STATUS, "Using default Supabase")
    }

    suspend fun getSupabaseUrl(): String {
        val v = repo.getSyncState(KEY_URL)?.trim()?.ifBlank { null }
        return v ?: SupabaseAppConfig.DEFAULT_URL
    }

    suspend fun getSupabaseAnonKey(): String {
        val v = repo.getSyncState(KEY_ANON)?.trim()?.ifBlank { null }
        return v ?: SupabaseAppConfig.DEFAULT_ANON_KEY
    }

    suspend fun getSignedInEmail(): String? = repo.getSyncState(KEY_EMAIL)?.trim()?.ifBlank { null }

    suspend fun isSignedIn(): Boolean = loadSession() != null

    suspend fun signOut() {
        repo.setSyncState(KEY_SESSION, "")
        repo.setSyncState(KEY_EMAIL, "")
        repo.setSyncState(KEY_LAST_SYNC_STATUS, "Signed out")
    }
    // endregion

    // region Auth (email OTP)
    suspend fun sendLoginCode(email: String) {
        val api = getOrCreateApi() ?: throw IllegalStateException("Supabase URL/anon key not configured")
        api.sendEmailOtp(email.trim())
        repo.setSyncState(KEY_EMAIL, email.trim())
        repo.setSyncState(KEY_LAST_SYNC_STATUS, "Sent login code")
    }

    suspend fun verifyLoginCode(email: String, code: String) {
        val api = getOrCreateApi() ?: throw IllegalStateException("Supabase URL/anon key not configured")
        val resp = api.verifyEmailOtp(email.trim(), code.trim())

        val nowSec = Clock.System.now().epochSeconds
        val session = StoredSession(
            accessToken = resp.accessToken,
            refreshToken = resp.refreshToken,
            expiresAtEpochSec = nowSec + resp.expiresIn,
            userId = resp.user.id,
            email = resp.user.email ?: email.trim(),
        )

        repo.setSyncState(KEY_SESSION, json.encodeToString(StoredSession.serializer(), session))
        repo.setSyncState(KEY_EMAIL, session.email)

        // Initial sync: prefer cloud if it exists, otherwise seed cloud from local.
        initialSyncOnce()
    }
    // endregion

    // region Background loops
    private suspend fun refreshLoop() {
        while (scope.isActive) {
            runCatching {
                val api = getOrCreateApi() ?: return@runCatching
                val session = loadSession() ?: return@runCatching

                val now = Clock.System.now().epochSeconds
                val refreshSkewSec = 60L
                if (session.expiresAtEpochSec > now + refreshSkewSec) return@runCatching

                val refreshed = api.refreshSession(session.refreshToken)
                val newSession = session.copy(
                    accessToken = refreshed.accessToken,
                    refreshToken = refreshed.refreshToken,
                    expiresAtEpochSec = now + refreshed.expiresIn,
                    userId = refreshed.user.id,
                    email = refreshed.user.email ?: session.email,
                )
                repo.setSyncState(KEY_SESSION, json.encodeToString(StoredSession.serializer(), newSession))
                repo.setSyncState(KEY_LAST_SYNC_STATUS, "Session refreshed")
            }.onFailure {
                repo.setSyncState(KEY_LAST_SYNC_STATUS, "Auth refresh failed: ${it.message ?: it}")
            }

            delay(60_000L) // every minute
        }
    }

    private suspend fun pullLoop() {
        while (scope.isActive) {
            runCatching {
                val api = getOrCreateApi() ?: return@runCatching
                val session = loadSession() ?: return@runCatching

                val row = api.fetchUserState(session.accessToken, session.userId) ?: return@runCatching

                val lastPushed = repo.getSyncState(KEY_LAST_PUSH_VERSION)?.toLongOrNull() ?: 0L
                val lastPulled = repo.getSyncState(KEY_LAST_PULL_VERSION)?.toLongOrNull() ?: 0L
                val maxSeen = maxOf(lastPushed, lastPulled)

                if (row.version <= maxSeen) return@runCatching

                // Apply remote snapshot
                val snapshot = json.decodeFromJsonElement(CloudSnapshot.serializer(), row.stateJson)
                syncMutex.withLock {
                    repo.importCloudState(snapshot.state)
                    repo.setSyncState(KEY_LAST_PULL_VERSION, snapshot.version.toString())
                    repo.setSyncState(KEY_LAST_SYNC_STATUS, "Pulled v${snapshot.version}")
                    lastPushedHash = null // force a push-check recalculation
                }
            }.onFailure {
                repo.setSyncState(KEY_LAST_SYNC_STATUS, "Pull failed: ${it.message ?: it}")
            }

            delay(30_000L) // 30s polling while app is running
        }
    }

    private suspend fun pushLoop() {
        while (scope.isActive) {
            runCatching {
                val api = getOrCreateApi() ?: return@runCatching
                val session = loadSession() ?: return@runCatching

                syncMutex.withLock {
                    val state = repo.exportCloudState()
                    val snapshotVersion = Clock.System.now().toEpochMilliseconds()
                    val snapshot = CloudSnapshot(version = snapshotVersion, state = state)

                    val element: JsonElement = json.encodeToJsonElement(CloudSnapshot.serializer(), snapshot)
                    val hash = element.toString().hashCode()
                    if (lastPushedHash != null && lastPushedHash == hash) return@withLock

                    val upserted = api.upsertUserState(
                        accessToken = session.accessToken,
                        row = SupabaseApi.UserStateRow(
                            userId = session.userId,
                            version = snapshotVersion,
                            stateJson = element,
                        ),
                    )

                    lastPushedHash = hash
                    repo.setSyncState(KEY_LAST_PUSH_VERSION, upserted.version.toString())
                    repo.setSyncState(KEY_LAST_SYNC_STATUS, "Pushed v${upserted.version}")
                }
            }.onFailure {
                repo.setSyncState(KEY_LAST_SYNC_STATUS, "Push failed: ${it.message ?: it}")
            }

            delay(15_000L) // debounce-ish polling
        }
    }

    private suspend fun initialSyncOnce() {
        runCatching {
            val api = getOrCreateApi() ?: return
            val session = loadSession() ?: return

            // If a cloud snapshot exists, pull it. Otherwise, seed it from local.
            val existing = api.fetchUserState(session.accessToken, session.userId)
            if (existing != null && existing.stateJson !is JsonNull) {
                val snapshot = json.decodeFromJsonElement(CloudSnapshot.serializer(), existing.stateJson)
                syncMutex.withLock {
                    repo.importCloudState(snapshot.state)
                    repo.setSyncState(KEY_LAST_PULL_VERSION, snapshot.version.toString())
                    repo.setSyncState(KEY_LAST_SYNC_STATUS, "Initial pull v${snapshot.version}")
                    lastPushedHash = null
                }
            } else {
                // Push immediately
                syncMutex.withLock {
                    val state = repo.exportCloudState()
                    val snapshotVersion = Clock.System.now().toEpochMilliseconds()
                    val snapshot = CloudSnapshot(version = snapshotVersion, state = state)
                    val element = json.encodeToJsonElement(CloudSnapshot.serializer(), snapshot)
                    api.upsertUserState(
                        accessToken = session.accessToken,
                        row = SupabaseApi.UserStateRow(
                            userId = session.userId,
                            version = snapshotVersion,
                            stateJson = element,
                        ),
                    )

                    repo.setSyncState(KEY_LAST_PUSH_VERSION, snapshotVersion.toString())
                    repo.setSyncState(KEY_LAST_SYNC_STATUS, "Initial push v$snapshotVersion")
                    lastPushedHash = element.toString().hashCode()
                }
            }
        }.onFailure {
            repo.setSyncState(KEY_LAST_SYNC_STATUS, "Initial sync failed: ${it.message ?: it}")
        }
    }
    // endregion

    private suspend fun getOrCreateApi(): SupabaseApi? {
        val url = getSupabaseUrl()
        val anon = getSupabaseAnonKey()

        return apiMutex.withLock {
            api ?: SupabaseApi(supabaseUrl = url, anonKey = anon).also { api = it }
        }
    }

    private suspend fun loadSession(): StoredSession? {
        val raw = repo.getSyncState(KEY_SESSION)?.trim().orEmpty()
        if (raw.isBlank()) return null
        return runCatching { json.decodeFromString(StoredSession.serializer(), raw) }.getOrNull()
    }

    @Serializable
    data class StoredSession(
        @SerialName("access_token") val accessToken: String,
        @SerialName("refresh_token") val refreshToken: String,
        @SerialName("expires_at_epoch_sec") val expiresAtEpochSec: Long,
        @SerialName("user_id") val userId: String,
        val email: String,
    )
}
