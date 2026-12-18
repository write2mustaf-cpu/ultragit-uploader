package dev.ultragit.uploader.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The vault is the only place a token may live: it has to round-trip, forget, and never lie. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CredentialVaultTest {

    private fun context() = ApplicationProvider.getApplicationContext<Context>()

    private fun vault(crypto: TokenCrypto = SoftwareCrypto()) = CredentialVault(context(), crypto)

    @Test
    fun `a token round-trips through the cipher`() {
        val vault = vault()
        vault.saveToken("ghp_" + "a".repeat(36))
        assertTrue(vault.hasToken())
        assertEquals("ghp_" + "a".repeat(36), vault.token())
    }

    @Test
    fun `clear forgets the token`() {
        val vault = vault()
        vault.saveToken("ghp_" + "a".repeat(36))
        vault.clear()
        assertFalse(vault.hasToken())
        assertNull(vault.token())
    }

    @Test
    fun `a fresh instance reads what an earlier one wrote`() {
        vault().saveToken("ghp_" + "b".repeat(36))
        val second = vault()
        assertTrue("the ciphertext must survive a new instance", second.hasToken())
        assertEquals("ghp_" + "b".repeat(36), second.token())
    }

    @Test
    fun `a keystore that refuses leaves no half-stored token behind`() {
        val vault = vault(crypto = object : TokenCrypto {
            override fun encrypt(plain: String) = throw java.security.KeyStoreException("no keystore")
            override fun decrypt(payload: String): String? = null
        })
        try {
            vault.saveToken("ghp_" + "c".repeat(36))
            fail("a failing cipher must not look like success")
        } catch (expected: VaultUnavailableException) {
            assertFalse("nothing may be reported as stored", vault.hasToken())
            assertNull(vault.token())
        }
    }

    @Test
    fun `an unreadable payload is treated as no token`() {
        vault().saveToken("ghp_" + "d".repeat(36))
        context().getSharedPreferences("ultragit_secure", Context.MODE_PRIVATE)
            .edit().putString("github_token", "not-a-payload").commit()
        val fresh = CredentialVault(context(), SoftwareCrypto())
        assertNull("a corrupt blob must not decrypt into garbage", fresh.token())
    }
}
