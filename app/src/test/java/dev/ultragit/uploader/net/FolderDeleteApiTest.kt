package dev.ultragit.uploader.net

import dev.ultragit.uploader.core.SpeedLimiter
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Removing a folder is five calls and one commit. What matters is that the tree really asks for
 * deletions (`sha: null`), that the new commit is parented on the branch head, and that the ref is
 * moved without force so a branch that moved underneath cannot be overwritten.
 */
class FolderDeleteApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: GitHubApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val base = server.url("/").toString().trimEnd('/')
        api = GitHubApi(
            ApiConfig(apiBaseUrl = base, uploadsBaseUrl = base, webBaseUrl = base, oauthBaseUrl = base),
            { "test-token" },
            OkHttpClient(),
            SpeedLimiter(0)
        )
    }

    @After
    fun tearDown() = server.shutdown()

    private fun json(body: String, code: Int = 200) = MockResponse()
        .setResponseCode(code)
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    private fun enqueueHappyPath() {
        server.enqueue(json("""{"name":"main","commit":{"sha":"head1"}}"""))
        server.enqueue(
            json(
                """
                {"sha":"root-tree","truncated":false,"tree":[
                  {"path":"README.md","type":"blob","sha":"r1"},
                  {"path":"docs","type":"tree","sha":"t1"},
                  {"path":"docs/a.txt","type":"blob","sha":"a1"},
                  {"path":"docs/deep/b.txt","type":"blob","sha":"b1"}
                ]}
                """.trimIndent()
            )
        )
        server.enqueue(json("""{"sha":"pruned-tree"}"""))
        server.enqueue(json("""{"sha":"commit1","message":"Delete docs"}"""))
        server.enqueue(json("""{"ref":"refs/heads/main","object":{"sha":"commit1"}}"""))
    }

    @Test
    fun `a recursive tree keeps the blobs and drops the folder entries`() = runBlocking {
        server.enqueue(
            json(
                """
                {"sha":"root-tree","truncated":false,"tree":[
                  {"path":"README.md","type":"blob","sha":"r1"},
                  {"path":"docs","type":"tree","sha":"t1"},
                  {"path":"docs/a.txt","type":"blob","sha":"a1"},
                  {"path":"docs/deep/b.txt","type":"blob","sha":"b1"}
                ]}
                """.trimIndent()
            )
        )

        val tree = api.listTree("owner", "repo", "main")

        assertEquals("root-tree", tree.sha)
        assertEquals(3, tree.tree.count { it.type == "blob" })
        assertFalse(tree.truncated)
        assertEquals("/repos/owner/repo/git/trees/main?recursive=1", server.takeRequest().path)
    }

    @Test
    fun `deleting a folder asks the tree to drop exactly those paths`() = runBlocking {
        enqueueHappyPath()

        api.deletePathsInOneCommit("owner", "repo", "main", listOf("docs/a.txt", "docs/deep/b.txt"), "Delete docs")

        val branchCall = server.takeRequest()
        assertEquals("/repos/owner/repo/branches/main", branchCall.path)
        server.takeRequest() // the recursive tree

        val treeCall = server.takeRequest()
        assertEquals("POST", treeCall.method)
        assertEquals("/repos/owner/repo/git/trees", treeCall.path)
        val treeBody = treeCall.body.readUtf8()
        assertTrue("the new tree must be based on the current one: $treeBody", treeBody.contains("\"base_tree\":\"root-tree\""))
        assertTrue("a deleted path is a null sha: $treeBody", treeBody.contains("\"path\":\"docs/a.txt\",\"mode\":\"100644\",\"type\":\"blob\",\"sha\":null"))
        assertTrue(treeBody.contains("\"path\":\"docs/deep/b.txt\""))
        assertFalse("nothing else may be touched", treeBody.contains("README.md"))

        val commitCall = server.takeRequest()
        assertEquals("/repos/owner/repo/git/commits", commitCall.path)
        val commitBody = commitCall.body.readUtf8()
        assertTrue(commitBody.contains("\"tree\":\"pruned-tree\""))
        assertTrue("the commit is parented on the head that was read", commitBody.contains("\"parents\":[\"head1\"]"))

        val refCall = server.takeRequest()
        assertEquals("PATCH", refCall.method)
        assertEquals("/repos/owner/repo/git/refs/heads/main", refCall.path)
        val refBody = refCall.body.readUtf8()
        assertTrue(refBody.contains("\"sha\":\"commit1\""))
        assertTrue("a branch that moved must fail, not be overwritten: $refBody", refBody.contains("\"force\":false"))
    }

    @Test
    fun `a branch that vanished deletes nothing`() = runBlocking {
        server.enqueue(json("""{"message":"Branch not found"}""", 404))

        val failure = runCatching {
            api.deletePathsInOneCommit("owner", "repo", "gone", listOf("docs/a.txt"), "Delete docs")
        }.exceptionOrNull()

        assertTrue(failure is GitHubException)
        assertEquals(404, (failure as GitHubException).status)
        assertEquals("no tree or commit may follow a missing branch", 1, server.requestCount)
    }

    @Test
    fun `an empty path list never reaches the network`() = runBlocking {
        val failure = runCatching {
            api.deletePathsInOneCommit("owner", "repo", "main", emptyList(), "Delete docs")
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals(0, server.requestCount)
    }

    private fun enqueueMovePath() {
        server.enqueue(json("""{"name":"main","commit":{"sha":"head1"}}"""))
        server.enqueue(
            json(
                """
                {"sha":"root-tree","truncated":false,"tree":[
                  {"path":"docs","type":"tree","sha":"t1"},
                  {"path":"docs/a.txt","type":"blob","sha":"a1","mode":"100644"},
                  {"path":"docs/deep/b.txt","type":"blob","sha":"b1","mode":"100755"},
                  {"path":"keep.txt","type":"blob","sha":"k1","mode":"100644"}
                ]}
                """.trimIndent()
            )
        )
        server.enqueue(json("""{"sha":"moved-tree"}"""))
        server.enqueue(json("""{"sha":"commit2"}"""))
        server.enqueue(json("""{"ref":"refs/heads/main","object":{"sha":"commit2"}}"""))
    }

    @Test
    fun `moving a file re-points the same blob and drops the old path`() = runBlocking {
        enqueueMovePath()

        api.movePath("owner", "repo", "main", "docs/a.txt", "docs/renamed.txt", "Move it")

        server.takeRequest() // branch
        server.takeRequest() // tree
        val treeBody = server.takeRequest().body.readUtf8()
        assertTrue(treeBody.contains("\"base_tree\":\"root-tree\""))
        assertTrue(
            "the blob must be reused, not re-uploaded: $treeBody",
            treeBody.contains("{\"path\":\"docs/renamed.txt\",\"mode\":\"100644\",\"type\":\"blob\",\"sha\":\"a1\"}")
        )
        assertTrue("the old path must go: $treeBody", treeBody.contains("{\"path\":\"docs/a.txt\",\"mode\":\"100644\",\"type\":\"blob\",\"sha\":null}"))
        assertFalse("nothing else may be touched", treeBody.contains("keep.txt"))
        val commitBody = server.takeRequest().body.readUtf8()
        assertTrue(commitBody.contains("\"parents\":[\"head1\"]"))
        val refBody = server.takeRequest().body.readUtf8()
        assertTrue(refBody.contains("\"force\":false"))
    }

    @Test
    fun `moving a folder keeps every blob and its mode`() = runBlocking {
        enqueueMovePath()

        api.movePath("owner", "repo", "main", "docs", "archive/docs", "Move folder")

        server.takeRequest()
        server.takeRequest()
        val treeBody = server.takeRequest().body.readUtf8()
        assertTrue(treeBody.contains("\"path\":\"archive/docs/a.txt\",\"mode\":\"100644\",\"type\":\"blob\",\"sha\":\"a1\""))
        assertTrue(
            "an executable bit must survive the move: $treeBody",
            treeBody.contains("\"path\":\"archive/docs/deep/b.txt\",\"mode\":\"100755\",\"type\":\"blob\",\"sha\":\"b1\"")
        )
        assertTrue(treeBody.contains("\"path\":\"docs/a.txt\"") && treeBody.contains("\"sha\":null"))
        assertFalse("the sibling outside the folder stays", treeBody.contains("keep.txt"))
    }

    @Test
    fun `a move onto an existing path is refused before the branch is touched`() = runBlocking {
        server.enqueue(json("""{"name":"main","commit":{"sha":"head1"}}"""))
        server.enqueue(
            json("""{"sha":"root","truncated":false,"tree":[{"path":"a.txt","type":"blob","sha":"a1"},{"path":"b.txt","type":"blob","sha":"b1"}]}""")
        )

        val failure = runCatching { api.movePath("owner", "repo", "main", "a.txt", "b.txt", "Move") }
            .exceptionOrNull()

        assertEquals(422, (failure as GitHubException).status)
        assertEquals("no tree write may follow a refused move", 2, server.requestCount)
    }

    @Test
    fun `a move that would land inside itself is refused without a request`() = runBlocking {
        val failure = runCatching { api.movePath("owner", "repo", "main", "docs", "docs/inner", "Move") }
            .exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `several entries move in one tree write and one commit`() = runBlocking {
        server.enqueue(json("""{"name":"main","commit":{"sha":"head1"}}"""))
        server.enqueue(
            json(
                """{"sha":"root-tree","truncated":false,"tree":[
                  {"path":"one/a.bin","type":"blob","sha":"a1","mode":"100644"},
                  {"path":"two/b.bin","type":"blob","sha":"b1","mode":"100755"},
                  {"path":"keep.txt","type":"blob","sha":"k1","mode":"100644"}
                ]}"""
            )
        )
        server.enqueue(json("""{"sha":"moved-tree"}"""))
        server.enqueue(json("""{"sha":"commit2"}"""))
        server.enqueue(json("""{"ref":"refs/heads/main","object":{"sha":"commit2"}}"""))

        api.movePaths(
            "owner", "repo", "main",
            listOf("one/a.bin" to "archive/a.bin", "two/b.bin" to "archive/b.bin"),
            "Move two files"
        )

        server.takeRequest()
        server.takeRequest()
        val treeBody = server.takeRequest().body.readUtf8()
        assertTrue(treeBody.contains("{\"path\":\"archive/a.bin\",\"mode\":\"100644\",\"type\":\"blob\",\"sha\":\"a1\"}"))
        assertTrue(treeBody.contains("{\"path\":\"archive/b.bin\",\"mode\":\"100755\",\"type\":\"blob\",\"sha\":\"b1\"}"))
        assertTrue(treeBody.contains("{\"path\":\"one/a.bin\",\"mode\":\"100644\",\"type\":\"blob\",\"sha\":null}"))
        assertTrue(treeBody.contains("{\"path\":\"two/b.bin\",\"mode\":\"100755\",\"type\":\"blob\",\"sha\":null}"))
        assertFalse("a file outside the move is untouched", treeBody.contains("keep.txt"))
        assertTrue("one commit for the batch", server.takeRequest().body.readUtf8().contains("\"parents\":[\"head1\"]"))
        assertEquals("branch, tree, tree write, commit, ref", 5, server.requestCount)
    }

    @Test
    fun `two moves cannot land on the same path`() = runBlocking {
        val failure = runCatching {
            api.movePaths("o", "r", "main", listOf("a/x" to "z/y", "b/x" to "z/y"), "Move")
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a batch whose destination exists is refused before the branch is touched`() = runBlocking {
        server.enqueue(json("""{"name":"main","commit":{"sha":"head1"}}"""))
        server.enqueue(
            json("""{"sha":"root","truncated":false,"tree":[{"path":"a.bin","type":"blob","sha":"a1"},{"path":"taken/b.bin","type":"blob","sha":"b1"},{"path":"c.bin","type":"blob","sha":"c1"}]}""")
        )

        val failure = runCatching {
            api.movePaths("o", "r", "main", listOf("a.bin" to "taken/b.bin", "c.bin" to "ok.bin"), "Move")
        }.exceptionOrNull()

        assertEquals(422, (failure as GitHubException).status)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a truncated tree is reported instead of being trusted`() = runBlocking {
        server.enqueue(
            json("""{"sha":"root","truncated":true,"tree":[{"path":"a","type":"blob","sha":"1"}]}""")
        )

        val tree = api.listTree("owner", "repo", "main")

        assertTrue(tree.truncated)
    }
}
