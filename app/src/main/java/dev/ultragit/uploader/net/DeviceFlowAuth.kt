package dev.ultragit.uploader.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * GitHub OAuth device flow. Only a public client id is needed: no client secret is shipped, stored
 * or transmitted, which is exactly what the device flow was designed for.
 */
class DeviceFlowAuth(
    private val http: OkHttpClient,
    private val config: ApiConfig = ApiConfig(),
    /** The poll interval, injectable so a test does not wait fifteen real seconds. */
    private val sleep: suspend (millis: Long) -> Unit = { delay(it) }
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun requestCode(clientId: String, scope: String = "repo"): DeviceCodeResponse {
        if (clientId.isBlank()) throw IllegalArgumentException("OAuth client id is empty")
        val body = FormBody.Builder()
            .add("client_id", clientId)
            .add("scope", scope)
            .build()
        val request = Request.Builder()
            .url("${config.oauthBaseUrl}/login/device/code")
            .header("Accept", "application/json")
            .post(body)
            .build()
        val text = execute(request)
        return json.decodeFromString(DeviceCodeResponse.serializer(), text)
    }

    /**
     * Polls until the user approves the device. GitHub answers `authorization_pending` while the
     * user has not finished and `slow_down` when polling is too fast.
     */
    suspend fun pollForToken(
        clientId: String,
        device: DeviceCodeResponse,
        onTick: (remainingSeconds: Int) -> Unit = {}
    ): String {
        var interval = device.interval.coerceAtLeast(5).toLong()
        val deadline = System.currentTimeMillis() + device.expiresIn * 1000L
        // The user is in a browser approving the app; a tunnel or a hand-over between Wi-Fi and
        // mobile data must not throw the approval away.
        var transientFailures = 0
        while (System.currentTimeMillis() < deadline) {
            sleep(interval * 1000L)
            onTick(((deadline - System.currentTimeMillis()) / 1000L).toInt())
            val body = FormBody.Builder()
                .add("client_id", clientId)
                .add("device_code", device.deviceCode)
                .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                .build()
            val request = Request.Builder()
                .url("${config.oauthBaseUrl}/login/oauth/access_token")
                .header("Accept", "application/json")
                .post(body)
                .build()
            val response = try {
                json.decodeFromString(AccessTokenResponse.serializer(), execute(request))
            } catch (e: IOException) {
                if (++transientFailures > MAX_TRANSIENT_FAILURES) throw e
                interval = (interval + 2).coerceAtMost(30)
                continue
            }
            transientFailures = 0
            response.accessToken?.let { return it }
            when (response.error) {
                "authorization_pending" -> Unit
                "slow_down" -> interval += 5
                "expired_token" -> throw IOException("Device code expired, start again")
                "access_denied" -> throw IOException("Authorization denied")
                "incorrect_client_credentials" -> throw IOException("Unknown OAuth client id")
                else -> throw IOException(response.errorDescription ?: response.error ?: "OAuth failed")
            }
        }
        throw IOException("Device code expired, start again")
    }

    private companion object {
        const val MAX_TRANSIENT_FAILURES = 4
    }

    private suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("OAuth endpoint returned ${response.code}: $text")
            text
        }
    }
}

object HttpClientFactory {
    fun create(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(120, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(300, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
}
