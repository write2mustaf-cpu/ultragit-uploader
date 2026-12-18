package dev.ultragit.uploader.data

import dev.ultragit.uploader.core.TokenInspector
import dev.ultragit.uploader.core.TokenReport
import dev.ultragit.uploader.core.Tokens
import dev.ultragit.uploader.net.ApiConfig
import dev.ultragit.uploader.net.DeviceCodeResponse
import dev.ultragit.uploader.net.DeviceFlowAuth
import dev.ultragit.uploader.net.GhUser
import dev.ultragit.uploader.net.GitHubApi
import dev.ultragit.uploader.net.GitHubException
import dev.ultragit.uploader.util.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException

data class AuthState(
    val login: String? = null,
    val avatarUrl: String? = null,
    val hasToken: Boolean = false,
    val checking: Boolean = false,
    val error: String? = null,
    /** Scopes from `x-oauth-scopes`; null for fine-grained tokens, which send no header. */
    val scopes: String? = null,
    /** Kind, fingerprint and per-permission state of the stored credential. */
    val report: TokenReport? = null
) {
    val isConnected: Boolean get() = hasToken && !login.isNullOrBlank()

    /** True only when GitHub said the credential cannot write; unknown never blocks an upload. */
    val needsWriteScope: Boolean get() = report?.canWrite == false
}

class AuthRepository(
    private val vault: TokenStore,
    private val apiFactory: () -> GitHubApi,
    private val tokenApiFactory: (String) -> GitHubApi,
    private val deviceFlowFactory: () -> DeviceFlowAuth,
    private val logger: AppLogger
) {
    private val _state = MutableStateFlow(
        AuthState(login = vault.login(), hasToken = vault.hasToken())
    )
    val state: StateFlow<AuthState> = _state.asStateFlow()

    suspend fun refresh() {
        if (!vault.hasToken()) {
            _state.value = AuthState(hasToken = false)
            return
        }
        _state.value = _state.value.copy(checking = true, error = null)
        try {
            val api = apiFactory()
            val user = api.currentUser()
            vault.saveLogin(user.login)
            _state.value = AuthState(
                login = user.login,
                avatarUrl = user.avatarUrl,
                hasToken = true,
                scopes = api.lastScopes,
                report = vault.token()?.let { TokenInspector.report(it, api.lastScopes) }
            )
            logger.info("auth", "Signed in as ${user.login}")
        } catch (e: GitHubException) {
            val message = if (e.status == 401) "AUTH_INVALID" else "HTTP ${e.status}: ${e.message}"
            // A rejected token stays rejected: drop it so the UI offers a fresh sign-in instead of
            // repeating the same 401 on every request.
            if (e.status == 401) {
                vault.clear()
                vault.saveLogin("")
                _state.value = AuthState(hasToken = false, error = message)
            } else {
                _state.value = _state.value.copy(checking = false, error = message)
            }
            logger.warn("auth", "Token check failed: $message")
        } catch (e: IOException) {
            _state.value = _state.value.copy(checking = false, error = e.message)
            logger.warn("auth", "Token check failed: ${e.message}")
        }
    }

    suspend fun signInWithToken(token: String): GhUser {
        val cleaned = Tokens.normalize(token)
        if (cleaned.isEmpty()) throw IllegalArgumentException("EMPTY_TOKEN")
        // Verify against the token itself before it reaches the vault: storing first meant a typo
        // stayed stored and every later request repeated the same 401.
        val api = tokenApiFactory(cleaned)
        val user = try {
            api.currentUser()
        } catch (e: GitHubException) {
            if (e.status == 401) {
                vault.clear()
                vault.saveLogin("")
                _state.value = AuthState(hasToken = false, error = "AUTH_INVALID")
            }
            throw e
        }
        vault.saveToken(cleaned)
        vault.saveLogin(user.login)
        _state.value = AuthState(
            login = user.login,
            avatarUrl = user.avatarUrl,
            hasToken = true,
            scopes = api.lastScopes,
            report = TokenInspector.report(cleaned, api.lastScopes)
        )
        logger.info("auth", "Signed in as ${user.login} with a ${TokenInspector.kind(cleaned)} token")
        return user
    }

    suspend fun signInWithDeviceFlow(
        clientId: String,
        scope: String = TokenInspector.requestScope(),
        onCode: (DeviceCodeResponse) -> Unit
    ): GhUser {
        val flow = deviceFlowFactory()
        val device = flow.requestCode(clientId, scope)
        onCode(device)
        val token = flow.pollForToken(clientId, device)
        return signInWithToken(token)
    }

    fun signOut() {
        vault.clear()
        _state.value = AuthState()
        logger.info("auth", "Signed out; stored token erased")
    }

    fun apiConfigFor(baseUrl: String): ApiConfig = ApiConfig.fromUserInput(baseUrl)
}
