package dev.ultragit.uploader.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Tokens live in an AES/GCM blob whose key never leaves the Android Keystore (hardware-backed when
 * available). Nothing is ever written to logs, and backups exclude this file.
 */
class CredentialVault(context: Context) : TokenStore {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    @Volatile
    private var memoryToken: String? = null

    override fun saveToken(token: String) {
        memoryToken = token
        val encrypted = encrypt(token)
        prefs.edit().putString(KEY_TOKEN, encrypted).apply()
    }

    override fun token(): String? {
        memoryToken?.let { return it }
        val stored = prefs.getString(KEY_TOKEN, null) ?: return null
        val decrypted = decrypt(stored) ?: return null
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

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val data = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "$iv:$data"
    }

    private fun decrypt(payload: String): String? = runCatching {
        val parts = payload.split(':')
        if (parts.size != 2) return@runCatching null
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val data = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(data), Charsets.UTF_8)
    }.getOrNull()

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val PREFS = "ultragit_secure"
        private const val KEY_TOKEN = "github_token"
        private const val KEY_LOGIN = "github_login"
        private const val KEY_API = "github_api_base"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "ultragit_credential_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
