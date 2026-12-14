package dev.ultragit.uploader.net

import dev.ultragit.uploader.core.ArchiveExtractor
import dev.ultragit.uploader.core.FileRandomAccessSource
import dev.ultragit.uploader.core.Hashing
import dev.ultragit.uploader.core.SpeedLimiter
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.Random
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Live proof of the unpack path against the real Git Data API: a ZIP is turned into files, each one
 * becomes a blob, and GitHub's stored blob id is compared with the id computed locally from the
 * extracted bytes. Runs on a throw-away branch that is deleted afterwards.
 *
 * ```
 * ULTRAGIT_LIVE_TESTS=1 GITHUB_TOKEN=... ULTRAGIT_TEST_REPO=owner/repo \
 *   gradle :app:testDebugUnitTest --tests '*RepoTreeLiveTest*'
 * ```
 */
class RepoTreeLiveTest {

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
    fun `a zip becomes byte-identical files on a branch`() = runBlocking {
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

        val binary = ByteArray(300 * 1024).also { Random(7).nextBytes(it) }
        val arabic = "مرحبا بالعالم — UltraGit\n".repeat(200).toByteArray()
        val zip = File.createTempFile("ultragit-tree", ".zip").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(zip)).use { out ->
            fun entry(name: String, bytes: ByteArray) {
                out.putNextEntry(ZipEntry(name))
                out.write(bytes)
                out.closeEntry()
            }
            entry("app/src/main.kt", "fun main() = println(\"hi\")\n".toByteArray())
            entry("app/assets/logo.bin", binary)
            entry("app/docs/readme.md", arabic)
        }

        val workDir = File(zip.parentFile, "ultragit-tree-out-${System.currentTimeMillis()}").apply { mkdirs() }
        val extracted = ArchiveExtractor.extract(FileRandomAccessSource(zip).openStream(0, zip.length()), workDir)
        assertEquals(3, extracted.size)

        val branch = "ultragit-live-tree-${System.currentTimeMillis()}"
        api.createRef(owner, repo, branch, base)
        try {
            val entries = extracted.map { item ->
                val length = item.file.length()
                val blob = api.createBlob(owner, repo, length, { item.file.inputStream() })
                // GitHub answers a blob creation with its id only; that id is the proof of the bytes.
                assertEquals(
                    "github blob id of ${item.path}",
                    Hashing.gitBlobSha1(item.file.readBytes()),
                    blob.sha
                )
                GhTreeEntry(path = item.path, sha = blob.sha)
            }

            val tree = api.createTree(owner, repo, null, entries)
            val commit = api.createCommit(owner, repo, "UltraGit live unpack verification", tree.sha, base)
            api.updateRef(owner, repo, branch, commit.sha)

            // Read the branch back: GitHub's stored id must equal the locally computed one.
            extracted.forEach { item ->
                assertEquals(
                    "content of ${item.path} after commit",
                    Hashing.gitBlobSha1(item.file.readBytes()),
                    api.getFileSha(owner, repo, item.path, branch)
                )
            }
            assertEquals(
                "binary content survives the round trip",
                Hashing.sha256(binary),
                Hashing.sha256(extracted.first { it.path.endsWith("logo.bin") }.file)
            )
        } finally {
            runCatching { api.deleteRef(owner, repo, branch) }
            workDir.deleteRecursively()
            zip.delete()
        }
        assertTrue(true)
    }
}
