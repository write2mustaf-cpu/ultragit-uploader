package dev.ultragit.uploader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenReportTest {

    @Test
    fun `the token prefix names the kind of credential`() {
        assertEquals(TokenKind.CLASSIC, TokenInspector.kind("ghp_" + "a".repeat(36)))
        assertEquals(TokenKind.FINE_GRAINED, TokenInspector.kind("github_pat_" + "a".repeat(22)))
        assertEquals(TokenKind.OAUTH, TokenInspector.kind("gho_" + "a".repeat(36)))
        assertEquals("a GitHub App user token is OAuth-shaped", TokenKind.OAUTH, TokenInspector.kind("ghu_" + "a".repeat(36)))
        assertEquals(TokenKind.APP, TokenInspector.kind("ghs_" + "a".repeat(36)))
        assertEquals(TokenKind.UNKNOWN, TokenInspector.kind(""))
        assertEquals(TokenKind.UNKNOWN, TokenInspector.kind("a".repeat(40)))
    }

    @Test
    fun `the fingerprint keeps both ends and never the middle`() {
        val token = "ghp_ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val shown = TokenInspector.fingerprint(token)
        assertEquals("ghp_…6789", shown)
        assertFalse("the middle must never be shown", shown.contains("KLMNOP"))
        assertEquals("•".repeat(8), TokenInspector.fingerprint("short"))
    }

    @Test
    fun `a missing scope header is unknown and an empty one is none`() {
        assertNull(TokenInspector.granted(null))
        assertEquals(emptySet<String>(), TokenInspector.granted(""))
        assertEquals(setOf("repo", "workflow"), TokenInspector.granted("repo, workflow"))
    }

    @Test
    fun `repo is required and workflow is not`() {
        val report = TokenInspector.report("ghp_" + "a".repeat(36), "workflow")
        assertEquals(listOf("repo"), report.missingRequired)
        assertEquals(listOf("repo", "workflow"), report.rows.map { it.name })
        assertTrue(report.rows.first().required)
        assertFalse(report.rows.last().required)
    }

    @Test
    fun `a read-only token is reported as such`() {
        val report = TokenInspector.report("ghp_" + "a".repeat(36), "read:user")
        assertEquals(false, report.canWrite)
        assertEquals(listOf("repo"), report.missingRequired)
    }

    @Test
    fun `a fine-grained token claims nothing either way`() {
        val report = TokenInspector.report("github_pat_" + "a".repeat(22), null)
        assertNull(report.canWrite)
        assertTrue("nothing may be called missing without a header", report.missingRequired.isEmpty())
        assertTrue(report.rows.all { it.granted == null })
    }

    @Test
    fun `an empty header on a classic token means no scopes`() {
        val report = TokenInspector.report("ghp_" + "a".repeat(36), "")
        assertEquals(false, report.canWrite)
        assertEquals(listOf("repo"), report.missingRequired)
    }

    @Test
    fun `an empty header on a fine-grained token means unknown, not read-only`() {
        // GitHub sends an empty x-oauth-scopes for fine-grained PATs and App tokens; the permissions
        // live in the token, so blocking here would refuse a working credential.
        listOf("github_pat_" + "a".repeat(22), "ghs_" + "a".repeat(36), "ghu_" + "a".repeat(36)).forEach { token ->
            val report = TokenInspector.report(token, "")
            assertNull("token=${TokenInspector.kind(token)}", report.canWrite)
            assertTrue(report.missingRequired.isEmpty())
            assertNull(report.header)
        }
    }

    @Test
    fun `a classic token with scopes keeps them`() {
        val report = TokenInspector.report("ghp_" + "a".repeat(36), "repo")
        assertEquals(setOf("repo"), report.granted)
        assertEquals(true, report.canWrite)
    }

    @Test
    fun `the report and the older canWrite helper agree`() {
        val token = "ghp_" + "a".repeat(36)
        listOf(null, "", "repo", "public_repo", "read:user", "write:packages", "workflow,repo").forEach { header ->
            assertEquals("header=$header", Tokens.canWrite(header), TokenInspector.report(token, header).canWrite)
        }
    }

    @Test
    fun `the device flow asks for both scopes in one approval`() {
        assertEquals("repo,workflow", TokenInspector.requestScope())
    }
}
