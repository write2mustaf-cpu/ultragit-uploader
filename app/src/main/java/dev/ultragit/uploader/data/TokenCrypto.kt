package dev.ultragit.uploader.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Thrown when the device cannot encrypt, so no token may be claimed as stored. */
class VaultUnavailableException(cause: Throwable) :
    IllegalStateException("VAULT_UNAVAILABLE", cause)

/**
 * The only thing the vault needs from a keystore: turn a token into a blob and back.
 *
 * Separated so the vault itself can be tested on a JVM, where `AndroidKeyStore` does not exist, and
 * so a future hardware-backed implementation can replace it without touching the storage format.
 */
interface TokenCrypto {
    fun encrypt(plain: String): String

    /** `null` when the payload cannot be read (a different device, or a wiped keystore). */
    fun decrypt(payload: String): String?
}

/**
 * AES-256/GCM under a key that is generated inside the Android Keystore and never leaves it.
 * Hardware-backed where the device provides it.
 */
class KeystoreCrypto : TokenCrypto {

    override fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val data = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "$iv:$data"
    }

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

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "ultragit_credential_key_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/** Chosen once per process; a test replaces the factory before the container is built. */
object VaultCrypto {
    @Volatile
    var factory: () -> TokenCrypto = { KeystoreCrypto() }

    fun create(): TokenCrypto = factory()
}
