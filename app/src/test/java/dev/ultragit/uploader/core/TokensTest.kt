package dev.ultragit.uploader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TokensTest {

    @Test
    fun `strips the whitespace a copy and paste leaves behind`() {
        assertEquals("ghp_abc123", Tokens.normalize("  ghp_abc123\n"))
        assertEquals("ghp_abc123", Tokens.normalize("ghp_ab\nc123"))
    }

    @Test
    fun `accepts both token families GitHub hands out`() {
        assertTrue(Tokens.looksValid("ghp_" + "a".repeat(36)))
        assertTrue(Tokens.looksValid("github_pat_" + "b".repeat(22)))
        assertTrue("enterprise installs still issue plain hex", Tokens.looksValid("a".repeat(40)))
    }

    @Test
    fun `knows which reported scopes allow a write`() {
        assertTrue(Tokens.canWrite("repo")!!)
        assertTrue(Tokens.canWrite("gist, repo, workflow")!!)
        assertTrue("public_repo can still write to public repositories", Tokens.canWrite("public_repo")!!)
        assertTrue(Tokens.canWrite("read:user, write:packages")!!)
        assertFalse("an empty header means a classic token without scopes", Tokens.canWrite("")!!)
        assertFalse(Tokens.canWrite("read:user, gist")!!)
        assertEquals("fine-grained tokens send no header", null, Tokens.canWrite(null))
    }

    @Test
    fun `rejects values that cannot be a token`() {
        assertFalse(Tokens.looksValid("mypassword"))
        assertFalse(Tokens.looksValid("ghp_short"))
        assertFalse(Tokens.looksValid(""))
    }
}
