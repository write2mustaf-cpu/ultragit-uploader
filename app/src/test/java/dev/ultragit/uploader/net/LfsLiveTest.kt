package dev.ultragit.uploader.net

import dev.ultragit.uploader.core.Hashing
import dev.ultragit.uploader.core.SpeedLimiter
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64
import java.util.Random
import java.util.concurrent.TimeUnit

/**
 * Live Git LFS round trip: the object is uploaded through the batch API the app uses, the pointer and
 * `.gitattributes` are committed to a throw-away branch, and GitHub is then asked again — a second
 * batch with no `upload` action is proof that the object is really stored on the LFS server.
 *
 * ```
 * ULTRAGIT_LIVE_TESTS=1 GITHUB_TOKEN=... ULTRAGIT_TEST_REPO=owner/repo \
 *   gradle :app:testDebugUnitTest --tests '*LfsLiveTest*'
 * ```
 */
class LfsLiveTest {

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
    fun `an object goes to LFS storage and the pointer lands on the branch`() = runBlocking {
        val (owner, repo) = slug!!.split("/")
        val http = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.MINUTES)
            .readTimeout(10, TimeUnit.MINUTES)
            .build()
        val api = GitHubApi(ApiConfig(), { token }, http, SpeedLimiter(0))
        val info = api.getRepo(owner, repo)
        val base = api.getRef(owner, repo, info.defaultBranch)?.target?.sha
            ?: error("no default branch")

        val payload = ByteArray(256 * 1024).also { Random(3).nextBytes(it) }
        val oid = Hashing.sha256(payload)
        val branch = "ultragit-live-lfs-${System.currentTimeMillis()}"
        val path = "lfs-probe.bin"
        api.createRef(owner, repo, branch, base)
        try {
            val batch = api.lfsBatch(owner, repo, oid, payload.size.toLong())
            val obj = batch.objects.firstOrNull() ?: error("batch returned no object")
            assertNull("first upload must not be an error", obj.error)
            val upload = obj.actions["upload"]
            if (upload != null) {
                api.uploadLfsObject(
                    href = upload.href,
                    headers = upload.header,
                    length = payload.size.toLong(),
                    openStream = { payload.inputStream() }
                )
            }

            obj.actions["verify"]?.let { verify ->
                api.verifyLfsObject(verify.href, verify.header, oid, payload.size.toLong())
            }

            val attributes = "*.bin filter=lfs diff=lfs merge=lfs -text\n"
            api.putFile(
                owner = owner,
                repo = repo,
                path = ".gitattributes",
                contentBase64 = Base64.getEncoder().encodeToString(attributes.toByteArray()),
                message = "Track *.bin with Git LFS",
                branch = branch,
                existingSha = api.getFileSha(owner, repo, ".gitattributes", branch)
            )

            val pointer = "version https://git-lfs.github.com/spec/v1\noid sha256:$oid\nsize ${payload.size}\n"
            api.putFile(
                owner = owner,
                repo = repo,
                path = path,
                contentBase64 = Base64.getEncoder().encodeToString(pointer.toByteArray()),
                message = "Add $path via Git LFS",
                branch = branch,
                existingSha = api.getFileSha(owner, repo, path, branch)
            )

            assertEquals(
                "pointer blob id on the branch",
                Hashing.gitBlobSha1(pointer.toByteArray()),
                api.getFileSha(owner, repo, path, branch)
            )
            assertTrue(
                ".gitattributes marks the pattern as LFS",
                api.getFileText(owner, repo, ".gitattributes", branch)!!.contains("filter=lfs")
            )

            // GitHub only drops the upload action once the object is in its LFS storage.
            val again = api.lfsBatch(owner, repo, oid, payload.size.toLong())
            val stored = again.objects.firstOrNull() ?: error("second batch returned no object")
            assertNull("second batch must not be an error", stored.error)
            assertNull("object must already be stored", stored.actions["upload"])
        } finally {
            runCatching { api.deleteRef(owner, repo, branch) }
        }
    }
}
