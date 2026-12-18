package dev.ultragit.uploader.data

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256/GCM under a key that lives in this process instead of the Android Keystore, which the JVM
 * the tests run on does not provide. Same transformation and the same `iv:data` format as the real
 * vault, so everything above it is exercised unchanged.
 */
class SoftwareCrypto : TokenCrypto {

    override fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val data = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return b64(cipher.iv) + ":" + b64(data)
    }

    override fun decrypt(payload: String): String? = runCatching {
        val (iv, data) = payload.split(':')
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, unb64(iv)))
        String(cipher.doFinal(unb64(data)), Charsets.UTF_8)
    }.getOrNull()

    private fun b64(bytes: ByteArray) = java.util.Base64.getEncoder().encodeToString(bytes)

    private fun unb64(text: String) = java.util.Base64.getDecoder().decode(text)

    private companion object {
        val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256, SecureRandom()) }.generateKey()
    }
}
