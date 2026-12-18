package dev.ultragit.uploader.data

import android.content.Context

/**
 * Tokens live in an AES/GCM blob whose key never leaves the Android Keystore (hardware-backed when
 * available). Nothing is ever written to logs, and backups exclude this file.
 */
class CredentialVault(
    context: Context,
    private val crypto: TokenCrypto = VaultCrypto.create()
) : TokenStore {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    @Volatile
    private var memoryToken: String? = null

    override fun saveToken(token: String) {
        // Encrypt before claiming anything: when the Keystore refuses, hasToken() must keep saying
        // no instead of reporting a token that a restart will not find.
        val encrypted = try {
            crypto.encrypt(token)
        } catch (e: Exception) {
            throw VaultUnavailableException(e)
        }
        prefs.edit().putString(KEY_TOKEN, encrypted).apply()
        memoryToken = token
    }

    override fun token(): String? {
        memoryToken?.let { return it }
        val stored = prefs.getString(KEY_TOKEN, null) ?: return null
        val decrypted = crypto.decrypt(stored) ?: return null
        memoryToken = decrypted
        return decrypted
    }

    override fun hasToken(): Boolean = memoryToken != null || prefs.contains(KEY_TOKEN)

    override fun clear() {
        memoryToken = null
        prefs.edit().remove(KEY_TOKEN).apply()
    }

    override fun saveLogin(login: String) = prefs.edit().putString(KEY_LOGIN, login).apply()

    override fun login(): String? = prefs.getString(KEY_LOGIN, null)

    fun saveApiBase(url: String) = prefs.edit().putString(KEY_API, url).apply()

    fun apiBase(): String? = prefs.getString(KEY_API, null)

    private companion object {
        const val PREFS = "ultragit_secure"
        const val KEY_TOKEN = "github_token"
        const val KEY_LOGIN = "github_login"
        const val KEY_API = "github_api_base"
    }
}
