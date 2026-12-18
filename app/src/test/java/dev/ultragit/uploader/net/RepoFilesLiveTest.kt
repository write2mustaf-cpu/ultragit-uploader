package dev.ultragit.uploader.net

import dev.ultragit.uploader.core.Base64Codec
import dev.ultragit.uploader.core.SpeedLimiter
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * Live proof of the repository browser against the real Contents API: a file is committed to a
 * throw-away branch, found by the listing, deleted through the same call the UI uses, and the
 * listing is checked again to prove it is gone. The branch is deleted afterwards.
 *
 * ```
 * ULTRAGIT_LIVE_TESTS=1 GITHUB_TOKEN=... ULTRAGIT_TEST_REPO=owner/repo \
 *   gradle :app:testDebugUnitTest --tests '*RepoFilesLiveTest*'
 * ```
 */
class RepoFilesLiveTest {

    private val token: String? = System.getenv("GITHUB_TOKEN")
    private val slug: String? = System.getenv("ULTRAGIT_TEST_REPO")
    private val enabled: Boolean = System.getenv("ULTRAGIT_LIVE_TESTS") == "1"

    @Before
    fun requireEnvironment() {
        assumeTrue("live tests are opt-in", enabled)
        assumeTrue("GITHUB_TOKEN is required", !token.isNullOrBlank())
        assumeTrue("ULTRAGIT_TEST_REPO is required", !slug.isNullOrBlank())
    }

    @Test
    fun `a folder goes in one commit and its siblings survive`() = runBlocking {
        val (owner, repo) = slug!!.split("/")
        val api = GitHubApi(ApiConfig(), { token }, OkHttpClient(), SpeedLimiter(0))
        val repoInfo = api.getRepo(owner, repo)
        val base = api.getBranch(owner, repo, repoInfo.defaultBranch)?.commit?.sha
            ?: error("no default branch")
        val branch = "ultragit-folder-${System.currentTimeMillis()}"
        api.createRef(owner, repo, branch, base)
        val stamp = System.currentTimeMillis()
        val folder = "ultragit-tmp-$stamp"
        val keep = "ultragit-keep-$stamp.txt"
        try {
            listOf("$folder/a.txt", "$folder/deep/b.txt", "$folder/deep/er/c.txt").forEach { path ->
                api.putFile(owner, repo, path, Base64Codec.encode("x".toByteArray()), "Add $path", branch)
            }
            api.putFile(owner, repo, keep, Base64Codec.encode("keep me".toByteArray()), "Add $keep", branch)
            val keepSha = api.getFileSha(owner, repo, keep, branch)
            val before = api.getBranch(owner, repo, branch)!!.commit.sha

            val paths = api.listTree(owner, repo, branch).tree
                .filter { it.type == "blob" && it.path.startsWith("$folder/") }
                .map { it.path }
            assertEquals("the tree must see all three files: $paths", 3, paths.size)

            api.deletePathsInOneCommit(owner, repo, branch, paths, "Delete $folder")

            assertTrue(
                "the folder must be gone: ${api.listContents(owner, repo, folder, branch)}",
                api.listContents(owner, repo, folder, branch).isEmpty()
            )
            assertEquals(
                "a sibling must keep its exact bytes",
                keepSha,
                api.getFileSha(owner, repo, keep, branch)
            )
            val head = api.getBranch(owner, repo, branch)!!.commit.sha
            val commit = api.getCommit(owner, repo, head)
            assertEquals("Delete $folder", commit.message)
            assertEquals(
                "three files must cost exactly one commit",
                listOf(before),
                commit.parents.map { it.sha }
            )
        } finally {
            runCatching { api.deleteRef(owner, repo, branch) }
        }
    }

    @Test
    fun `a move re-points the same blob and costs one commit`() = runBlocking {
        val (owner, repo) = slug!!.split("/")
        val api = GitHubApi(ApiConfig(), { token }, OkHttpClient(), SpeedLimiter(0))
        val repoInfo = api.getRepo(owner, repo)
        val base = api.getBranch(owner, repo, repoInfo.defaultBranch)?.commit?.sha
            ?: error("no default branch")
        val branch = "ultragit-move-${System.currentTimeMillis()}"
        api.createRef(owner, repo, branch, base)
        val stamp = System.currentTimeMillis()
        try {
            val source = "ultragit-src-$stamp/a.bin"
            api.putFile(owner, repo, source, Base64Codec.encode(ByteArray(2048) { 7 }), "Add $source", branch)
            val blobSha = api.getFileSha(owner, repo, source, branch)
            val before = api.getBranch(owner, repo, branch)!!.commit.sha

            api.movePath(owner, repo, branch, source, "ultragit-dst-$stamp/b.bin", "Move it")

            assertEquals(
                "the same blob must be re-pointed, not re-uploaded",
                blobSha,
                api.getFileSha(owner, repo, "ultragit-dst-$stamp/b.bin", branch)
            )
            assertTrue(
                "the old folder must be empty: ${api.listContents(owner, repo, "ultragit-src-$stamp", branch)}",
                api.listContents(owner, repo, "ultragit-src-$stamp", branch).isEmpty()
            )
            val head = api.getBranch(owner, repo, branch)!!.commit.sha
            assertEquals(listOf(before), api.getCommit(owner, repo, head).parents.map { it.sha })

            // A folder move has to carry every blob, modes included.
            val folder = "ultragit-fold-$stamp"
            listOf("$folder/x.txt", "$folder/deep/y.txt").forEach { path ->
                api.putFile(owner, repo, path, Base64Codec.encode(path.toByteArray()), "Add $path", branch)
            }
            val xSha = api.getFileSha(owner, repo, "$folder/x.txt", branch)
            val ySha = api.getFileSha(owner, repo, "$folder/deep/y.txt", branch)
            api.movePath(owner, repo, branch, folder, "ultragit-fold-moved-$stamp", "Move the folder")

            assertEquals(
                "every blob follows the folder",
                xSha,
                api.getFileSha(owner, repo, "ultragit-fold-moved-$stamp/x.txt", branch)
            )
            assertEquals(
                "the nested file keeps its bytes",
                ySha,
                api.getFileSha(owner, repo, "ultragit-fold-moved-$stamp/deep/y.txt", branch)
            )
            assertTrue(api.listContents(owner, repo, folder, branch).isEmpty())
        } finally {
            runCatching { api.deleteRef(owner, repo, branch) }
        }
    }

    @Test
    fun `a batch of files moves in one commit with every blob intact`() = runBlocking {
        val (owner, repo) = slug!!.split("/")
        val api = GitHubApi(ApiConfig(), { token }, OkHttpClient(), SpeedLimiter(0))
        val repoInfo = api.getRepo(owner, repo)
        val base = api.getBranch(owner, repo, repoInfo.defaultBranch)?.commit?.sha
            ?: error("no default branch")
        val branch = "ultragit-batch-${System.currentTimeMillis()}"
        api.createRef(owner, repo, branch, base)
        val stamp = System.currentTimeMillis()
        try {
            val sources = listOf(
                "ultragit-b1-$stamp/one.apk" to "ultragit-b2-$stamp/one.apk",
                "ultragit-b1-$stamp/two.apk" to "ultragit-b2-$stamp/two.apk",
                "ultragit-b1-$stamp/three.apk" to "ultragit-b2-$stamp/three.apk"
            )
            sources.forEach { (path, _) ->
                api.putFile(owner, repo, path, Base64Codec.encode(path.toByteArray()), "Add $path", branch)
            }
            val shas = sources.associate { (from, _) -> from to api.getFileSha(owner, repo, from, branch) }
            val before = api.getBranch(owner, repo, branch)!!.commit.sha

            api.movePaths(owner, repo, branch, sources, "Move three files")

            sources.forEach { (from, to) ->
                assertEquals(
                    "the blob must travel untouched",
                    shas[from],
                    api.getFileSha(owner, repo, to, branch)
                )
            }
            assertTrue(api.listContents(owner, repo, "ultragit-b1-$stamp", branch).isEmpty())
            val head = api.getBranch(owner, repo, branch)!!.commit.sha
            assertEquals(
                "one commit for three files",
                listOf(before),
                api.getCommit(owner, repo, head).parents.map { it.sha }
            )
        } finally {
            runCatching { api.deleteRef(owner, repo, branch) }
        }
    }

    @Test
    fun `a folder and a file go in one commit, and the sibling survives`() = runBlocking {
        val (owner, repo) = slug!!.split("/")
        val api = GitHubApi(ApiConfig(), { token }, OkHttpClient(), SpeedLimiter(0))
        val repoInfo = api.getRepo(owner, repo)
        val base = api.getBranch(owner, repo, repoInfo.defaultBranch)?.commit?.sha
            ?: error("no default branch")
        val branch = "ultragit-mixed-${System.currentTimeMillis()}"
        api.createRef(owner, repo, branch, base)
        val stamp = System.currentTimeMillis()
        val folder = "ultragit-mixed-$stamp/folder"
        try {
            val paths = listOf("$folder/a.txt", "$folder/deep/b.txt", "ultragit-mixed-$stamp/loose.txt", "ultragit-mixed-$stamp/keep.txt")
            paths.forEach { path ->
                api.putFile(owner, repo, path, Base64Codec.encode(path.toByteArray()), "Add $path", branch)
            }
            val tree = api.listTree(owner, repo, branch).tree
            val picked = listOf(
                GhContentEntry(name = "folder", path = folder, sha = "t", type = "dir"),
                GhContentEntry(name = "loose.txt", path = "ultragit-mixed-$stamp/loose.txt", sha = "b", type = "file")
            )
            val doomed = DeletePlan.paths(picked, tree)
            assertEquals(3, doomed.size)
            val before = api.getBranch(owner, repo, branch)!!.commit.sha

            api.deletePathsInOneCommit(owner, repo, branch, doomed, "Delete a folder and a file")

            assertTrue(api.listContents(owner, repo, folder, branch).isEmpty())
            assertNull(api.getFileSha(owner, repo, "ultragit-mixed-$stamp/loose.txt", branch))
            assertNotNull("the unpicked sibling stays", api.getFileSha(owner, repo, "ultragit-mixed-$stamp/keep.txt", branch))
            val head = api.getBranch(owner, repo, branch)!!.commit.sha
            assertEquals("one commit for the batch", listOf(before), api.getCommit(owner, repo, head).parents.map { it.sha })
        } finally {
            runCatching { api.deleteRef(owner, repo, branch) }
        }
    }

    @Test
    fun `the browser's branch argument decides what is visible`() = runBlocking {
        // Switching branch is the feature's whole point: the same listing call must show the file on
        // the branch that has it and not on the default branch.
        val (owner, repo) = slug!!.split("/")
        val api = GitHubApi(ApiConfig(), { token }, OkHttpClient(), SpeedLimiter(0))
        val repoInfo = api.getRepo(owner, repo)
        val base = api.getBranch(owner, repo, repoInfo.defaultBranch)?.commit?.sha
            ?: error("no default branch")
        val branch = "ultragit-branch-${System.currentTimeMillis()}"
        api.createRef(owner, repo, branch, base)
        val name = "only-on-feature-${System.currentTimeMillis()}.txt"
        try {
            api.putFile(owner, repo, name, Base64Codec.encode("on the feature branch".toByteArray()), "Add $name", branch)

            val onFeature = api.listContents(owner, repo, "", branch)
            assertTrue(
                "the file must be visible on the branch that has it: ${onFeature.map { it.name }}",
                onFeature.any { it.name == name }
            )
            val onDefault = api.listContents(owner, repo, "", repoInfo.defaultBranch)
            assertFalse(
                "the file must not leak into the default branch listing: ${onDefault.map { it.name }}",
                onDefault.any { it.name == name }
            )
        } finally {
            runCatching { api.deleteRef(owner, repo, branch) }
        }
    }

    @Test
    fun `a file is listed and deleted on a real branch`() = runBlocking {
        val (owner, repo) = slug!!.split("/")
        val http = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.MINUTES)
            .readTimeout(10, TimeUnit.MINUTES)
            .build()
        val api = GitHubApi(ApiConfig(), { token }, http, SpeedLimiter(0))
        val repoInfo = api.getRepo(owner, repo)
        val base = api.getBranch(owner, repo, repoInfo.defaultBranch)?.commit?.sha
            ?: error("no default branch")
        val branch = "ultragit-files-${System.currentTimeMillis()}"
        api.createRef(owner, repo, branch, base)
        val name = "ultragit-browser-${System.currentTimeMillis()}.txt"
        val content = "مرحبا — a file the browser has to find and delete\n".repeat(20)
        try {
            api.putFile(
                owner = owner,
                repo = repo,
                path = name,
                contentBase64 = Base64Codec.encode(content.toByteArray()),
                message = "Add $name",
                branch = branch
            )

            val entries = api.listContents(owner, repo, "", branch)
            val entry = entries.firstOrNull { it.name == name }
                ?: error("the listing did not contain $name: ${entries.map { it.name }}")
            assertFalse("a file must not be reported as a folder", entry.isDirectory)
            assertEquals("wrong size reported by GitHub", content.toByteArray().size.toLong(), entry.size)
            assertTrue("the row must carry a blob sha", entry.sha.isNotBlank())

            api.deleteFile(owner, repo, entry.path, entry.sha, "Delete $name", branch)

            val after = api.listContents(owner, repo, "", branch)
            assertTrue(
                "the deleted file is still listed: ${after.map { it.name }}",
                after.none { it.name == name }
            )
        } finally {
            runCatching { api.deleteRef(owner, repo, branch) }
        }
    }
}
