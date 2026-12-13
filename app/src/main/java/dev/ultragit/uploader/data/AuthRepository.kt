package dev.ultragit.uploader.data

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
    val error: String? = null
) {
    val isConnected: Boolean get() = !login.isNullOrBlank()
}

class AuthRepository(
    private val vault: CredentialVault,
    private val apiFactory: () -> GitHubApi,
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
            val user = apiFactory().currentUser()
            vault.saveLogin(user.login)
            _state.value = AuthState(login = user.login, avatarUrl = user.avatarUrl, hasToken = true)
            logger.info("auth", "Signed in as ${user.login}")
        } catch (e: GitHubException) {
            val message = if (e.status == 401) "AUTH_INVALID" else "HTTP ${e.status}: ${e.message}"
            _state.value = _state.value.copy(checking = false, error = message)
            logger.warn("auth", "Token check failed: $message")
        } catch (e: IOException) {
            _state.value = _state.value.copy(checking = false, error = e.message)
            logger.warn("auth", "Token check failed: ${e.message}")
        }
    }

    suspend fun signInWithToken(token: String): GhUser {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("EMPTY_TOKEN")
        vault.saveToken(trimmed)
        val user = apiFactory().currentUser()
        vault.saveLogin(user.login)
        _state.value = AuthState(login = user.login, avatarUrl = user.avatarUrl, hasToken = true)
        logger.info("auth", "Signed in as ${user.login} with a personal access token")
        return user
    }

    suspend fun signInWithDeviceFlow(
        clientId: String,
        onCode: (DeviceCodeResponse) -> Unit
    ): GhUser {
        val flow = deviceFlowFactory()
        val device = flow.requestCode(clientId)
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
