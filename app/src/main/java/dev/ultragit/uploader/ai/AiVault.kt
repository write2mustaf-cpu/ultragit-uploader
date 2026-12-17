package dev.ultragit.uploader.ai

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
 * The encryption step, behind an interface so the storage rules can be tested on the JVM: Robolectric
 * has no AndroidKeyStore, and a test that cannot run the real cipher should still be able to prove
 * that keys are kept per provider, masked, and cleared correctly.
 */
interface SecretBox {
    fun encrypt(plain: String): String?
    fun decrypt(payload: String): String?
}

/**
 * AES/GCM under a key that never leaves the Android Keystore (hardware-backed when the device has it).
 * The GitHub token uses a different alias, so clearing one never touches the other.
 */
class KeystoreSecretBox(private val alias: String = "ultragit_ai_key_v1") : SecretBox {

    override fun encrypt(plain: String): String? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val data = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        "$iv:$data"
    }.getOrNull()

    override fun decrypt(payload: String): String? = runCatching {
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
        (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/** One encrypted key per provider. Nothing is written to a log, and backups exclude this file. */
class AiVault(context: Context, private val box: SecretBox = KeystoreSecretBox()) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val memory = mutableMapOf<String, String>()

    @Synchronized
    fun saveKey(provider: AiProvider, key: String) {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) {
            clearKey(provider)
            return
        }
        val encrypted = box.encrypt(trimmed)
        if (encrypted == null) {
            // Storing plaintext as a fallback would defeat the point; report instead of pretending.
            throw IllegalStateException("The Android Keystore refused to encrypt the key")
        }
        memory[provider.id] = trimmed
        prefs.edit().putString(prefKey(provider), encrypted).apply()
    }

    @Synchronized
    fun key(provider: AiProvider): String? {
        memory[provider.id]?.let { return it }
        val stored = prefs.getString(prefKey(provider), null) ?: return null
        val plain = box.decrypt(stored)
        if (plain == null) {
            // A key encrypted by a Keystore entry that is gone (restored backup, cleared credentials)
            // can never be read again. Keeping it would show "key saved" and then fail every call.
            prefs.edit().remove(prefKey(provider)).apply()
            return null
        }
        memory[provider.id] = plain
        return plain
    }

    /** True only when a usable key can actually be decrypted, not merely when a blob exists. */
    @Synchronized
    fun hasKey(provider: AiProvider): Boolean = key(provider) != null

    @Synchronized
    fun clearKey(provider: AiProvider) {
        memory.remove(provider.id)
        prefs.edit().remove(prefKey(provider)).apply()
    }

    /** Masked form for the UI: the user recognises the key without it being readable over a shoulder. */
    @Synchronized
    fun maskedKey(provider: AiProvider): String? {
        val key = key(provider) ?: return null
        return if (key.length <= 8) "•".repeat(key.length) else "${key.take(4)}${"•".repeat(6)}${key.takeLast(4)}"
    }

    @Synchronized
    fun providersWithKeys(): Set<AiProvider> = AiProvider.entries.filter { hasKey(it) }.toSet()

    private fun prefKey(provider: AiProvider) = "ai_key_${provider.id}"

    companion object {
        private const val PREFS = "ultragit_ai"
    }
}
