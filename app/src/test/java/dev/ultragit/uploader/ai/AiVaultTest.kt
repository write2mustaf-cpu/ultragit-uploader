package dev.ultragit.uploader.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

/**
 * Robolectric has no AndroidKeyStore, so the cipher is injected: a reversible stand-in that hides the
 * plaintext the same way (the stored blob must never contain the key). What these tests pin down is
 * the storage contract — one key per provider, no plaintext on disk, no silent blank keys.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiVaultTest {

    /** Not encryption, just obfuscation: enough to prove the vault never stores what it was given. */
    private object TestBox : SecretBox {
        override fun encrypt(plain: String): String =
            "t1:" + Base64.getEncoder().encodeToString(plain.reversed().toByteArray())

        override fun decrypt(payload: String): String? = runCatching {
            if (!payload.startsWith("t1:")) return null
            String(Base64.getDecoder().decode(payload.removePrefix("t1:"))).reversed()
        }.getOrNull()
    }

    private fun context() = ApplicationProvider.getApplicationContext<android.app.Application>()

    private fun vault(): AiVault {
        context().getSharedPreferences("ultragit_ai", Context.MODE_PRIVATE).edit().clear().commit()
        return AiVault(context(), TestBox)
    }

    @Test
    fun `a key is stored per provider and survives a new vault`() {
        val first = vault()
        first.saveKey(AiProvider.OPENAI, "sk-openai-123456")
        first.saveKey(AiProvider.GROQ, "gsk-groq-abcdef")

        val second = AiVault(context(), TestBox)
        assertEquals("sk-openai-123456", second.key(AiProvider.OPENAI))
        assertEquals("gsk-groq-abcdef", second.key(AiProvider.GROQ))
        assertNull(second.key(AiProvider.ANTHROPIC))
        assertEquals(setOf(AiProvider.OPENAI, AiProvider.GROQ), second.providersWithKeys())
    }

    @Test
    fun `clearing one provider leaves the others alone`() {
        val vault = vault()
        vault.saveKey(AiProvider.OPENAI, "one")
        vault.saveKey(AiProvider.GEMINI, "two")
        vault.clearKey(AiProvider.OPENAI)
        assertFalse(vault.hasKey(AiProvider.OPENAI))
        assertEquals("two", vault.key(AiProvider.GEMINI))
    }

    @Test
    fun `an empty key clears instead of storing a blank`() {
        val vault = vault()
        vault.saveKey(AiProvider.MISTRAL, "abc")
        vault.saveKey(AiProvider.MISTRAL, "   ")
        assertFalse(vault.hasKey(AiProvider.MISTRAL))
    }

    @Test
    fun `a key is trimmed before it is stored`() {
        val vault = vault()
        vault.saveKey(AiProvider.DEEPSEEK, "  sk-padded  ")
        assertEquals("sk-padded", vault.key(AiProvider.DEEPSEEK))
    }

    @Test
    fun `the stored blob is not the key`() {
        val vault = vault()
        vault.saveKey(AiProvider.OPENAI, "sk-plaintext-must-not-appear")
        val prefs = context().getSharedPreferences("ultragit_ai", Context.MODE_PRIVATE).all
        val raw = prefs.entries.joinToString(" ") { "${it.key}=${it.value}" }
        assertFalse(raw.contains("sk-plaintext-must-not-appear"))
        assertTrue(raw.contains("ai_key_openai"))
    }

    @Test
    fun `a keystore failure is reported instead of falling back to plaintext`() {
        val broken = object : SecretBox {
            override fun encrypt(plain: String): String? = null
            override fun decrypt(payload: String): String? = null
        }
        val vault = AiVault(context(), broken)
        val failure = runCatching { vault.saveKey(AiProvider.OPENAI, "sk-x") }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertFalse(vault.hasKey(AiProvider.OPENAI))
    }

    @Test
    fun `the masked form shows the ends only`() {
        val vault = vault()
        vault.saveKey(AiProvider.OPENAI, "sk-abcdefghijklmnop")
        val masked = vault.maskedKey(AiProvider.OPENAI)!!
        assertTrue(masked.startsWith("sk-a"))
        assertTrue(masked.endsWith("mnop"))
        assertFalse(masked.contains("efgh"))
    }

    @Test
    fun `a short key is masked completely`() {
        val vault = vault()
        vault.saveKey(AiProvider.OPENAI, "abc")
        assertEquals("•••", vault.maskedKey(AiProvider.OPENAI))
    }

    @Test
    fun `a key the cipher cannot read is reported missing and dropped`() {
        vault().saveKey(AiProvider.OPENAI, "sk-openai-123456")
        // A Keystore entry lost to a restored backup leaves a blob that no longer decrypts.
        context().getSharedPreferences("ultragit_ai", Context.MODE_PRIVATE).edit()
            .putString("ai_key_openai", "t1:not-base64-@@@").commit()

        // A new instance, so the in-memory cache cannot answer for a blob it never read.
        val reopened = AiVault(context(), TestBox)
        assertNull(reopened.key(AiProvider.OPENAI))
        assertFalse(reopened.hasKey(AiProvider.OPENAI))
        assertFalse(
            context().getSharedPreferences("ultragit_ai", Context.MODE_PRIVATE)
                .contains("ai_key_openai")
        )
    }
}
