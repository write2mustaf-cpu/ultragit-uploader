package dev.ultragit.uploader.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private val Context.dataStore by preferencesDataStore(name = "ultragit_settings")

data class AppSettings(
    val theme: String = "system",
    val language: String = "system",
    val partSizeMiB: Int = 0,
    val parallelParts: Int = 2,
    val speedLimitKBps: Int = 0,
    val maxRetries: Int = 5,
    /** How long an upload waits for a dropped connection before it fails. 0 fails at once. */
    val networkWaitMinutes: Int = 10,
    val verifyAfterUpload: Boolean = true,
    val deleteChunks: Boolean = true,
    val preferLfs: Boolean = false,
    /** ZIP archives land as their individual files unless the user opts out. */
    val unpackArchives: Boolean = true,
    val autoRelease: Boolean = true,
    val wifiOnly: Boolean = false,
    val foregroundService: Boolean = true,
    val oauthClientId: String = "",
    val apiBaseUrl: String = "https://api.github.com",
    /** AI provider id from [dev.ultragit.uploader.ai.AiProvider]; the key itself lives in the vault. */
    val aiProvider: String = "openai",
    /** Empty means "the provider's default model", so an upgrade picks up better defaults. */
    val aiModel: String = "",
    val aiBaseUrl: String = ""
) {
    val partSizeBytes: Long? get() = if (partSizeMiB <= 0) null else partSizeMiB.toLong() * 1024 * 1024
    val speedLimitBytesPerSecond: Long get() = speedLimitKBps.toLong() * 1024
}

class SettingsStore(context: Context, scope: CoroutineScope) {
    private val store = context.dataStore

    val state: StateFlow<AppSettings> = store.data
        .map { it.toSettings() }
        .stateIn(scope, SharingStarted.Eagerly, AppSettings())

    val current: AppSettings get() = state.value

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs ->
            val updated = transform(prefs.toSettings())
            prefs[THEME] = updated.theme
            prefs[LANGUAGE] = updated.language
            prefs[PART_SIZE] = updated.partSizeMiB
            prefs[PARALLEL] = updated.parallelParts.coerceIn(1, 4)
            prefs[SPEED_LIMIT] = updated.speedLimitKBps
            prefs[RETRIES] = updated.maxRetries.coerceIn(1, 10)
            prefs[NETWORK_WAIT] = updated.networkWaitMinutes.coerceIn(0, 120)
            prefs[VERIFY] = updated.verifyAfterUpload
            prefs[DELETE_CHUNKS] = updated.deleteChunks
            prefs[PREFER_LFS] = updated.preferLfs
            prefs[UNPACK] = updated.unpackArchives
            prefs[AUTO_RELEASE] = updated.autoRelease
            prefs[WIFI_ONLY] = updated.wifiOnly
            prefs[FOREGROUND] = updated.foregroundService
            prefs[OAUTH_CLIENT] = updated.oauthClientId
            prefs[API_BASE] = updated.apiBaseUrl
            prefs[AI_PROVIDER] = updated.aiProvider
            prefs[AI_MODEL] = updated.aiModel
            prefs[AI_BASE] = updated.aiBaseUrl
        }
    }

    private fun Preferences.toSettings() = AppSettings(
        theme = this[THEME] ?: "system",
        language = this[LANGUAGE] ?: "system",
        partSizeMiB = this[PART_SIZE] ?: 0,
        parallelParts = this[PARALLEL] ?: 2,
        speedLimitKBps = this[SPEED_LIMIT] ?: 0,
        maxRetries = this[RETRIES] ?: 5,
        networkWaitMinutes = this[NETWORK_WAIT] ?: 10,
        verifyAfterUpload = this[VERIFY] ?: true,
        deleteChunks = this[DELETE_CHUNKS] ?: true,
        preferLfs = this[PREFER_LFS] ?: false,
        unpackArchives = this[UNPACK] ?: true,
        autoRelease = this[AUTO_RELEASE] ?: true,
        wifiOnly = this[WIFI_ONLY] ?: false,
        foregroundService = this[FOREGROUND] ?: true,
        oauthClientId = this[OAUTH_CLIENT] ?: "",
        apiBaseUrl = this[API_BASE] ?: "https://api.github.com",
        aiProvider = this[AI_PROVIDER] ?: "openai",
        aiModel = this[AI_MODEL] ?: "",
        aiBaseUrl = this[AI_BASE] ?: ""
    )

    companion object {
        private val THEME = stringPreferencesKey("theme")
        private val LANGUAGE = stringPreferencesKey("language")
        private val PART_SIZE = intPreferencesKey("part_size_mib")
        private val PARALLEL = intPreferencesKey("parallel_parts")
        private val SPEED_LIMIT = intPreferencesKey("speed_limit_kbps")
        private val RETRIES = intPreferencesKey("max_retries")
    private val NETWORK_WAIT = intPreferencesKey("network_wait_minutes")
        private val VERIFY = booleanPreferencesKey("verify_after_upload")
        private val DELETE_CHUNKS = booleanPreferencesKey("delete_chunks")
        private val PREFER_LFS = booleanPreferencesKey("prefer_lfs")
        private val UNPACK = booleanPreferencesKey("unpack_archives")
        private val AUTO_RELEASE = booleanPreferencesKey("auto_release")
        private val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        private val FOREGROUND = booleanPreferencesKey("foreground_service")
        private val OAUTH_CLIENT = stringPreferencesKey("oauth_client_id")
        private val API_BASE = stringPreferencesKey("api_base_url")
        private val AI_PROVIDER = stringPreferencesKey("ai_provider")
        private val AI_MODEL = stringPreferencesKey("ai_model")
        private val AI_BASE = stringPreferencesKey("ai_base_url")
    }
}
